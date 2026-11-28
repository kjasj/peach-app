package video.peach.android.ui.common

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.disk.DiskCache
import coil.memory.MemoryCache
import coil.request.ImageRequest
import coil.size.Size
import coil.transform.Transformation
import org.json.JSONObject
import video.peach.android.data.Artwork
import video.peach.android.data.PeachClient

val LocalPeachImages = staticCompositionLocalOf<ImageLoader?> { null }

fun createPeachImageLoader(context: Context, client: PeachClient?): ImageLoader =
    ImageLoader.Builder(context)
        .apply { client?.let { okHttpClient(it.readHttp) } }
        .diskCache {
            DiskCache.Builder()
                .directory(context.cacheDir.resolve("image_cache"))
                .maxSizeBytes(250L * 1024 * 1024)
                .build()
        }
        .memoryCache {
            MemoryCache.Builder(context)
                .maxSizePercent(0.25)
                .build()
        }
        .respectCacheHeaders(false)
        .build()

/** 框按原图比例投影到缩略图，避免把封底当作正封。 */
class CoverTransform(private val item: JSONObject) : Transformation {
    override val cacheKey = Artwork.coverCacheKey(item)
    override suspend fun transform(input: Bitmap, size: Size): Bitmap {
        val box = Artwork.window(item, input.width.toFloat() / input.height) ?: return input
        val left = (box.left * input.width).toInt().coerceIn(0, input.width - 1)
        val top = (box.top * input.height).toInt().coerceIn(0, input.height - 1)
        val right = (box.right * input.width).toInt().coerceIn(left + 1, input.width)
        val bottom = (box.bottom * input.height).toInt().coerceIn(top + 1, input.height)
        return Bitmap.createBitmap(input, left, top, right - left, bottom - top)
    }
}

@Composable
fun PeachImage(
    client: PeachClient?,
    path: String,
    description: String?,
    modifier: Modifier,
    scale: ContentScale = ContentScale.Crop,
    cover: JSONObject? = null,
    onAspect: ((Float) -> Unit)? = null
) {
    val context = LocalContext.current
    val shared = LocalPeachImages.current
    val loader = shared ?: remember(client) { ImageLoader.Builder(context).apply { client?.let { okHttpClient(it.readHttp) } }.build() }
    val uri = remember(client, path) { runCatching { client?.resolve(path) }.getOrNull() }
    val coverKey = cover?.let(Artwork::coverCacheKey)
    val request = remember(context, uri, coverKey) {
        ImageRequest.Builder(context).data(uri).apply {
            if (cover != null) {
                allowHardware(false)
                transformations(CoverTransform(cover))
            }
        }.crossfade(true).build()
    }
    if (shared == null) DisposableEffect(loader) { onDispose { loader.shutdown() } }
    Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant)) {
        Icon(Icons.Rounded.Movie, null, Modifier.align(Alignment.Center).size(30.dp), tint = MaterialTheme.colorScheme.outline)
        if (uri != null) {
            AsyncImage(
                model = request,
                imageLoader = loader,
                contentDescription = description,
                modifier = Modifier.fillMaxSize(),
                contentScale = scale,
                onSuccess = { result ->
                    val drawable = result.result.drawable
                    val aspect = drawable.intrinsicWidth.toFloat() / drawable.intrinsicHeight
                    if (aspect.isFinite() && aspect > 0) onAspect?.invoke(aspect)
                }
            )
        }
    }
}
