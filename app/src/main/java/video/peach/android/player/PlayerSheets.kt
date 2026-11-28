package video.peach.android.player

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import kotlinx.coroutines.launch
import org.json.JSONObject
import video.peach.android.data.ApiRoutes
import video.peach.android.data.displayTitle
import video.peach.android.data.isFollowRecord
import video.peach.android.data.objects
import video.peach.android.data.text

@androidx.annotation.OptIn(UnstableApi::class)
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun PlayerSettingsSheet(
    vm: PlaybackViewModel,
    state: PlayingState,
    onDismiss: () -> Unit,
    onOpenSubtitles: () -> Unit,
    onImportSubtitle: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("播放设置", style = MaterialTheme.typography.titleLarge)
            Text("固定播放速度 · ${state.speed}×")
            FlowRow { listOf(.5f, 1f, 1.25f, 1.5f, 2f, 3f).forEach { value -> TextButton(onClick = { vm.speed(value) }) { Text("$value×") } } }
            Text("长按画面 350 毫秒：${state.boostSpeed}×，松手恢复原速度", style = MaterialTheme.typography.bodySmall)
            Text("快进跳转模式")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = state.fastSeek, onClick = { vm.setFastSeek(true) }, label = { Text("关键帧秒开 (推荐 4K)") })
                FilterChip(selected = !state.fastSeek, onClick = { vm.setFastSeek(false) }, label = { Text("逐帧精准定位") })
            }
            Text(
                if (state.fastSeek) "快进直接对齐最近关键帧，跳过中间帧解码，消除高码率卡顿。"
                else "精确定位到所选时间点，需要解码关键帧至目标点之间的全部帧。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text("画面比例 · ${vm.resizeModeLabel(state.resizeMode)}")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = state.resizeMode == AspectRatioFrameLayout.RESIZE_MODE_FIT, onClick = { vm.setResizeMode(AspectRatioFrameLayout.RESIZE_MODE_FIT) }, label = { Text("适应屏幕 (Fit)") })
                FilterChip(selected = state.resizeMode == AspectRatioFrameLayout.RESIZE_MODE_ZOOM, onClick = { vm.setResizeMode(AspectRatioFrameLayout.RESIZE_MODE_ZOOM) }, label = { Text("裁剪铺满 (Crop)") })
                FilterChip(selected = state.resizeMode == AspectRatioFrameLayout.RESIZE_MODE_FILL, onClick = { vm.setResizeMode(AspectRatioFrameLayout.RESIZE_MODE_FILL) }, label = { Text("拉伸全屏 (Fill)") })
            }
            if (state.audioTracks.size > 1) {
                Text("音频音轨 · ${state.audioTracks.firstOrNull { it.selected }?.label ?: "默认"}")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    state.audioTracks.forEach { track ->
                        FilterChip(
                            selected = track.selected,
                            onClick = { vm.selectAudioTrack(track) },
                            label = { Text(track.label) }
                        )
                    }
                }
            }
            if (state.item?.let { !it.isFollowRecord() } == true) {
                if (state.direct) {
                    OutlinedButton(onClick = { vm.compatibility(); onDismiss() }, Modifier.fillMaxWidth()) { Text("切换 HLS 转码兼容播放") }
                } else {
                    OutlinedButton(onClick = { vm.direct(); onDismiss() }, Modifier.fillMaxWidth()) { Text("切回直连原画（硬件解码·秒开）") }
                }
            }
            OutlinedButton(onClick = { onDismiss(); onOpenSubtitles() }, Modifier.fillMaxWidth()) { Text("字幕 · ${state.subtitleLabel}") }
            OutlinedButton(onClick = onImportSubtitle, Modifier.fillMaxWidth()) { Text("从手机导入字幕") }
            Text("字幕字号 · ${state.subtitleSize.toInt()}")
            Slider(state.subtitleSize, { vm.subtitleStyle(size = it) }, valueRange = 12f..44f)
            FlowRow {
                TextButton(onClick = { vm.subtitleStyle(color = android.graphics.Color.WHITE) }) { Text("白色") }
                TextButton(onClick = { vm.subtitleStyle(color = android.graphics.Color.YELLOW) }) { Text("黄色") }
                TextButton(onClick = { vm.subtitleStyle(background = if (state.subtitleBackground == 0) 0x99000000.toInt() else 0) }) { Text("字幕背景") }
                TextButton(onClick = { vm.subtitleStyle(edge = if (state.subtitleEdge == 0) 1 else 0) }) { Text("描边") }
            }
            FlowRow {
                TextButton(onClick = { vm.subtitleStyle(font = "sans-serif") }) { Text("默认字体") }
                TextButton(onClick = { vm.subtitleStyle(font = "serif") }) { Text("衬线字体") }
                TextButton(onClick = { vm.subtitleStyle(font = "monospace") }) { Text("等宽字体") }
            }
            if (state.qualities.isNotEmpty()) {
                Text("视频画质")
                state.qualities.forEach { row ->
                    TextButton(onClick = { vm.quality(row.optInt("height")); onDismiss() }) { Text(row.text("label")) }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SubtitleSheet(vm: PlaybackViewModel, state: PlayingState, onClose: () -> Unit) {
    var query by remember { mutableStateOf(state.item?.text("code").orEmpty()) }
    var results by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var files by remember { mutableStateOf<Pair<String, List<JSONObject>>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    ModalBottomSheet(onDismissRequest = onClose) {
        Column(Modifier.fillMaxWidth().heightIn(max = 600.dp).verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("选择字幕", style = MaterialTheme.typography.titleLarge)
            TextButton(onClick = { vm.chooseSubtitle(null); onClose() }) { Text("关闭字幕") }
            state.subtitles.forEach { row ->
                TextButton(
                    onClick = { if (row.optBoolean("playable")) { vm.chooseSubtitle(row.getString("src"), row.text("label", "name"), row.text("format", "ext", "name")); onClose() } },
                    enabled = row.optBoolean("playable")
                ) { Text(row.text("label", "name") + row.text("note").let { if (it.isBlank()) "" else " · $it" }) }
            }
            OutlinedTextField(query, { query = it }, label = { Text("在线字幕 · 番号或标题") }, modifier = Modifier.fillMaxWidth())
            Button(
                onClick = {
                    loading = true; error = null
                    scope.launch {
                        runCatching { vm.searchSubtitles(query) }
                            .onSuccess { result -> results = (result.optJSONArray("items") ?: result.optJSONArray("results"))?.objects().orEmpty() }
                            .onFailure { error = it.localizedMessage }
                        loading = false
                    }
                },
                enabled = !loading
            ) { Text(if (loading) "正在搜索…" else "搜索简繁中文字幕") }
            results.forEach { row ->
                TextButton(onClick = {
                    scope.launch {
                        runCatching { vm.subtitleFiles(row.text("id")) }
                            .onSuccess { result -> files = row.text("id") to (result.optJSONArray("files") ?: result.optJSONArray("items"))?.objects().orEmpty() }
                            .onFailure { error = it.localizedMessage }
                    }
                }) { Text(row.text("title", "name")) }
            }
            files?.let { (id, rows) ->
                rows.forEachIndexed { index, row ->
                    TextButton(onClick = {
                        vm.chooseSubtitle("${ApiRoutes.SUBTITLES_CATALOG}/$id/${row.optInt("index", index)}", row.text("label", "name", "language"), row.text("format", "ext", "name", "label"))
                        onClose()
                    }) { Text(row.text("label", "name", "language")) }
                }
            }
            if (error != null) Text(error!!, color = MaterialTheme.colorScheme.error)
            Spacer(Modifier.height(20.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun VersionsSheet(state: PlayingState, onSwitch: (JSONObject) -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp)) {
            Text("版本与分卷", style = MaterialTheme.typography.titleLarge)
            if (state.editions.isEmpty() && state.parts.isEmpty()) Text("当前作品没有其他版本或分卷。", Modifier.padding(vertical = 24.dp))
            (state.editions + state.parts).distinctBy { it.text("id") }.forEach { row ->
                TextButton(onClick = { onDismiss(); onSwitch(row) }, Modifier.fillMaxWidth()) { Text(row.displayTitle()) }
            }
        }
    }
}
