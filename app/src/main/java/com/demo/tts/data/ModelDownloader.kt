package com.demo.tts.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Downloads GGUF files from Hugging Face (or its mirror) into the app-private
 * model directory. Uses only HttpURLConnection so no extra dependency is needed;
 * HttpURLConnection follows the 302 redirects that HF's /resolve/main/ issues
 * to the CDN automatically.
 */
class ModelDownloader(private val context: Context) {
    private val modelDir = File(context.filesDir, "models").apply { mkdirs() }
    private val cancelled = AtomicBoolean(false)

    data class ProgressDownloaded(val downloaded: Long, val total: Long)

    fun cancel() {
        cancelled.set(true)
    }

    suspend fun download(
        url: String,
        displayName: String,
        kind: DocumentKind,
        onProgress: (ProgressDownloaded) -> Unit
    ): ModelFile = withContext(Dispatchers.IO) {
        cancelled.set(false)
        val extension = if (kind == DocumentKind.REFERENCE_AUDIO) "wav" else "gguf"
        val target = File(modelDir, "${UUID.randomUUID()}.$extension")
        val temp = File(modelDir, "${target.name}.download")

        try {
            val connection = URL(url).openConnection() as HttpURLConnection
            connection.instanceFollowRedirects = true
            connection.connectTimeout = 20_000
            connection.readTimeout = 30_000
            connection.setRequestProperty("User-Agent", "QwenVoice-Android/2.0")
            connection.connect()

            val code = connection.responseCode
            if (code !in 200..299) {
                val msg = when (code) {
                    404 -> "文件不存在，请检查仓库名和文件名"
                    401, 403 -> "该文件需要登录或授权，请先获取访问权限"
                    else -> "下载失败：HTTP $code"
                }
                throw IllegalStateException(msg)
            }

            val total = connection.contentLengthLong
            var downloaded = 0L
            val buffer = ByteArray(256 * 1024)
            BufferedInputStream(connection.inputStream, buffer.size).use { input ->
                FileOutputStream(temp).use { output ->
                    while (true) {
                        if (cancelled.get()) throw InterruptedException("下载已取消")
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        downloaded += count
                        onProgress(ProgressDownloaded(downloaded, total))
                    }
                    output.fd.sync()
                }
            }
            connection.disconnect()

            if (downloaded < 12) throw IllegalStateException("下载内容不完整")
            FileInputStream(temp).use { input ->
                val header = ByteArray(4)
                if (input.read(header) != 4 || !header.contentEquals("GGUF".toByteArray())) {
                    throw IllegalStateException("下载的不是有效的 GGUF 文件（可能是网页或需要登录）")
                }
            }
            if (total > 0 && downloaded != total) {
                throw IllegalStateException("下载不完整，请检查网络后重试")
            }
            if (!temp.renameTo(target)) throw IllegalStateException("无法保存到应用模型目录")

            ModelFile(displayName, target.absolutePath, target.length())
        } catch (error: Exception) {
            temp.delete()
            target.delete()
            throw error
        } finally {
            cancelled.set(false)
        }
    }
}
