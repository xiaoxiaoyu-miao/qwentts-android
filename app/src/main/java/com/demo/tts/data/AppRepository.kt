package com.demo.tts.data

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.provider.OpenableColumns
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.UUID

class AppRepository(private val context: Context) {
    private val preferences: SharedPreferences =
        context.getSharedPreferences("qwen_voice", Context.MODE_PRIVATE)
    private val modelDir = File(context.filesDir, "models").apply { mkdirs() }
    private val referenceDir = File(context.filesDir, "references").apply { mkdirs() }
    private val audioDir = File(context.filesDir, "audio").apply { mkdirs() }
    private val logDir = File(context.filesDir, "logs").apply { mkdirs() }

    fun loadState(): QwenUiState {
        val sampling = SamplingConfig(
            temperature = preferences.getFloat("temperature", 0.8f),
            topK = preferences.getInt("top_k", 50),
            topP = preferences.getFloat("top_p", 0.95f),
            subTemperature = preferences.getFloat("sub_temperature", 0.8f),
            subTopK = preferences.getInt("sub_top_k", 50),
            subTopP = preferences.getFloat("sub_top_p", 0.95f),
            seed = preferences.getInt("seed", -1),
            maxNew = preferences.getInt("max_new", 512)
        )
        return QwenUiState(
            text = preferences.getString("text", "").orEmpty(),
            modelType = enumValue("model_type", ModelType.CUSTOM_VOICE),
            selectedVoice = preferences.getString("voice", "Vivian").orEmpty(),
            // 迁移：旧版本可能存了 Auto，短文本易静音，统一改为 Chinese。
            language = preferences.getString("language", "Chinese").orEmpty()
                .let { if (it == "Auto" || it.isBlank()) "Chinese" else it },
            instruct = preferences.getString("instruct", "").orEmpty(),
            referenceText = preferences.getString("reference_text", "").orEmpty(),
            referenceAudio = modelFrom(preferences.getString("reference_audio", null)),
            // 迁移：旧版只有一个 talker key，按当时默认类型归入 CustomVoice，
            // 同时作为 Base 兜底，避免升级后用户模型“消失”。
            baseTalker = modelFrom(preferences.getString("base_talker", null))
                ?: modelFrom(preferences.getString("talker", null)),
            customTalker = modelFrom(preferences.getString("custom_talker", null))
                ?: modelFrom(preferences.getString("talker", null)),
            codec = modelFrom(preferences.getString("codec", null)),
            sampling = sampling,
            history = loadHistory(),
            downloadSource = downloadSource(),
            dynamicColor = preferences.getBoolean("dynamic_color", true),
            themeMode = enumValue("theme_mode", ThemeMode.SYSTEM)
        )
    }

    fun saveDraft(state: QwenUiState) {
        preferences.edit()
            .putString("text", state.text)
            .putString("model_type", state.modelType.name)
            .putString("voice", state.selectedVoice)
            .putString("language", state.language)
            .putString("instruct", state.instruct)
            .putString("reference_text", state.referenceText)
            .putFloat("temperature", state.sampling.temperature)
            .putInt("top_k", state.sampling.topK)
            .putFloat("top_p", state.sampling.topP)
            .putFloat("sub_temperature", state.sampling.subTemperature)
            .putInt("sub_top_k", state.sampling.subTopK)
            .putFloat("sub_top_p", state.sampling.subTopP)
            .putInt("seed", state.sampling.seed)
            .putInt("max_new", state.sampling.maxNew)
            .putBoolean("dynamic_color", state.dynamicColor)
            .putString("theme_mode", state.themeMode.name)
            .apply()
    }

