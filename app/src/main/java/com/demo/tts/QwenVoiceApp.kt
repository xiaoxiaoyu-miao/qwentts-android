package com.demo.tts

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.demo.tts.data.DocumentKind
import com.demo.tts.ui.screens.CreateScreen
import com.demo.tts.ui.screens.HistoryScreen
import com.demo.tts.ui.screens.ModelsScreen
import com.demo.tts.ui.screens.QqShareSheet
import com.demo.tts.ui.theme.QwenVoiceTheme
import kotlinx.coroutines.launch

fun setQwenVoiceContent(activity: ComponentActivity) {
    activity.setContent { QwenVoiceApp() }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QwenVoiceApp() {
    val vm: MainViewModel = viewModel()
    val state by vm.state.collectAsStateWithLifecycle()
    val playerState by vm.playerState.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isWideScreen = LocalConfiguration.current.screenWidthDp >= 600
    var selectedTab by rememberSaveable { mutableStateOf(0) }
    var pendingKind by remember { mutableStateOf<DocumentKind?>(null) }

    val documentLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        val kind = pendingKind
        if (uri != null && kind != null) vm.importDocument(uri, kind)
        pendingKind = null
    }

    val recordPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            vm.startReferenceRecording()
        } else {
            scope.launch {
                snackbar.showSnackbar("需要麦克风权限才能录制参考音频，可在系统设置中授予")
            }
        }
    }

    LaunchedEffect(Unit) {
        vm.events.collect { event ->
            when (event) {
                is UiEvent.Message -> snackbar.showSnackbar(event.text)
                UiEvent.OpenStudio -> selectedTab = 0
            }
        }
    }

    fun pickDocument(kind: DocumentKind) {
        pendingKind = kind
        documentLauncher.launch(arrayOf("*/*"))
    }

    fun toggleRecording() {
        if (state.recording.active) {
            vm.stopReferenceRecording()
        } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO)
            == PackageManager.PERMISSION_GRANTED
        ) {
            vm.startReferenceRecording()
        } else {
            recordPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    fun play(id: String) {
        state.history.firstOrNull { it.id == id }?.let(vm::togglePlayback)
    }

    fun share(id: String) {
        state.history.firstOrNull { it.id == id }?.let(vm::share)
    }

    fun reuse(id: String) {
        state.history.firstOrNull { it.id == id }?.let(vm::reuse)
    }

    fun remove(id: String) {
        state.history.firstOrNull { it.id == id }?.let(vm::deleteRecord)
    }

    val qqRecord = state.qq.pendingRecordId?.let { id ->
        state.history.firstOrNull { it.id == id }
    }

    QwenVoiceTheme(
        themeMode = state.themeMode,
        dynamicColor = state.dynamicColor
    ) {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbar) },
            topBar = {
                CenterAlignedTopAppBar(
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primary) {
                                Icon(
                                    Icons.Rounded.GraphicEq,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.padding6()
                                )
                            }
                            Column(Modifier.padding(start = 10.dp)) {
                                Text("Qwen Voice", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    if (state.engine.ready) "本地引擎已就绪" else "正在检测本地引擎",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    },
                    actions = {
                        IconButton(onClick = { selectedTab = 2 }) {
                            Icon(Icons.Rounded.Tune, contentDescription = "模型与设置")
                        }
                    }
                )
            },
            bottomBar = {
                if (!isWideScreen) {
                    NavigationBar {
                        NavigationBarItem(
                            selected = selectedTab == 0,
                            onClick = { selectedTab = 0 },
                            icon = { Icon(Icons.Rounded.AutoAwesome, contentDescription = null) },
                            label = { Text("创作") }
                        )
                        NavigationBarItem(
                            selected = selectedTab == 1,
                            onClick = { selectedTab = 1 },
                            icon = { Icon(Icons.Rounded.History, contentDescription = null) },
                            label = {
                                Text(if (state.history.isEmpty()) "档案" else "档案 · ${state.history.size}")
                            }
                        )
                        NavigationBarItem(
                            selected = selectedTab == 2,
                            onClick = { selectedTab = 2 },
                            icon = { Icon(Icons.Rounded.Layers, contentDescription = null) },
                            label = { Text("模型") }
                        )
                    }
                }
            }
        ) { padding ->
            Row(Modifier.fillMaxSize().padding(padding)) {
                if (isWideScreen) {
                    NavigationRail {
                        NavigationRailItem(
                            selected = selectedTab == 0,
                            onClick = { selectedTab = 0 },
                            icon = { Icon(Icons.Rounded.AutoAwesome, contentDescription = null) },
                            label = { Text("创作") }
                        )
                        NavigationRailItem(
                            selected = selectedTab == 1,
                            onClick = { selectedTab = 1 },
                            icon = { Icon(Icons.Rounded.History, contentDescription = null) },
                            label = { Text("档案") }
                        )
                        NavigationRailItem(
                            selected = selectedTab == 2,
                            onClick = { selectedTab = 2 },
                            icon = { Icon(Icons.Rounded.Layers, contentDescription = null) },
                            label = { Text("模型") }
                        )
                    }
                }
                Box(Modifier.fillMaxSize().weight(1f)) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        when (selectedTab) {
                            0 -> CreateScreen(
                                state = state,
                                playerState = playerState,
                                onTextChange = vm::updateText,
                                onModelType = vm::selectModelType,
                                onVoice = vm::selectVoice,
                                onLanguage = vm::selectLanguage,
                                onInstruct = vm::updateInstruct,
                                onReferenceText = vm::updateReferenceText,
                                onSampling = vm::updateSampling,
                                onPickReference = { pickDocument(DocumentKind.REFERENCE_AUDIO) },
                                onToggleRecording = ::toggleRecording,
                                onGenerate = vm::generate,
                                onCancel = vm::cancelGeneration,
                                onOpenModels = { selectedTab = 2 },
                                onPlay = ::play,
                                onShare = ::share,
                                onQq = vm::openQqShare
                            )
                            1 -> HistoryScreen(
                                state = state,
                                playerState = playerState,
                                onPlay = ::play,
                                onShare = ::share,
                                onQq = vm::openQqShare,
                                onDelete = ::remove,
                                onReuse = ::reuse,
                                onClear = vm::clearHistory,
                                onCreate = { selectedTab = 0 }
                            )
                            else -> ModelsScreen(
                                state = state,
                                onModelType = vm::selectModelType,
                                onPick = ::pickDocument,
                                onRemove = vm::removeDocument,
                                onRecheck = vm::recheckRuntime,
                                onDynamicColor = vm::setDynamicColor,
                                onThemeMode = vm::setThemeMode,
                                onRefreshQq = vm::refreshQq,
                                onRequestQq = vm::requestQqPermission,
                                onDownloadSource = vm::selectDownloadSource,
                                onDownloadPreset = vm::downloadPreset,
                                onDownloadUrl = vm::downloadUrl,
                                onCancelDownload = vm::cancelDownload,
                                onOpenLink = vm::openCollectionLink
                            )
                        }
                    }
                }
            }
        }

        qqRecord?.let { record ->
            QqShareSheet(
                record = record,
                qq = state.qq,
                onDismiss = vm::dismissQqShare,
                onRefresh = vm::refreshQq,
                onRequestPermission = vm::requestQqPermission,
                onSend = { draft -> vm.sendToQq(record.id, draft) },
                onShare = { vm.share(record) }
            )
        }
    }
}

private fun Modifier.padding6(): Modifier = this.padding(6.dp)
