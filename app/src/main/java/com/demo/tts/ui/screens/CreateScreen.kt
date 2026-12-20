@file:OptIn(ExperimentalMaterial3Api::class)

package com.demo.tts.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.demo.tts.data.BuiltInVoices
import com.demo.tts.data.DocumentKind
import com.demo.tts.data.GenerationStage
import com.demo.tts.data.ModelType
import com.demo.tts.data.QwenUiState
import com.demo.tts.data.SamplingConfig
import com.demo.tts.player.PlayerState
import com.demo.tts.ui.components.AudioResultCard
import com.demo.tts.ui.components.ModelTypeCard
import com.demo.tts.ui.components.SectionTitle
import com.demo.tts.ui.components.VoiceAvatar
import com.demo.tts.ui.components.Waveform
import com.demo.tts.ui.components.formatBytes

@Composable
fun CreateScreen(
    state: QwenUiState,
    playerState: PlayerState,
    onTextChange: (String) -> Unit,
    onModelType: (ModelType) -> Unit,
    onVoice: (String) -> Unit,
    onLanguage: (String) -> Unit,
    onInstruct: (String) -> Unit,
    onReferenceText: (String) -> Unit,
    onSampling: (SamplingConfig) -> Unit,
    onPickReference: () -> Unit,
    onToggleRecording: () -> Unit,
    onGenerate: () -> Unit,
    onCancel: () -> Unit,
    onOpenModels: () -> Unit,
    onPlay: (String) -> Unit,
    onShare: (String) -> Unit,
    onQq: (String) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            start = 20.dp, end = 20.dp, top = 8.dp, bottom = 128.dp
        ),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        item { CreationHero(state) }
        if (!state.modelsReady) {
            item { ModelReminder(onOpenModels) }
        }
        item { TextComposer(state.text, onTextChange) }
        item { PromptSuggestions(onTextChange) }
        item {
            Column {
                SectionTitle("选择声音方式", "两种模型使用不同的输入与生成参数")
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
        if (state.modelType == ModelType.CUSTOM_VOICE) {
            item { VoicePicker(state.selectedVoice, onVoice) }
            item {
                StyleInstruction(state.instruct, onInstruct)
            }
        } else {
            item {
                CloneConfiguration(
                    state = state,
                    onPickReference = onPickReference,
                    onToggleRecording = onToggleRecording,
                    onReferenceText = onReferenceText
                )
            }
        }
        item { LanguageSelector(state.language, onLanguage) }
        item {
            AdvancedSettings(
                config = state.sampling,
                onChange = onSampling,
                enabled = state.modelType == ModelType.CUSTOM_VOICE
            )
        }
        if (state.generation.stage != GenerationStage.IDLE) {
            item { GenerationStatus(state, onCancel) }
        }
        item { GenerateButton(state, onGenerate) }
        state.generation.latestRecordId?.let { id ->
            state.history.firstOrNull { it.id == id }?.let { record ->
                item {
                    AudioResultCard(
                        record = record,
                        playerState = playerState,
                        onPlay = { onPlay(record.id) },
                        onShare = { onShare(record.id) },
                        onQq = { onQq(record.id) }
                    )
                }
            }
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Rounded.Shield,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    "本地推理 · 文本与声音不会上传",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun CreationHero(state: QwenUiState) {
    val gradient = Brush.linearGradient(
        listOf(
            MaterialTheme.colorScheme.primary,
            MaterialTheme.colorScheme.primary.copy(red = 0.42f, blue = 0.86f),
            MaterialTheme.colorScheme.tertiary
        )
    )
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(40.dp))
            .background(gradient)
    ) {
        Icon(
            Icons.Rounded.AutoAwesome,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.12f),
            modifier = Modifier.align(Alignment.TopEnd).padding(top = 8.dp, end = 12.dp).size(140.dp)
        )
        Column(modifier = Modifier.padding(horizontal = 26.dp, vertical = 28.dp)) {
            Surface(
                shape = CircleShape,
                color = Color.White.copy(alpha = 0.16f),
                contentColor = Color.White
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.size(7.dp).clip(CircleShape).background(Color(0xFFB8FFD9)))
                    Spacer(Modifier.width(7.dp))
                    Text("QWEN3-TTS · ON DEVICE", style = MaterialTheme.typography.labelSmall)
                }
            }
            Spacer(Modifier.height(22.dp))
            Text(
                "让文字，\n拥有声音。",
                style = MaterialTheme.typography.displaySmall,
                color = Color.White,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(12.dp))
            Text(
                if (state.modelType == ModelType.BASE) "一段参考音频，让熟悉的声音说出新内容。"
                else "挑选喜欢的音色，把每一段灵感自然表达出来。",
                style = MaterialTheme.typography.bodyLarge,
                color = Color.White.copy(alpha = 0.82f)
            )
            Waveform(
                modifier = Modifier.fillMaxWidth().height(54.dp).padding(top = 14.dp),
                active = state.generation.isRunning,
                color = Color.White
            )
        }
    }
}

