package video.peach.android.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject
import video.peach.android.data.*
import video.peach.android.ui.common.*

@Composable private fun statusTone(status: String): Color = when (status.lowercase()) {
    "running", "pending", "queued", "downloading", "processing" -> MaterialTheme.colorScheme.primary
    "succeeded", "completed", "done" -> PeachColors.Success
    "failed", "error" -> MaterialTheme.colorScheme.error
    else -> MaterialTheme.colorScheme.secondary
}

@Composable private fun PlaylistBadge(size: Int = 40) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
        modifier = Modifier.size(size.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(Icons.AutoMirrored.Rounded.PlaylistPlay, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size((size * 0.56f).dp))
        }
    }
}

@Composable fun TasksContent(payload: JSONObject, actions: AppActions, modifier: Modifier = Modifier) {
    val sections = listOf("running" to "正在进行", "skipped" to "未执行", "finished" to "最近完成", "runs" to "任务记录")
    LazyColumn(modifier, contentPadding = PaddingValues(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item(key = "management_shortcuts", contentType = "shortcuts") {
            Text("常用管理", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = { actions.openRoute(ApiRoutes.DOWNLOADS) }, shape = RoundedCornerShape(10.dp), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) { Text("云下载") }
                FilledTonalButton(onClick = { actions.openRoute(ApiRoutes.LIBRARY_PROCESSING) }, shape = RoundedCornerShape(10.dp), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) { Text("资料入库") }
                FilledTonalButton(onClick = { actions.openRoute(ApiRoutes.STATS) }, shape = RoundedCornerShape(10.dp), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) { Text("馆藏统计") }
            }
        }
        payload.text("message").takeIf(String::isNotBlank)?.let { message -> item(key = "tasks_message", contentType = "notice") { Notice(message) } }
        for ((key, title) in sections) {
            val rows = payload.optJSONArray(key)?.objects().orEmpty()
            if (payload.has(key)) {
                item(key = "section_header_$key", contentType = "section_header") { Text("$title · ${rows.size}", style = MaterialTheme.typography.titleMedium) }
                if (rows.isEmpty()) item(key = "empty_$key", contentType = "empty_hint") { Text(if (key == "running") "当前没有正在运行的任务" else "暂无记录", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                items(
                    items = rows,
                    key = { row -> "task_${key}_${row.text("id", "run_id", "task_key", "started_at").ifBlank { row.hashCode().toString() }}" },
                    contentType = { "task_card" }
                ) { row -> TaskCard(row, actions) }
            }
        }
    }
}

@Composable private fun TaskCard(row: JSONObject, actions: AppActions) {
    var expanded by remember(row.text("id")) { mutableStateOf(false) }
    val status = row.text("status")
    OutlinedCard(
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(row.text("task_label").ifBlank { Labels.of(row.text("task_key")) }, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                if (status.isNotBlank()) StatusPill(Presentation.value("status", status), statusTone(status))
            }
            val current = row.optInt("progress_current")
            val total = row.optInt("progress_total")
            if (total > 0) {
                val ratio = (current.toFloat() / total).coerceIn(0f, 1f)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    LinearProgressIndicator(progress = { ratio }, modifier = Modifier.weight(1f).height(6.dp), strokeCap = StrokeCap.Round)
                    Text("${(ratio * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                }
                Text("已处理 $current / $total", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            row.text("progress_label").takeIf(String::isNotBlank)?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            row.text("error").takeIf(String::isNotBlank)?.let { Notice(it, true) }
            row.text("started_at").takeIf(String::isNotBlank)?.let { Text("开始时间：$it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            TextButton(onClick = { expanded = !expanded }, shape = RoundedCornerShape(10.dp)) { Text(if (expanded) "收起任务详情" else "查看任务详情") }
            if (expanded) RecordView(row, actions.client)
        }
    }
}

@Composable fun FollowSources(payload: JSONObject, actions: AppActions, modifier: Modifier = Modifier, selectRecord: (JSONObject) -> Unit) {
    val rows = payload.optJSONArray("sources")?.objects().orEmpty()
    LazyColumn(modifier, contentPadding = PaddingValues(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item(key = "follow_sources_header", contentType = "header") { Text("关注来源与分组", style = MaterialTheme.typography.titleMedium) }
        if (rows.isEmpty()) item(key = "empty_sources", contentType = "empty_state") { EmptyState("还没有关注来源", "通过上方添加来源录入来源链接后，可在动态页查看更新。") }
        items(
            items = rows,
            key = { row -> "source_${row.text("id", "url").ifBlank { row.hashCode().toString() }}" },
            contentType = { "source_card" }
        ) { row ->
            val enabled = row.flag("enabled")
            OutlinedCard(
                onClick = { selectRecord(row) },
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(row.text("label", "source_label", "name").ifBlank { "关注来源" }, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        StatusPill(if (enabled) "正在关注" else "已暂停关注", if (enabled) PeachColors.Success else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    val provider = row.text("provider_label", "provider")
                    if (provider.isNotBlank()) Text(provider, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FilledTonalButton(
                        onClick = { actions.openRoute(ApiRoutes.FOLLOW, mapOf("source" to row.text("id")), section = "follow") },
                        shape = RoundedCornerShape(10.dp)
                    ) { Text("查看更新") }
                }
            }
        }
    }
}

@Composable fun PlaylistsContent(payload: JSONObject, actions: AppActions, modifier: Modifier = Modifier) {
    val rows = (payload.optJSONArray("playlists") ?: payload.optJSONArray("items") ?: payload.optJSONArray("rows"))?.objects().orEmpty()
    val endpoint = actions.registry.postOrFallback(ApiRoutes.PLAYLIST, "播放列表管理", "library")
    var createOpen by remember { mutableStateOf(false) }
    var createName by remember { mutableStateOf("") }
    var renameTarget by remember { mutableStateOf<JSONObject?>(null) }
    var renameText by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<JSONObject?>(null) }

    LazyColumn(modifier, contentPadding = PaddingValues(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item(key = "playlists_toolbar", contentType = "toolbar") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("共 ${rows.size} 个播放列表", style = MaterialTheme.typography.titleMedium)
                Button(onClick = { createName = ""; createOpen = true }, shape = RoundedCornerShape(12.dp)) {
                    Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("新建列表")
                }
            }
        }
        if (rows.isEmpty()) {
            item(key = "empty_playlists", contentType = "empty_state") {
                EmptyState("还没有播放列表", "点击右上角“新建列表”或在作品详情页一键加入。")
            }
        }
        items(
            items = rows,
            key = { row -> "playlist_${row.text("id", "name").ifBlank { row.hashCode().toString() }}" },
            contentType = { "playlist_card" }
        ) { row ->
            val pid = row.text("id")
            val count = row.optInt("count", row.optInt("items_count", row.optInt("n", 0)))
            OutlinedCard(
                onClick = { if (pid.isNotBlank()) actions.openRoute(ApiRoutes.PLAYLIST, mapOf("id" to pid), section = "playlists") },
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    PlaylistBadge()
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(row.displayTitle(), style = MaterialTheme.typography.titleMedium)
                        StatusPill("$count 部作品", MaterialTheme.colorScheme.secondary)
                    }
                    IconButton(onClick = { renameTarget = row; renameText = row.displayTitle() }) {
                        Icon(Icons.Rounded.Edit, "重命名")
                    }
                    IconButton(onClick = { deleteTarget = row }) {
                        Icon(Icons.Rounded.DeleteOutline, "删除播放列表")
                    }
                }
            }
        }
    }

    if (createOpen) {
        AlertDialog(
            onDismissRequest = { createOpen = false },
            shape = RoundedCornerShape(20.dp),
            title = { Text("新建播放列表") },
            text = { OutlinedTextField(createName, { createName = it }, label = { Text("列表名称") }, singleLine = true, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) },
            confirmButton = {
                Button(
                    onClick = {
                        val name = createName.trim()
                        if (name.isNotEmpty()) actions.sendAction(endpoint, JSONObject().put("action", "create").put("name", name)) { createOpen = false }
                    },
                    shape = RoundedCornerShape(12.dp),
                    enabled = createName.isNotBlank()
                ) { Text("创建") }
            },
            dismissButton = { TextButton(onClick = { createOpen = false }) { Text("取消") } }
        )
    }
    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            shape = RoundedCornerShape(20.dp),
            title = { Text("重命名播放列表") },
            text = { OutlinedTextField(renameText, { renameText = it }, label = { Text("新名称") }, singleLine = true, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) },
            confirmButton = {
                Button(
                    onClick = {
                        val id = target.idOrNull() ?: return@Button
                        val name = renameText.trim()
                        if (name.isNotEmpty()) actions.sendAction(endpoint, JSONObject().put("action", "rename").put("id", id).put("name", name)) { renameTarget = null }
                    },
                    shape = RoundedCornerShape(12.dp),
                    enabled = renameText.isNotBlank()
                ) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { renameTarget = null }) { Text("取消") } }
        )
    }
    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            shape = RoundedCornerShape(20.dp),
            title = { Text("删除播放列表") },
            text = { Text("确认删除“${target.displayTitle()}”？此操作不会删除列表内的视频文件。") },
            confirmButton = {
                Button(
                    onClick = {
                        val id = target.idOrNull() ?: return@Button
                        actions.sendAction(endpoint, JSONObject().put("action", "delete").put("id", id)) { deleteTarget = null }
                    },
                    shape = RoundedCornerShape(12.dp)
                ) { Text("确认删除") }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("取消") } }
        )
    }
}

