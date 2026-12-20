package com.demo.tts.audio

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Records a 24 kHz / 16-bit / mono PCM WAV that the Base voice-clone CLI can
 * consume directly as --ref-wav. Writes a placeholder header first and patches
 * the sizes when recording stops, so even a long recording stays cheap.
 */
class ReferenceRecorder(private val context: Context) {
    private val lock = Any()
    private var audioRecord: AudioRecord? = null
    private var worker: Thread? = null
    private var outputFile: File? = null
    private var startTimeNs = 0L
    private var failure: Throwable? = null
    private val stopRequested = AtomicBoolean(false)

    val isRecording: Boolean
        get() = synchronized(lock) { worker?.isAlive == true }

    fun elapsedMs(): Long {
        val started = synchronized(lock) { startTimeNs }
        if (started == 0L) return 0L
        return ((System.nanoTime() - started) / 1_000_000L)
            .coerceIn(0L, MAX_DURATION_MS)
    }

    @SuppressLint("MissingPermission")
    fun start() {
        synchronized(lock) {
            if (worker?.isAlive == true) return
            stopRequested.set(false)
            failure = null
            val directory = File(context.cacheDir, "recordings").apply { mkdirs() }
            val file = File(directory, "ref-${System.currentTimeMillis()}.wav")
            val minBuffer = AudioRecord.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            if (minBuffer <= 0) throw IllegalStateException("设备不支持 24 kHz 单声道录音")
            val bufferSize = maxOf(minBuffer, SAMPLE_RATE * 2 / 5)
            val record = try {
                AudioRecord(
                    MediaRecorder.AudioSource.MIC,
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferSize
                )
            } catch (error: Exception) {
                throw IllegalStateException("无法创建录音器：${error.message}", error)
            }
            if (record.state != AudioRecord.STATE_INITIALIZED) {
                record.release()
                throw IllegalStateException("麦克风初始化失败，可能被其他应用占用")
            }
            try {
                record.startRecording()
            } catch (error: Exception) {
                record.release()
                throw IllegalStateException("无法开始录音：${error.message}", error)
            }
            if (record.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                record.release()
                throw IllegalStateException("麦克风没有进入录音状态")
            }

            val output = try {
                RandomAccessFile(file, "rw").apply {
                    setLength(0L)
                    write(ByteArray(WAV_HEADER_BYTES))
                }
            } catch (error: Exception) {
                runCatching { record.stop() }
                record.release()
                file.delete()
                throw IllegalStateException("无法创建录音文件：${error.message}", error)
            }
            audioRecord = record
            outputFile = file
            startTimeNs = System.nanoTime()
            val thread = Thread {
                val samples = ShortArray(maxOf(1024, minBuffer / 2))
                var dataBytes = 0L
                try {
                    while (!stopRequested.get()) {
                        if (elapsedMs() >= MAX_DURATION_MS) break
                        val count = record.read(samples, 0, samples.size)
                        if (count < 0) throw IllegalStateException("读取麦克风失败（$count）")
                        if (count == 0) continue
                        val bytes = ByteArray(count * 2)
                        var offset = 0
                        for (index in 0 until count) {
                            val value = samples[index].toInt()
                            bytes[offset++] = (value and 0xFF).toByte()
                            bytes[offset++] = ((value shr 8) and 0xFF).toByte()
                        }
                        output.write(bytes)
                        dataBytes += bytes.size
                    }
                } catch (error: Throwable) {
                    synchronized(lock) { failure = error }
                } finally {
                    runCatching { record.stop() }
                    runCatching { record.release() }
                    runCatching {
                        writeWavHeader(output, dataBytes)
                        output.close()
                    }
                }
            }.apply {
                name = "ReferenceRecorder"
                isDaemon = true
                start()
            }
            worker = thread
        }
    }

    /** Stop recording, wait for the WAV header to be finalised, and return the file. */
    fun stop(): File {
        val thread: Thread?
        val file: File?
        synchronized(lock) {
            stopRequested.set(true)
            thread = worker
            file = outputFile
        }
        if (thread == null) throw IllegalStateException("没有正在进行的录音")
        thread.join(2_500L)
        if (thread.isAlive) {
            runCatching { synchronized(lock) { audioRecord?.release() } }
            thread.join(1_500L)
        }
        if (thread.isAlive) {
            file?.delete()
            throw IllegalStateException("录音停止超时，请重试")
        }
        synchronized(lock) {
            worker = null
            audioRecord = null
            outputFile = null
            startTimeNs = 0L
            val error = failure
            failure = null
            if (error != null) {
                file?.delete()
                throw IllegalStateException("录音失败：${error.message}", error)
            }
        }
        val result = file ?: throw IllegalStateException("没有正在进行的录音")
        if (!result.isFile || result.length() <= WAV_HEADER_BYTES) {
            result.delete()
            throw IllegalStateException("录音没有产生有效数据")
        }
        return result
    }

    /** Discard an in-flight recording (e.g. ViewModel cleared). */
    fun cancel() {
        val thread: Thread?
        val file: File?
        synchronized(lock) {
            stopRequested.set(true)
            thread = worker
            file = outputFile
        }
        thread?.join(1_500L)
        if (thread?.isAlive == true) {
            runCatching { synchronized(lock) { audioRecord?.release() } }
            thread.join(500L)
        }
        synchronized(lock) {
            worker = null
            audioRecord = null
            outputFile = null
            startTimeNs = 0L
            failure = null
        }
        file?.delete()
    }

    private fun writeWavHeader(file: RandomAccessFile, dataBytes: Long) {
        val dataSize = dataBytes.coerceAtMost(0xFFFF_FFFFL)
        val riffSize = 36L + dataSize
        file.seek(0L)
        file.writeBytes("RIFF")
        file.writeIntLE(riffSize.toInt())
        file.writeBytes("WAVE")
        file.writeBytes("fmt ")
        file.writeIntLE(16)
        file.writeShortLE(1) // PCM
        file.writeShortLE(1) // mono
        file.writeIntLE(SAMPLE_RATE)
        file.writeIntLE(SAMPLE_RATE * 2) // byte rate
        file.writeShortLE(2) // block align
        file.writeShortLE(16) // bits per sample
        file.writeBytes("data")
        file.writeIntLE(dataSize.toInt())
    }

    private fun RandomAccessFile.writeIntLE(value: Int) {
        write(value and 0xFF)
        write((value shr 8) and 0xFF)
        write((value shr 16) and 0xFF)
        write((value shr 24) and 0xFF)
    }

    private fun RandomAccessFile.writeShortLE(value: Int) {
        write(value and 0xFF)
        write((value shr 8) and 0xFF)
    }

    companion object {
        const val SAMPLE_RATE = 24_000
        const val MAX_DURATION_MS = 60_000L
        const val MIN_DURATION_MS = 1_000L
        private const val WAV_HEADER_BYTES = 44
    }
}
