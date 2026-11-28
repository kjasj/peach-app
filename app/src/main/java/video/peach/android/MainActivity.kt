package video.peach.android

import android.app.PictureInPictureParams
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.Bundle
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.json.JSONObject
import video.peach.android.data.AppNavigation
import video.peach.android.data.ScreenState
import video.peach.android.player.PlaybackViewModel
import video.peach.android.player.PlayerPanel
import video.peach.android.player.PlayingState
import video.peach.android.player.clampPipAspectRatio
import video.peach.android.ui.*
import video.peach.android.ui.common.LocalPeachImages
import video.peach.android.ui.common.Notice
import video.peach.android.ui.common.PeachColors
import video.peach.android.ui.common.PeachTheme
import video.peach.android.ui.common.RecordView
import video.peach.android.ui.common.createPeachImageLoader

class MainActivity : ComponentActivity() {
    private val app: AppViewModel by viewModels()
    private val playback: PlaybackViewModel by viewModels()
    private var currentPlayerBounds: android.graphics.Rect? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val state by app.state.collectAsStateWithLifecycle()
            val playing by playback.state.collectAsStateWithLifecycle()
            var playerBounds by remember { mutableStateOf<android.graphics.Rect?>(null) }
            currentPlayerBounds = playerBounds
            val images = remember(state.connected?.id) { createPeachImageLoader(this, app.client) }
            DisposableEffect(images) { onDispose { images.shutdown() } }
            CompositionLocalProvider(LocalPeachImages provides images) {
                PeachTheme(state.theme) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        PeachApp(app, state, playback, playing, ::enterPip) { playerBounds = it }
                    }
                }
            }
            LaunchedEffect(playing.item != null, playing.playing, playing.videoWidth, playing.videoHeight, playerBounds) {
                if (packageManager.hasSystemFeature("android.software.picture_in_picture")) {
                    runCatching { setPictureInPictureParams(buildPipParams(playing, playerBounds)) }
                }
            }
            LaunchedEffect(playing.full) {
                requestedOrientation = if (playing.full) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                    window.attributes = window.attributes.apply {
                        layoutInDisplayCutoutMode = if (playing.full)
                            android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                        else
                            android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT
                    }
                }
                val controller = WindowCompat.getInsetsController(window, window.decorView)
                if (playing.full) {
                    controller.hide(WindowInsetsCompat.Type.systemBars())
                    controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                } else {
                    controller.show(WindowInsetsCompat.Type.systemBars())
                }
            }
            LaunchedEffect(playing.item == null) {
                if (playing.item == null) window.attributes = window.attributes.apply { screenBrightness = -1f }
            }
        }
    }

    private fun buildPipParams(playing: PlayingState, sourceRect: android.graphics.Rect?): PictureInPictureParams {
        val (w, h) = clampPipAspectRatio(playing.videoWidth, playing.videoHeight)
        val builder = PictureInPictureParams.Builder().setAspectRatio(Rational(w, h))
        if (sourceRect != null && !sourceRect.isEmpty) {
            builder.setSourceRectHint(sourceRect)
        }
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
            builder.setAutoEnterEnabled(playing.item != null && playing.playing)
            builder.setSeamlessResizeEnabled(true)
        }
        return builder.build()
    }

    internal fun enterPip() {
        if (playback.player == null || !packageManager.hasSystemFeature("android.software.picture_in_picture")) return
        playback.pip(true)
        if (!enterPictureInPictureMode(buildPipParams(playback.state.value, currentPlayerBounds))) playback.pip(false)
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.S && playback.state.value.playing) enterPip()
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        playback.pip(isInPictureInPictureMode)
    }

    override fun onPause() { playback.releaseGesture(); super.onPause() }
    override fun onStart() { super.onStart(); app.foreground() }
    override fun onStop() { app.background(); if (!isInPictureInPictureMode) playback.background(); super.onStop() }
}

