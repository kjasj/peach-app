package video.peach.android.player

import android.content.Context
import android.graphics.Typeface
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import video.peach.android.data.displayName
import video.peach.android.data.displayTitle
import video.peach.android.data.formatClock
import video.peach.android.data.readBounded

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun PlayerPanel(
    vm: PlaybackViewModel,
    state: PlayingState,
    modifier: Modifier = Modifier,
    onPip: () -> Unit,
    onSwitch: (JSONObject) -> Unit,
    onBoundsChanged: ((android.graphics.Rect) -> Unit)? = null
) {
    val context = LocalContext.current
    val accessibility = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as android.view.accessibility.AccessibilityManager
    var settings by remember { mutableStateOf(false) }
    var hint by remember { mutableStateOf("") }
    var slider by remember { mutableStateOf<Float?>(null) }
    var previewPosition by remember { mutableStateOf<Long?>(null) }
    var interactionTick by remember { mutableIntStateOf(0) }
    var menu by remember { mutableStateOf<String?>(null) }
    val importScope = rememberCoroutineScope()

    LaunchedEffect(slider) {
        val current = slider
        if (current == null) {
            previewPosition = null
        } else {
            val target = current.toLong()
            if (previewPosition == null) {
                previewPosition = target
            } else {
                delay(80)
                previewPosition = target
            }
        }
    }
    LaunchedEffect(state.controls) { if (!state.controls) slider = null }
    LaunchedEffect(state.playing, state.controls, state.locked, state.item, slider == null, interactionTick) {
        if (state.playing && state.controls && !state.locked && slider == null && !accessibility.isTouchExplorationEnabled) {
            delay(3500)
            vm.hideControls()
        }
    }

    val subtitlePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let {
            importScope.launch {
                runCatching { withContext(Dispatchers.IO) { context.contentResolver.readBounded(it, MAX_SUBTITLE_BYTES) } }
                    .onSuccess { bytes -> vm.importSubtitle(context.contentResolver.displayName(it, "字幕.srt"), bytes) }
                    .onFailure { error -> hint = error.localizedMessage ?: "字幕导入失败" }
            }
        }
    }

    val rootModifier = if (onBoundsChanged != null) {
        modifier.background(Color.Black).onGloballyPositioned { coords ->
            val b = coords.boundsInWindow()
            onBoundsChanged(android.graphics.Rect(b.left.toInt(), b.top.toInt(), b.right.toInt(), b.bottom.toInt()))
        }
    } else {
        modifier.background(Color.Black)
    }

    Box(rootModifier) {
        AndroidView(
            factory = { activityContext ->
                PlayerView(activityContext).apply {
                    useController = false
                    keepScreenOn = true
                    player = vm.player
                    resizeMode = state.resizeMode
                }
            },
            update = { view ->
                view.player = vm.player
                view.resizeMode = state.resizeMode
                view.subtitleView?.apply {
                    setApplyEmbeddedStyles(false)
                    setApplyEmbeddedFontSizes(false)
                    setFixedTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, state.subtitleSize)
                    setStyle(
                        CaptionStyleCompat(
                            state.subtitleColor,
                            state.subtitleBackground,
                            android.graphics.Color.TRANSPARENT,
                            when (state.subtitleEdge) {
                                0 -> CaptionStyleCompat.EDGE_TYPE_NONE
                                2 -> CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW
                                3 -> CaptionStyleCompat.EDGE_TYPE_RAISED
                                4 -> CaptionStyleCompat.EDGE_TYPE_DEPRESSED
                                else -> CaptionStyleCompat.EDGE_TYPE_OUTLINE
                            },
                            android.graphics.Color.BLACK,
                            Typeface.create(state.subtitleFont, Typeface.NORMAL)
                        )
                    )
                }
            },
            modifier = Modifier.fillMaxSize()
        )
        if (!state.pip) {
            AndroidView(
                factory = { ctx -> PlaybackGestureView(ctx).apply { controller = vm; onHint = { hint = it } } },
                update = { it.controller = vm },
                modifier = Modifier.fillMaxSize()
            )
        }
        if (state.loading) CircularProgressIndicator(Modifier.align(Alignment.Center), color = Color.White)
        previewPosition?.let { pos ->
            Box(Modifier.align(Alignment.TopCenter).padding(top = 45.dp)) {
                TimelinePreview(vm.currentClient(), state.item, state.timeline, pos, state.duration)
            }
        }
        val badge = if (state.boost) "${state.boostSpeed}× 临时倍速" else hint
        if (badge.isNotEmpty()) {
            Surface(color = Color.Black.copy(alpha = .7f), shape = RoundedCornerShape(8.dp), modifier = Modifier.align(Alignment.Center)) {
                Text(badge, Modifier.padding(16.dp), color = Color.White)
            }
        }
        if (state.locked && !state.pip) {
            IconButton(
                onClick = vm::lock,
                modifier = Modifier.align(Alignment.CenterStart).padding(12.dp).background(Color.Black.copy(alpha = .5f))
            ) { Icon(Icons.Rounded.Lock, "解锁播放器", tint = Color.White) }
        }
        if (state.controls && !state.locked && !state.pip) {
            Column(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .25f)).padding(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { if (state.full) vm.full(false) else vm.close() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "关闭或返回播放器", tint = Color.White) }
                    Text(state.item?.displayTitle().orEmpty(), Modifier.weight(1f), color = Color.White, maxLines = 1, style = MaterialTheme.typography.labelLarge)
                    IconButton(onClick = { vm.mini(!state.mini) }) { Icon(if (state.mini) Icons.Rounded.OpenInFull else Icons.Rounded.PictureInPictureAlt, "应用内小窗", tint = Color.White) }
                    IconButton(onClick = { settings = true }) { Icon(Icons.Rounded.Settings, "播放设置", tint = Color.White) }
                }
                Spacer(Modifier.weight(1f))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { interactionTick++; vm.seek(state.position - 10000) }) { Icon(Icons.Rounded.Replay10, "快退 10 秒", tint = Color.White) }
                    IconButton(onClick = vm::toggle, Modifier.size(56.dp)) { Icon(if (state.playing) Icons.Rounded.PauseCircle else Icons.Rounded.PlayCircle, if (state.playing) "暂停" else "继续播放", Modifier.size(44.dp), tint = Color.White) }
                    IconButton(onClick = { interactionTick++; vm.seek(state.position + 10000) }) { Icon(Icons.Rounded.Forward10, "快进 10 秒", tint = Color.White) }
                }
                Spacer(Modifier.weight(1f))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(formatClock(slider?.toLong() ?: state.position), color = Color.White, style = MaterialTheme.typography.labelSmall)
                    Slider(
                        value = slider ?: state.position.toFloat().coerceAtMost(state.duration.toFloat().coerceAtLeast(1f)),
                        onValueChange = { slider = it },
                        onValueChangeFinished = {
                            interactionTick++
                            slider?.let { vm.seek(it.toLong()) }
                            slider = null
                        },
                        valueRange = 0f..state.duration.toFloat().coerceAtLeast(1f),
                        modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                        colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.White, inactiveTrackColor = Color.White.copy(alpha = .3f))
                    )
                    Text(formatClock(state.duration), color = Color.White, style = MaterialTheme.typography.labelSmall)
                }
                if (!state.mini) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = vm::lock) { Icon(Icons.Rounded.LockOpen, "锁定手势", tint = Color.White) }
                        TextButton(onClick = { menu = "subtitles" }, Modifier.weight(1f)) { Text(state.subtitleLabel, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        TextButton(onClick = { menu = "versions" }) { Text("选集", color = Color.White) }
                        IconButton(onClick = { hint = vm.cycleResizeMode() }) { Icon(Icons.Rounded.AspectRatio, "切换画面比例", tint = Color.White) }
                        IconButton(onClick = onPip) { Icon(Icons.Rounded.PictureInPicture, "系统画中画", tint = Color.White) }
                        IconButton(onClick = { vm.full(!state.full) }) { Icon(if (state.full) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen, "切换全屏", tint = Color.White) }
                    }
                }
            }
        }
    }

    if (state.fatalError && !state.pip) {
        AlertDialog(
            onDismissRequest = vm::close,
            title = { Text("无法播放") },
            text = { Text(state.error.orEmpty()) },
            confirmButton = { TextButton(onClick = vm::retry) { Text("重新尝试") } },
            dismissButton = { TextButton(onClick = vm::close) { Text("关闭播放器") } }
        )
    }
    if (settings) {
        PlayerSettingsSheet(
            vm = vm,
            state = state,
            onDismiss = { settings = false },
            onOpenSubtitles = { menu = "subtitles" },
            onImportSubtitle = { subtitlePicker.launch(arrayOf("*/*")) }
        )
    }
    if (menu == "subtitles") SubtitleSheet(vm, state) { menu = null }
    if (menu == "versions") VersionsSheet(state, onSwitch) { menu = null }
}
