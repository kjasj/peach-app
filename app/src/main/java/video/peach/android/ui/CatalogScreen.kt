package video.peach.android.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import video.peach.android.data.*
import video.peach.android.ui.common.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CatalogScreen(actions: AppActions, state: ScreenState, onPlay: (JSONObject) -> Unit) {
    val payload = state.payload
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var filter by remember { mutableStateOf(false) }
    var search by remember(state.page, state.section, state.query["q"]) { mutableStateOf(state.query["q"].orEmpty()) }
    var chosen by remember { mutableStateOf<Pair<Endpoint, JSONObject?>?>(null) }
    var selectedRecord by remember(state.page) { mutableStateOf<JSONObject?>(null) }
    var gallery by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    val endpoint = actions.registry.get(state.page)
    val pageActions = actions.registry.actions(state.page)

    val rows = remember(payload, state.page) { CatalogPaging.primaryRows(payload, state.page) }
    val pageLayout = ApiRoutes.classifyPage(state.page, state.query)
    val isIndex = pageLayout == PageLayout.INDEX_GRID
    val isScrollable = (pageLayout == PageLayout.CATALOG_GRID || isIndex) && rows.isNotEmpty()
    val supportsBatch = state.page in ApiRoutes.batchSupportedPages
    val batchCandidateIds = remember(rows, supportsBatch) {
        if (!supportsBatch) emptyMap()
        else buildMap {
            rows.forEach { row -> row.idOrNull()?.let { id -> put(id.toString(), id) } }
        }
    }
    var batchMode by remember(state.page, state.section, state.query) { mutableStateOf(false) }
    var selectedIds by remember(state.page, state.section, state.query) { mutableStateOf<Map<String, Any>>(emptyMap()) }
    var addPlaylistIds by remember { mutableStateOf<List<Any>?>(null) }
    var batchDisposeConfirm by remember { mutableStateOf(false) }

    fun runBatch(operation: String) {
        val ids = selectedIds.values.toList()
        val batchEndpoint = actions.registry.post(ApiRoutes.BATCH) ?: return
        if (ids.isEmpty()) return
        actions.sendAction(batchEndpoint, JSONObject().put("ids", JSONArray(ids)).put("operation", operation)) {
            batchMode = false
            selectedIds = emptyMap()
        }
    }

    val headerContent: @Composable () -> Unit = {
        CatalogHeader(
            actions = actions,
            state = state,
            payload = payload,
            endpoint = endpoint,
            pageActions = pageActions,
            search = search,
            onSearchChange = { search = it },
            onFilterClick = { filter = true },
            onActionClick = { chosen = it },
            supportsBatch = supportsBatch && batchCandidateIds.isNotEmpty(),
            batchMode = batchMode,
            selectedCount = selectedIds.size,
            allSelected = batchCandidateIds.isNotEmpty() && selectedIds.size == batchCandidateIds.size,
            onToggleBatch = {
                val entering = !batchMode
                batchMode = entering
                selectedIds = emptyMap()
                if (entering) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            },
            onSelectAllToggle = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                selectedIds = if (selectedIds.size == batchCandidateIds.size) emptyMap() else batchCandidateIds
            },
            onBatchAction = { op ->
                when (op) {
                    "dispose" -> batchDisposeConfirm = true
                    "playlist" -> addPlaylistIds = selectedIds.values.toList()
                    else -> runBatch(op)
                }
            }
        )
    }

    when {
        payload == null && state.busy -> Column(Modifier.fillMaxSize()) {
            headerContent()
            SkeletonCardGrid(Modifier.weight(1f))
        }
        payload == null && !state.busy -> Column(Modifier.fillMaxSize()) {
            headerContent()
            EmptyState(retry = actions::refreshPage)
        }
        payload != null && pageLayout == PageLayout.TASKS -> Column(Modifier.fillMaxSize()) {
            headerContent()
            TasksContent(payload, actions, Modifier.weight(1f))
        }
        payload != null && pageLayout == PageLayout.PLAYLISTS -> Column(Modifier.fillMaxSize()) {
            headerContent()
            PlaylistsContent(payload, actions, Modifier.weight(1f))
        }
        payload != null && pageLayout == PageLayout.DOWNLOADS -> Column(Modifier.fillMaxSize()) {
            headerContent()
            DownloadsContent(payload, actions, Modifier.weight(1f)) {
                actions.registry.post(ApiRoutes.DOWNLOADS)?.let { chosen = it to null }
            }
        }
        payload != null && pageLayout == PageLayout.FOLLOW_SOURCES -> Column(Modifier.fillMaxSize()) {
            headerContent()
            FollowSources(payload, actions, Modifier.weight(1f)) { selectedRecord = it }
        }
        isScrollable -> {
            val resetKey = listOf(state.page, state.section, state.query, state.error != null)
            PullToRefreshBox(
                isRefreshing = state.busy && payload != null,
                onRefresh = actions::refreshPage,
                modifier = Modifier.fillMaxSize()
            ) {
                CollapsibleHeaderBox(resetKey = resetKey, header = headerContent) { topPadding, resetHeader ->
                    val grid = rememberLazyStaggeredGridState()
                    LaunchedEffect(grid.canScrollForward, grid.canScrollBackward) {
                        if (!grid.canScrollForward && !grid.canScrollBackward) resetHeader()
                    }
                    val nearEnd by remember(grid, rows.size) { derivedStateOf { (grid.layoutInfo.visibleItemsInfo.maxOfOrNull { it.index } ?: -1) >= rows.size - 8 } }
                    LaunchedEffect(nearEnd, state.nextOffset, state.busy, state.moreError, state.stale) {
                        if (nearEnd && !state.busy && state.moreError == null && !state.stale) actions.loadNext()
                    }
                    val showScrollTop by remember(grid) { derivedStateOf { grid.firstVisibleItemIndex > 6 } }
                    Box(Modifier.fillMaxSize()) {
                        LazyVerticalStaggeredGrid(
                            state = grid,
                            columns = StaggeredGridCells.Adaptive(if (state.wall) 128.dp else 148.dp),
                            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = topPadding, bottom = 24.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalItemSpacing = 12.dp,
                            modifier = Modifier.fillMaxSize().testTag("catalog-grid")
                        ) {
                            items(
                                items = rows,
                                key = { row -> CatalogPaging.itemKey(row, isIndex) },
                                contentType = { if (isIndex) "index_card" else "media_card" }
                            ) { row ->
                                if (isIndex) {
                                    IndexCard(row, if (state.page == ApiRoutes.FOLLOW_AUTHORS) "creators" else state.query["kind"].orEmpty(), actions)
                                } else {
                                    val rowId = row.idOrNull()
                                    val selectedFlag = if (batchMode && rowId != null) selectedIds.containsKey(rowId.toString()) else null
                                    MediaCard(
                                        item = row,
                                        client = actions.client,
                                        selected = selectedFlag,
                                        onLongClick = { selectedRecord = row },
                                        onClick = {
                                            when {
                                                batchMode && rowId != null -> {
                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    val key = rowId.toString()
                                                    selectedIds = if (key in selectedIds) selectedIds - key else selectedIds + (key to rowId)
                                                }
                                                state.page == ApiRoutes.FOLLOW || row.optBoolean("_follow") -> selectedRecord = JSONObject(row.toString()).put("_follow", true)
                                                row.has("location") && row.has("id") -> actions.openItem(row)
                                                else -> selectedRecord = row
                                            }
                                        }
                                    )
                                }
                            }
                            item(span = StaggeredGridItemSpan.FullLine, key = "catalog_paging_footer", contentType = "paging_footer") {
                                PagingFooter(state, actions)
                            }
                        }
                        AnimatedVisibility(
                            visible = showScrollTop,
                            enter = fadeIn() + scaleIn(),
                            exit = fadeOut() + scaleOut(),
                            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp)
                        ) {
                            SmallFloatingActionButton(
                                onClick = {
                                    scope.launch {
                                        grid.animateScrollToItem(0)
                                        resetHeader()
                                    }
                                },
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                            ) {
                                Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "回到顶部")
                            }
                        }
                    }
                }
            }
        }
        else -> {
            val resetKey = listOf(state.page, state.section, state.query, state.error != null)
            PullToRefreshBox(
                isRefreshing = state.busy && payload != null,
                onRefresh = actions::refreshPage,
                modifier = Modifier.fillMaxSize()
            ) {
                CollapsibleHeaderBox(resetKey = resetKey, header = headerContent) { topPadding, resetHeader ->
                    val listState = rememberLazyListState()
                    LaunchedEffect(listState.canScrollForward, listState.canScrollBackward) {
                        if (!listState.canScrollForward && !listState.canScrollBackward) resetHeader()
                    }
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = topPadding, bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (state.page == ApiRoutes.FOLLOW) item(key = "empty_follow", contentType = "empty_state") {
                            EmptyState("暂无关注动态", "可切换到“来源与分组”检查关注来源，或添加来源后检查更新。")
                        } else if (payload != null) item(key = "record_view", contentType = "record_view") {
                            RecordView(payload, actions.client, onRecord = { selectedRecord = it })
                        }
                        if (payload != null && payload.length() <= 1) item(key = "empty_filter", contentType = "empty_state") {
                            EmptyState(message = "当前筛选没有匹配的内容。")
                        }
                        if (state.nextOffset != null) item(key = "paging_footer", contentType = "paging_footer") {
                            PagingFooter(state, actions)
                        }
                    }
                }
            }
        }
    }

    if (filter && endpoint != null) {
        val filterFields = remember(endpoint) { actions.registry.filterFields(endpoint) }
        FilterDialog(endpoint, filterFields, state.query, actions.client, { filter = false }, loadFacets = actions::loadFilterFacets) {
            filter = false
            actions.applyQuery(it)
        }
    }
    chosen?.let { (action, seed) ->
        val formSeed = remember(action, seed) { actions.actionSeed(action, seed) }
        ActionDialog(action, formSeed, state.writing, state.error, { chosen = null }, actions.registry.credentialGuides) { body ->
            actions.sendAction(action, body) { chosen = null }
        }
    }
    selectedRecord?.let { record ->
        RecordSheet(
            record = record,
            client = actions.client,
            actions = pageActions,
            onClose = { selectedRecord = null },
            onAction = { action -> selectedRecord = null; chosen = action to record },
            onPlay = { selected ->
                selectedRecord = null
                if (selected.text("media_kind") == "image") gallery = galleryImages(selected)
                else if (selected.optBoolean("_follow")) onPlay(selected)
                else actions.openItem(selected)
            },
            onAddPlaylist = { assetId -> selectedRecord = null; addPlaylistIds = listOf(assetId) }
        )
    }
    addPlaylistIds?.let { ids ->
        AddToPlaylistDialog(ids, actions.client, actions) {
            addPlaylistIds = null; batchMode = false; selectedIds = emptyMap()
        }
    }
    if (batchDisposeConfirm) {
        AlertDialog(
            onDismissRequest = { batchDisposeConfirm = false },
            title = { Text("确认批量弃置") },
            text = { Text("确定要将已选的 ${selectedIds.size} 部作品移入弃置吗？") },
            confirmButton = {
                TextButton(onClick = { batchDisposeConfirm = false; runBatch("dispose") }) {
                    Text("确认弃置", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { batchDisposeConfirm = false }) { Text("取消") } }
        )
    }
    if (gallery.isNotEmpty()) Gallery(gallery, actions.client) { gallery = emptyList() }
}

