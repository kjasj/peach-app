package video.peach.android.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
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

@Composable
private fun SettingsSection(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content
        )
    }
}

@Composable
private fun SelectableRowCard(
    label: String,
    selected: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    OutlinedCard(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
        colors = if (selected) {
            CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f))
        } else {
            CardDefaults.outlinedCardColors()
        }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(label, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (selected) {
                Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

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
        Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("播放设置", style = MaterialTheme.typography.titleLarge)
            SettingsSection {
                Text("固定播放速度 · ${state.speed}×", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(.5f, 1f, 1.25f, 1.5f, 2f, 3f).forEach { value ->
                        FilterChip(
                            selected = state.speed == value,
                            onClick = { vm.speed(value) },
                            label = { Text("${value}×") }
                        )
                    }
                }
                Text(
                    "长按画面 350 毫秒：${state.boostSpeed}×，松手恢复原速度",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            SettingsSection {
                Text("快进跳转模式", style = MaterialTheme.typography.titleSmall)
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
                Text("画面比例 · ${vm.resizeModeLabel(state.resizeMode)}", style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = state.resizeMode == AspectRatioFrameLayout.RESIZE_MODE_FIT, onClick = { vm.setResizeMode(AspectRatioFrameLayout.RESIZE_MODE_FIT) }, label = { Text("适应屏幕 (Fit)") })
                    FilterChip(selected = state.resizeMode == AspectRatioFrameLayout.RESIZE_MODE_ZOOM, onClick = { vm.setResizeMode(AspectRatioFrameLayout.RESIZE_MODE_ZOOM) }, label = { Text("裁剪铺满 (Crop)") })
                    FilterChip(selected = state.resizeMode == AspectRatioFrameLayout.RESIZE_MODE_FILL, onClick = { vm.setResizeMode(AspectRatioFrameLayout.RESIZE_MODE_FILL) }, label = { Text("拉伸全屏 (Fill)") })
                }
                if (state.audioTracks.size > 1) {
                    Text("音频音轨 · ${state.audioTracks.firstOrNull { it.selected }?.label ?: "默认"}", style = MaterialTheme.typography.titleSmall)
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
                    OutlinedButton(
                        onClick = {
                            if (state.direct) vm.compatibility() else vm.direct()
                            onDismiss()
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (state.direct) "切换 HLS 转码兼容播放" else "切回直连原画（硬件解码·秒开）")
                    }
                }
                if (state.qualities.isNotEmpty()) {
                    Text("视频画质", style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        state.qualities.forEach { row ->
                            FilledTonalButton(
                                onClick = { vm.quality(row.optInt("height")); onDismiss() },
                                shape = RoundedCornerShape(12.dp)
                            ) { Text(row.text("label")) }
                        }
                    }
                }
            }
            SettingsSection {
                Text("字幕与样式", style = MaterialTheme.typography.titleSmall)
                OutlinedButton(
                    onClick = { onDismiss(); onOpenSubtitles() },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) { Text("字幕 · ${state.subtitleLabel}") }
                OutlinedButton(
                    onClick = onImportSubtitle,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) { Text("从手机导入字幕") }
                Text("字幕字号 · ${state.subtitleSize.toInt()}", style = MaterialTheme.typography.titleSmall)
                Slider(state.subtitleSize, { vm.subtitleStyle(size = it) }, valueRange = 12f..44f)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = state.subtitleColor == android.graphics.Color.WHITE,
                        onClick = { vm.subtitleStyle(color = android.graphics.Color.WHITE) },
                        leadingIcon = {
                            Box(Modifier.size(14.dp).clip(CircleShape).background(Color.White).border(1.dp, MaterialTheme.colorScheme.outline, CircleShape))
                        },
                        label = { Text("白色") }
                    )
                    FilterChip(
                        selected = state.subtitleColor == android.graphics.Color.YELLOW,
                        onClick = { vm.subtitleStyle(color = android.graphics.Color.YELLOW) },
                        leadingIcon = {
                            Box(Modifier.size(14.dp).clip(CircleShape).background(Color.Yellow).border(1.dp, MaterialTheme.colorScheme.outline, CircleShape))
                        },
                        label = { Text("黄色") }
                    )
                    FilterChip(
                        selected = state.subtitleBackground != 0,
                        onClick = { vm.subtitleStyle(background = if (state.subtitleBackground == 0) 0x99000000.toInt() else 0) },
                        label = { Text("字幕背景") }
                    )
                    FilterChip(
                        selected = state.subtitleEdge != 0,
                        onClick = { vm.subtitleStyle(edge = if (state.subtitleEdge == 0) 1 else 0) },
                        label = { Text("描边") }
                    )
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = state.subtitleFont == "sans-serif", onClick = { vm.subtitleStyle(font = "sans-serif") }, label = { Text("默认字体") })
                    FilterChip(selected = state.subtitleFont == "serif", onClick = { vm.subtitleStyle(font = "serif") }, label = { Text("衬线字体") })
                    FilterChip(selected = state.subtitleFont == "monospace", onClick = { vm.subtitleStyle(font = "monospace") }, label = { Text("等宽字体") })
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
            SelectableRowCard(
                label = "关闭字幕",
                selected = state.subtitleLabel == "关闭字幕",
                onClick = { vm.chooseSubtitle(null); onClose() }
            )
            state.subtitles.forEach { row ->
                val baseLabel = row.text("label", "name")
                val note = row.text("note")
                SelectableRowCard(
                    label = baseLabel + if (note.isBlank()) "" else " · $note",
                    selected = baseLabel.isNotBlank() && state.subtitleLabel == baseLabel,
                    enabled = row.optBoolean("playable"),
                    onClick = {
                        if (row.optBoolean("playable")) {
                            vm.chooseSubtitle(row.getString("src"), baseLabel, row.text("format", "ext", "name"))
                            onClose()
                        }
                    }
                )
            }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text("在线字幕 · 番号或标题") },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )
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
                enabled = !loading,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) { Text(if (loading) "正在搜索…" else "搜索简繁中文字幕") }
            results.forEach { row ->
                SelectableRowCard(
                    label = row.text("title", "name"),
                    selected = files?.first == row.text("id") && row.text("id").isNotBlank(),
                    onClick = {
                        scope.launch {
                            runCatching { vm.subtitleFiles(row.text("id")) }
                                .onSuccess { result -> files = row.text("id") to (result.optJSONArray("files") ?: result.optJSONArray("items"))?.objects().orEmpty() }
                                .onFailure { error = it.localizedMessage }
                        }
                    }
                )
            }
            files?.let { (id, rows) ->
                rows.forEachIndexed { index, row ->
                    val label = row.text("label", "name", "language")
                    SelectableRowCard(
                        label = label,
                        selected = label.isNotBlank() && state.subtitleLabel == label,
                        onClick = {
                            vm.chooseSubtitle("${ApiRoutes.SUBTITLES_CATALOG}/$id/${row.optInt("index", index)}", label, row.text("format", "ext", "name", "label"))
                            onClose()
                        }
                    )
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
    val currentId = state.item?.text("id").orEmpty()
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("版本与分卷", style = MaterialTheme.typography.titleLarge)
            if (state.editions.isEmpty() && state.parts.isEmpty()) Text("当前作品没有其他版本或分卷。", Modifier.padding(vertical = 24.dp))
            (state.editions + state.parts).distinctBy { it.text("id") }.forEach { row ->
                val rowId = row.text("id")
                SelectableRowCard(
                    label = row.displayTitle(),
                    selected = currentId.isNotBlank() && currentId == rowId,
                    onClick = { onDismiss(); onSwitch(row) }
                )
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}
