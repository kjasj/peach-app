package video.peach.android.player

import androidx.media3.common.MimeTypes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.json.JSONObject
import video.peach.android.data.ApiRoutes
import video.peach.android.data.PeachClient
import video.peach.android.data.isFollowRecord
import video.peach.android.data.mediaIdentity
import video.peach.android.data.objects
import video.peach.android.data.text

data class ResolvedStream(
    val uri: String,
    val mimeType: String?,
    val isDirect: Boolean,
    val usedExternalTicket: Boolean,
    val activeSession: String
)

/** 统一协商关注直连、HLS 兼容或外部直链票据播放地址。 */
object StreamResolver {
    fun mediaParameter(item: JSONObject): String =
        if (item.has("_media_index")) "&media=${item.optInt("_media_index")}" else ""

    fun editionKey(item: JSONObject): String =
        item.text("version_id", "edition_id", "id") + mediaParameter(item)

    suspend fun resolve(
        client: PeachClient,
        item: JSONObject,
        mode: String,
        initialSession: String,
        onCancelUnusedSession: (String) -> Unit
    ): ResolvedStream {
        val follow = item.isFollowRecord()
        val id = item.mediaIdentity()
        if (follow) {
            return ResolvedStream(
                uri = client.resolve("${ApiRoutes.FOLLOW_STREAM}?id=$id${mediaParameter(item)}"),
                mimeType = null,
                isDirect = false,
                usedExternalTicket = false,
                activeSession = initialSession
            )
        }
        if (mode == "hls") {
            val plan = client.get(ApiRoutes.STREAM_PLAN, mapOf("id" to id, "session" to initialSession, "mode" to "hls"))
            val protocol = plan.optString("protocol")
            return ResolvedStream(
                uri = client.resolve(plan.getString("src")),
                mimeType = resolveStreamPlanMime(protocol, plan.optString("mime_type")),
                isDirect = protocol != "hls",
                usedExternalTicket = false,
                activeSession = initialSession
            )
        }
        val plan = client.get(ApiRoutes.STREAM_PLAN, mapOf("id" to id, "session" to initialSession, "mode" to mode))
        val protocol = plan.optString("protocol")
        if (protocol != "hls") {
            return ResolvedStream(
                uri = client.resolve(plan.getString("src")),
                mimeType = resolveStreamPlanMime(protocol, plan.optString("mime_type")),
                isDirect = true,
                usedExternalTicket = false,
                activeSession = initialSession
            )
        }
        val directUrl = runCatching { client.requestExternalPlaybackUrl(id) }.getOrNull()
        return if (directUrl != null) {
            if (initialSession.isNotEmpty()) {
                onCancelUnusedSession(initialSession)
            }
            ResolvedStream(
                uri = directUrl,
                mimeType = null,
                isDirect = true,
                usedExternalTicket = true,
                activeSession = ""
            )
        } else {
            ResolvedStream(
                uri = client.resolve(plan.getString("src")),
                mimeType = MimeTypes.APPLICATION_M3U8,
                isDirect = false,
                usedExternalTicket = false,
                activeSession = initialSession
            )
        }
    }

    fun launchMetadataLoads(
        scope: CoroutineScope,
        client: PeachClient,
        follow: Boolean,
        id: String,
        onTimeline: (JSONObject) -> Unit,
        onSubtitles: (List<JSONObject>) -> Unit,
        onEditions: (List<JSONObject>) -> Unit,
        onParts: (List<JSONObject>) -> Unit,
        onQualities: (List<JSONObject>) -> Unit
    ) {
        if (!follow) {
            scope.launch { runCatching { client.get(ApiRoutes.TIMELINE, mapOf("id" to id)) }.onSuccess(onTimeline) }
            scope.launch { runCatching { client.get(ApiRoutes.assetSubtitles(id)).optJSONArray("subtitles")?.objects().orEmpty() }.onSuccess(onSubtitles) }
            scope.launch { runCatching { client.get(ApiRoutes.EDITIONS, mapOf("id" to id)).optJSONArray("items")?.objects().orEmpty() }.onSuccess(onEditions) }
            scope.launch { runCatching { client.get(ApiRoutes.PARTS, mapOf("id" to id)).optJSONArray("items")?.objects().orEmpty() }.onSuccess(onParts) }
        } else {
            scope.launch { runCatching { client.get(ApiRoutes.FOLLOW_QUALITIES, mapOf("id" to id)).optJSONArray("qualities")?.objects().orEmpty() }.onSuccess(onQualities) }
        }
    }
}
