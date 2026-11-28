package video.peach.android.ui.common

import android.content.Intent
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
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
fun StatusPill(text: String, color: Color, modifier: Modifier = Modifier) {
    Surface(
        color = color.copy(alpha = 0.14f),
        contentColor = color,
        shape = RoundedCornerShape(999.dp),
        modifier = modifier
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

@Composable
fun Notice(text: String, error: Boolean = false, action: String? = null, onClick: () -> Unit = {}) {
    val bg = if (error) MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.72f) else MaterialTheme.colorScheme.surfaceContainerHigh
    val border = if (error) MaterialTheme.colorScheme.error.copy(alpha = 0.35f) else MaterialTheme.colorScheme.outlineVariant
    val tint = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
    Surface(
        color = bg,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(if (error) Icons.Rounded.ErrorOutline else Icons.Rounded.Info, null, Modifier.size(18.dp), tint = tint)
            Spacer(Modifier.width(10.dp))
            Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
            if (action != null) {
                FilledTonalButton(
                    onClick = onClick,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    modifier = Modifier.height(30.dp)
                ) { Text(action, style = MaterialTheme.typography.labelMedium) }
            }
        }
    }
}

@Composable
fun EmptyState(title: String = "这里还没有内容", message: String = "添加媒体或调整筛选后，内容就会出现在这里。", retry: (() -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().padding(36.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.size(72.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.VideoLibrary, null, Modifier.size(34.dp), tint = MaterialTheme.colorScheme.primary)
            }
        }
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        retry?.let { FilledTonalButton(onClick = it, shape = RoundedCornerShape(12.dp)) { Text("重新加载") } }
    }
}

