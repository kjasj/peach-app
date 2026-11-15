package video.peach.android.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject
import video.peach.android.AppViewModel
import video.peach.android.data.*

@Composable fun TasksContent(payload: JSONObject, vm: AppViewModel, modifier: Modifier = Modifier) {
    val sections = listOf("running" to "正在进行", "skipped" to "未执行", "finished" to "最近完成", "runs" to "任务记录")
    LazyColumn(modifier, contentPadding = PaddingValues(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item(key = "management_shortcuts", contentType = "shortcuts") {
            Text("常用管理", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { vm.navigate("/api/downloads") }) { Text("云下载") }
                TextButton(onClick = { vm.navigate("/api/library-processing") }) { Text("资料入库") }
                TextButton(onClick = { vm.navigate("/api/stats") }) { Text("馆藏统计") }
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
                ) { row -> TaskCard(row, vm) }
            }
        }
    }
}

@Composable private fun TaskCard(row: JSONObject, vm: AppViewModel) {
    var expanded by remember(row.text("id")) { mutableStateOf(false) }
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(row.text("task_label").ifBlank { Labels.of(row.text("task_key")) }, style = MaterialTheme.typography.titleMedium)
            Text(Presentation.value("status", row.text("status")), color = MaterialTheme.colorScheme.primary)
            val current = row.optInt("progress_current")
            val total = row.optInt("progress_total")
            if (total > 0) {
                LinearProgressIndicator(progress = { (current.toFloat() / total).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                Text("已处理 $current / $total", style = MaterialTheme.typography.bodySmall)
            }
            row.text("progress_label").takeIf(String::isNotBlank)?.let { Text(it) }
            row.text("error").takeIf(String::isNotBlank)?.let { Notice(it, true) }
            row.text("started_at").takeIf(String::isNotBlank)?.let { Text("开始时间：$it", style = MaterialTheme.typography.bodySmall) }
            TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "收起任务详情" else "查看任务详情") }
            if (expanded) RecordView(row, vm.client)
        }
    }
}

@Composable fun FollowSources(payload: JSONObject, vm: AppViewModel, modifier: Modifier = Modifier, selectRecord: (JSONObject) -> Unit) {
    val rows = payload.optJSONArray("sources")?.objects().orEmpty()
    LazyColumn(modifier, contentPadding = PaddingValues(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item(key = "follow_sources_header", contentType = "header") { Text("关注来源与分组", style = MaterialTheme.typography.titleMedium) }
        if (rows.isEmpty()) item(key = "empty_sources", contentType = "empty_state") { EmptyState("还没有关注来源", "通过上方添加来源录入来源链接后，可在动态页查看更新。") }
        items(
            items = rows,
            key = { row -> "source_${row.text("id", "url").ifBlank { row.hashCode().toString() }}" },
            contentType = { "source_card" }
        ) { row ->
            OutlinedCard(onClick = { selectRecord(row) }, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(row.text("label", "source_label", "name").ifBlank { "关注来源" }, style = MaterialTheme.typography.titleMedium)
                    Text(row.text("provider_label", "provider"), style = MaterialTheme.typography.bodySmall)
                    Text(if (row.flag("enabled")) "正在关注" else "已暂停关注", color = MaterialTheme.colorScheme.primary)
                    TextButton(onClick = { vm.navigate("/api/follow", mapOf("source" to row.text("id")), section = "follow") }) { Text("查看更新") }
                }
            }
        }
    }
}

@Composable fun PlaylistsContent(payload: JSONObject, vm: AppViewModel, modifier: Modifier = Modifier) {
    val rows = (payload.optJSONArray("playlists") ?: payload.optJSONArray("items") ?: payload.optJSONArray("rows"))?.objects().orEmpty()
    val endpoint = vm.registry.post("/api/playlist") ?: Endpoint("/api/playlist", "POST", "播放列表管理", "library", emptyList())
    var createOpen by remember { mutableStateOf(false) }
    var createName by remember { mutableStateOf("") }
    var renameTarget by remember { mutableStateOf<JSONObject?>(null) }
    var renameText by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<JSONObject?>(null) }

    LazyColumn(modifier, contentPadding = PaddingValues(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item(key = "playlists_toolbar", contentType = "toolbar") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("共 ${rows.size} 个播放列表", style = MaterialTheme.typography.titleMedium)
                Button(onClick = { createName = ""; createOpen = true }) {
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
                onClick = { if (pid.isNotBlank()) vm.navigate("/api/playlist", mapOf("id" to pid), section = "playlists") },
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(titleOf(row), style = MaterialTheme.typography.titleMedium)
                        Text("$count 部作品", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = { renameTarget = row; renameText = titleOf(row) }) {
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
            title = { Text("新建播放列表") },
            text = { OutlinedTextField(createName, { createName = it }, label = { Text("列表名称") }, singleLine = true, modifier = Modifier.fillMaxWidth()) },
            confirmButton = {
                Button(
                    onClick = {
                        val name = createName.trim()
                        if (name.isNotEmpty()) vm.send(endpoint, JSONObject().put("action", "create").put("name", name)) { createOpen = false }
                    },
                    enabled = createName.isNotBlank()
                ) { Text("创建") }
            },
            dismissButton = { TextButton(onClick = { createOpen = false }) { Text("取消") } }
        )
    }
    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("重命名播放列表") },
            text = { OutlinedTextField(renameText, { renameText = it }, label = { Text("新名称") }, singleLine = true, modifier = Modifier.fillMaxWidth()) },
            confirmButton = {
                Button(
                    onClick = {
                        val id = target.idOrNull() ?: return@Button
                        val name = renameText.trim()
                        if (name.isNotEmpty()) vm.send(endpoint, JSONObject().put("action", "rename").put("id", id).put("name", name)) { renameTarget = null }
                    },
                    enabled = renameText.isNotBlank()
                ) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { renameTarget = null }) { Text("取消") } }
        )
    }
    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("删除播放列表") },
            text = { Text("确认删除“${titleOf(target)}”？此操作不会删除列表内的视频文件。") },
            confirmButton = {
                Button(onClick = {
                    val id = target.idOrNull() ?: return@Button
                    vm.send(endpoint, JSONObject().put("action", "delete").put("id", id)) { deleteTarget = null }
                }) { Text("确认删除") }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("取消") } }
        )
    }
}