@Composable
private fun PagingFooter(state: ScreenState, actions: AppActions) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (state.moreError != null) {
            Text(state.moreError!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        when {
            state.busy -> CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.5.dp)
            state.nextOffset != null -> FilledTonalButton(
                onClick = actions::loadNext,
                enabled = !state.stale,
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(if (state.moreError != null) "重试加载" else "加载更多")
            }
            else -> Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                HorizontalDivider(Modifier.weight(1f), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                Text("已全部加载", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                HorizontalDivider(Modifier.weight(1f), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            }
        }
    }
}

@Composable
private fun IndexCard(row: JSONObject, index: String, actions: AppActions) {
    val kind = AppNavigation.entityKind(index)
    val name = row.text("k", "canonical_name", "name")
    OutlinedCard(
        onClick = {
            if (index == "creators") actions.openRoute(ApiRoutes.FOLLOW, mapOf("author" to row.text("key")), section = "follow")
            else actions.openRoute(ApiRoutes.ITEMS, mapOf(kind to name), section = index)
        },
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
    ) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (index != "tags") {
                val image = row.text("entity_id").takeIf { row.flag("has_image") }?.let { "${ApiRoutes.ENTITY_IMAGE}?kind=$kind&id=$it" }
                    ?: row.text("rep").takeIf { it.isNotBlank() }?.let { "${ApiRoutes.THUMB}?id=$it" }
                if (image != null) {
                    PeachImage(
                        actions.client,
                        image,
                        name,
                        Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(10.dp))
                    )
                }
            }
            Text(name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            StatusPill(
                text = "${row.optInt("n")} " + if (index == "creators") "项更新" else "部作品",
                color = MaterialTheme.colorScheme.primary
            )
            FilledTonalButton(
                onClick = {
                    val query = mapOf("kind" to kind, "name" to name) + row.text("entity_id").takeIf { it.isNotBlank() }?.let { mapOf("id" to it) }.orEmpty()
                    actions.openRoute(ApiRoutes.ENTITY, query, section = index)
                },
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                modifier = Modifier.fillMaxWidth().height(34.dp)
            ) {
                Text("查看资料", style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}