    @Synchronized
    fun importDocument(uri: Uri, kind: DocumentKind): ModelFile {
        val (displayName, declaredSize) = documentMetadata(uri)
        val extension = if (kind == DocumentKind.REFERENCE_AUDIO) "wav" else "gguf"
        val directory = if (kind == DocumentKind.REFERENCE_AUDIO) referenceDir else modelDir
        val target = File(directory, "${UUID.randomUUID()}.$extension")
        val temp = File(directory, "${target.name}.import")
        try {
            context.contentResolver.openInputStream(uri)?.use { raw ->
                BufferedInputStream(raw).use { input ->
                    FileOutputStream(temp).use { output ->
                        val buffer = ByteArray(1024 * 1024)
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            output.write(buffer, 0, count)
                        }
                        output.fd.sync()
                    }
                }
            } ?: throw IllegalArgumentException("无法读取所选文件")

            if (temp.length() < 12) throw IllegalArgumentException("文件内容不完整")
            FileInputStream(temp).use { input ->
                val header = ByteArray(12)
                if (input.read(header) != 12) throw IllegalArgumentException("无法校验文件头")
                val valid = if (kind == DocumentKind.REFERENCE_AUDIO) {
                    header.copyOfRange(0, 4).contentEquals("RIFF".toByteArray()) &&
                        header.copyOfRange(8, 12).contentEquals("WAVE".toByteArray())
                } else {
                    header.copyOfRange(0, 4).contentEquals("GGUF".toByteArray())
                }
                if (!valid) {
                    val expected = if (kind == DocumentKind.REFERENCE_AUDIO) "WAV" else "GGUF"
                    throw IllegalArgumentException("请选择有效的 $expected 文件")
                }
            }
            if (declaredSize > 0 && temp.length() != declaredSize) {
                throw IllegalArgumentException("文件尚未复制完整，请重试")
            }
            if (!temp.renameTo(target)) throw IllegalStateException("无法保存到应用模型目录")
            val model = ModelFile(displayName, target.absolutePath, target.length())
            when (kind) {
                DocumentKind.BASE_TALKER ->
                    preferences.edit().putString("base_talker", modelTo(model)).apply()
                DocumentKind.CUSTOM_TALKER ->
                    preferences.edit().putString("custom_talker", modelTo(model)).apply()
                DocumentKind.CODEC -> preferences.edit().putString("codec", modelTo(model)).apply()
                DocumentKind.REFERENCE_AUDIO ->
                    preferences.edit().putString("reference_audio", modelTo(model)).apply()
            }
            return model
        } catch (error: Exception) {
            temp.delete()
            target.delete()
            throw error
        }
    }

    /** Persist a model that was downloaded into the private model dir. */
    @Synchronized
    fun adoptModel(model: ModelFile, kind: DocumentKind) {
        val key = when (kind) {
            DocumentKind.BASE_TALKER -> "base_talker"
            DocumentKind.CUSTOM_TALKER -> "custom_talker"
            DocumentKind.CODEC -> "codec"
            DocumentKind.REFERENCE_AUDIO -> "reference_audio"
        }
        preferences.edit().putString(key, modelTo(model)).apply()
    }

    /**
     * Move a freshly recorded reference WAV into the private reference dir and
     * select it immediately, so recording auto-uploads without an extra click.
     */
    @Synchronized
    fun adoptReferenceRecording(source: File, displayName: String): ModelFile {
        if (!source.isFile || source.length() < 44) {
            throw IllegalArgumentException("录音文件内容不完整")
        }
        val validWav = FileInputStream(source).use { input ->
            val header = ByteArray(12)
            input.read(header) == 12 &&
                header.copyOfRange(0, 4).contentEquals("RIFF".toByteArray()) &&
                header.copyOfRange(8, 12).contentEquals("WAVE".toByteArray())
        }
        if (!validWav) throw IllegalArgumentException("录音文件不是有效的 WAV")
        val target = File(referenceDir, "${UUID.randomUUID()}.wav")
        if (!source.renameTo(target)) {
            try {
                source.copyTo(target, overwrite = true)
                source.delete()
            } catch (error: Exception) {
                target.delete()
                throw IllegalStateException("无法保存录音文件：${error.message}", error)
            }
        }
        val model = ModelFile(displayName, target.absolutePath, target.length())
        modelFrom(preferences.getString("reference_audio", null))
            ?.let { old -> if (old.path != target.absolutePath) File(old.path).delete() }
        preferences.edit().putString("reference_audio", modelTo(model)).apply()
        return model
    }

    fun downloadSource(): DownloadSource =
        runCatching { DownloadSource.valueOf(preferences.getString("download_source", DownloadSource.MIRROR.name)!!) }
            .getOrDefault(DownloadSource.MIRROR)

    fun saveDownloadSource(source: DownloadSource) {
        preferences.edit().putString("download_source", source.name).apply()
    }

    fun removeDocument(kind: DocumentKind) {
        val key = when (kind) {
            DocumentKind.BASE_TALKER -> "base_talker"
            DocumentKind.CUSTOM_TALKER -> "custom_talker"
            DocumentKind.CODEC -> "codec"
            DocumentKind.REFERENCE_AUDIO -> "reference_audio"
        }
        modelFrom(preferences.getString(key, null))?.let { File(it.path).delete() }
        preferences.edit().remove(key).apply()
    }

    fun createAudioTarget(id: String): File = File(audioDir, "qwen-$id.wav")
    fun logTarget(id: String): File = File(logDir, "qwen-$id.log")
    fun referenceTextTarget(id: String): File = File(referenceDir, "transcript-$id.txt")

    @Synchronized
    fun addRecord(record: AudioRecord): List<AudioRecord> {
        val records = (listOf(record) + loadHistory()).take(60)
        saveHistory(records)
        return records
    }

    @Synchronized
    fun deleteRecord(id: String): List<AudioRecord> {
        val old = loadHistory().firstOrNull { it.id == id }
        old?.let { File(it.path).delete() }
        val records = loadHistory().filterNot { it.id == id }
        saveHistory(records)
        return records
    }

    @Synchronized
    fun clearHistory(): List<AudioRecord> {
        loadHistory().forEach { File(it.path).delete() }
        saveHistory(emptyList())
        return emptyList()
    }

    private fun loadHistory(): List<AudioRecord> {
        val raw = preferences.getString("history", "[]").orEmpty()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (index in 0 until array.length()) {
                    val item = array.getJSONObject(index)
                    val path = item.getString("path")
                    if (!File(path).exists()) continue
                    add(
                        AudioRecord(
                            id = item.getString("id"),
                            text = item.getString("text"),
                            path = path,
                            modelType = enumValue<ModelType>(
                                item.optString("model_type"), ModelType.CUSTOM_VOICE
                            ),
                            voiceLabel = item.optString("voice", "未知音色"),
                            language = item.optString("language", "Auto"),
                            createdAt = item.getLong("created_at"),
                            durationMs = item.optLong("duration_ms"),
                            sizeBytes = item.optLong("size_bytes")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun saveHistory(records: List<AudioRecord>) {
        val array = JSONArray()
        records.forEach { record ->
            array.put(JSONObject().apply {
                put("id", record.id)
                put("text", record.text)
                put("path", record.path)
                put("model_type", record.modelType.name)
                put("voice", record.voiceLabel)
                put("language", record.language)
                put("created_at", record.createdAt)
                put("duration_ms", record.durationMs)
                put("size_bytes", record.sizeBytes)
            })
        }
        preferences.edit().putString("history", array.toString()).apply()
    }

    private fun documentMetadata(uri: Uri): Pair<String, Long> {
        var name = "imported-${System.currentTimeMillis()}"
        var size = -1L
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameIndex >= 0) name = cursor.getString(nameIndex) ?: name
                if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) size = cursor.getLong(sizeIndex)
            }
        }
        val safeName = name.replace(Regex("[\\x00-\\x1f/\\\\]"), "_").take(120)
        return safeName to size
    }

    private fun modelTo(model: ModelFile): String = JSONObject().apply {
        put("name", model.displayName)
        put("path", model.path)
        put("size", model.sizeBytes)
    }.toString()

    private fun modelFrom(raw: String?): ModelFile? {
        if (raw.isNullOrBlank()) return null
        return runCatching {
            val json = JSONObject(raw)
            val file = File(json.getString("path"))
            if (!file.isFile) return null
            ModelFile(json.getString("name"), file.absolutePath, file.length())
        }.getOrNull()
    }

    private inline fun <reified T : Enum<T>> enumValue(raw: String?, fallback: T): T =
        enumValues<T>().firstOrNull { it.name == raw } ?: fallback
}
