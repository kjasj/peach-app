package video.peach.android.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import org.json.JSONObject
import video.peach.android.data.ApiRoutes
import video.peach.android.data.PeachClient
import video.peach.android.data.urlEncodeComponent
import video.peach.android.ui.common.LocalPeachImages
import video.peach.android.ui.common.StatusPill
import kotlin.math.min

private data class CropBox(val x0: Int, val y0: Int, val x1: Int, val y1: Int) {
    val pixelWidth: Int get() = (x1 - x0).coerceAtLeast(0)
    val pixelHeight: Int get() = (y1 - y0).coerceAtLeast(0)
}

private fun computeCropBox(a: Offset, b: Offset, canvas: Size, width: Int, height: Int): CropBox? {
    if (canvas.width <= 0f || canvas.height <= 0f) return null
    val scale = min(canvas.width / width, canvas.height / height)
    if (scale <= 0f) return null
    val left = (canvas.width - width * scale) / 2f
    val top = (canvas.height - height * scale) / 2f
    fun x(value: Float) = ((value - left) / scale).toInt().coerceIn(0, width)
    fun y(value: Float) = ((value - top) / scale).toInt().coerceIn(0, height)
    return CropBox(
        x0 = minOf(x(a.x), x(b.x)),
        y0 = minOf(y(a.y), y(b.y)),
        x1 = maxOf(x(a.x), x(b.x)),
        y1 = maxOf(y(a.y), y(b.y))
    )
}

