package com.demo.tts.data

enum class ModelType(val title: String, val subtitle: String) {
    BASE("声音克隆", "Base · 参考音频 + 参考文本"),
    CUSTOM_VOICE("内置音色", "CustomVoice · 开箱即用")
}

// Base 与 CustomVoice 使用不同的 Talker GGUF，需能同时导入、互不覆盖。
enum class DocumentKind { BASE_TALKER, CUSTOM_TALKER, CODEC, REFERENCE_AUDIO }

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** Where a Hugging Face model file is downloaded from. */
enum class DownloadSource(val label: String, val host: String) {
    HUGGING_FACE("Hugging Face", "huggingface.co"),
    MIRROR("国内镜像", "hf-mirror.com")
}

/** A downloadable preset surfaced on the models screen. */
data class ModelPreset(
    val id: String,
    val label: String,
    val description: String,
    val repoId: String,
    val fileName: String,
    val kind: DocumentKind,
    val approxBytes: Long
)

/** Progress of the current model download. */
data class DownloadState(
    val active: Boolean = false,
    val label: String = "",
    val kind: DocumentKind? = null,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = -1L,
    val progress: Float = 0f,
    val message: String = ""
) {
    val isIndeterminate: Boolean get() = totalBytes <= 0
}

private const val HF = "https://huggingface.co"
private const val CN = "https://hf-mirror.com"

/**
 * Presets pointing at the ggml-compatible GGUF builds that match the bundled
 * CLI (which expects qwen-talker / qwen-tokenizer style GGUF tensors). The
 * official collection is surfaced as a browse link; the concrete files come
 * from the ggml-org conversion, mirrored transparently to hf-mirror.com.
 */
val ModelPresets = listOf(
    ModelPreset(
        id = "talker-1.7b-base-q4km",
        label = "Talker 1.7B Base · Q4_K_M",
        description = "声音克隆基座（含说话人编码器），约 1.1 GB",
        repoId = "ggml-org/Qwen3-TTS-12Hz-1.7B-Base-GGUF",
        fileName = "Qwen3-TTS-12Hz-1.7B-Base-Q4_K_M.gguf",
        kind = DocumentKind.BASE_TALKER,
        approxBytes = 1_100_000_000L
    ),
    ModelPreset(
        id = "talker-1.7b-base-q8",
        label = "Talker 1.7B Base · Q8_0",
        description = "声音克隆基座，更高精度，约 1.9 GB",
        repoId = "ggml-org/Qwen3-TTS-12Hz-1.7B-Base-GGUF",
        fileName = "Qwen3-TTS-12Hz-1.7B-Base-Q8_0.gguf",
        kind = DocumentKind.BASE_TALKER,
        approxBytes = 1_900_000_000L
    )
)

/** Official collection browse URLs (opened in browser, not downloaded here). */
val CollectionLinks = listOf(
    "官方 Qwen3-TTS Collection (Hugging Face)" to "$HF/collections/Qwen/qwen3-tts",
    "国内镜像 Collection (hf-mirror)" to "$CN/collections/Qwen/qwen3-tts"
)

fun hfResolveUrl(source: DownloadSource, repoId: String, fileName: String): String =
    "https://${source.host}/$repoId/resolve/main/$fileName"

/** Frame budgets for the 12.5 Hz TTS audio frames. */
object InferenceBudget {
    /**
     * Base voice-clone runs did not pass --max-new before, so the CLI fell back
     * to its 2048-frame default (~164 s of audio). If the Base model misses EOS
     * the phone keeps inferring for many minutes and looks stuck forever.
     * Keep a per-text ceiling: ~4 frames per character plus a small pause
     * allowance, never above the configured cap (default 512 frames ≈ 41 s).
     */
    fun baseMaxNew(text: String, configuredMax: Int): Int {
        val trimmed = text.trim()
        val chars = if (trimmed.isEmpty()) 1 else trimmed.codePointCount(0, trimmed.length)
        val estimated = chars * 4 + 48
        val ceiling = configuredMax.coerceIn(128, 2048)
        return estimated.coerceIn(96, ceiling)
    }
}

data class ModelFile(
    val displayName: String,
    val path: String,
    val sizeBytes: Long
)

data class SamplingConfig(
    val temperature: Float = 0.7f,
    val topK: Int = 50,
    val topP: Float = 0.9f,
    val subTemperature: Float = 0.7f,
    val subTopK: Int = 50,
    val subTopP: Float = 0.9f,
    val seed: Int = -1,
    // Audio frames at 12.5 Hz. 512 ≈ 41 s is a safe ceiling; the engine
    // also derives a per-text cap so short prompts never run this long.
    val maxNew: Int = 512
)

