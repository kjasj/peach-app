package video.peach.android.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import video.peach.android.data.*
import video.peach.android.ui.common.Notice

@Composable
internal fun CatalogHeader(
    actions: AppActions,
    state: ScreenState,
    payload: JSONObject?,
    endpoint: Endpoint?,
    pageActions: List<Endpoint>,
    search: String,
    onSearchChange: (String) -> Unit,
    onFilterClick: () -> Unit,
    onActionClick: (Pair<Endpoint, JSONObject?>) -> Unit,
    modifier: Modifier = Modifier,
    supportsBatch: Boolean = false,
    batchMode: Boolean = false,
    selectedCount: Int = 0,
    allSelected: Boolean = false,
    onToggleBatch: () -> Unit = {},
    onSelectAllToggle: () -> Unit = {},
    onBatchAction: (String) -> Unit = {}
) {
    val activeSearch = state.query["q"].orEmpty()
    var searchExpanded by remember(state.page, state.section) { mutableStateOf(search.isNotEmpty()) }
    val hasActiveFilter = state.query.keys.any { it !in listOf("offset", "limit", "q") }
    val focusRequester = remember { FocusRequester() }

    Column(modifier.fillMaxWidth()) {
        AnimatedContent(
            targetState = searchExpanded,
            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
            label = "header_search_transition"
        ) { expanded ->
            if (expanded) {
                LaunchedEffect(searchExpanded) {
                    if (searchExpanded) runCatching { focusRequester.requestFocus() }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.weight(1f).height(36.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Search, contentDescription = "搜索", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            BasicTextField(
                                value = search,
                                onValueChange = onSearchChange,
                                singleLine = true,
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                                modifier = Modifier.weight(1f).focusRequester(focusRequester),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(onSearch = {
                                    actions.applyQuery(state.query + ("q" to search) + ("offset" to "0"))
                                }),
                                decorationBox = { innerTextField ->
                                    if (search.isEmpty()) {
                                        Text("搜索${endpoint?.title ?: "馆藏"}…", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    innerTextField()
                                }
                            )
                            if (search.isNotEmpty()) {
                                IconButton(
                                    onClick = {
                                        onSearchChange("")
                                        if (activeSearch.isNotEmpty()) {
                                            actions.applyQuery(state.query - "q" + ("offset" to "0"))
                                        }
                                    },
                                    modifier = Modifier.size(24.dp)
                                ) { Icon(Icons.Rounded.Close, "清除", modifier = Modifier.size(16.dp)) }
                            }
                        }
                    }
                    IconButton(
                        onClick = { searchExpanded = false; onSearchChange(activeSearch) },
                        modifier = Modifier.size(36.dp)
                    ) { Icon(Icons.Rounded.Close, "收起搜索", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        val title = if (state.page in listOf(ApiRoutes.INDEX, ApiRoutes.ITEMS)) AppNavigation.title(state.section) ?: endpoint?.title else endpoint?.title
                        Text(
                            text = title ?: "馆藏",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        payload?.takeIf { (it.has("items") || it.has("groups") || it.has("rows")) && state.query["summary"] != "1" }?.let {
                            val total = (it.opt("total") as? Number)?.toInt()
                            Text(
                                text = if (total != null) "已显示 ${state.loadedCount} / $total" else "已显示 ${state.loadedCount}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    IconButton(onClick = { searchExpanded = true }, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Rounded.Search, "展开搜索", tint = if (activeSearch.isNotEmpty()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = onFilterClick, modifier = Modifier.size(36.dp)) {
                        BadgedBox(
                            badge = {
                                if (hasActiveFilter) {
                                    Badge(
                                        containerColor = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(7.dp)
                                    )
                                }
                            }
                        ) {
                            Icon(Icons.Rounded.Tune, "筛选与排序", tint = if (hasActiveFilter) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (supportsBatch) {
                        IconButton(onClick = onToggleBatch, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Rounded.Checklist, if (batchMode) "退出多选" else "批量管理", tint = if (batchMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (state.page == ApiRoutes.ITEMS) {
                        IconButton(onClick = actions::toggleWall, modifier = Modifier.size(36.dp)) {
                            Icon(if (state.wall) Icons.AutoMirrored.Rounded.ViewList else Icons.Rounded.ViewModule, "切换封面墙", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    IconButton(onClick = actions::refreshPage, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Rounded.Refresh, "刷新", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = batchMode,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            BatchActionBar(
                selectedCount = selectedCount,
                allSelected = allSelected,
                writing = state.writing,
                onSelectAllToggle = onSelectAllToggle,
                onBatchAction = onBatchAction,
                onClose = onToggleBatch
            )
        }

        val subTabs = ApiRoutes.sectionSubTabs(state.section)
        if (subTabs.isNotEmpty() || hasActiveFilter) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(subTabs, key = { it.label }, contentType = { "sub_chip" }) { tab ->
                    FilterChip(
                        selected = ApiRoutes.isSubTabSelected(tab, state.section, state.page, state.query),
                        onClick = {
                            if (tab.isSectionSelect) actions.selectSection(tab.section)
                            else actions.openRoute(tab.path, tab.query, section = tab.section)
                        },
                        label = { Text(tab.label, style = MaterialTheme.typography.labelMedium) },
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.height(30.dp)
                    )
                }
                if (hasActiveFilter) {
                    item(key = "clear_filter_chip", contentType = "clear_filter") {
                        AssistChip(
                            onClick = { actions.applyQuery(emptyMap()) },
                            label = { Text("清除筛选", style = MaterialTheme.typography.labelMedium) },
                            leadingIcon = { Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(14.dp)) },
                            shape = RoundedCornerShape(8.dp),
                            colors = AssistChipDefaults.assistChipColors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                                labelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                leadingIconContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                            ),
                            border = null,
                            modifier = Modifier.height(30.dp)
                        )
                    }
                }
            }
        }

        if (pageActions.isNotEmpty() && state.page != ApiRoutes.ITEMS) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(pageActions, key = { it.path }, contentType = { "action_chip" }) { action ->
                    AssistChip(
                        onClick = { onActionClick(action to payload) },
                        label = { Text(action.title, style = MaterialTheme.typography.labelSmall) },
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.height(28.dp)
                    )
                }
            }
        }

        if (state.error != null) Box(Modifier.padding(horizontal = 14.dp, vertical = 4.dp)) { Notice(state.error!!, true, "重试", actions::refreshPage) }
        if (state.stale) Box(Modifier.padding(horizontal = 14.dp)) { Notice("当前显示上次缓存，操作前请恢复服务器连接。") }
        if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp))
    }
}

@Composable
private fun BatchActionBar(
    selectedCount: Int,
    allSelected: Boolean,
    writing: Boolean,
    onSelectAllToggle: () -> Unit,
    onBatchAction: (String) -> Unit,
    onClose: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                "已选 $selectedCount 项",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onSelectAllToggle, contentPadding = PaddingValues(horizontal = 8.dp)) {
                Text(if (allSelected) "全不选" else "全选", style = MaterialTheme.typography.labelMedium)
            }
            val batchEnabled = selectedCount > 0 && !writing
            IconButton(onClick = { onBatchAction("like") }, enabled = batchEnabled, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Rounded.Favorite, "批量喜欢", modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = { onBatchAction("seen") }, enabled = batchEnabled, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Rounded.CheckCircle, "批量看过", modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = { onBatchAction("later") }, enabled = batchEnabled, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Rounded.BookmarkBorder, "批量稍后看", modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = { onBatchAction("playlist") }, enabled = batchEnabled, modifier = Modifier.size(32.dp)) {
                Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, "加入播放列表", modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = { onBatchAction("dispose") }, enabled = batchEnabled, modifier = Modifier.size(32.dp)) {
                Icon(
                    Icons.Rounded.DeleteOutline,
                    "批量弃置",
                    tint = if (batchEnabled) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f),
                    modifier = Modifier.size(18.dp)
                )
            }
            IconButton(onClick = onClose, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Rounded.Close, "关闭多选", modifier = Modifier.size(18.dp))
            }
        }
    }
}
