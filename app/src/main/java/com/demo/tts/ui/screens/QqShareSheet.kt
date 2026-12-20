@file:OptIn(ExperimentalMaterial3Api::class)

package com.demo.tts.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.demo.tts.data.AudioRecord
import com.demo.tts.data.QqDraft
import com.demo.tts.data.QqShareState
import com.demo.tts.ui.components.formatBytes

@Composable
fun QqShareSheet(
    record: AudioRecord,
    qq: QqShareState,
    onDismiss: () -> Unit,
    onRefresh: () -> Unit,
    onRequestPermission: () -> Unit,
    onSend: (QqDraft) -> Unit,
    onShare: () -> Unit
) {
    var confirmDraft by remember(record.id) { mutableStateOf<QqDraft?>(null) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                start = 22.dp, end = 22.dp, bottom = 26.dp
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    QqBadge()
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text("发送这段声音到 QQ", style = MaterialTheme.typography.headlineMedium)
                        Text(
                            "${record.voiceLabel} · SILK 24 kbps",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (!qq.busy) {
                        TextButton(onClick = onRefresh) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("刷新")
                        }
                    }
                }
            }
            item { ConnectionCard(qq) }
            if (qq.busy || qq.statusMessage.isNotBlank()) {
                item { OperationStatus(qq) }
            }
            if (qq.checking) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(24.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(Modifier.size(36.dp))
                        Spacer(Modifier.width(14.dp))
                        Text("正在读取 Shizuku 与 QQ 草稿……")
                    }
                }
            } else if (!qq.ready) {
                item { PermissionSetup(qq, onRequestPermission) }
            } else if (qq.drafts.isEmpty()) {
                item { EmptyDrafts(onRefresh) }
            } else {
                item {
                    Text("选择要替换的语音草稿", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "按最近修改时间排序。原文件会自动备份为 .silkq.bak。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                items(qq.drafts, key = { it.path }) { draft ->
                    DraftCard(draft, enabled = !qq.busy) { confirmDraft = draft }
                }
            }
            item {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                    )
                ) {
                    Row(Modifier.padding(16.dp)) {
                        Icon(Icons.Rounded.Info, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(10.dp))
                        Text(
                            "此功能替换 QQ 本地语音草稿，不绕过 QQ 发送消息。注入后会打开 QQ，请检查内容与联系人，再手动点击发送。",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            item {
                OutlinedButton(onClick = onShare, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Rounded.Share, contentDescription = null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("改用系统分享 WAV")
                }
            }
        }
    }

    confirmDraft?.let { draft ->
        AlertDialog(
            onDismissRequest = { confirmDraft = null },
            icon = { Icon(Icons.Rounded.Security, contentDescription = null) },
            title = { Text("替换所选 QQ 语音草稿？") },
            text = {
                Text(
                    "将先备份 ${draft.name}，再注入“${record.text.take(60)}”生成的语音。\n\n操作不会自动发送，完成后会打开 QQ 供你确认。"
                )
            },
            confirmButton = {
                Button(onClick = {
                    confirmDraft = null
                    onSend(draft)
                }) {
                    Icon(Icons.Rounded.Send, contentDescription = null, Modifier.size(18.dp))
                    Spacer(Modifier.width(7.dp))
                    Text("注入并打开 QQ")
                }
            },
            dismissButton = { TextButton(onClick = { confirmDraft = null }) { Text("取消") } }
        )
    }
}

@Composable
fun QqBadge(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.size(54.dp).background(Color(0xFF12B7F5), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Text("QQ", color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun ConnectionCard(qq: QqShareState) {
    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (qq.ready) MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f)
            else MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
        )
    ) {
        Row(Modifier.padding(17.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                if (qq.ready) Icons.Rounded.CheckCircle else Icons.Rounded.Security,
                contentDescription = null,
                modifier = Modifier.size(28.dp)
            )
            Spacer(Modifier.width(12.dp))
            Column {
                Text(
                    if (qq.ready) "${qq.backendName} 已就绪" else "需要 Shizuku 授权",
                    style = MaterialTheme.typography.titleMedium
                )
                Text(qq.description, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun OperationStatus(qq: QqShareState) {
    Card(shape = RoundedCornerShape(22.dp)) {
        Column(Modifier.padding(17.dp)) {
            Text(qq.statusMessage, style = MaterialTheme.typography.bodyMedium)
            if (qq.busy) {
                Spacer(Modifier.height(12.dp))
                LinearProgressIndicator(progress = { qq.progress }, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun PermissionSetup(qq: QqShareState, onRequestPermission: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("首次使用只需两步", style = MaterialTheme.typography.titleLarge)
        SetupStep("1", "启动 Shizuku", "在 Shizuku 中通过无线调试、ADB 或 Root 启动服务。")
        SetupStep("2", "授权并准备草稿", "允许 Qwen Voice 使用 Shizuku，然后在 QQ 目标聊天录制一条短语音。")
        Button(onClick = onRequestPermission, modifier = Modifier.fillMaxWidth()) {
            Text(if (qq.available) "申请 Shizuku 授权" else "检测并申请授权")
        }
    }
}

@Composable
private fun EmptyDrafts(onRefresh: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("还没有可用的 QQ 草稿", style = MaterialTheme.typography.titleLarge)
        SetupStep("1", "打开 QQ 目标聊天", "确认聊天对象，按住说话并录制一条短语音。")
        SetupStep("2", "返回这里刷新", "Qwen Voice 会列出最近的 .slk 语音文件供你选择。")
        FilledTonalButton(onClick = onRefresh, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Rounded.Refresh, contentDescription = null, Modifier.size(18.dp))
            Spacer(Modifier.width(7.dp))
            Text("已录制，重新扫描草稿")
        }
    }
}

@Composable
private fun SetupStep(number: String, title: String, detail: String) {
    Row(verticalAlignment = Alignment.Top) {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
            Text(
                number,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                style = MaterialTheme.typography.labelLarge
            )
        }
        Spacer(Modifier.width(12.dp))
        Column {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun DraftCard(draft: QqDraft, enabled: Boolean, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                Icon(Icons.Rounded.AudioFile, contentDescription = null, modifier = Modifier.padding(12.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(draft.name, style = MaterialTheme.typography.titleMedium)
                Text(
                    draft.directory,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(formatBytes(draft.sizeBytes), style = MaterialTheme.typography.labelMedium)
        }
    }
}