private fun sectionIcon(key: String) = when (key) {
    "home" -> Icons.Rounded.VideoLibrary
    "follow" -> Icons.Rounded.Subscriptions
    "jav" -> Icons.Rounded.Movie
    "manage" -> Icons.Rounded.Dashboard
    else -> Icons.Rounded.FolderOpen
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PeachApp(vm: AppViewModel, state: ScreenState, playback: PlaybackViewModel, playing: PlayingState, onPip: () -> Unit, onPlayerBounds: (android.graphics.Rect) -> Unit = {}) {
    var connection by remember { mutableStateOf(false) }
    var settings by remember { mutableStateOf(false) }
    var features by remember { mutableStateOf(false) }
    var navigation by remember { mutableStateOf(false) }
    val catalogMemory = rememberSaveableStateHolder()
    val catalogKey = "${state.connected?.id}:${state.listGeneration}"
    DisposableEffect(catalogKey) { onDispose { catalogMemory.removeState(catalogKey) } }
    val snackbar = remember { SnackbarHostState() }
    val start: (JSONObject) -> Unit = { row -> vm.client?.let { playback.open(it, row, state.fixedSpeed, state.boost) } }
    LaunchedEffect(playing.speed) { if (playing.item != null) vm.syncFixedSpeed(playing.speed) }
    BackHandler(playing.item != null || state.item != null || state.canGoBack) {
        when {
            playing.full -> playback.full(false)
            playing.item != null -> { playback.close(); if (state.item != null) vm.closeItem() }
            state.item != null -> vm.closeItem()
            state.canGoBack -> vm.back()
            else -> playback.close()
        }
    }
    LaunchedEffect(state.connected?.id) { if (playing.item != null) playback.close() }
    LaunchedEffect(state.notice) { state.notice?.let { snackbar.showSnackbar(it); vm.dismissNotice() } }
    if (!state.ready) { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }; return }
    if (playing.item != null && (playing.full || playing.pip)) { PlayerPanel(playback, playing, Modifier.fillMaxSize(), onPip, start, onPlayerBounds); return }
    if (state.connected == null) { ConnectionScreen(vm, state); return }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 840.dp
        Scaffold(
            snackbarHost = { SnackbarHost(snackbar) },
            topBar = {
                val connected = state.connected!!
                val insecure = connected.url.startsWith("http://")
                val dotColor = if (insecure) MaterialTheme.colorScheme.error else PeachColors.Success
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Peach", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.width(8.dp))
                            Box(Modifier.size(7.dp).background(dotColor, CircleShape))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                connected.name + if (insecure) " · 未加密" else "",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (insecure) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    },
                    navigationIcon = {
                        if (state.canGoBack) IconButton(onClick = vm::back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回上一层") }
                        else IconButton(onClick = { navigation = true }) { Icon(Icons.Rounded.Menu, "导航菜单") }
                    },
                    actions = {
                        IconButton(onClick = { connection = true }) { Icon(Icons.Rounded.Dns, "切换服务器") }
                        IconButton(onClick = { features = true }) { Icon(Icons.Rounded.Apps, "全部功能") }
                        IconButton(onClick = { settings = true }) { Icon(Icons.Rounded.Settings, "客户端设置") }
                    }
                )
            },
            bottomBar = {
                if (!wide) NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                    AppNavigation.bottomBarSections.forEach { target ->
                        NavigationBarItem(selected = state.section == target.key, onClick = { vm.select(target.key) }, icon = { Icon(sectionIcon(target.key), target.title) }, label = { Text(target.title) })
                    }
                }
            }
        ) { padding ->
            Row(Modifier.padding(padding)) {
                if (wide) NavigationRail(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                    AppNavigation.bottomBarSections.forEach { target ->
                        NavigationRailItem(selected = state.section == target.key, onClick = { vm.select(target.key) }, icon = { Icon(sectionIcon(target.key), target.title) }, label = { Text(target.title) })
                    }
                }
                if (wide && state.item != null) Box(Modifier.weight(1f)) {
                    catalogMemory.SaveableStateProvider(catalogKey) { CatalogScreen(vm, state, start) }
                }
                Column(Modifier.weight(if (wide && state.item != null) 1.1f else 1f)) {
                    if (playing.item != null && !playing.mini) {
                        PlayerPanel(playback, playing, Modifier.fillMaxWidth().aspectRatio(16f / 9f), onPip, start, onPlayerBounds)
                        playing.error?.let { Notice(it, true) }
                    }
                    if (state.item != null) DetailScreen(vm, state, onBack = { playback.close(); vm.closeItem() }, onPlay = start)
                    else catalogMemory.SaveableStateProvider(catalogKey) { CatalogScreen(vm, state, start) }
                }
            }
        }
        if (playing.item != null && playing.mini) {
            Surface(
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = if (wide) 16.dp else 96.dp).width(276.dp),
                shape = RoundedCornerShape(16.dp),
                shadowElevation = 10.dp,
                tonalElevation = 4.dp,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                color = MaterialTheme.colorScheme.surface
            ) {
                Column {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("正在播放", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium)
                        IconButton(onClick = { playback.mini(false) }, modifier = Modifier.size(34.dp)) { Icon(Icons.Rounded.OpenInFull, "展开播放器", Modifier.size(18.dp)) }
                        IconButton(onClick = playback::close, modifier = Modifier.size(34.dp)) { Icon(Icons.Rounded.Close, "关闭小窗", Modifier.size(18.dp)) }
                    }
                    PlayerPanel(playback, playing, Modifier.fillMaxWidth().aspectRatio(16f / 9f), onPip, start, onPlayerBounds)
                }
            }
        }
    }
    if (connection) ModalBottomSheet(onDismissRequest = { connection = false }) { ConnectionScreen(vm, state) { connection = false } }
    if (features) FeatureSheet(vm.registry, { features = false }) { path -> features = false; vm.navigate(path) }
    if (settings) ClientSettingsSheet(vm, state) { settings = false }
    if (navigation) NavigationMenu(state.section, { navigation = false }, vm::select) { features = true }
    state.actionResult?.let { result ->
        ModalBottomSheet(onDismissRequest = vm::dismissResult) {
            Column(Modifier.fillMaxWidth().heightIn(max = 650.dp).verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("操作结果与预览", style = MaterialTheme.typography.headlineSmall)
                Text("执行前请核对变化范围；服务器路径是电脑上的文件位置。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                RecordView(result, vm.client)
                Button(onClick = vm::dismissResult, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) { Text("已查看，返回") }
            }
        }
    }
}