@Composable fun AddToPlaylistDialog(assetIds: List<Any>, client: PeachClient?, actions: AppActions, onClose: () -> Unit) {
    var playlists by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var newName by remember { mutableStateOf("") }
    val endpoint = actions.registry.postOrFallback(ApiRoutes.PLAYLIST, "播放列表管理", "library")

    LaunchedEffect(client) {
        if (client == null) { loading = false; return@LaunchedEffect }
        runCatching { actions.loadPlaylists() }
            .onSuccess { playlists = it }
            .onFailure { error = it.localizedMessage ?: "加载播放列表失败" }
        loading = false
    }

    AlertDialog(
        onDismissRequest = onClose,
        shape = RoundedCornerShape(20.dp),
        title = { Text("加入播放列表 · ${assetIds.size} 项") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (loading) LinearProgressIndicator(Modifier.fillMaxWidth(), strokeCap = StrokeCap.Round)
                error?.let { Notice(it, true) }
                playlists.forEach { row ->
                    val pid = row.idOrNull()
                    if (pid != null) {
                        val count = row.optInt("count", row.optInt("items_count", 0))
                        OutlinedCard(
                            onClick = {
                                actions.sendAction(endpoint, JSONObject().put("action", "add").put("id", pid).put("asset_ids", JSONArray(assetIds))) { onClose() }
                            },
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                PlaylistBadge(size = 34)
                                Text(row.displayTitle(), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                                StatusPill("$count 部", MaterialTheme.colorScheme.secondary)
                            }
                        }
                    }
                }
                HorizontalDivider(Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outlineVariant)
                OutlinedTextField(newName, { newName = it }, label = { Text("或新建播放列表") }, singleLine = true, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val name = newName.trim()
                    if (name.isNotEmpty()) {
                        actions.sendAction(endpoint, JSONObject().put("action", "create").put("name", name).put("asset_ids", JSONArray(assetIds))) { onClose() }
                    }
                },
                shape = RoundedCornerShape(12.dp),
                enabled = newName.isNotBlank()
            ) { Text("新建并加入") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("取消") } }
    )
}

