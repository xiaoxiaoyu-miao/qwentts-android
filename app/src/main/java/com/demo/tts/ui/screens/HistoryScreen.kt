package com.demo.tts.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.demo.tts.data.AudioRecord
import com.demo.tts.data.ModelType
import com.demo.tts.data.QwenUiState
import com.demo.tts.player.PlayerState
import com.demo.tts.ui.components.Waveform
import com.demo.tts.ui.components.formatBytes
import com.demo.tts.ui.components.formatDuration
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HistoryScreen(
    state: QwenUiState,
    playerState: PlayerState,
    onPlay: (String) -> Unit,
    onShare: (String) -> Unit,
    onQq: (String) -> Unit,
    onDelete: (String) -> Unit,
    onReuse: (String) -> Unit,
    onClear: () -> Unit,
    onCreate: () -> Unit
) {
    var query by rememberSaveable { mutableStateOf("") }
    var confirmClear by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<AudioRecord?>(null) }
    val records = state.history.filter {
        query.isBlank() || it.text.contains(query, true) || it.voiceLabel.contains(query, true)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("声音档案", style = MaterialTheme.typography.headlineLarge)
                    Text(
                        "${state.history.size} 段本地创作",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyLarge
                    )
                }
                if (state.history.isNotEmpty()) {
                    IconButton(onClick = { confirmClear = true }) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "清空历史")
                    }
                }
            }
        }
        if (state.history.isNotEmpty()) {
            item {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("搜索文本或音色") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    singleLine = true,
                    shape = CircleShape
                )
            }
        }
        if (state.history.isEmpty()) {
            item { HistoryEmpty(onCreate) }
        } else if (records.isEmpty()) {
            item {
                Text(
                    "没有找到匹配的声音记录",
                    modifier = Modifier.fillMaxWidth().padding(40.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            items(records, key = { it.id }) { record ->
                HistoryCard(
                    record = record,
                    playerState = playerState,
                    onPlay = { onPlay(record.id) },
                    onShare = { onShare(record.id) },
                    onQq = { onQq(record.id) },
                    onDelete = { pendingDelete = record },
                    onReuse = { onReuse(record.id) }
                )
            }
        }
        item { Spacer(Modifier.height(100.dp)) }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("清空所有声音档案？") },
            text = { Text("将删除全部历史记录及对应的本地 WAV 文件，此操作无法撤销。") },
            confirmButton = {
                TextButton(onClick = {
                    onClear()
                    confirmClear = false
                }) { Text("全部删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("取消") } }
        )
    }
    pendingDelete?.let { record ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("删除这段声音？") },
            text = { Text("对应的 WAV 文件也会从本地删除。") },
            confirmButton = {
                TextButton(onClick = {
                    onDelete(record.id)
                    pendingDelete = null
                }) { Text("删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("取消") } }
        )
    }
}

@Composable
private fun HistoryEmpty(onCreate: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(top = 24.dp),
        shape = RoundedCornerShape(36.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f))
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primary) {
                Icon(
                    Icons.Rounded.GraphicEq,
                    contentDescription = null,
                    modifier = Modifier.padding(22.dp).size(44.dp),
                    tint = MaterialTheme.colorScheme.onPrimary
                )
            }
            Spacer(Modifier.height(20.dp))
            Text("第一段声音，等你创造", style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(8.dp))
            Text(
                "完成生成后，音频会保存在这里。\n可以随时播放、复用文案或分享 WAV。",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(20.dp))
            FilledIconButton(onClick = onCreate, modifier = Modifier.size(58.dp)) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = "开始创作")
            }
        }
    }
}

@Composable
private fun HistoryCard(
    record: AudioRecord,
    playerState: PlayerState,
    onPlay: () -> Unit,
    onShare: () -> Unit,
    onQq: () -> Unit,
    onDelete: () -> Unit,
    onReuse: () -> Unit
) {
    val current = playerState.recordId == record.id
    val playing = current && playerState.playing
    Card(
        shape = RoundedCornerShape(30.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.62f))
    ) {
        Column(Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = CircleShape,
                    color = if (record.modelType == ModelType.BASE) MaterialTheme.colorScheme.secondaryContainer
                    else MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        if (record.modelType == ModelType.BASE) "克隆" else "音色",
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        style = MaterialTheme.typography.labelMedium
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(record.voiceLabel, style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.weight(1f))
                Text(
                    SimpleDateFormat("MM月dd日 HH:mm", Locale.getDefault()).format(Date(record.createdAt)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(12.dp))
            Text(
                record.text,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
            if (current) {
                Waveform(
                    modifier = Modifier.fillMaxWidth().height(40.dp).padding(top = 10.dp),
                    active = playing
                )
                val progress = if (playerState.durationMs > 0) {
                    playerState.positionMs.toFloat() / playerState.durationMs.toFloat()
                } else 0f
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
            }
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                FilledIconButton(onClick = onPlay, modifier = Modifier.size(48.dp)) {
                    Icon(
                        if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (playing) "暂停" else "播放"
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(formatDuration(record.durationMs), style = MaterialTheme.typography.titleMedium)
                    Text(
                        "${record.language} · ${formatBytes(record.sizeBytes)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onDelete) { Icon(Icons.Rounded.DeleteOutline, contentDescription = "删除") }
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                FilledTonalButton(onClick = onQq, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.Send, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("QQ 语音")
                }
                Spacer(Modifier.width(8.dp))
                OutlinedButton(onClick = onShare, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("分享")
                }
                IconButton(onClick = onReuse) { Icon(Icons.Rounded.Replay, contentDescription = "复用文案") }
            }
        }
    }
}
