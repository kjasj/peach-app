package video.peach.android.ui

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import kotlinx.coroutines.launch
import org.json.JSONObject
import video.peach.android.data.*
import video.peach.android.ui.common.Notice
import video.peach.android.ui.common.PeachColors
import video.peach.android.ui.common.PeachImage
import video.peach.android.ui.common.RecordView
import video.peach.android.ui.common.StatusPill

private fun formatDetailBytes(bytes: Long): String = when {
    bytes >= 1024L * 1024 * 1024 -> "%.2f GB".format(bytes / (1024.0 * 1024 * 1024))
    bytes >= 1024L * 1024 -> "%.1f MB".format(bytes / (1024.0 * 1024))
    else -> "${(bytes / 1024L).coerceAtLeast(1L)} KB"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DetailScreen(actions: AppActions, state: ScreenState, onBack: () -> Unit, onPlay: (JSONObject) -> Unit) {
    val item = state.item ?: return
    var action by remember(item) { mutableStateOf<Endpoint?>(null) }
    var gallery by remember(item) { mutableStateOf(false) }
    var crop by remember(item) { mutableStateOf(false) }
    var showAddPlaylist by remember(item) { mutableStateOf(false) }
    val itemId = item.idOrNull() ?: item.text("id")
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var externalBusy by remember { mutableStateOf(false) }
    val images = remember(item) { galleryImages(item) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回馆藏") }
            Text("作品详情", style = MaterialTheme.typography.titleMedium)
        }
        Surface(
            shape = RoundedCornerShape(16.dp),
            shadowElevation = 2.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(if (Artwork.official(item) && item.flag("is_jav")) .75f else 1.7f)
                    .clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onPlay(item)
                    }
            ) {
                PeachImage(
                    actions.client,
                    Artwork.imagePath(item),
                    item.displayTitle(),
                    Modifier.fillMaxSize(),
                    scale = ContentScale.Fit,
                    cover = item.takeIf(Artwork::official)
                )
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.55f),
                    modifier = Modifier.align(Alignment.Center).size(56.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (item.text("code").isNotBlank()) {
                Text(item.text("code"), color = MaterialTheme.colorScheme.secondary, style = MaterialTheme.typography.labelLarge)
            }
            Text(item.displayTitle(), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            val durationSec = item.optDouble("duration", 0.0)
            val widthPx = item.optInt("width", 0)
            val heightPx = item.optInt("height", 0)
            val sizeBytes = item.optLong("size", 0L)
            val playCount = item.optInt("play_count", 0)
            val metaPills = buildList {
                if (durationSec > 0) add(formatClock((durationSec * 1000).toLong()) to true)
                if (widthPx > 0 && heightPx > 0) add("${widthPx}×${heightPx}" to false)
                if (sizeBytes > 0) add(formatDetailBytes(sizeBytes) to false)
                if (playCount > 0) add("播放 $playCount 次" to false)
            }
            if (metaPills.isNotEmpty()) {
                FlowRow(
                    modifier = Modifier.padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    metaPills.forEach { (label, primary) ->
                        StatusPill(
                            text = label,
                            color = if (primary) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary
                        )
                    }
                }
            }
        }
        if (state.error != null) Notice(state.error!!, true)
        Button(
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onPlay(item)
            },
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().height(52.dp)
        ) {
            Icon(Icons.Rounded.PlayArrow, null)
            Spacer(Modifier.width(6.dp))
            Text("开始播放")
        }
        val showExternal = item.optString("location") != "online"
        if (showExternal || images.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (showExternal) {
                    FilledTonalButton(
                        onClick = {
                            val client = actions.client ?: return@FilledTonalButton
                            externalBusy = true
                            scope.launch {
                                runCatching {
                                    val url = client.requestExternalPlaybackUrl(item.text("id"))
                                    val intent = Intent(Intent.ACTION_VIEW).setDataAndType(url.toUri(), "video/*")
                                    context.startActivity(Intent.createChooser(intent, "选择播放器"))
                                }.onFailure { actions.reportError(it.localizedMessage ?: "没有可用的外部播放器") }
                                externalBusy = false
                            }
                        },
                        enabled = !externalBusy,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if (externalBusy) "正在获取临时播放链接…" else "使用其他播放器")
                    }
                }
                if (images.isNotEmpty()) {
                    OutlinedButton(
                        onClick = { gallery = true },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.PhotoLibrary, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("查看图片集")
                    }
                }
            }
        }
        val watchLater = item.flag("watch_later")
        val liked = item.flag("liked")
        val seen = item.flag("seen") || item.optString("state") == "seen"
        val activeChipColors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
            selectedLabelColor = MaterialTheme.colorScheme.primary,
            selectedLeadingIconColor = MaterialTheme.colorScheme.primary
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            FilterChip(
                selected = watchLater,
                onClick = {
                    actions.registry.post(ApiRoutes.WATCH_LATER)?.let {
                        actions.sendAction(it, JSONObject().put("id", itemId)) { result ->
                            val updated = JSONObject(item.toString()).put("watch_later", result.optBoolean("watch_later"))
                            actions.openItem(updated)
                        }
                    }
                },
                label = { Text(if (watchLater) "移出稍后看" else "稍后看") },
                leadingIcon = { Icon(if (watchLater) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder, null, Modifier.size(18.dp)) },
                colors = activeChipColors
            )
            FilterChip(
                selected = liked,
                onClick = {
                    actions.registry.post(ApiRoutes.PREFERENCE)?.let {
                        actions.sendAction(it, JSONObject().put("id", itemId).put("liked", !liked)) { actions.openItem(item) }
                    }
                },
                label = { Text(if (liked) "取消喜欢" else "喜欢") },
                leadingIcon = { Icon(if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, null, Modifier.size(18.dp)) },
                colors = activeChipColors
            )
            FilterChip(
                selected = seen,
                onClick = {
                    actions.registry.post(ApiRoutes.FEEDBACK)?.let {
                        actions.sendAction(it, JSONObject().put("kind", "seen").put("id", itemId)) { actions.openItem(item) }
                    }
                },
                label = { Text("标记看过") },
                leadingIcon = { Icon(Icons.Rounded.CheckCircle, null, Modifier.size(18.dp)) },
                colors = activeChipColors
            )
            if (item.idOrNull() != null && item.isLocalAsset()) {
                AssistChip(
                    onClick = { showAddPlaylist = true },
                    label = { Text("加入列表") },
                    leadingIcon = { Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, null, Modifier.size(18.dp)) }
                )
            }
            AssistChip(onClick = { actions.openRoute(ApiRoutes.EDITIONS, mapOf("id" to item.text("id"))) }, label = { Text("版本") })
            AssistChip(onClick = { actions.openRoute(ApiRoutes.PARTS, mapOf("id" to item.text("id"))) }, label = { Text("分卷") })
            AssistChip(onClick = { actions.openRoute(ApiRoutes.RELATED, mapOf("id" to item.text("id"))) }, label = { Text("相关推荐") })
        }
        val currentRating = (item.opt("rating") as? Number)?.toInt() ?: (item.opt("user_rating") as? Number)?.toInt() ?: 0
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            FlowRow(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    "评分",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.CenterVertically).padding(end = 4.dp)
                )
                for (star in 1..5) {
                    val isSelected = currentRating == star
                    FilterChip(
                        selected = isSelected,
                        onClick = {
                            actions.registry.post(ApiRoutes.FEEDBACK)?.let { ep ->
                                actions.sendAction(ep, JSONObject().put("kind", "rate").put("id", itemId).put("value", star)) {
                                    actions.openItem(item)
                                }
                            }
                        },
                        leadingIcon = if (isSelected) {
                            { Icon(Icons.Rounded.Star, null, Modifier.size(16.dp), tint = PeachColors.StarGold) }
                        } else null,
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = PeachColors.StarGold.copy(alpha = 0.16f),
                            selectedLabelColor = MaterialTheme.colorScheme.onSurface
                        ),
                        label = { Text("${star}★") }
                    )
                }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (item.text("code").isNotBlank()) {
                OutlinedButton(onClick = { crop = true }, shape = RoundedCornerShape(12.dp)) {
                    Icon(Icons.Rounded.Crop, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("封面取景")
                }
            }
            actions.registry.actions(ApiRoutes.ITEM).forEach { endpoint ->
                OutlinedButton(onClick = { action = endpoint }, shape = RoundedCornerShape(12.dp)) { Text(endpoint.title) }
            }
        }
        HorizontalDivider()
        Text("作品资料", style = MaterialTheme.typography.titleMedium)
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Box(Modifier.padding(14.dp)) {
                RecordView(item, actions.client, onRecord = { record -> if (record.has("id") && record.has("location")) actions.openItem(record) })
            }
        }
        Spacer(Modifier.height(30.dp))
    }
    action?.let { endpoint ->
        ActionDialog(endpoint, item, state.writing, state.error, { action = null }, actions.registry.credentialGuides) { body ->
            actions.sendAction(endpoint, body) { action = null; actions.openItem(item) }
        }
    }
    if (showAddPlaylist) {
        item.idOrNull()?.let { assetId ->
            AddToPlaylistDialog(listOf(assetId), actions.client, actions) { showAddPlaylist = false }
        } ?: run { showAddPlaylist = false }
    }
    if (gallery) Gallery(images, actions.client) { gallery = false }
    if (crop && actions.client != null) CoverCrop(actions.client!!, item.text("code")) { crop = false }
}