@Composable
private fun ModelReminder(onOpenModels: () -> Unit) {
    Card(
        onClick = onOpenModels,
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
    ) {
        Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.FolderOpen, contentDescription = null)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("还差一步：配置本地模型", style = MaterialTheme.typography.titleMedium)
                Text("导入 Talker 与 Codec GGUF 后即可生成", style = MaterialTheme.typography.bodyMedium)
            }
            Icon(Icons.Rounded.ArrowDropDown, contentDescription = "前往模型页")
        }
    }
}

@Composable
private fun TextComposer(text: String, onTextChange: (String) -> Unit) {
    val clipboard = LocalClipboardManager.current
    Card(
        shape = RoundedCornerShape(32.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(Modifier.padding(8.dp)) {
            TextField(
                value = text,
                onValueChange = onTextChange,
                modifier = Modifier.fillMaxWidth().heightIn(min = 176.dp),
                placeholder = {
                    Text(
                        "在这里输入想转换成声音的文字……\n\n支持中英文混合、数字与标点。",
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
                    )
                },
                textStyle = MaterialTheme.typography.bodyLarge,
                shape = RoundedCornerShape(26.dp),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent
                )
            )
            Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp)) {
                TextButton(onClick = { clipboard.getText()?.text?.let(onTextChange) }) {
                    Icon(Icons.Rounded.ContentPaste, contentDescription = null, Modifier.size(18.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("粘贴")
                }
                if (text.isNotEmpty()) {
                    IconButton(onClick = { onTextChange("") }) {
                        Icon(Icons.Rounded.Clear, contentDescription = "清空文本")
                    }
                }
                Spacer(Modifier.weight(1f))
                Text(
                    "${text.length} / 5000",
                    modifier = Modifier.align(Alignment.CenterVertically),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (text.length >= 5000) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun PromptSuggestions(onTextChange: (String) -> Unit) {
    val examples = listOf(
        "清晨问候" to "早安！愿你今天有新的收获，也有不期而遇的小惊喜。",
        "产品播报" to "Qwen Voice 现已支持本地语音合成，让创作更自由，也更私密。",
        "诗意旁白" to "风穿过山野，云停在湖面。我们走得慢一点，就能听见时间的声音。"
    )
    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items(examples) { example ->
            FilledTonalButton(onClick = { onTextChange(example.second) }, shape = CircleShape) {
                Text(example.first)
            }
        }
    }
}

@Composable
private fun VoicePicker(selected: String, onVoice: (String) -> Unit) {
    Column {
        SectionTitle("内置音色", "CustomVoice 模型可直接使用，无需参考音频")
        BuiltInVoices.chunked(2).forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                row.forEach { voice ->
                    val isSelected = voice.id == selected
                    Card(
                        onClick = { onVoice(voice.id) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(26.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.62f)
                        )
                    ) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            VoiceAvatar(voice, Modifier.size(54.dp), isSelected)
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(voice.displayName, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    voice.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun StyleInstruction(value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth(),
        label = { Text("风格指令（可选）") },
        placeholder = { Text("例如：用温柔、轻快的语气，语速稍慢") },
        leadingIcon = { Icon(Icons.Rounded.AutoAwesome, contentDescription = null) },
        minLines = 2,
        maxLines = 4,
        shape = RoundedCornerShape(24.dp),
        supportingText = { Text("仅 CustomVoice 生效；Base 模型会自动忽略") }
    )
}

@Composable
private fun CloneConfiguration(
    state: QwenUiState,
    onPickReference: () -> Unit,
    onToggleRecording: () -> Unit,
    onReferenceText: (String) -> Unit
) {
    Card(
        shape = RoundedCornerShape(32.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f))
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondary) {
                    Icon(
                        Icons.Rounded.Mic,
                        contentDescription = null,
                        modifier = Modifier.padding(10.dp),
                        tint = MaterialTheme.colorScheme.onSecondary
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column {
                    Text("克隆参考", style = MaterialTheme.typography.titleLarge)
                    Text("Base 模型的两项必需输入", style = MaterialTheme.typography.bodyMedium)
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onPickReference,
                    enabled = !state.recording.busy,
                    modifier = Modifier.weight(1f).heightIn(min = 64.dp)
                ) {
                    Icon(Icons.Rounded.FolderOpen, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            state.referenceAudio?.displayName ?: "选择参考 WAV 音频",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            state.referenceAudio?.let { formatBytes(it.sizeBytes) }
                                ?: "建议使用 3–15 秒、清晰无噪声的人声",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    if (state.referenceAudio != null) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = "已选择")
                    }
                }
                val recording = state.recording.active
                val saving = state.recording.saving
                FilledTonalButton(
                    onClick = onToggleRecording,
                    enabled = !saving && !state.generation.isRunning,
                    modifier = Modifier.heightIn(min = 64.dp),
                    colors = if (recording) {
                        ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        )
                    } else {
                        ButtonDefaults.filledTonalButtonColors()
                    }
                ) {
                    when {
                        saving -> {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("保存中")
                        }
                        recording -> {
                            Icon(Icons.Rounded.Stop, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("停止")
                                Text(
                                    formatRecordingClock(state.recording.elapsedMs),
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }
                        else -> {
                            Icon(Icons.Rounded.Mic, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("录音")
                        }
                    }
                }
            }
            Text(
                when {
                    state.recording.active ->
                        "正在录音 ${formatRecordingClock(state.recording.elapsedMs)} · 最长 60 秒，停止后会自动设为参考音频"
                    state.recording.saving -> "正在保存录音并自动设为参考音频…"
                    state.referenceAudio != null ->
                        "参考音频已就绪；可随时点“录音”重新录制并自动覆盖"
                    else ->
                        "也可以点“录音”直接朗读原文，停止后自动上传为参考音频（3–15 秒效果最佳）"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedTextField(
                value = state.referenceText,
                onValueChange = onReferenceText,
                modifier = Modifier.fillMaxWidth(),
                label = { Text("参考音频中的原文") },
                placeholder = { Text("请输入与参考音频完全对应的文本") },
                minLines = 3,
                maxLines = 6,
                shape = RoundedCornerShape(24.dp),
                supportingText = { Text("用于 ICL 声音克隆，请尽量保证逐字一致") }
            )
        }
    }
}

private fun formatRecordingClock(milliseconds: Long): String {
    val seconds = (milliseconds / 1000L).coerceAtLeast(0L)
    return "%02d:%02d".format(seconds / 60L, seconds % 60L)
}

@Composable
private fun LanguageSelector(selected: String, onSelected: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val languages = listOf("Chinese", "English", "Japanese", "Korean", "French", "German", "Spanish")
    Column {
        SectionTitle("语言", "建议与你输入的文本一致，短句用 Auto 可能生成静音")
        Box {
            Card(onClick = { expanded = true }, shape = RoundedCornerShape(22.dp)) {
                Row(Modifier.fillMaxWidth().padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.GraphicEq, contentDescription = null)
                    Spacer(Modifier.width(12.dp))
                    Text(selected, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    Icon(Icons.Rounded.ArrowDropDown, contentDescription = null)
                }
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                languages.forEach { language ->
                    DropdownMenuItem(text = { Text(language) }, onClick = {
                        onSelected(language)
                        expanded = false
                    })
                }
            }
        }
    }
}

@Composable
private fun AdvancedSettings(
    config: SamplingConfig,
    onChange: (SamplingConfig) -> Unit,
    enabled: Boolean = true
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Card(shape = RoundedCornerShape(28.dp)) {
        Column(Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Tune, contentDescription = null)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("高级采样参数", style = MaterialTheme.typography.titleMedium)
                    Text(
                        if (enabled) "Temperature ${config.temperature} · Top-p ${config.topP}"
                        else "声音克隆使用 CLI 默认参数（与验证过的命令行一致，语速更自然）",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                if (enabled) {
                    IconButton(onClick = { expanded = !expanded }) {
                        Icon(if (expanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown, contentDescription = "展开参数")
                    }
                }
            }
            if (enabled) {
                AnimatedVisibility(expanded) {
                    Column(Modifier.padding(top = 12.dp)) {
                        ParameterSlider("Talker Temperature", config.temperature, 0f..1.5f, "%.2f") {
                            onChange(config.copy(temperature = it))
                        }
                        ParameterSlider("Talker Top-p", config.topP, 0.1f..1f, "%.2f") {
                            onChange(config.copy(topP = it))
                        }
                        ParameterSlider("Talker Top-k", config.topK.toFloat(), 0f..200f, "%.0f") {
                            onChange(config.copy(topK = it.toInt()))
                        }
                        ParameterSlider("Sub-talker Temperature", config.subTemperature, 0f..1.5f, "%.2f") {
                            onChange(config.copy(subTemperature = it))
                        }
                        ParameterSlider("Sub-talker Top-p", config.subTopP, 0.1f..1f, "%.2f") {
                            onChange(config.copy(subTopP = it))
                        }
                        ParameterSlider("最大音频帧数", config.maxNew.toFloat(), 512f..4096f, "%.0f") {
                            onChange(config.copy(maxNew = (it.toInt() / 128) * 128))
                        }
                        TextButton(onClick = { onChange(SamplingConfig()) }, modifier = Modifier.align(Alignment.End)) {
                            Text("恢复推荐参数")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ParameterSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    format: String,
    onChange: (Float) -> Unit
) {
    Column(Modifier.padding(vertical = 7.dp)) {
        Row {
            Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Text(format.format(value), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
        Slider(value = value, onValueChange = onChange, valueRange = range)
    }
}

@Composable
private fun GenerationStatus(state: QwenUiState, onCancel: () -> Unit) {
    val running = state.generation.isRunning
    val error = state.generation.stage == GenerationStage.ERROR
    Card(
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(
            containerColor = when {
                error -> MaterialTheme.colorScheme.errorContainer
                state.generation.stage == GenerationStage.SUCCESS -> MaterialTheme.colorScheme.tertiaryContainer
                else -> MaterialTheme.colorScheme.primaryContainer
            }
        )
    ) {
        Column(Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (running) CircularProgressIndicator(Modifier.size(36.dp))
                else Icon(
                    if (error) Icons.Rounded.ErrorOutline else Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    modifier = Modifier.size(32.dp)
                )
                Spacer(Modifier.width(14.dp))
                Text(
                    if (running) "正在创作声音" else if (error) "这次没有生成成功" else "生成完成",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f)
                )
                if (running) TextButton(onClick = onCancel) {
                    Icon(Icons.Rounded.Stop, contentDescription = null, Modifier.size(18.dp))
                    Text("取消")
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(state.generation.message, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun GenerateButton(state: QwenUiState, onGenerate: () -> Unit) {
    Button(
        onClick = onGenerate,
        enabled = !state.generation.isRunning,
        modifier = Modifier.fillMaxWidth().height(68.dp),
        shape = RoundedCornerShape(34.dp),
        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
        elevation = ButtonDefaults.buttonElevation(defaultElevation = 5.dp)
    ) {
        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(10.dp))
        Text(
            when {
                state.modelType == ModelType.BASE -> "克隆并生成声音"
                else -> "生成我的声音"
            },
            style = MaterialTheme.typography.titleLarge
        )
    }
}