@Composable fun AddToPlaylistDialog(assetIds: List<Any>, client: PeachClient?, vm: AppViewModel, onClose: () -> Unit) {
    var playlists by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var newName by remember { mutableStateOf("") }
    val endpoint = vm.registry.post("/api/playlist") ?: Endpoint("/api/playlist", "POST", "播放列表管理", "library", emptyList())

    LaunchedEffect(client) {
        if (client == null) { loading = false; return@LaunchedEffect }
        runCatching { client.get("/api/playlists") }
            .onSuccess { res ->
                playlists = (res.optJSONArray("playlists") ?: res.optJSONArray("items") ?: res.optJSONArray("rows"))?.objects().orEmpty()
            }
            .onFailure { error = it.localizedMessage ?: "加载播放列表失败" }
        loading = false
    }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("加入播放列表 · ${assetIds.size} 项") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                error?.let { Notice(it, true) }
                playlists.forEach { row ->
                    val pid = row.idOrNull()
                    if (pid != null) {
                        OutlinedButton(
                            onClick = {
                                vm.send(endpoint, JSONObject().put("action", "add").put("id", pid).put("asset_ids", JSONArray(assetIds))) { onClose() }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(titleOf(row), Modifier.weight(1f))
                            Text("${row.optInt("count", row.optInt("items_count", 0))}", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
                HorizontalDivider(Modifier.padding(vertical = 4.dp))
                OutlinedTextField(newName, { newName = it }, label = { Text("或新建播放列表") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val name = newName.trim()
                    if (name.isNotEmpty()) {
                        vm.send(endpoint, JSONObject().put("action", "create").put("name", name).put("asset_ids", JSONArray(assetIds))) { onClose() }
                    }
                },
                enabled = newName.isNotBlank()
            ) { Text("新建并加入") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("取消") } }
    )
}

@Composable fun DownloadsContent(payload: JSONObject, vm: AppViewModel, modifier: Modifier = Modifier, onNewDownload: () -> Unit) {
    val rows = (payload.optJSONArray("downloads") ?: payload.optJSONArray("items") ?: payload.optJSONArray("rows"))?.objects().orEmpty()
    val cancelEndpoint = vm.registry.post("/api/downloads/cancel") ?: Endpoint("/api/downloads/cancel", "POST", "取消下载", "manage", emptyList())
    val postprocessEndpoint = vm.registry.post("/api/downloads/postprocess") ?: Endpoint("/api/downloads/postprocess", "POST", "重新后处理", "manage", emptyList())

    LazyColumn(modifier, contentPadding = PaddingValues(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item(key = "downloads_toolbar", contentType = "toolbar") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("下载队列 · ${rows.size}", style = MaterialTheme.typography.titleMedium)
                Button(onClick = onNewDownload) {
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
            OutlinedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(row.text("title", "code", "name").ifBlank { "下载任务" }, style = MaterialTheme.typography.titleMedium)
                    val status = row.text("status")
                    if (status.isNotBlank()) Text(Presentation.value("status", status), color = MaterialTheme.colorScheme.primary)
                    val total = row.optDouble("progress_total", 0.0)
                    val current = row.optDouble("progress_current", 0.0)
                    val ratio = when {
                        total > 0 -> (current / total).toFloat().coerceIn(0f, 1f)
                        row.has("progress") -> row.optDouble("progress", 0.0).let { if (it > 1.0) it / 100.0 else it }.toFloat().coerceIn(0f, 1f)
                        else -> null
                    }
                    if (ratio != null) LinearProgressIndicator(progress = { ratio }, modifier = Modifier.fillMaxWidth())
                    row.text("error").takeIf(String::isNotBlank)?.let { Notice(it, true) }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (did != null) {
                            OutlinedButton(onClick = { vm.send(cancelEndpoint, JSONObject().put("id", did)) }) { Text("取消") }
                            OutlinedButton(onClick = { vm.send(postprocessEndpoint, JSONObject().put("id", did)) }) { Text("后处理") }
                        }
                        TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "收起详情" else "查看详情") }
                    }
                    if (expanded) RecordView(row, vm.client)
                }
            }
        }
    }
}
