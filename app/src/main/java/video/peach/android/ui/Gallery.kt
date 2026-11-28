package video.peach.android.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch
import org.json.JSONObject
import video.peach.android.data.*
import video.peach.android.ui.common.*

fun galleryImages(record: JSONObject): List<Pair<String, String>> {
    val images = mutableListOf<Pair<String, String>>()
    val media = record.optJSONArray("media_items") ?: record.optJSONArray("media")
    media?.objects()?.forEachIndexed { index, item ->
        if (item.text("media_kind", "kind", "type").contains("image")) images.add((item.text("src", "url").takeIf { it.startsWith("/") } ?: "/follow-image?id=${record.text("id")}&media=${item.optInt("index", index)}") to item.text("name", "label"))
    }
    for (key in listOf("sample_images", "images", "photos")) {
        val array = record.optJSONArray(key) ?: continue
        for (index in 0 until array.length()) {
            val item = array.get(index)
            val path = when (item) { is JSONObject -> item.text("src", "url", "image", "thumb"); is String -> item; else -> "" }
            if (path.startsWith("/") || path.startsWith("http")) images.add(path to "图片 ${index + 1}")
        }
    }
    if (images.isEmpty() && record.text("media_kind") == "image") images.add("${ApiRoutes.FOLLOW_IMAGE}?id=${record.text("id")}" to record.displayTitle())
    return images.distinctBy { it.first }
}

@Composable fun Gallery(images: List<Pair<String, String>>, client: PeachClient?, onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val pager = rememberPagerState(pageCount = { images.size })
        val scope = rememberCoroutineScope()
        val zoomAnim = remember { Animatable(1f) }
        val dxAnim = remember { Animatable(0f) }
        val dyAnim = remember { Animatable(0f) }

        LaunchedEffect(pager.currentPage) {
            zoomAnim.snapTo(1f)
            dxAnim.snapTo(0f)
            dyAnim.snapTo(0f)
        }

        fun resetZoom(animate: Boolean = true) {
            scope.launch {
                if (animate) {
                    launch { zoomAnim.animateTo(1f, tween(220)) }
                    launch { dxAnim.animateTo(0f, tween(220)) }
                    launch { dyAnim.animateTo(0f, tween(220)) }
                } else {
                    zoomAnim.snapTo(1f)
                    dxAnim.snapTo(0f)
                    dyAnim.snapTo(0f)
                }
            }
        }

        Box(Modifier.fillMaxSize().background(Color.Black)) {
            HorizontalPager(
                state = pager,
                userScrollEnabled = zoomAnim.value <= 1.05f,
                modifier = Modifier.fillMaxSize()
            ) { index ->
                val isCurrent = index == pager.currentPage
                val pageZoom = if (isCurrent) zoomAnim.value else 1f
                val pageDx = if (isCurrent) dxAnim.value else 0f
                val pageDy = if (isCurrent) dyAnim.value else 0f

                PeachImage(
                    client = client,
                    path = images[index].first,
                    description = images[index].second,
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(index) {
                            detectTapGestures(
                                onDoubleTap = { tapOffset ->
                                    if (zoomAnim.value > 1.05f) {
                                        resetZoom(animate = true)
                                    } else {
                                        val targetZoom = 2.5f
                                        val maxDx = size.width * (targetZoom - 1f) / 2f
                                        val maxDy = size.height * (targetZoom - 1f) / 2f
                                        val targetDx = ((size.width / 2f - tapOffset.x) * (targetZoom - 1f)).coerceIn(-maxDx, maxDx)
                                        val targetDy = ((size.height / 2f - tapOffset.y) * (targetZoom - 1f)).coerceIn(-maxDy, maxDy)
                                        scope.launch {
                                            launch { zoomAnim.animateTo(targetZoom, tween(240)) }
                                            launch { dxAnim.animateTo(targetDx, tween(240)) }
                                            launch { dyAnim.animateTo(targetDy, tween(240)) }
                                        }
                                    }
                                }
                            )
                        }
                        .pointerInput(index) {
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false)
                                do {
                                    val event = awaitPointerEvent()
                                    if (event.changes.none { it.isConsumed }) {
                                        val zoomChange = event.calculateZoom()
                                        val panChange = event.calculatePan()
                                        val multiTouch = event.changes.count { it.pressed } > 1
                                        if (multiTouch || zoomAnim.value > 1.05f || zoomChange != 1f) {
                                            val nextZoom = (zoomAnim.value * zoomChange).coerceIn(1f, 5f)
                                            val maxDx = size.width * (nextZoom - 1f) / 2f
                                            val maxDy = size.height * (nextZoom - 1f) / 2f
                                            val nextDx = if (nextZoom > 1f) (dxAnim.value + panChange.x).coerceIn(-maxDx, maxDx) else 0f
                                            val nextDy = if (nextZoom > 1f) (dyAnim.value + panChange.y).coerceIn(-maxDy, maxDy) else 0f
                                            scope.launch {
                                                zoomAnim.snapTo(nextZoom)
                                                dxAnim.snapTo(nextDx)
                                                dyAnim.snapTo(nextDy)
                                            }
                                            if (panChange != Offset.Zero || zoomChange != 1f) {
                                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                                            }
                                        }
                                    }
                                } while (event.changes.any { it.pressed })
                            }
                        }
                        .graphicsLayer(
                            scaleX = pageZoom,
                            scaleY = pageZoom,
                            translationX = pageDx,
                            translationY = pageDy
                        ),
                    scale = ContentScale.Fit
                )
            }
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.72f), Color.Transparent)))
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    color = Color.White.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(999.dp)
                ) {
                    val total = images.size
                    val current = if (total > 0) pager.currentPage + 1 else 0
                    Text(
                        text = "$current / $total",
                        color = Color.White,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
                val caption = images.getOrNull(pager.currentPage)?.second.orEmpty()
                Text(
                    text = caption,
                    color = Color.White.copy(alpha = 0.9f),
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (zoomAnim.value > 1.05f) {
                    IconButton(onClick = { resetZoom(animate = true) }) {
                        Icon(Icons.Rounded.RestartAlt, "重置缩放", tint = Color.White)
                    }
                }
                IconButton(onClick = onClose) {
                    Icon(Icons.Rounded.Close, "关闭图片集", tint = Color.White)
                }
            }
        }
    }
}
