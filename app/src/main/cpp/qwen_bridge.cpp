#include <jni.h>
#include <dlfcn.h>
#include <link.h>
#include <fcntl.h>
#include <signal.h>
#include <sys/stat.h>
#include <sys/types.h>
#include <sys/wait.h>
#include <unistd.h>

#include <atomic>
#include <cerrno>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <mutex>
#include <string>
#include <vector>

namespace {
std::mutex g_run_mutex;
std::atomic<bool> g_cancel{false};

struct ProgramInfo {
    const char* file_name;
    off_t file_size;
    uintptr_t entry;
    uintptr_t main_offset;
};

// The supplied programs hide main from .dynsym. These offsets come from the
// R_AARCH64_RELATIVE entry consumed by __libc_init. Size + entry checks ensure
// that an updated executable is never called with stale offsets.
// Rebuilt CPU-only binaries (2026-12-19). main_offset = e_entry + 0x100,
// confirmed against each binary's R_AARCH64_RELATIVE addend feeding __libc_init.
// file_size is the STRIPPED size as seen in nativeLibraryDir after install.
constexpr ProgramInfo kPrograms[] = {
    {"libqwen-tts.so", 297224, 0x11e9c, 0x11f9c},
    {"libqwen-codec.so", 302992, 0x116e4, 0x117e4},
    {"libtts-server.so", 1259296, 0x4fad0, 0x4fbd0},
};

const ProgramInfo* find_program(const std::string& path) {
    for (const auto& program : kPrograms) {
        if (path.size() >= std::strlen(program.file_name) &&
            path.compare(path.size() - std::strlen(program.file_name),
                         std::strlen(program.file_name), program.file_name) == 0) {
            return &program;
        }
    }
    return nullptr;
}

bool read_elf_entry(const std::string& path, uintptr_t* entry) {
    int fd = open(path.c_str(), O_RDONLY);
    if (fd < 0) return false;
    unsigned char header[64]{};
    const ssize_t count = read(fd, header, sizeof(header));
    close(fd);
    if (count != sizeof(header) || std::memcmp(header, "\x7f" "ELF", 4) != 0 ||
        header[4] != 2 || header[5] != 1) {
        return false;
    }
    // ELF64 little-endian e_entry at byte 24; e_machine at byte 18 (AArch64=183).
    if (header[18] != 183 || header[19] != 0) return false;
    *entry = static_cast<uintptr_t>(header[24]) |
             (static_cast<uintptr_t>(header[25]) << 8) |
             (static_cast<uintptr_t>(header[26]) << 16) |
             (static_cast<uintptr_t>(header[27]) << 24);
    return true;
}

using MainFunction = int (*)(int, char**);

struct LoadBaseLookup {
    const char* file_name;
    uintptr_t base;
};

int find_load_base(struct dl_phdr_info* info, size_t, void* data) {
    auto* lookup = static_cast<LoadBaseLookup*>(data);
    if (info != nullptr && info->dlpi_name != nullptr &&
        std::strstr(info->dlpi_name, lookup->file_name) != nullptr) {
        lookup->base = static_cast<uintptr_t>(info->dlpi_addr);
        return 1;
    }
    return 0;
}

int invoke_pie(const std::string& path, const ProgramInfo& program,
               std::vector<char*>& argv) {
    struct stat file_stat{};
    uintptr_t actual_entry = 0;
    const bool stat_ok = stat(path.c_str(), &file_stat) == 0;
    const bool size_ok = stat_ok && file_stat.st_size == program.file_size;
    const bool entry_ok = read_elf_entry(path, &actual_entry) &&
                          actual_entry == program.entry;
    if (!size_ok || !entry_ok) {
        dprintf(STDERR_FILENO,
                "[Bridge] Unsupported executable build. Expected size=%lld entry=%#lx; "
                "actual size=%lld entry=%#lx. Update kPrograms in qwen_bridge.cpp "
                "(main_offset = entry + 0x100; size = stripped size).\n",
                static_cast<long long>(program.file_size),
                static_cast<unsigned long>(program.entry),
                static_cast<long long>(stat_ok ? file_stat.st_size : -1),
                static_cast<unsigned long>(actual_entry));
        return 125;
    }

    void* handle = dlopen(path.c_str(), RTLD_NOW | RTLD_LOCAL);
    if (handle == nullptr) {
        dprintf(STDERR_FILENO, "[Bridge] dlopen: %s\n", dlerror());
        return 124;
    }

    auto main_function = reinterpret_cast<MainFunction>(dlsym(handle, "main"));
    if (main_function == nullptr) {
        LoadBaseLookup lookup{program.file_name, 0};
        dl_iterate_phdr(find_load_base, &lookup);
        if (lookup.base == 0) {
            dprintf(STDERR_FILENO, "[Bridge] Cannot locate PIE load base for %s\n", program.file_name);
            dlclose(handle);
            return 123;
        }
        main_function = reinterpret_cast<MainFunction>(lookup.base + program.main_offset);
    }

    dprintf(STDERR_FILENO, "[Bridge] Running bundled PIE in-process.\n");
    // argv already ends with a nullptr sentinel; argc must count only the
    // real arguments. Passing argv.size() would make the CLI parser dereference
    // the sentinel via strcmp(argv[argc-1], "--model") and crash with SIGSEGV.
    const int argc = static_cast<int>(argv.size()) - 1;
    // Deliberately do NOT dlclose(): ggml keeps worker threads and callbacks
    // that reference code in this image; unloading it would crash on a later run.
    return main_function(argc, argv.data());
}

std::string utf_chars(JNIEnv* env, jstring value) {
    if (value == nullptr) return {};
    const char* chars = env->GetStringUTFChars(value, nullptr);
    if (chars == nullptr) return {};
    std::string result(chars);
    env->ReleaseStringUTFChars(value, chars);
    return result;
}
}  // namespace