@Composable fun CoverCrop(client: PeachClient, code: String, onClose: () -> Unit) {
    var width by remember { mutableIntStateOf(1) }
    var height by remember { mutableIntStateOf(1) }
    var start by remember { mutableStateOf<Offset?>(null) }
    var end by remember { mutableStateOf<Offset?>(null) }
    var canvas by remember { mutableStateOf(Size.Zero) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val loader = LocalPeachImages.current ?: return
    val brandColor = MaterialTheme.colorScheme.primary

    fun save(reset: Boolean) {
        if (busy) return
        val body = JSONObject().put("code", code)
        if (reset) {
            body.put("box", JSONObject.NULL)
        } else {
            val a = start ?: return
            val b = end ?: return
            val box = computeCropBox(a, b, canvas, width, height) ?: return
            body.put("box", JSONObject().put("x0", box.x0).put("x1", box.x1).put("y0", box.y0).put("y1", box.y1))
        }
        busy = true
        scope.launch {
            runCatching { client.post(ApiRoutes.COVER_CROP, body) }.onSuccess { onClose() }.onFailure { error = it.localizedMessage }
            busy = false
        }
    }

    AlertDialog(
        onDismissRequest = { if (!busy) onClose() },
        title = { Text("封面取景 · $code") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("在封面上拖动框选正封区域。原始图片保持不变。", style = MaterialTheme.typography.bodySmall)
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth().height(280.dp)
                ) {
                    Box(Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp))) {
                        AsyncImage(
                            model = client.resolve("${ApiRoutes.COVER}?code=" + urlEncodeComponent(code)),
                            imageLoader = loader,
                            contentDescription = "原始封面",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize(),
                            onSuccess = { result ->
                                width = result.result.drawable.intrinsicWidth.coerceAtLeast(1)
                                height = result.result.drawable.intrinsicHeight.coerceAtLeast(1)
                            }
                        )
                        Canvas(
                            Modifier.fillMaxSize().pointerInput(Unit) {
                                detectDragGestures(
                                    onDragStart = { offset ->
                                        val clamped = Offset(
                                            offset.x.coerceIn(0f, size.width.toFloat()),
                                            offset.y.coerceIn(0f, size.height.toFloat())
                                        )
                                        start = clamped
                                        end = clamped
                                    },
                                    onDrag = { change, _ ->
                                        end = Offset(
                                            change.position.x.coerceIn(0f, size.width.toFloat()),
                                            change.position.y.coerceIn(0f, size.height.toFloat())
                                        )
                                        change.consume()
                                    }
                                )
                            }
                        ) {
                            canvas = size
                            val a = start
                            val b = end
                            if (a != null && b != null) {
                                val boxLeft = minOf(a.x, b.x).coerceIn(0f, size.width)
                                val boxTop = minOf(a.y, b.y).coerceIn(0f, size.height)
                                val boxRight = maxOf(a.x, b.x).coerceIn(0f, size.width)
                                val boxBottom = maxOf(a.y, b.y).coerceIn(0f, size.height)
                                val boxW = (boxRight - boxLeft).coerceAtLeast(0f)
                                val boxH = (boxBottom - boxTop).coerceAtLeast(0f)

                                val scrim = Color.Black.copy(alpha = 0.45f)
                                drawRect(scrim, Offset.Zero, Size(size.width, boxTop))
                                drawRect(scrim, Offset(0f, boxBottom), Size(size.width, (size.height - boxBottom).coerceAtLeast(0f)))
                                drawRect(scrim, Offset(0f, boxTop), Size(boxLeft, boxH))
                                drawRect(scrim, Offset(boxRight, boxTop), Size((size.width - boxRight).coerceAtLeast(0f), boxH))

                                if (boxW > 6.dp.toPx() && boxH > 6.dp.toPx()) {
                                    val gridColor = Color.White.copy(alpha = 0.45f)
                                    val hairline = 1.dp.toPx()
                                    for (i in 1..2) {
                                        val gx = boxLeft + boxW * (i / 3f)
                                        val gy = boxTop + boxH * (i / 3f)
                                        drawLine(gridColor, Offset(gx, boxTop), Offset(gx, boxBottom), strokeWidth = hairline)
                                        drawLine(gridColor, Offset(boxLeft, gy), Offset(boxRight, gy), strokeWidth = hairline)
                                    }
                                }

                                drawRect(
                                    color = brandColor,
                                    topLeft = Offset(boxLeft, boxTop),
                                    size = Size(boxW, boxH),
                                    style = Stroke(width = 2.dp.toPx())
                                )

                                val bracketLen = minOf(12.dp.toPx(), boxW / 3f, boxH / 3f)
                                val bracketStroke = 3.dp.toPx()
                                if (bracketLen > 2f) {
                                    drawLine(Color.White, Offset(boxLeft, boxTop), Offset(boxLeft + bracketLen, boxTop), bracketStroke)
                                    drawLine(Color.White, Offset(boxLeft, boxTop), Offset(boxLeft, boxTop + bracketLen), bracketStroke)
                                    drawLine(Color.White, Offset(boxRight, boxTop), Offset(boxRight - bracketLen, boxTop), bracketStroke)
                                    drawLine(Color.White, Offset(boxRight, boxTop), Offset(boxRight, boxTop + bracketLen), bracketStroke)
                                    drawLine(Color.White, Offset(boxLeft, boxBottom), Offset(boxLeft + bracketLen, boxBottom), bracketStroke)
                                    drawLine(Color.White, Offset(boxLeft, boxBottom), Offset(boxLeft, boxBottom - bracketLen), bracketStroke)
                                    drawLine(Color.White, Offset(boxRight, boxBottom), Offset(boxRight - bracketLen, boxBottom), bracketStroke)
                                    drawLine(Color.White, Offset(boxRight, boxBottom), Offset(boxRight, boxBottom - bracketLen), bracketStroke)
                                }

                                val dotRadius = 3.5.dp.toPx()
                                listOf(
                                    Offset(boxLeft, boxTop),
                                    Offset(boxRight, boxTop),
                                    Offset(boxLeft, boxBottom),
                                    Offset(boxRight, boxBottom)
                                ).forEach { corner ->
                                    drawCircle(brandColor, radius = dotRadius, center = corner)
                                }
                            }
                        }
                    }
                }
                val cropBox = if (start != null && end != null) computeCropBox(start!!, end!!, canvas, width, height) else null
                if (cropBox != null) {
                    StatusPill(
                        text = "选区 ${cropBox.pixelWidth} × ${cropBox.pixelHeight} px · 原图 ${width} × ${height}",
                        color = brandColor
                    )
                }
                if (error != null) Text(error!!, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            Button(onClick = { save(false) }, enabled = !busy && start != null && end != null) {
                Text(if (busy) "保存中…" else "保存取景")
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { save(true) }, enabled = !busy) { Text("恢复默认") }
                TextButton(onClick = onClose, enabled = !busy) { Text("取消") }
            }
        }
    )
}
