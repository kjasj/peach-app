package video.peach.android.ui.common

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import org.json.JSONArray
import org.json.JSONObject
import video.peach.android.data.*

@Composable
fun Notice(text: String, error: Boolean = false, action: String? = null, onClick: () -> Unit = {}) {
    Surface(
        color = if (error) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(if (error) Icons.Rounded.Info else Icons.Rounded.CloudOff, null, Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
            if (action != null) TextButton(onClick = onClick) { Text(action) }
        }
    }
}

@Composable
fun EmptyState(title: String = "这里还没有内容", message: String = "添加媒体或调整筛选后，内容就会出现在这里。", retry: (() -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().padding(36.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(Icons.Rounded.VideoLibrary, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.outline)
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        retry?.let { OutlinedButton(onClick = it) { Text("重新加载") } }
    }
}

@Composable
fun CollapsibleHeaderBox(
    resetKey: Any?,
    header: @Composable () -> Unit,
    content: @Composable (topPadding: Dp, onResetHeader: () -> Unit) -> Unit
) {
    val density = LocalDensity.current
    var headerHeightPx by remember { mutableFloatStateOf(with(density) { 72.dp.toPx() }) }
    var headerOffsetPx by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(resetKey) {
        headerOffsetPx = 0f
    }

    val nestedScrollConnection = remember(headerHeightPx) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                val delta = available.y
                if (delta < 0f) {
                    headerOffsetPx = (headerOffsetPx + delta).coerceIn(-headerHeightPx, 0f)
                    return Offset.Zero
                }
                val prev = headerOffsetPx
                val newOffset = (headerOffsetPx + delta).coerceIn(-headerHeightPx, 0f)
                headerOffsetPx = newOffset
                return Offset(0f, newOffset - prev)
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(nestedScrollConnection)
    ) {
        content(with(density) { headerHeightPx.toDp() } + 6.dp) { headerOffsetPx = 0f }

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .onSizeChanged {
                    if (it.height > 0) {
                        headerHeightPx = it.height.toFloat()
                        headerOffsetPx = headerOffsetPx.coerceIn(-headerHeightPx, 0f)
                    }
                }
                .graphicsLayer { translationY = headerOffsetPx },
            color = MaterialTheme.colorScheme.background,
            tonalElevation = if (headerOffsetPx < 0f && headerOffsetPx > -headerHeightPx) 3.dp else 0.dp,
            shadowElevation = if (headerOffsetPx < 0f && headerOffsetPx > -headerHeightPx) 3.dp else 0.dp
        ) {
            header()
        }
    }
}