@Composable
fun SkeletonCardGrid(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "skeleton")
    val alpha by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.75f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "skeletonAlpha"
    )
    val ratios = listOf(1.5f, 0.72f, 1.33f, 0.75f, 1.6f, 0.8f)
    LazyVerticalStaggeredGrid(
        columns = StaggeredGridCells.Adaptive(148.dp),
        contentPadding = PaddingValues(14.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalItemSpacing = 14.dp,
        modifier = modifier.fillMaxSize()
    ) {
        items(6) { idx ->
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    Modifier.fillMaxWidth().aspectRatio(ratios[idx % ratios.size])
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = alpha))
                )
                Box(
                    Modifier.fillMaxWidth(0.82f).height(14.dp).clip(RoundedCornerShape(4.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = alpha))
                )
                Box(
                    Modifier.fillMaxWidth(0.45f).height(10.dp).clip(RoundedCornerShape(4.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = alpha * 0.8f))
                )
            }
        }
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

    LaunchedEffect(resetKey) { headerOffsetPx = 0f }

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

    Box(Modifier.fillMaxSize().nestedScroll(nestedScrollConnection)) {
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
            tonalElevation = if (headerOffsetPx < 0f && headerOffsetPx > -headerHeightPx) 2.dp else 0.dp,
            shadowElevation = if (headerOffsetPx < 0f && headerOffsetPx > -headerHeightPx) 3.dp else 0.dp
        ) { header() }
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
    val haptic = LocalHapticFeedback.current
    val path = Artwork.imagePath(item)
    val official = Artwork.official(item)
    var aspect by rememberSaveable(client?.profile?.id, path, item.optJSONObject("poster_box")?.toString()) { mutableFloatStateOf(Artwork.aspect(item)) }
    val cardShape = RoundedCornerShape(14.dp)
    val cardModifier = modifier
        .testTag("media-card-${item.text("id")}")
        .clip(cardShape)
        .let { base -> if (selected == true) base.border(2.dp, MaterialTheme.colorScheme.primary, cardShape) else base }
    Column(
        cardModifier
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick?.let { cb -> { haptic.performHapticFeedback(HapticFeedbackType.LongPress); cb() } }
            )
    ) {
        Box(Modifier.clip(RoundedCornerShape(12.dp))) {
            PeachImage(client, path, item.displayTitle(), Modifier.fillMaxWidth().aspectRatio(aspect), scale = ContentScale.Fit, cover = item.takeIf { official }, onAspect = { aspect = it })
            Box(
                Modifier.fillMaxWidth().fillMaxHeight(0.32f).align(Alignment.BottomCenter)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f))))
            )
            val liked = item.flag("liked")
            val watchLater = item.flag("watch_later")
            val rating = (item.opt("rating") as? Number)?.toInt() ?: (item.opt("user_rating") as? Number)?.toInt() ?: 0
            if (liked || watchLater || rating > 0) {
                Row(Modifier.align(Alignment.TopStart).padding(6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (liked) Surface(color = Color.Black.copy(alpha = 0.6f), shape = CircleShape) {
                        Icon(Icons.Rounded.Favorite, null, Modifier.padding(4.dp).size(12.dp), tint = MaterialTheme.colorScheme.primary)
                    }
                    if (watchLater) Surface(color = Color.Black.copy(alpha = 0.6f), shape = CircleShape) {
                        Icon(Icons.Rounded.Bookmark, null, Modifier.padding(4.dp).size(12.dp), tint = Color.White)
                    }
                    if (rating > 0) Surface(color = Color.Black.copy(alpha = 0.6f), shape = RoundedCornerShape(999.dp)) {
                        Row(Modifier.padding(horizontal = 5.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Star, null, Modifier.size(11.dp), tint = PeachColors.StarGold)
                            Text("$rating", color = Color.White, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
            if (selected != null) {
                Surface(
                    shape = CircleShape,
                    color = if (selected) MaterialTheme.colorScheme.primary else Color.Black.copy(alpha = 0.45f),
                    modifier = Modifier.align(Alignment.TopEnd).padding(8.dp).size(26.dp)
                ) {
                    Icon(
                        if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                        contentDescription = if (selected) "已选中" else "未选中",
                        tint = if (selected) MaterialTheme.colorScheme.onPrimary else Color.White,
                        modifier = Modifier.padding(3.dp)
                    )
                }
            }
            if (item.optDouble("duration", 0.0) > 0) {
                Surface(color = Color.Black.copy(alpha = .72f), shape = RoundedCornerShape(6.dp), modifier = Modifier.align(Alignment.BottomEnd).padding(7.dp)) {
                    Text(formatClock((item.optDouble("duration") * 1000).toLong()), Modifier.padding(horizontal = 6.dp, vertical = 2.dp), color = Color.White, style = MaterialTheme.typography.labelSmall)
                }
            }
            val progress = item.optDouble("leave_ratio", 0.0).toFloat()
            if (progress > 0.02f) {
                Box(Modifier.fillMaxWidth().height(3.dp).align(Alignment.BottomStart).background(Color.White.copy(alpha = 0.28f))) {
                    Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).fillMaxHeight().background(MaterialTheme.colorScheme.primary))
                }
            }
        }
        Text(item.displayTitle(), Modifier.padding(top = 8.dp, start = 4.dp, end = 4.dp), style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        val subtitle = listOf(item.text("code"), item.text("creator", "author", "studio")).filter { it.isNotBlank() }.joinToString(" · ")
        if (subtitle.isNotBlank()) Text(subtitle, Modifier.padding(top = 3.dp, bottom = 8.dp, start = 4.dp, end = 4.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
                    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
                        Column(Modifier.padding(12.dp)) {
                            Row(Modifier.fillMaxWidth().clickable { expanded = !expanded }, verticalAlignment = Alignment.CenterVertically) {
                                Text(Labels.of(key), Modifier.weight(1f), fontWeight = FontWeight.Medium)
                                Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, "展开${Labels.of(key)}")
                            }
                            if (expanded && depth < 6) { Spacer(Modifier.height(8.dp)); RecordView(value, client, depth + 1, onRecord) }
                        }
                    }
                }
                is JSONArray -> if (value.length() > 0) {
                    var expanded by remember(record, key) { mutableStateOf(depth < 1) }
                    Row(Modifier.fillMaxWidth().clickable { expanded = !expanded }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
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
                else -> if (key in setOf("url", "href", "where") && (value.toString().startsWith("http://") || value.toString().startsWith("https://"))) {
                    TextButton(onClick = { open(value.toString()) }) { Text("打开${Labels.of(key)}") }
                } else if (key !in setOf("ok", "has_more") && value.toString().isNotBlank()) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(Labels.of(key), Modifier.widthIn(min = 68.dp, max = 118.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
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
    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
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
