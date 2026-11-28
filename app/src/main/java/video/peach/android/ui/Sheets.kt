package video.peach.android.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import video.peach.android.BuildConfig
import video.peach.android.data.*
import video.peach.android.ui.common.Notice
import video.peach.android.ui.common.RecordView
import video.peach.android.ui.common.StatusPill

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FeatureSheet(registry: ProtocolRegistry, onClose: () -> Unit, onSelect: (String) -> Unit) {
    var query by remember { mutableStateOf("") }
    ModalBottomSheet(onDismissRequest = onClose) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
            Text("全部功能", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
            OutlinedTextField(
                query, { query = it },
                placeholder = { Text("查找功能") },
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)
            )
            LazyColumn(Modifier.fillMaxHeight(.8f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for ((key, title) in listOf("library" to "馆藏与资料", "discover" to "发现与口味", "follow" to "关注与订阅", "manage" to "管理与维护")) {
                    val features = registry.endpoints.filter { it.method == "GET" && it.group == key && (query.isBlank() || it.title.contains(query)) }
                    if (features.isNotEmpty()) {
                        item(key = "header_$key", contentType = "group_header") {
                            Row(
                                Modifier.padding(top = 10.dp, bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                StatusPill(title, MaterialTheme.colorScheme.primary)
                                StatusPill("${features.size}", MaterialTheme.colorScheme.secondary)
                            }
                        }
                        items(features, key = { "feature_${it.path}" }, contentType = { "feature_item" }) { feature ->
                            ListItem(
                                headlineContent = { Text(feature.title, fontWeight = FontWeight.Medium) },
                                supportingContent = if (feature.localOnly) ({ Text("此操作需在服务器本机完成") }) else null,
                                leadingContent = { Icon(if (feature.localOnly) Icons.Rounded.Computer else Icons.Rounded.FolderOpen, null, tint = MaterialTheme.colorScheme.primary) },
                                trailingContent = { Icon(Icons.Rounded.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable { onSelect(feature.path) }
                            )
                        }
                    }
                }
                item { Spacer(Modifier.height(16.dp)) }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecordSheet(
    record: JSONObject,
    client: PeachClient?,
    actions: List<Endpoint>,
    onClose: () -> Unit,
    onAction: (Endpoint) -> Unit,
    onPlay: (JSONObject) -> Unit,
    onAddPlaylist: ((Any) -> Unit)? = null
) {
    val buttonShape = RoundedCornerShape(12.dp)
    ModalBottomSheet(onDismissRequest = onClose) {
        Column(Modifier.fillMaxWidth().heightIn(max = 650.dp).verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(record.displayTitle(), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                val subtitle = listOf(record.text("code"), record.text("provider_label", "creator", "author")).filter { it.isNotBlank() }.joinToString(" · ")
                if (subtitle.isNotBlank()) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            if (record.has("id") && (record.has("location") || record.optBoolean("_follow"))) {
                Button(onClick = { onPlay(record) }, shape = buttonShape, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Rounded.PlayArrow, null)
                    Spacer(Modifier.width(6.dp))
                    Text(if (record.text("media_kind") == "image") "查看图片集" else "播放")
                }
            }
            val recordId = record.idOrNull()
            if (onAddPlaylist != null && recordId != null && record.isLocalAsset()) {
                FilledTonalButton(onClick = { onAddPlaylist(recordId) }, shape = buttonShape, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, null)
                    Spacer(Modifier.width(6.dp))
                    Text("加入播放列表")
                }
            }
            val attachments = record.optJSONArray("media_items")?.objects().orEmpty()
            attachments.filter { it.text("media_kind") == "video" }.forEach { media ->
                FilledTonalButton(onClick = { onPlay(JSONObject(record.toString()).put("_media_index", media.optInt("index")).put("media_kind", "video")) }, shape = buttonShape, modifier = Modifier.fillMaxWidth()) {
                    Text("播放附件 ${media.optInt("index") + 1}" + media.text("label", "name").takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty())
                }
            }
            if (attachments.any { it.text("media_kind") == "image" } && record.text("media_kind") != "image") {
                FilledTonalButton(onClick = { onPlay(JSONObject(record.toString()).put("media_kind", "image")) }, shape = buttonShape, modifier = Modifier.fillMaxWidth()) { Text("查看图片附件") }
            }
            actions.forEach { action -> OutlinedButton(onClick = { onAction(action) }, shape = buttonShape, modifier = Modifier.fillMaxWidth()) { Text(action.title) } }
            RecordView(record, client)
            Spacer(Modifier.height(16.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ClientSettingsSheet(actions: AppActions, state: ScreenState, close: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var importing by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let {
            scope.launch {
                importing = true
                runCatching {
                    val bytes = withContext(Dispatchers.IO) { context.contentResolver.readBounded(it, 64 * 1024 * 1024) }
                    (actions.client ?: error("请先连接服务器")).importHistory(context.contentResolver.displayName(it, "bookmarks.html"), bytes)
                }.onSuccess { actions.openRoute(ApiRoutes.TASTE); close() }.onFailure { actions.reportError(it.localizedMessage ?: "导入失败") }
                importing = false
            }
        }
    }
    val cardShape = RoundedCornerShape(14.dp)
    val buttonShape = RoundedCornerShape(12.dp)
    ModalBottomSheet(onDismissRequest = close) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text("客户端设置", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                StatusPill("v${BuildConfig.VERSION_NAME}", MaterialTheme.colorScheme.secondary)
            }
            Surface(shape = cardShape, color = MaterialTheme.colorScheme.surfaceContainerLow, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("外观", style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("system" to "跟随系统", "light" to "浅色", "dark" to "深色").forEach { (value, title) ->
                            FilterChip(selected = state.theme == value, onClick = { actions.updateTheme(value) }, label = { Text(title) })
                        }
                    }
                }
            }
            Surface(shape = cardShape, color = MaterialTheme.colorScheme.surfaceContainerLow, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("长按临时倍速", style = MaterialTheme.typography.titleSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(1.5f, 2f, 3f).forEach { value ->
                            FilterChip(selected = state.boost == value, onClick = { actions.updateBoost(value) }, label = { Text("$value×") })
                        }
                    }
                    Text("长按 350 毫秒加速，松手恢复。左右滑动快进；左侧调亮度，右侧调音量。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Surface(shape = cardShape, color = MaterialTheme.colorScheme.surfaceContainerLow, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("导入书签", style = MaterialTheme.typography.titleSmall)
                    FilledTonalButton(onClick = { picker.launch(arrayOf("*/*")) }, enabled = !importing, shape = buttonShape, modifier = Modifier.fillMaxWidth()) {
                        Text(if (importing) "正在导入…" else "导入浏览器书签或历史导出文件")
                    }
                    Notice("手机不会读取电脑上的浏览器历史。可导入导出文件；系统设置、自启、更新及卸载需在运行 Peach 的电脑上完成。")
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Peach Android ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                StatusPill("基线 ${actions.registry.commit.take(8)}", MaterialTheme.colorScheme.secondary)
            }
            OutlinedButton(onClick = { actions.logout(); close() }, shape = buttonShape, modifier = Modifier.fillMaxWidth()) { Text("退出当前服务器登录") }
            Spacer(Modifier.height(16.dp))
        }
    }
}
