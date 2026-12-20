package com.demo.tts.qq

import android.content.Context
import android.content.Intent
import com.a2942.silkq.Converter
import com.a2942.silkq.Injector
import com.a2942.silkq.QqDraftInjector
import com.a2942.silkq.ShizukuBridge
import com.demo.tts.data.AudioRecord
import com.demo.tts.data.QqDraft
import com.demo.tts.data.QqShareState
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class QqShareManager(context: Context) {
    private val context = context.applicationContext

    fun inspect(): QqShareState {
        val available = runCatching { ShizukuBridge.available() }.getOrDefault(false)
        val granted = runCatching { ShizukuBridge.granted() }.getOrDefault(false)
        runCatching { QqDraftInjector.reset() }
        val ready = runCatching { QqDraftInjector.ready() }.getOrDefault(false)
        val backend = if (ready) {
            runCatching { QqDraftInjector.backendName() }.getOrDefault("Shizuku")
        } else {
            "未连接"
        }
        val description = when {
            ready -> runCatching { QqDraftInjector.describe() }.getOrDefault("已连接 $backend")
            available -> "Shizuku 服务已运行，请授予 Qwen Voice 权限"
            else -> "请先安装并启动 Shizuku，再回到这里刷新"
        }
        val drafts = if (ready) {
            runCatching { QqDraftInjector.candidates(context) }
                .getOrDefault(emptyList<Injector.Draft>())
                .map { QqDraft(it.path, it.name(), it.dir(), it.size) }
        } else {
            emptyList()
        }
        return QqShareState(
            available = available,
            granted = granted,
            ready = ready,
            backendName = backend,
            description = description,
            drafts = drafts
        )
    }

    fun requestPermission(): Boolean {
        if (!ShizukuBridge.available()) return false
        ShizukuBridge.request()
        return true
    }

    suspend fun sendToDraft(
        record: AudioRecord,
        draft: QqDraft,
        onProgress: (Float, String) -> Unit
    ): String {
        require(QqDraftInjector.ready()) { "Shizuku 连接已断开，请重新授权" }
        val input = File(record.path)
        require(input.isFile && input.length() > 44L) { "WAV 文件不存在或内容不完整" }
        val directory = File(context.cacheDir, "silkq").apply { mkdirs() }
        val output = File(directory, "qwen-${record.id}.slk")
        try {
            onProgress(0.02f, "正在将 WAV 转为 QQ 语音格式")
            val seconds = Converter.convertToSilk(
                context,
                input.absolutePath,
                null,
                output,
                24000,
                Converter.Progress { percent ->
                    val normalized = percent.coerceIn(0, 100) / 100f
                    onProgress(0.05f + normalized * 0.60f, "正在编码 SILK 语音 · $percent%")
                }
            )
            require(seconds > 0.0 && output.isFile && output.length() > 0L) {
                "SILK 转码没有产生有效音频"
            }
            onProgress(0.72f, "转码完成，正在备份并替换 QQ 草稿")
            val source = Injector.Draft::class.java.getDeclaredConstructor(
                String::class.java,
                Long::class.javaPrimitiveType
            ).apply { isAccessible = true }.newInstance(draft.path, draft.sizeBytes)
            val message = suspendCancellableCoroutine<String> { continuation ->
                QqDraftInjector.inject(
                    context,
                    output,
                    source,
                    QqDraftInjector.Callback { success, detail ->
                        if (!continuation.isActive) return@Callback
                        if (success) {
                            continuation.resume(detail.ifBlank { "QQ 语音草稿已更新" })
                        } else {
                            continuation.resumeWithException(
                                IllegalStateException(detail.ifBlank { "QQ 草稿注入失败" })
                            )
                        }
                    }
                )
            }
            onProgress(1f, message)
            return message
        } finally {
            output.delete()
        }
    }

    fun openQq(): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(QQ_PACKAGE) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    companion object {
        const val QQ_PACKAGE = "com.tencent.mobileqq"
        val PERMISSION_REQUEST_CODE: Int = ShizukuBridge.REQ_CODE
    }
}
