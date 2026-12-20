package com.demo.tts.player

import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import com.demo.tts.data.AudioRecord
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class PlayerState(
    val recordId: String? = null,
    val playing: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L
)

class AudioPlayer {
    private val handler = Handler(Looper.getMainLooper())
    private var mediaPlayer: MediaPlayer? = null
    private val _state = MutableStateFlow(PlayerState())
    val state: StateFlow<PlayerState> = _state.asStateFlow()

    private val ticker = object : Runnable {
        override fun run() {
            val player = mediaPlayer ?: return
            if (player.isPlaying) {
                _state.value = _state.value.copy(positionMs = player.currentPosition.toLong())
                handler.postDelayed(this, 150L)
            }
        }
    }

    fun toggle(record: AudioRecord) {
        val current = _state.value
        if (current.recordId == record.id && mediaPlayer != null) {
            val player = mediaPlayer ?: return
            if (player.isPlaying) {
                player.pause()
                _state.value = current.copy(playing = false)
            } else {
                player.start()
                _state.value = current.copy(playing = true)
                handler.post(ticker)
            }
            return
        }

        releasePlayer()
        val player = MediaPlayer()
        mediaPlayer = player
        try {
            player.setDataSource(record.path)
            player.setOnCompletionListener {
                _state.value = PlayerState(record.id, false, 0L, it.duration.toLong())
            }
            player.setOnErrorListener { _, _, _ ->
                releasePlayer()
                true
            }
            player.prepare()
            player.start()
            _state.value = PlayerState(
                recordId = record.id,
                playing = true,
                positionMs = 0L,
                durationMs = player.duration.toLong().coerceAtLeast(record.durationMs)
            )
            handler.post(ticker)
        } catch (_: Exception) {
            releasePlayer()
        }
    }

    fun stop() = releasePlayer()

    private fun releasePlayer() {
        handler.removeCallbacks(ticker)
        mediaPlayer?.runCatching {
            stop()
            release()
        }
        mediaPlayer = null
        _state.value = PlayerState()
    }
}
