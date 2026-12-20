package com.demo.tts.nativebridge

object NativeBridge {
    private var loaded = false

    @Synchronized
    fun ensureLoaded() {
        if (loaded) return
        // 当前为纯 CPU 构建：依赖链 ggml → ggml-cpu → ggml-base → c++_shared。
        // 按被依赖者优先的顺序加载，避免 linker 反向依赖解析失败。
        val libraries = listOf(
            "c++_shared",
            "ggml-base",
            "ggml-cpu",
            "ggml",
            "qwenbridge"
        )
        libraries.forEach(System::loadLibrary)
        loaded = true
    }

    fun isLoaded(): Boolean = loaded

    external fun nativeRun(
        executablePath: String,
        arguments: Array<String>,
        standardInput: String,
        logPath: String
    ): Int

    external fun nativeCancel()
}
