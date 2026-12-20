@file:OptIn(ExperimentalMaterial3Api::class)

package com.demo.tts.ui.screens

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.demo.tts.BuildConfig
import com.demo.tts.data.CollectionLinks
import com.demo.tts.data.DownloadSource
import com.demo.tts.data.DocumentKind
import com.demo.tts.data.ModelFile
import com.demo.tts.data.ModelPreset
import com.demo.tts.data.ModelPresets
import com.demo.tts.data.ModelType
import com.demo.tts.data.QqShareState
import com.demo.tts.data.QwenUiState
import com.demo.tts.data.ThemeMode
import com.demo.tts.ui.components.ModelTypeCard
import com.demo.tts.ui.components.SectionTitle
import com.demo.tts.ui.components.formatBytes

@Composable
fun ModelsScreen(
    state: QwenUiState,
    onModelType: (ModelType) -> Unit,
    onPick: (DocumentKind) -> Unit,
    onRemove: (DocumentKind) -> Unit,
    onRecheck: () -> Unit,
    onDynamicColor: (Boolean) -> Unit,
    onThemeMode: (ThemeMode) -> Unit,
    onRefreshQq: () -> Unit,
    onRequestQq: () -> Unit,
    onDownloadSource: (com.demo.tts.data.DownloadSource) -> Unit,
    onDownloadPreset: (com.demo.tts.data.ModelPreset) -> Unit,
    onDownloadUrl: (String) -> Unit,
    onCancelDownload: () -> Unit,
    onOpenLink: (String) -> Unit
) {
    LaunchedEffect(Unit) { onRefreshQq() }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        item {
            Text("模型与偏好", style = MaterialTheme.typography.headlineLarge)
            Spacer(Modifier.height(5.dp))
            Text(
                "配置一次，即可离线创作。",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        item {
            Column {
                SectionTitle("Talker 模型类型", "请确保类型与导入的 GGUF 实际变体一致")
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ModelTypeCard(
                        ModelType.CUSTOM_VOICE,
                        state.modelType == ModelType.CUSTOM_VOICE,
                        Modifier.weight(1f)
                    ) { onModelType(ModelType.CUSTOM_VOICE) }
                    ModelTypeCard(
                        ModelType.BASE,
                        state.modelType == ModelType.BASE,
                        Modifier.weight(1f)
                    ) { onModelType(ModelType.BASE) }
                }
            }
        }
        item {
            ModelFileCard(
                title = "Base Talker GGUF",
                subtitle = "声音克隆 · 带 Speaker Encoder",
                model = state.baseTalker,
                kind = DocumentKind.BASE_TALKER,
                onPick = onPick,
                onRemove = onRemove
            )
        }
        item {
            ModelFileCard(
                title = "CustomVoice Talker GGUF",
                subtitle = "内置音色 · 含音色表，无需参考音频",
                model = state.customTalker,
                kind = DocumentKind.CUSTOM_TALKER,
                onPick = onPick,
                onRemove = onRemove
            )
        }
        item {
            ModelFileCard(
                title = "Codec GGUF",
                subtitle = "Qwen Tokenizer · 两种模式共用",
                model = state.codec,
                kind = DocumentKind.CODEC,
                onPick = onPick,
                onRemove = onRemove
            )
        }
        item {
            OnlineDownloadCard(
                state = state,
                onSource = onDownloadSource,
                onPreset = onDownloadPreset,
                onDownloadUrl = onDownloadUrl,
                onCancel = onCancelDownload,
                onOpenLink = onOpenLink
            )
        }
        item { ModelRequirement(state.modelType) }
        item { RuntimeCard(state, onRecheck) }
        item { QqIntegrationCard(state.qq, onRefreshQq, onRequestQq) }
        item {
            AppearanceSettings(
                state = state,
                onDynamicColor = onDynamicColor,
                onThemeMode = onThemeMode
            )
        }
        item {
            Card(
                shape = RoundedCornerShape(28.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f))
            ) {
                Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.CloudOff, contentDescription = null, modifier = Modifier.size(30.dp))
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text("一切都在设备上", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "模型、参考音频、文本与生成结果仅保存在应用私有目录。只有主动发到 QQ 或系统分享时才会离开应用。",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
        item {
            Text(
                "Qwen Voice ${BuildConfig.VERSION_NAME} · ARM64 · Material 3 Expressive",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp)
            )
            Spacer(Modifier.height(100.dp))
        }
    }
}