extern "C" JNIEXPORT jint JNICALL
Java_com_demo_tts_nativebridge_NativeBridge_nativeRun(
        JNIEnv* env, jobject, jstring executable_path, jobjectArray arguments,
        jstring standard_input, jstring log_path) {
    std::lock_guard<std::mutex> lock(g_run_mutex);
    g_cancel = false;

    const std::string path = utf_chars(env, executable_path);
    const std::string input = utf_chars(env, standard_input);
    const std::string log = utf_chars(env, log_path);
    const ProgramInfo* program = find_program(path);
    if (program == nullptr) return 122;

    std::vector<std::string> args;
    args.emplace_back("qwen-tts");
    const jsize argument_count = env->GetArrayLength(arguments);
    for (jsize i = 0; i < argument_count; ++i) {
        auto item = static_cast<jstring>(env->GetObjectArrayElement(arguments, i));
        args.push_back(utf_chars(env, item));
        env->DeleteLocalRef(item);
    }
    std::vector<char*> argv;
    argv.reserve(args.size() + 1);
    for (auto& arg : args) argv.push_back(arg.data());
    argv.push_back(nullptr);

    const std::string input_path = log + ".input";
    int input_fd = open(input_path.c_str(), O_RDWR | O_CREAT | O_TRUNC, 0600);
    int log_fd = open(log.c_str(), O_WRONLY | O_CREAT | O_TRUNC, 0600);
    if (input_fd < 0 || log_fd < 0) {
        if (input_fd >= 0) close(input_fd);
        if (log_fd >= 0) close(log_fd);
        return 121;
    }
    if (!input.empty()) {
        const char* cursor = input.data();
        size_t remaining = input.size();
        while (remaining > 0) {
            const ssize_t written = write(input_fd, cursor, remaining);
            if (written <= 0) break;
            cursor += written;
            remaining -= static_cast<size_t>(written);
        }
    }
    lseek(input_fd, 0, SEEK_SET);

    // Run the PIE in-process instead of fork()+exec: on modern Android the app
    // process has already initialised Binder's ProcessState, and a forked child
    // that touches Binder (via Vulkan/GGML) aborts with
    // "ProcessState can not be used after fork". nativeRun is already called on
    // a background dispatcher thread and guarded by g_run_mutex, so calling the
    // CLI main directly here does not block the UI thread.
    //
    // Redirect stdio only around the call, then restore it so other threads
    // (Compose, logging) keep their original descriptors.
    const int saved_in = dup(STDIN_FILENO);
    const int saved_out = dup(STDOUT_FILENO);
    const int saved_err = dup(STDERR_FILENO);
    dup2(input_fd, STDIN_FILENO);
    dup2(log_fd, STDOUT_FILENO);
    dup2(log_fd, STDERR_FILENO);

    fflush(nullptr);
    const int result = invoke_pie(path, *program, argv);
    fflush(nullptr);

    if (saved_in >= 0) { dup2(saved_in, STDIN_FILENO); close(saved_in); }
    if (saved_out >= 0) { dup2(saved_out, STDOUT_FILENO); close(saved_out); }
    if (saved_err >= 0) { dup2(saved_err, STDERR_FILENO); close(saved_err); }

    close(input_fd);
    close(log_fd);
    unlink(input_path.c_str());
    g_cancel.exchange(false);
    return result;
}

extern "C" JNIEXPORT void JNICALL
Java_com_demo_tts_nativebridge_NativeBridge_nativeCancel(JNIEnv*, jobject) {
    // In-process execution cannot be killed from this thread without risking
    // the whole app. The flag is honoured only as a cooperative marker.
    g_cancel = true;
}
