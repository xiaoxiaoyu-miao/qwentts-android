package com.demo.tts.nativebridge

import android.content.Context
import android.media.MediaMetadataRetriever
import com.demo.tts.data.AppRepository
import com.demo.tts.data.AudioRecord
import com.demo.tts.data.InferenceBudget
import com.demo.tts.data.ModelType
import com.demo.tts.data.QwenUiState
import java.io.File
import java.util.Locale
import java.util.UUID

class NativeTtsEngine(
    private val context: Context,
    private val repository: AppRepository
) {
    fun checkRuntime(): String {
        NativeBridge.ensureLoaded()
        val directory = File(context.applicationInfo.nativeLibraryDir)
        val required = listOf("libqwen-tts.so", "libqwen-codec.so", "libtts-server.so")
        required.forEach { name ->
            if (!File(directory, name).isFile) throw IllegalStateException("缺少 $name")
        }
        return "原生引擎就绪 · ARM64 · 纯 CPU 后端 · 3 个 PIE 程序可用"
    }

    fun synthesize(state: QwenUiState): AudioRecord {
        require(state.text.isNotBlank()) { "请输入要转换的文本" }
        require(state.text.length <= 5000) { "单次最多支持 5000 个字符" }
        val talker = requireNotNull(state.activeTalker) {
            if (state.modelType == ModelType.BASE) "请先导入 Base Talker GGUF 模型"
            else "请先导入 CustomVoice Talker GGUF 模型"
        }
        val codec = requireNotNull(state.codec) { "请先导入 Codec GGUF 模型" }
        if (state.modelType == ModelType.BASE) {
            requireNotNull(state.referenceAudio) { "Base 模型需要参考 WAV 音频" }
            require(state.referenceText.isNotBlank()) { "Base 模型需要参考音频对应的文本" }
            require(state.instruct.isBlank()) { "Base 模型不支持风格指令" }
        }

        checkRuntime()
        val id = UUID.randomUUID().toString()
        val output = repository.createAudioTarget(id)
        val log = repository.logTarget(id)
        val executable = File(context.applicationInfo.nativeLibraryDir, "libqwen-tts.so")
        // 参数拼装严格对齐已验证的 CLI 基准命令：
        //   qwen-tts --model .. --codec .. --ref-wav .. --ref-text ..
        //            --device CPU --lang Chinese -o out.wav < prompt.txt
        // 基准命令不带任何采样参数，全部走 CLI 默认。之前为修 808 帧 bug 加的
        // --rep-pen 1.1 / --max-new / 全套 sub-* 属于多余参数：会破坏停连韵律、
        // 拖慢语速，并干扰 EOS 预测。基准命令从未出现 808 帧，说明默认值本就正确。
        // - Base 声音克隆：采样交给 CLI 默认；但必须传 --max-new。
        //   CLI 默认 max_new=2048 帧（约 164 秒音频），Base 在 ICL 克隆下若
        //   没预测到 EOS 会一路跑满 2048 帧，手机 CPU 上看起来就像一直不停止。
        //   这里按文本长度给出上限（默认不超过 512 帧 ≈ 41 秒），并且只加
        //   --max-new，不碰 temp/top-k/sub-*/rep-pen，保持默认韵律与 EOS 预测。
        // - CustomVoice：保留 UI 可调采样，但去掉 rep-pen（回归 CLI 默认）。
        val args = mutableListOf(
            "--model", talker.path,
            "--codec", codec.path,
            "-o", output.absolutePath
        )
        if (state.language != "Auto") {
            args += listOf("--lang", state.language)
        }
        // 当前构建为纯 CPU 后端，固定使用 CPU（与验证过的 CLI 基准命令一致）。
        args += listOf("--device", "CPU")

        when (state.modelType) {
            ModelType.BASE -> {
                val transcript = repository.referenceTextTarget(id).apply {
                    writeText(state.referenceText.trim())
                }
                args += listOf(
                    "--ref-wav", requireNotNull(state.referenceAudio).path,
                    "--ref-text", transcript.absolutePath,
                    "--max-new", InferenceBudget.baseMaxNew(
                        state.text,
                        state.sampling.maxNew
                    ).toString()
                )
            }
            ModelType.CUSTOM_VOICE -> {
                args += listOf(
                    "--format", "wav16",
                    "--temp", state.sampling.temperature.cliNumber(),
                    "--top-k", state.sampling.topK.toString(),
                    "--top-p", state.sampling.topP.cliNumber(),
                    "--sub-temp", state.sampling.subTemperature.cliNumber(),
                    "--sub-top-k", state.sampling.subTopK.toString(),
                    "--sub-top-p", state.sampling.subTopP.cliNumber(),
                    "--max-new", state.sampling.maxNew.toString()
                )
                if (state.sampling.seed >= 0) {
                    args += listOf("--seed", state.sampling.seed.toString())
                }
                args += listOf("--speaker", state.selectedVoice)
                if (state.instruct.isNotBlank()) {
                    args += listOf("--instruct", state.instruct.trim())
                }
            }
        }

        val exitCode = NativeBridge.nativeRun(
            executable.absolutePath,
            args.toTypedArray(),
            state.text.trim(),
            log.absolutePath
        )
        if (exitCode != 0) {
            output.delete()
            val details = readLogTail(log)
            throw IllegalStateException(
                if (exitCode == 130) "已取消本次生成" else "原生合成失败（退出码 $exitCode）\n$details"
            )
        }
        if (!isValidWav(output)) {
            output.delete()
            throw IllegalStateException("生成完成但 WAV 文件无效\n${readLogTail(log)}")
        }

        val voiceLabel = when (state.modelType) {
            ModelType.BASE -> "我的克隆声音"
            ModelType.CUSTOM_VOICE -> state.selectedVoice
        }
        return AudioRecord(
            id = id,
            text = state.text.trim(),
            path = output.absolutePath,
            modelType = state.modelType,
            voiceLabel = voiceLabel,
            language = state.language,
            createdAt = System.currentTimeMillis(),
            durationMs = wavDuration(output),
            sizeBytes = output.length()
        )
    }

    fun cancel() {
        if (NativeBridge.isLoaded()) NativeBridge.nativeCancel()
    }

    private fun isValidWav(file: File): Boolean {
        if (!file.isFile || file.length() < 44) return false
        return file.inputStream().use { input ->
            val header = ByteArray(12)
            input.read(header) == 12 &&
                header.copyOfRange(0, 4).contentEquals("RIFF".toByteArray()) &&
                header.copyOfRange(8, 12).contentEquals("WAVE".toByteArray())
        }
    }

    private fun wavDuration(file: File): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (_: Exception) {
            0L
        } finally {
            retriever.release()
        }
    }

    private fun readLogTail(file: File): String {
        if (!file.isFile) return "请查看原生运行日志。"
        val text = runCatching { file.readText() }.getOrDefault("")
        return text.lineSequence().filter { it.isNotBlank() }.toList().takeLast(6)
            .joinToString("\n").take(1800).ifBlank { "未返回详细错误信息。" }
    }

    private fun Float.cliNumber(): String = String.format(Locale.US, "%.4f", this)

}