@Composable
private fun ModelFileCard(
    title: String,
    subtitle: String,
    model: ModelFile?,
    kind: DocumentKind,
    onPick: (DocumentKind) -> Unit,
    onRemove: (DocumentKind) -> Unit
) {
    Card(
        onClick = { onPick(kind) },
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (model == null) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
            else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        )
    ) {
        Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = if (model == null) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.primary
            ) {
                Icon(
                    if (model == null) Icons.Rounded.FolderOpen else Icons.Rounded.AudioFile,
                    contentDescription = null,
                    modifier = Modifier.padding(14.dp).size(26.dp),
                    tint = if (model == null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onPrimary
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(4.dp))
                Text(
                    model?.displayName ?: "点击选择 GGUF 文件",
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (model != null) Text(formatBytes(model.sizeBytes), style = MaterialTheme.typography.labelSmall)
            }
            if (model != null) {
                IconButton(onClick = { onRemove(kind) }) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "移除 $title")
                }
            }
        }
    }
}

@Composable
private fun ModelRequirement(type: ModelType) {
    Card(shape = RoundedCornerShape(26.dp)) {
        Row(Modifier.padding(18.dp)) {
            Icon(Icons.Rounded.Info, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Column {
                Text(
                    if (type == ModelType.BASE) "Base · 声音克隆" else "CustomVoice · 内置音色",
                    style = MaterialTheme.typography.titleMedium
                )
                Spacer(Modifier.height(5.dp))
                Text(
                    if (type == ModelType.BASE)
                        "使用上方 Base Talker。返回创作页后，还需选择一段参考 WAV，并填写该音频的逐字文本。Base 不使用说话人或风格指令。"
                    else "使用上方 CustomVoice Talker。返回创作页后可直接选择 Vivian、Serena 等内置音色，也可用自然语言补充风格指令。两种 Talker 可同时导入，切换模式互不覆盖。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun RuntimeCard(state: QwenUiState, onRecheck: () -> Unit) {
    Card(
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(
            containerColor = when {
                state.engine.checking -> MaterialTheme.colorScheme.surfaceVariant
                state.engine.ready -> MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.65f)
                else -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f)
            }
        )
    ) {
        Column(Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (state.engine.checking) CircularProgressIndicator(Modifier.size(34.dp))
                else Icon(
                    if (state.engine.ready) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    modifier = Modifier.size(34.dp)
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("原生运行环境", style = MaterialTheme.typography.titleLarge)
                    Text("GGML CPU + Qwen PIE Bridge", style = MaterialTheme.typography.bodySmall)
                }
                IconButton(onClick = onRecheck, enabled = !state.engine.checking) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "重新检测")
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(state.engine.message, style = MaterialTheme.typography.bodyMedium)
            if (!state.engine.ready && !state.engine.checking) {
                Text(
                    "需要 ARM64 设备。当前为纯 CPU 构建，无需 Vulkan / OpenCL 等加速依赖。",
                    modifier = Modifier.padding(top = 8.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun QqIntegrationCard(qq: QqShareState, onRefresh: () -> Unit, onRequest: () -> Unit) {
    Card(
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f))
    ) {
        Column(Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                QqBadge(Modifier.size(48.dp))
                Spacer(Modifier.width(13.dp))
                Column(Modifier.weight(1f)) {
                    Text("QQ 语音直发", style = MaterialTheme.typography.titleLarge)
                    Text(
                        if (qq.ready) "${qq.backendName} · 已连接" else "SILK 转码 + Shizuku 草稿注入",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                IconButton(onClick = onRefresh, enabled = !qq.checking && !qq.busy) {
                    if (qq.checking) CircularProgressIndicator(Modifier.size(22.dp))
                    else Icon(Icons.Rounded.Refresh, contentDescription = "刷新 QQ 连接")
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(qq.description, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(8.dp))
            Text(
                "生成结果与历史记录中点击“发到 QQ”即可使用。注入后由你在 QQ 中确认发送。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (!qq.ready) {
                Spacer(Modifier.height(12.dp))
                FilledTonalButton(onClick = onRequest, enabled = !qq.checking) {
                    Icon(Icons.Rounded.Security, contentDescription = null, Modifier.size(18.dp))
                    Spacer(Modifier.width(7.dp))
                    Text(if (qq.available) "授权 Shizuku" else "检测 Shizuku")
                }
            }
        }
    }
}

@Composable
private fun AppearanceSettings(
    state: QwenUiState,
    onDynamicColor: (Boolean) -> Unit,
    onThemeMode: (ThemeMode) -> Unit
) {
    Card(shape = RoundedCornerShape(28.dp)) {
        Column(Modifier.padding(20.dp)) {
            Text("外观", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("动态配色", style = MaterialTheme.typography.titleMedium)
                    Text("Android 12+ 跟随壁纸", style = MaterialTheme.typography.bodySmall)
                }
                Switch(checked = state.dynamicColor, onCheckedChange = onDynamicColor)
            }
            Spacer(Modifier.height(16.dp))
            Text("主题模式", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ThemeMode.entries.forEach { mode ->
                    FilterChip(
                        selected = state.themeMode == mode,
                        onClick = { onThemeMode(mode) },
                        label = {
                            Text(
                                when (mode) {
                                    ThemeMode.SYSTEM -> "跟随系统"
                                    ThemeMode.LIGHT -> "浅色"
                                    ThemeMode.DARK -> "深色"
                                }
                            )
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun OnlineDownloadCard(
    state: QwenUiState,
    onSource: (DownloadSource) -> Unit,
    onPreset: (ModelPreset) -> Unit,
    onDownloadUrl: (String) -> Unit,
    onCancel: () -> Unit,
    onOpenLink: (String) -> Unit
) {
    var urlInput by remember { mutableStateOf("") }
    val download = state.download

    Card(
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.4f)
        )
    ) {
        Column(Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Filled.CloudDownload,
                    contentDescription = null,
                    modifier = Modifier.size(28.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("在线下载模型", style = MaterialTheme.typography.titleLarge)
                    Text("从 Hugging Face 或国内镜像拉取 GGUF", style = MaterialTheme.typography.bodySmall)
                }
            }

            Spacer(Modifier.height(14.dp))
            Text("下载源", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DownloadSource.entries.forEach { source ->
                    FilterChip(
                        selected = state.downloadSource == source,
                        onClick = { onSource(source) },
                        label = { Text(source.label) },
                        enabled = !download.active
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CollectionLinks.forEach { (label, url) ->
                    TextButton(onClick = { onOpenLink(url) }) { Text("打开${label.takeLastWhile { it != ' ' }} ↗") }
                }
            }

            Spacer(Modifier.height(8.dp))
            Text(
                "推荐 GGUF（与内置 CLI 匹配）",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(6.dp))
            ModelPresets.forEach { preset ->
                FilledTonalButton(
                    onClick = { onPreset(preset) },
                    enabled = !download.active,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(preset.label, style = MaterialTheme.typography.bodyMedium)
                        Text(preset.description, style = MaterialTheme.typography.labelSmall)
                    }
                }
                Spacer(Modifier.height(6.dp))
            }

            Spacer(Modifier.height(4.dp))
            OutlinedTextField(
                value = urlInput,
                onValueChange = { urlInput = it },
                label = { Text("或粘贴 HF 文件地址") },
                placeholder = { Text("huggingface.co/<repo>/resolve/main/<file>.gguf") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                enabled = !download.active
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(
                    onClick = { onDownloadUrl(urlInput); urlInput = "" },
                    enabled = urlInput.isNotBlank() && !download.active
                ) { Text("下载链接") }
                if (download.active) {
                    TextButton(onClick = onCancel) { Text("取消") }
                }
            }

            if (download.active || download.message.isNotBlank()) {
                Spacer(Modifier.height(12.dp))
                if (download.active) {
                    if (download.isIndeterminate) {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    } else {
                        LinearProgressIndicator(progress = { download.progress }, modifier = Modifier.fillMaxWidth())
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    if (download.active) "${download.label} · ${download.message}" else download.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
