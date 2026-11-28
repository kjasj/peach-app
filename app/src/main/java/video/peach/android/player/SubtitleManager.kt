package video.peach.android.player

import android.net.Uri
import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import video.peach.android.data.ApiRoutes
import video.peach.android.data.PeachClient
import java.io.File
import java.util.UUID

/** 管理外挂字幕导入转换、在线字幕查询、轨道配置构建与临时缓存清理。 */
class SubtitleManager(private val cacheRoot: File) {
    private val tempFiles = mutableListOf<File>()
    var activeTracks: List<MediaItem.SubtitleConfiguration> = emptyList()
        private set

    fun resetActive() {
        activeTracks = emptyList()
    }

    fun restoreActive(tracks: List<MediaItem.SubtitleConfiguration>) {
        activeTracks = tracks
    }

    fun select(client: PeachClient?, path: String?, label: String, format: String): List<MediaItem.SubtitleConfiguration> {
        val tracks = path?.let {
            val resolved = if (it.startsWith("file:")) it else client!!.resolve(it)
            listOf(
                MediaItem.SubtitleConfiguration.Builder(resolved.toUri())
                    .setMimeType(inferSubtitleMimeType(it, format))
                    .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                    .setLabel(label)
                    .build()
            )
        }.orEmpty()
        activeTracks = tracks
        return tracks
    }

    suspend fun import(client: PeachClient, name: String, bytes: ByteArray): Uri {
        require(bytes.size <= MAX_SUBTITLE_BYTES) { "字幕文件不能超过 4 MiB" }
        val text = client.convertSubtitle(name, bytes)
        val dir = File(cacheRoot, "subtitles").apply { mkdirs() }
        val file = withContext(Dispatchers.IO) {
            File(dir, "subtitle-${UUID.randomUUID()}.vtt").apply { writeText(text) }
        }
        tempFiles.add(file)
        return file.toUri()
    }

    suspend fun search(client: PeachClient?, query: String): JSONObject =
        client?.get(ApiRoutes.SUBTITLES_SEARCH, mapOf("q" to query)) ?: JSONObject()

    suspend fun files(client: PeachClient?, id: String): JSONObject =
        client?.get("${ApiRoutes.SUBTITLES_CATALOG}/$id") ?: JSONObject()

    fun cleanupCache(scope: CoroutineScope) {
        val tracked = tempFiles.toList()
        tempFiles.clear()
        val dir = File(cacheRoot, "subtitles")
        scope.launch {
            tracked.forEach { runCatching { it.delete() } }
            val cutoff = System.currentTimeMillis() - 24L * 60 * 60 * 1000
            dir.listFiles()?.forEach { file -> if (file.lastModified() < cutoff) runCatching { file.delete() } }
        }
    }
}
