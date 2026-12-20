package com.demo.tts

import android.app.Application
import android.content.ClipData
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.demo.tts.audio.ReferenceRecorder
import com.demo.tts.data.AppRepository
import com.demo.tts.data.AudioRecord
import com.demo.tts.data.DownloadSource
import com.demo.tts.data.DownloadState
import com.demo.tts.data.DocumentKind
import com.demo.tts.data.EngineState
import com.demo.tts.data.GenerationStage
import com.demo.tts.data.GenerationState
import com.demo.tts.data.ModelDownloader
import com.demo.tts.data.ModelPreset
import com.demo.tts.data.ModelType
import com.demo.tts.data.QqDraft
import com.demo.tts.data.QwenUiState
import com.demo.tts.data.RecordingState
import com.demo.tts.data.SamplingConfig
import com.demo.tts.data.ThemeMode
import com.demo.tts.nativebridge.NativeTtsEngine
import com.demo.tts.player.AudioPlayer
import com.demo.tts.qq.QqShareManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku
import java.io.File

sealed interface UiEvent {
    data class Message(val text: String) : UiEvent
    data object OpenStudio : UiEvent
}

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = AppRepository(application)
    private val engine = NativeTtsEngine(application, repository)
    private val player = AudioPlayer()
    private val qq = QqShareManager(application)
    private val downloader = ModelDownloader(application)
    private val recorder = ReferenceRecorder(application)
    private var generationJob: Job? = null
    private var qqJob: Job? = null
    private var downloadJob: Job? = null
    private var recordingStartJob: Job? = null
    private var recordingTickerJob: Job? = null

    private val _state = MutableStateFlow(repository.loadState())
    val state = _state.asStateFlow()
    val playerState = player.state

    private val _events = Channel<UiEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    private val permissionListener = Shizuku.OnRequestPermissionResultListener { code, result ->
        if (code == QqShareManager.PERMISSION_REQUEST_CODE) {
            refreshQq()
            if (result != PackageManager.PERMISSION_GRANTED) {
                _events.trySend(UiEvent.Message("未获得 Shizuku 权限，仍可使用普通分享"))
            }
        }
    }
    private val binderReceivedListener = Shizuku.OnBinderReceivedListener { refreshQq() }
    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        updateQq {
            it.copy(
                available = false,
                granted = false,
                ready = false,
                checking = false,
                drafts = emptyList(),
                backendName = "未连接",
                description = "Shizuku 服务已停止，请重新启动后刷新"
            )
        }
    }

    init {
        runCatching { Shizuku.addRequestPermissionResultListener(permissionListener) }
        runCatching { Shizuku.addBinderReceivedListenerSticky(binderReceivedListener) }
        runCatching { Shizuku.addBinderDeadListener(binderDeadListener) }
        recheckRuntime()
    }

    fun updateText(value: String) = edit { it.copy(text = value.take(5000)) }
    fun updateReferenceText(value: String) = edit { it.copy(referenceText = value.take(2000)) }
    fun updateInstruct(value: String) = edit { it.copy(instruct = value.take(500)) }
    fun selectVoice(value: String) = edit { it.copy(selectedVoice = value) }
    fun selectLanguage(value: String) = edit { it.copy(language = value) }

    fun selectModelType(type: ModelType) = edit {
        it.copy(
            modelType = type,
            instruct = if (type == ModelType.BASE) "" else it.instruct,
            generation = if (it.generation.stage == GenerationStage.ERROR) GenerationState() else it.generation
        )
    }

    fun updateSampling(config: SamplingConfig) = edit { it.copy(sampling = config) }
    fun setDynamicColor(enabled: Boolean) = edit { it.copy(dynamicColor = enabled) }
    fun setThemeMode(mode: ThemeMode) = edit { it.copy(themeMode = mode) }

    fun importDocument(uri: Uri, kind: DocumentKind) {
        viewModelScope.launch {
            val message = withContext(Dispatchers.IO) {
                runCatching { repository.importDocument(uri, kind) }
            }.fold(
                onSuccess = { model ->
                    _state.value = when (kind) {
                        DocumentKind.BASE_TALKER -> _state.value.copy(baseTalker = model)
                        DocumentKind.CUSTOM_TALKER -> _state.value.copy(customTalker = model)
                        DocumentKind.CODEC -> _state.value.copy(codec = model)
                        DocumentKind.REFERENCE_AUDIO -> _state.value.copy(referenceAudio = model)
                    }
                    "已导入 ${model.displayName}"
                },
                onFailure = { it.message ?: "文件导入失败" }
            )
            _events.send(UiEvent.Message(message))
        }
    }

    fun removeDocument(kind: DocumentKind) {
        if (_state.value.generation.isRunning) return
        repository.removeDocument(kind)
        _state.value = when (kind) {
            DocumentKind.BASE_TALKER -> _state.value.copy(baseTalker = null)
            DocumentKind.CUSTOM_TALKER -> _state.value.copy(customTalker = null)
            DocumentKind.CODEC -> _state.value.copy(codec = null)
            DocumentKind.REFERENCE_AUDIO -> _state.value.copy(referenceAudio = null)
        }
    }

    /** Start recording the voice-clone reference with the microphone. */
    fun startReferenceRecording() {
        val snapshot = _state.value
        if (snapshot.recording.busy) return
        if (snapshot.generation.isRunning) {
            _events.trySend(UiEvent.Message("生成过程中无法录音，请等生成结束"))
            return
        }
        _state.value = snapshot.copy(recording = RecordingState(active = true))
        recordingTickerJob?.cancel()
        recordingTickerJob = null
        recordingStartJob?.cancel()
        recordingStartJob = viewModelScope.launch {
            val started = withContext(Dispatchers.IO) {
                runCatching { recorder.start() }
            }
            if (started.isFailure) {
                if (_state.value.recording.active) {
                    _state.value = _state.value.copy(recording = RecordingState())
                    _events.send(UiEvent.Message(started.exceptionOrNull()?.message ?: "无法开始录音"))
                }
                return@launch
            }
            if (!_state.value.recording.active) return@launch
            recordingTickerJob = launch {
                while (isActive) {
                    delay(100L)
                    if (!_state.value.recording.active) break
                    val elapsed = recorder.elapsedMs()
                    _state.value = _state.value.copy(
                        recording = _state.value.recording.copy(elapsedMs = elapsed)
                    )
                    if (elapsed >= ReferenceRecorder.MAX_DURATION_MS) {
                        stopReferenceRecording()
                        break
                    }
                }
            }
        }
    }

    /** Stop recording and automatically save it as the reference WAV. */
    fun stopReferenceRecording() {
        val snapshot = _state.value
        if (!snapshot.recording.active || snapshot.recording.saving) return
        recordingTickerJob?.cancel()
        recordingTickerJob = null
        val elapsed = recorder.elapsedMs()
        _state.value = snapshot.copy(
            recording = RecordingState(active = false, elapsedMs = elapsed, saving = true)
        )
        viewModelScope.launch {
            // If stop was tapped while AudioRecord was still starting, let
            // start() finish first so stop() has a live recorder to finalise.
            recordingStartJob?.join()
            recordingStartJob = null
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val file = recorder.stop()
                    try {
                        val dataBytes = (file.length() - 44L).coerceAtLeast(0L)
                        val durationMs = dataBytes * 1000L / (ReferenceRecorder.SAMPLE_RATE * 2L)
                        if (durationMs < ReferenceRecorder.MIN_DURATION_MS) {
                            throw IllegalStateException("录音太短（至少 1 秒），请重新录制")
                        }
                        val stamp = java.text.SimpleDateFormat(
                            "HH:mm:ss",
                            java.util.Locale.getDefault()
                        ).format(java.util.Date())
                        val model = repository.adoptReferenceRecording(
                            file,
                            "录音参考 $stamp.wav"
                        )
                        model to durationMs
                    } finally {
                        file.delete()
                    }
                }
            }
            result.fold(
                onSuccess = { (model, durationMs) ->
                    _state.value = _state.value.copy(
                        referenceAudio = model,
                        recording = RecordingState()
                    )
                    val seconds = String.format(
                        java.util.Locale.US,
                        "%.1f",
                        durationMs / 1000f
                    )
                    _events.send(
                        UiEvent.Message("录音完成（$seconds 秒），已自动设为参考音频")
                    )
                },
                onFailure = { error ->
                    _state.value = _state.value.copy(recording = RecordingState())
                    _events.send(UiEvent.Message(error.message ?: "录音保存失败"))
                }
            )
        }
    }

    fun selectDownloadSource(source: DownloadSource) {
        repository.saveDownloadSource(source)
        _state.value = _state.value.copy(downloadSource = source)
    }

    fun downloadPreset(preset: ModelPreset) {
        val url = com.demo.tts.data.hfResolveUrl(
            _state.value.downloadSource, preset.repoId, preset.fileName
        )
        startDownload(url, preset.label, preset.kind)
    }

    /** Download from a pasted HF URL; huggingface.co links are mirrored if chosen. */
    fun downloadUrl(rawUrl: String) {
        val trimmed = rawUrl.trim()
        if (trimmed.isBlank()) {
            _events.trySend(UiEvent.Message("请先粘贴模型文件地址"))
            return
        }
        val url = when (_state.value.downloadSource) {
            DownloadSource.MIRROR -> trimmed.replace("huggingface.co", "hf-mirror.com")
            DownloadSource.HUGGING_FACE -> trimmed.replace("hf-mirror.com", "huggingface.co")
        }
        val fileName = url.substringAfterLast('/').substringBefore('?')
        val kind = if (fileName.contains("tokenizer", true) || fileName.contains("codec", true)) {
            DocumentKind.CODEC
        } else if (fileName.contains("base", true)) {
            DocumentKind.BASE_TALKER
        } else if (_state.value.modelType == ModelType.BASE) {
            DocumentKind.BASE_TALKER
        } else {
            DocumentKind.CUSTOM_TALKER
        }
        startDownload(url, fileName.ifBlank { "下载的模型" }, kind)
    }

    fun cancelDownload() {
        downloader.cancel()
        _state.value = _state.value.copy(
            download = _state.value.download.copy(message = "正在取消…")
        )
    }

    fun clearDownloadMessage() {
        if (!_state.value.download.active) {
            _state.value = _state.value.copy(download = DownloadState())
        }
    }

    fun openCollectionLink(url: String) {
        val intent = Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { getApplication<Application>().startActivity(intent) }
            .onFailure { _events.trySend(UiEvent.Message("无法打开浏览器")) }
    }

    private fun startDownload(url: String, label: String, kind: DocumentKind) {
        if (_state.value.download.active) {
            _events.trySend(UiEvent.Message("已有下载在进行中"))
            return
        }
        if (_state.value.generation.isRunning) {
            _events.trySend(UiEvent.Message("生成过程中无法下载模型"))
            return
        }
        downloadJob?.cancel()
        _state.value = _state.value.copy(
            download = DownloadState(active = true, label = label, kind = kind, message = "连接中")
        )
        downloadJob = viewModelScope.launch {
            val result = runCatching {
                downloader.download(url, label, kind) { p ->
                    _state.value = _state.value.copy(
                        download = _state.value.download.copy(
                            downloadedBytes = p.downloaded,
                            totalBytes = p.total,
                            progress = if (p.total > 0)
                                (p.downloaded.toFloat() / p.total).coerceIn(0f, 1f) else 0f,
                            message = formatDownloadProgress(p.downloaded, p.total)
                        )
                    )
                }
            }
            result.fold(
                onSuccess = { model ->
                    repository.adoptModel(model, kind)
                    _state.value = _state.value.copy(
                        baseTalker = if (kind == DocumentKind.BASE_TALKER) model else _state.value.baseTalker,
                        customTalker = if (kind == DocumentKind.CUSTOM_TALKER) model else _state.value.customTalker,
                        codec = if (kind == DocumentKind.CODEC) model else _state.value.codec,
                        referenceAudio = if (kind == DocumentKind.REFERENCE_AUDIO) model else _state.value.referenceAudio,
                        download = DownloadState(message = "已下载 ${model.displayName}")
                    )
                    _events.send(UiEvent.Message("已下载并载入 ${model.displayName}"))
                },
                onFailure = { error ->
                    val message = if (error is InterruptedException) "下载已取消"
                        else error.message ?: "下载失败"
                    _state.value = _state.value.copy(download = DownloadState(message = message))
                    _events.send(UiEvent.Message(message))
                }
            )
        }
    }

    private fun formatDownloadProgress(downloaded: Long, total: Long): String {
        fun mb(bytes: Long) = String.format(java.util.Locale.US, "%.1f MB", bytes / 1_048_576f)
        return if (total > 0) "${mb(downloaded)} / ${mb(total)}" else "${mb(downloaded)} 已下载"
    }

    fun recheckRuntime() {
        _state.value = _state.value.copy(engine = EngineState(checking = true))
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { engine.checkRuntime() } }
            _state.value = _state.value.copy(
                engine = result.fold(
                    onSuccess = { EngineState(ready = true, checking = false, message = it) },
                    onFailure = {
                        EngineState(
                            ready = false,
                            checking = false,
                            message = it.message ?: "当前设备无法加载原生运行库"
                        )
                    }
                )
            )
        }
    }

    fun generate() {
        val snapshot = _state.value
        if (snapshot.recording.busy) {
            _events.trySend(UiEvent.Message("请先结束录音并等待保存完成"))
            return
        }
        if (!snapshot.canGenerate) {
            val reason = when {
                snapshot.text.isBlank() -> "先写点想让它说的话吧"
                !snapshot.modelsReady -> "请先在模型页配置 Talker 和 Codec"
                !snapshot.cloneReady -> "Base 克隆需要参考 WAV 和参考文本"
                else -> "当前状态无法开始生成"
            }
            _events.trySend(UiEvent.Message(reason))
            return
        }

        generationJob?.cancel()
        generationJob = viewModelScope.launch {
            try {
                _state.value = _state.value.copy(
                    generation = GenerationState(GenerationStage.PREPARING, "正在检查模型与运行环境")
                )
                withContext(Dispatchers.IO) { engine.checkRuntime() }
                _state.value = _state.value.copy(
                    generation = GenerationState(GenerationStage.LOADING, "正在加载 Qwen3-TTS 模型")
                )
                val record = withContext(Dispatchers.IO) {
                    _state.value = _state.value.copy(
                        generation = GenerationState(
                            GenerationStage.SYNTHESIZING,
                            "正在逐帧合成语音，请保持应用在前台"
                        )
                    )
                    engine.synthesize(snapshot)
                }
                val records = withContext(Dispatchers.IO) { repository.addRecord(record) }
                _state.value = _state.value.copy(
                    history = records,
                    generation = GenerationState(
                        GenerationStage.SUCCESS,
                        "声音已生成，可以播放、分享或发到 QQ",
                        record.id
                    )
                )
                _events.send(UiEvent.Message("语音生成完成"))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                _state.value = _state.value.copy(
                    generation = GenerationState(
                        GenerationStage.ERROR,
                        error.message ?: "生成失败，请稍后重试"
                    )
                )
                _events.send(UiEvent.Message(error.message?.lineSequence()?.firstOrNull() ?: "生成失败"))
            }
        }
    }

    fun cancelGeneration() {
        engine.cancel()
        generationJob?.cancel()
        generationJob = null
        _state.value = _state.value.copy(generation = GenerationState())
    }

    fun togglePlayback(record: AudioRecord) = player.toggle(record)

    fun share(record: AudioRecord) {
        val context = getApplication<Application>()
        val file = File(record.path)
        if (!file.isFile) {
            _events.trySend(UiEvent.Message("音频文件不存在"))
            return
        }
        runCatching {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
            val share = Intent(Intent.ACTION_SEND).apply {
                type = "audio/wav"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "Qwen Voice · ${record.voiceLabel}")
                clipData = ClipData.newRawUri("audio", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(share, "分享这段声音").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
        }.onFailure {
            _events.trySend(UiEvent.Message("无法分享：${it.message}"))
        }
    }

    fun openQqShare(recordId: String) {
        val record = _state.value.history.firstOrNull { it.id == recordId }
        if (record == null || !File(record.path).isFile) {
            _events.trySend(UiEvent.Message("找不到这段音频，请重新生成"))
            return
        }
        updateQq { it.copy(pendingRecordId = recordId, statusMessage = "") }
        refreshQq()
    }

    fun dismissQqShare() {
        if (_state.value.qq.busy) {
            _events.trySend(UiEvent.Message("正在处理 QQ 语音，请稍候"))
            return
        }
        updateQq { it.copy(pendingRecordId = null, statusMessage = "", progress = 0f) }
    }

    fun refreshQq() {
        if (_state.value.qq.busy) return
        updateQq { it.copy(checking = true, statusMessage = "") }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { qq.inspect() } }
            result.fold(
                onSuccess = { inspected ->
                    updateQq {
                        inspected.copy(
                            pendingRecordId = it.pendingRecordId,
                            checking = false,
                            busy = false,
                            progress = 0f
                        )
                    }
                },
                onFailure = { error ->
                    updateQq {
                        it.copy(
                            checking = false,
                            ready = false,
                            drafts = emptyList(),
                            description = error.message ?: "无法检测 Shizuku 状态"
                        )
                    }
                }
            )
        }
    }

    fun requestQqPermission() {
        val requested = runCatching { qq.requestPermission() }.getOrDefault(false)
        if (requested) {
            updateQq { it.copy(description = "请在 Shizuku 弹窗中允许 Qwen Voice") }
        } else {
            _events.trySend(UiEvent.Message("未检测到运行中的 Shizuku，请先启动 Shizuku 服务"))
            refreshQq()
        }
    }

    fun sendToQq(recordId: String, draft: QqDraft) {
        if (_state.value.qq.busy) return
        val record = _state.value.history.firstOrNull { it.id == recordId } ?: return
        qqJob?.cancel()
        qqJob = viewModelScope.launch {
            try {
                updateQq {
                    it.copy(
                        pendingRecordId = recordId,
                        busy = true,
                        progress = 0f,
                        statusMessage = "正在准备 QQ 语音"
                    )
                }
                val message = qq.sendToDraft(record, draft) { progress, status ->
                    updateQq { it.copy(progress = progress, statusMessage = status) }
                }
                updateQq {
                    it.copy(
                        busy = false,
                        progress = 1f,
                        statusMessage = "$message\n已尝试打开 QQ，请检查语音后手动发送。"
                    )
                }
                _events.send(UiEvent.Message("QQ 语音草稿已更新，请确认后发送"))
                if (!qq.openQq()) {
                    _events.send(UiEvent.Message("未检测到 QQ，请手动打开 QQ 查看草稿"))
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                updateQq {
                    it.copy(
                        busy = false,
                        statusMessage = error.message ?: "发送到 QQ 失败，请使用普通分享"
                    )
                }
                _events.send(UiEvent.Message(error.message?.lineSequence()?.firstOrNull() ?: "QQ 语音处理失败"))
            }
        }
    }

    fun reuse(record: AudioRecord) {
        _state.value = _state.value.copy(
            text = record.text,
            modelType = record.modelType,
            selectedVoice = if (record.modelType == ModelType.CUSTOM_VOICE) record.voiceLabel else _state.value.selectedVoice,
            language = record.language,
            generation = GenerationState()
        )
        repository.saveDraft(_state.value)
        _events.trySend(UiEvent.OpenStudio)
    }

    fun deleteRecord(record: AudioRecord) {
        if (playerState.value.recordId == record.id) player.stop()
        val records = repository.deleteRecord(record.id)
        _state.value = _state.value.copy(history = records)
    }

    fun clearHistory() {
        player.stop()
        val records = repository.clearHistory()
        _state.value = _state.value.copy(history = records)
        _events.trySend(UiEvent.Message("生成记录已清空"))
    }

    private fun edit(transform: (QwenUiState) -> QwenUiState) {
        val updated = transform(_state.value)
        _state.value = updated
        repository.saveDraft(updated)
    }

    private fun updateQq(transform: (com.demo.tts.data.QqShareState) -> com.demo.tts.data.QqShareState) {
        _state.value = _state.value.copy(qq = transform(_state.value.qq))
    }

    override fun onCleared() {
        engine.cancel()
        player.stop()
        downloader.cancel()
        recordingTickerJob?.cancel()
        recordingStartJob?.cancel()
        runCatching { recorder.cancel() }
        downloadJob?.cancel()
        qqJob?.cancel()
        runCatching { Shizuku.removeRequestPermissionResultListener(permissionListener) }
        runCatching { Shizuku.removeBinderReceivedListener(binderReceivedListener) }
        runCatching { Shizuku.removeBinderDeadListener(binderDeadListener) }
        super.onCleared()
    }
}