data class Voice(
    val id: String,
    val displayName: String,
    val description: String,
    val emoji: String,
    val accent: Long
)

val BuiltInVoices = listOf(
    Voice("Vivian", "Vivian", "明亮女声 · 自然亲切", "V", 0xFF7257E8),
    Voice("Serena", "Serena", "温柔女声 · 细腻舒缓", "S", 0xFFD6669D),
    Voice("Aiden", "Aiden", "清澈男声 · 年轻活力", "A", 0xFF3184C7),
    Voice("Ryan", "Ryan", "磁性男声 · 沉稳叙事", "R", 0xFF16877B),
    Voice("Dylan", "Dylan", "自然男声 · 轻松日常", "D", 0xFFAD7434),
    Voice("Eric", "Eric", "活力男声 · 清晰有力", "E", 0xFF5C6BC0),
    Voice("Uncle_Fu", "傅叔", "成熟男声 · 温暖醇厚", "傅", 0xFF8A6248),
    Voice("Ono_Anna", "小野杏奈", "日语音色 · 甜美清晰", "杏", 0xFFD36B72),
    Voice("Sohee", "素熙", "韩语音色 · 柔和自然", "素", 0xFF8465B5)
)

data class AudioRecord(
    val id: String,
    val text: String,
    val path: String,
    val modelType: ModelType,
    val voiceLabel: String,
    val language: String,
    val createdAt: Long,
    val durationMs: Long,
    val sizeBytes: Long
)

enum class GenerationStage { IDLE, PREPARING, LOADING, SYNTHESIZING, SUCCESS, ERROR }

data class GenerationState(
    val stage: GenerationStage = GenerationStage.IDLE,
    val message: String = "",
    val latestRecordId: String? = null
) {
    val isRunning: Boolean
        get() = stage == GenerationStage.PREPARING ||
            stage == GenerationStage.LOADING ||
            stage == GenerationStage.SYNTHESIZING
}

/** Live state of the reference-audio recorder in the voice-clone panel. */
data class RecordingState(
    val active: Boolean = false,
    val elapsedMs: Long = 0L,
    val saving: Boolean = false
) {
    val busy: Boolean get() = active || saving
}

data class EngineState(
    val ready: Boolean = false,
    val checking: Boolean = true,
    val message: String = "正在检查原生运行库"
)

data class QqDraft(
    val path: String,
    val name: String,
    val directory: String,
    val sizeBytes: Long
)

data class QqShareState(
    val available: Boolean = false,
    val granted: Boolean = false,
    val ready: Boolean = false,
    val checking: Boolean = false,
    val busy: Boolean = false,
    val backendName: String = "未连接",
    val description: String = "尚未检测 Shizuku",
    val statusMessage: String = "",
    val progress: Float = 0f,
    val drafts: List<QqDraft> = emptyList(),
    val pendingRecordId: String? = null
)

data class QwenUiState(
    val text: String = "",
    val modelType: ModelType = ModelType.CUSTOM_VOICE,
    val selectedVoice: String = "Vivian",
    // 明确语言可避免短文本 EOS 失败导致静音；基准命令使用 Chinese。
    val language: String = "Chinese",
    val instruct: String = "",
    val referenceText: String = "",
    val referenceAudio: ModelFile? = null,
    // Base 声音克隆与 CustomVoice 内置音色各用一个 Talker，可同时保留。
    val baseTalker: ModelFile? = null,
    val customTalker: ModelFile? = null,
    val codec: ModelFile? = null,
    val sampling: SamplingConfig = SamplingConfig(),
    val generation: GenerationState = GenerationState(),
    val recording: RecordingState = RecordingState(),
    val history: List<AudioRecord> = emptyList(),
    val engine: EngineState = EngineState(),
    val qq: QqShareState = QqShareState(),
    val download: DownloadState = DownloadState(),
    val downloadSource: DownloadSource = DownloadSource.MIRROR,
    val dynamicColor: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.SYSTEM
) {
    /** Talker matching the currently selected model type. */
    val activeTalker: ModelFile?
        get() = if (modelType == ModelType.BASE) baseTalker else customTalker
    val modelsReady: Boolean get() = activeTalker != null && codec != null
    val cloneReady: Boolean
        get() = modelType != ModelType.BASE ||
            (referenceAudio != null && referenceText.isNotBlank())
    val canGenerate: Boolean
        get() = text.isNotBlank() && text.length <= 5000 && modelsReady && cloneReady &&
            !generation.isRunning
}