@Composable
fun MediaCard(
    item: JSONObject,
    client: PeachClient?,
    modifier: Modifier = Modifier,
    selected: Boolean? = null,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    val path = Artwork.imagePath(item)
    val official = Artwork.official(item)
    var aspect by rememberSaveable(client?.profile?.id, path, item.optJSONObject("poster_box")?.toString()) { mutableFloatStateOf(Artwork.aspect(item)) }
    Column(modifier.testTag("media-card-${item.text("id")}").clip(RoundedCornerShape(14.dp)).combinedClickable(onClick = onClick, onLongClick = onLongClick)) {
        Box {
            PeachImage(client, path, item.displayTitle(), Modifier.fillMaxWidth().aspectRatio(aspect).clip(RoundedCornerShape(12.dp)), scale = ContentScale.Fit, cover = item.takeIf { official }, onAspect = { aspect = it })
            if (selected != null) {
                Surface(
                    shape = CircleShape,
                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface.copy(alpha = 0.78f),
                    modifier = Modifier.align(Alignment.TopEnd).padding(8.dp).size(26.dp)
                ) {
                    Icon(
                        if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                        contentDescription = if (selected) "已选中" else "未选中",
                        tint = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(3.dp)
                    )
                }
            }
            if (item.optDouble("duration", 0.0) > 0) {
                Surface(color = Color.Black.copy(alpha = .7f), shape = RoundedCornerShape(5.dp), modifier = Modifier.align(Alignment.BottomEnd).padding(7.dp)) {
                    Text(formatClock((item.optDouble("duration") * 1000).toLong()), Modifier.padding(horizontal = 5.dp, vertical = 2.dp), color = Color.White, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        Text(item.displayTitle(), Modifier.padding(top = 9.dp, start = 2.dp, end = 2.dp), style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        val subtitle = listOf(item.text("code"), item.text("creator", "author", "studio")).filter { it.isNotBlank() }.joinToString(" · ")
        if (subtitle.isNotBlank()) Text(subtitle, Modifier.padding(top = 4.dp, bottom = 10.dp, start = 2.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** JSON 契约转换成原生信息行，敏感字段不在只读概览中回显。 */
@Composable
fun RecordView(record: JSONObject, client: PeachClient?, depth: Int = 0, onRecord: ((JSONObject) -> Unit)? = null) {
    val context = LocalContext.current
    fun open(value: String) {
        val uri = value.toUri()
        if (uri.scheme in listOf("http", "https")) runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
    }
    val entries = record.values().filter { !it.first.startsWith("_") && it.first !in Presentation.hidden && Labels.known(it.first) && it.second != JSONObject.NULL }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        entries.forEach { (key, value) ->
            when (value) {
                is JSONObject -> {
                    var expanded by remember(record, key) { mutableStateOf(depth == 0 && key in listOf("summary", "counts", "stats")) }
                    Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                        Column(Modifier.padding(12.dp)) {
                            Row(Modifier.fillMaxWidth().clickable { expanded = !expanded }, verticalAlignment = Alignment.CenterVertically) {
                                Text(Labels.of(key), Modifier.weight(1f), fontWeight = FontWeight.Medium)
                                Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, "展开${Labels.of(key)}")
                            }
                            if (expanded && depth < 6) { Spacer(Modifier.height(8.dp)); RecordView(value, client, depth + 1, onRecord) }
                        }
                    }
                }
                is JSONArray -> {
                    if (value.length() > 0) {
                        var expanded by remember(record, key) { mutableStateOf(depth < 1) }
                        Row(Modifier.fillMaxWidth().clickable { expanded = !expanded }.padding(vertical = 6.dp)) {
                            Text("${Labels.of(key)} · ${value.length()}", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                            Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, "展开${Labels.of(key)}")
                        }
                        if (expanded) for (index in 0 until value.length()) {
                            val child = value.get(index)
                            if (child is JSONObject) RecordCard(child, client, onRecord)
                            else if (child.toString().startsWith("https://") || child.toString().startsWith("http://")) TextButton(onClick = { open(child.toString()) }) { Text("打开来源链接 ${index + 1}") }
                            else Text(child.toString(), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                else -> if (key in setOf("url", "href", "where") && (value.toString().startsWith("http://") || value.toString().startsWith("https://"))) {
                    TextButton(onClick = { open(value.toString()) }) { Text("打开${Labels.of(key)}") }
                } else if (key !in setOf("ok", "has_more") && value.toString().isNotBlank()) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(Labels.of(key), Modifier.widthIn(min = 64.dp, max = 116.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                        Text(Presentation.value(key, value), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@Composable
fun RecordCard(record: JSONObject, client: PeachClient?, onClick: ((JSONObject) -> Unit)? = null) {
    var expanded by remember(record) { mutableStateOf(false) }
    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxWidth().padding(14.dp)) {
            Row(Modifier.fillMaxWidth().clickable { if (onClick != null && record.text("id").isNotBlank()) onClick(record) else expanded = !expanded }, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(record.text("task_label").ifBlank { record.displayTitle().takeUnless { it == "未命名" } ?: record.text("message").ifBlank { "记录" } }, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    val subtitle = listOf(Presentation.value("status", record.text("status")), record.text("provider_label", "message", "note")).filter { it.isNotBlank() }.joinToString(" · ")
                    if (subtitle.isNotBlank()) Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, maxLines = 2)
                }
                IconButton(onClick = { expanded = !expanded }) { Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, "详细信息") }
            }
            if (expanded) { Spacer(Modifier.height(12.dp)); RecordView(record, client, 2, onClick) }
        }
    }
}
