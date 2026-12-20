package com.demo.tts.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.demo.tts.data.AudioRecord
import com.demo.tts.data.ModelType
import com.demo.tts.data.Voice
import com.demo.tts.player.PlayerState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.absoluteValue
import kotlin.math.sin

@Composable
fun Waveform(
    modifier: Modifier = Modifier,
    active: Boolean = true,
    color: Color = MaterialTheme.colorScheme.primary
) {
    val transition = rememberInfiniteTransition(label = "waveform")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 6.28318f,
        animationSpec = infiniteRepeatable(tween(1500), RepeatMode.Restart),
        label = "phase"
    )
    Canvas(modifier = modifier) {
        val bars = 38
        val gap = size.width / bars
        val brush = Brush.verticalGradient(listOf(color, color.copy(alpha = 0.48f)))
        for (index in 0 until bars) {
            val normalized = index.toFloat() / (bars - 1)
            val envelope = 0.25f + 0.75f * sin(normalized * Math.PI).toFloat()
            val animation = if (active) sin(phase + index * 0.57f).absoluteValue else 0.34f
            val height = size.height * (0.16f + envelope * (0.18f + animation * 0.62f))
            drawLine(
                brush = brush,
                start = Offset(gap * index + gap / 2, (size.height - height) / 2),
                end = Offset(gap * index + gap / 2, (size.height + height) / 2),
                strokeWidth = gap * 0.46f,
                cap = StrokeCap.Round
            )
        }
    }
}

@Composable
fun VoiceAvatar(voice: Voice, modifier: Modifier = Modifier, selected: Boolean = false) {
    val accent = Color(voice.accent)
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(Brush.linearGradient(listOf(accent, accent.copy(alpha = 0.66f)))),
        contentAlignment = Alignment.Center
    ) {
        Text(
            voice.emoji,
            color = Color.White,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold
        )
        if (selected) {
            Surface(
                modifier = Modifier.align(Alignment.BottomEnd).padding(5.dp),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface
            ) {
                Icon(
                    Icons.Rounded.Check,
                    contentDescription = "已选择",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(3.dp).size(13.dp)
                )
            }
        }
    }
}

@Composable
fun ModelTypeCard(
    type: ModelType,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val colors = CardDefaults.cardColors(
        containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer
        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
    )
    Card(
        onClick = onClick,
        modifier = modifier.then(
            if (selected) Modifier.border(
                2.dp,
                MaterialTheme.colorScheme.primary,
                RoundedCornerShape(28.dp)
            ) else Modifier
        ),
        shape = RoundedCornerShape(28.dp),
        colors = colors
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(type.title, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.weight(1f))
                if (selected) {
                    Icon(
                        Icons.Rounded.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Spacer(Modifier.height(7.dp))
            Text(
                type.subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun SectionTitle(title: String, subtitle: String? = null) {
    Column(modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge)
        if (subtitle != null) {
            Spacer(Modifier.height(3.dp))
            Text(
                subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun AudioResultCard(
    record: AudioRecord,
    playerState: PlayerState,
    onPlay: () -> Unit,
    onShare: () -> Unit,
    onQq: () -> Unit
) {
    val isCurrent = playerState.recordId == record.id
    val playing = isCurrent && playerState.playing
    Card(
        shape = RoundedCornerShape(32.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)
    ) {
        Column(modifier = Modifier.padding(22.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.tertiary) {
                    Icon(
                        Icons.Rounded.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onTertiary,
                        modifier = Modifier.padding(8.dp).size(20.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("声音已就绪", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "${record.voiceLabel} · ${formatDuration(record.durationMs)} · ${formatBytes(record.sizeBytes)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Waveform(
                modifier = Modifier.fillMaxWidth().height(58.dp).padding(vertical = 10.dp),
                active = playing,
                color = MaterialTheme.colorScheme.tertiary
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                FilledIconButton(onClick = onPlay, modifier = Modifier.size(54.dp)) {
                    Icon(
                        if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (playing) "暂停" else "播放"
                    )
                }
                Spacer(Modifier.width(12.dp))
                FilledTonalButton(onClick = onQq, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(7.dp))
                    Text("发到 QQ")
                }
                Spacer(Modifier.width(10.dp))
                OutlinedIconButton(onClick = onShare, modifier = Modifier.size(54.dp)) {
                    Icon(Icons.Rounded.Share, contentDescription = "分享 WAV")
                }
            }
        }
    }
}

fun formatDuration(milliseconds: Long): String {
    if (milliseconds <= 0) return "--:--"
    val seconds = milliseconds / 1000
    return "%02d:%02d".format(seconds / 60, seconds % 60)
}

fun formatBytes(bytes: Long): String = when {
    bytes >= 1024 * 1024 * 1024 -> "%.2f GB".format(bytes / 1024.0 / 1024 / 1024)
    bytes >= 1024 * 1024 -> "%.1f MB".format(bytes / 1024.0 / 1024)
    bytes >= 1024 -> "%.0f KB".format(bytes / 1024.0)
    else -> "$bytes B"
}
