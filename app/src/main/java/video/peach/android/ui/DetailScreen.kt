package video.peach.android.ui

import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import kotlinx.coroutines.launch
import org.json.JSONObject
import video.peach.android.data.*
import video.peach.android.ui.common.Notice
import video.peach.android.ui.common.PeachImage
import video.peach.android.ui.common.RecordView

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
    val scope = rememberCoroutineScope()
    var externalBusy by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回馆藏") }
            Text("作品详情", style = MaterialTheme.typography.titleMedium)
        }
        PeachImage(
            actions.client,
            Artwork.imagePath(item),
            item.displayTitle(),
            Modifier.fillMaxWidth().aspectRatio(if (Artwork.official(item) && item.flag("is_jav")) .75f else 1.7f),
            scale = ContentScale.Fit,
            cover = item.takeIf(Artwork::official)
        )
        Text(item.text("code"), color = MaterialTheme.colorScheme.secondary, style = MaterialTheme.typography.labelLarge)
        Text(item.displayTitle(), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        if (state.error != null) Notice(state.error!!, true)
        Button(onClick = { onPlay(item) }, Modifier.fillMaxWidth().height(50.dp)) {
            Icon(Icons.Rounded.PlayArrow, null)
            Spacer(Modifier.width(6.dp))
            Text("开始播放")
        }
        if (item.optString("location") != "online") {
            OutlinedButton(
                onClick = {
                    val client = actions.client ?: return@OutlinedButton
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
                modifier = Modifier.fillMaxWidth()
            ) { Text(if (externalBusy) "正在获取临时播放链接…" else "使用其他播放器") }
        }
        if (galleryImages(item).isNotEmpty()) OutlinedButton(onClick = { gallery = true }, Modifier.fillMaxWidth()) { Text("查看图片集") }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AssistChip(
                onClick = {
                    actions.registry.post(ApiRoutes.WATCH_LATER)?.let {
                        actions.sendAction(it, JSONObject().put("id", itemId)) { result ->
                            val updated = JSONObject(item.toString()).put("watch_later", result.optBoolean("watch_later"))
                            actions.openItem(updated)
                        }
                    }
                },
                label = { Text(if (item.flag("watch_later")) "移出稍后看" else "稍后看") },
                leadingIcon = { Icon(Icons.Rounded.BookmarkBorder, null, Modifier.size(18.dp)) }
            )
            AssistChip(
                onClick = {
                    actions.registry.post(ApiRoutes.PREFERENCE)?.let {
                        actions.sendAction(it, JSONObject().put("id", itemId).put("liked", !item.flag("liked"))) { actions.openItem(item) }
                    }
                },
                label = { Text(if (item.flag("liked")) "取消喜欢" else "喜欢") },
                leadingIcon = { Icon(Icons.Rounded.FavoriteBorder, null, Modifier.size(18.dp)) }
            )
            AssistChip(
                onClick = {
                    actions.registry.post(ApiRoutes.FEEDBACK)?.let {
                        actions.sendAction(it, JSONObject().put("kind", "seen").put("id", itemId)) { actions.openItem(item) }
                    }
                },
                label = { Text("标记看过") },
                leadingIcon = { Icon(Icons.Rounded.CheckCircle, null, Modifier.size(18.dp)) }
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
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("评分", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.align(Alignment.CenterVertically))
            for (star in 1..5) {
                FilterChip(
                    selected = currentRating == star,
                    onClick = {
                        actions.registry.post(ApiRoutes.FEEDBACK)?.let { ep ->
                            actions.sendAction(ep, JSONObject().put("kind", "rate").put("id", itemId).put("value", star)) {
                                actions.openItem(item)
                            }
                        }
                    },
                    label = { Text("${star}★") }
                )
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (item.text("code").isNotBlank()) OutlinedButton(onClick = { crop = true }) { Text("封面取景") }
            actions.registry.actions(ApiRoutes.ITEM).forEach { endpoint -> OutlinedButton(onClick = { action = endpoint }) { Text(endpoint.title) } }
        }
        HorizontalDivider()
        Text("作品资料", style = MaterialTheme.typography.titleMedium)
        RecordView(item, actions.client, onRecord = { record -> if (record.has("id") && record.has("location")) actions.openItem(record) })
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
    if (gallery) Gallery(galleryImages(item), actions.client) { gallery = false }
    if (crop && actions.client != null) CoverCrop(actions.client!!, item.text("code")) { crop = false }
}