@Composable fun DownloadsContent(payload: JSONObject, actions: AppActions, modifier: Modifier = Modifier, onNewDownload: () -> Unit) {
    val rows = (payload.optJSONArray("downloads") ?: payload.optJSONArray("items") ?: payload.optJSONArray("rows"))?.objects().orEmpty()
    val cancelEndpoint = actions.registry.postOrFallback(ApiRoutes.DOWNLOADS_CANCEL, "取消下载", "manage")
    val postprocessEndpoint = actions.registry.postOrFallback(ApiRoutes.DOWNLOADS_POSTPROCESS, "重新后处理", "manage")

    LazyColumn(modifier, contentPadding = PaddingValues(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item(key = "downloads_toolbar", contentType = "toolbar") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("下载队列 · ${rows.size}", style = MaterialTheme.typography.titleMedium)
                Button(onClick = onNewDownload, shape = RoundedCornerShape(12.dp)) {
                    Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("新建云下载")
                }
            }
        }
        payload.text("message").takeIf(String::isNotBlank)?.let { message ->
            item(key = "downloads_message", contentType = "notice") { Notice(message) }
        }
        if (rows.isEmpty()) {
            item(key = "empty_downloads", contentType = "empty_state") {
                EmptyState("暂无云下载任务", "点击“新建云下载”提交磁力链接或资源任务。")
            }
        }
        items(
            items = rows,
            key = { row -> "download_${row.text("id", "code", "magnet").ifBlank { row.hashCode().toString() }}" },
            contentType = { "download_card" }
        ) { row ->
            var expanded by remember(row.text("id")) { mutableStateOf(false) }
            val did = row.idOrNull()
            val status = row.text("status")
            OutlinedCard(
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(row.text("title", "code", "name").ifBlank { "下载任务" }, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        if (status.isNotBlank()) StatusPill(Presentation.value("status", status), statusTone(status))
                    }
                    val total = row.optDouble("progress_total", 0.0)
                    val current = row.optDouble("progress_current", 0.0)
                    val ratio = when {
                        total > 0 -> (current / total).toFloat().coerceIn(0f, 1f)
                        row.has("progress") -> row.optDouble("progress", 0.0).let { if (it > 1.0) it / 100.0 else it }.toFloat().coerceIn(0f, 1f)
                        else -> null
                    }
                    if (ratio != null) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            LinearProgressIndicator(progress = { ratio }, modifier = Modifier.weight(1f).height(6.dp), strokeCap = StrokeCap.Round)
                            Text("${(ratio * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                    row.text("error").takeIf(String::isNotBlank)?.let { Notice(it, true) }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (did != null) {
                            OutlinedButton(onClick = { actions.sendAction(cancelEndpoint, JSONObject().put("id", did)) }, shape = RoundedCornerShape(10.dp)) { Text("取消") }
                            FilledTonalButton(onClick = { actions.sendAction(postprocessEndpoint, JSONObject().put("id", did)) }, shape = RoundedCornerShape(10.dp)) { Text("后处理") }
                        }
                        TextButton(onClick = { expanded = !expanded }, shape = RoundedCornerShape(10.dp)) { Text(if (expanded) "收起详情" else "查看详情") }
                    }
                    if (expanded) RecordView(row, actions.client)
                }
            }
        }
    }
}
