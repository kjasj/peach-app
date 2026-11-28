package video.peach.android.player

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import video.peach.android.data.ApiRoutes
import video.peach.android.data.PeachClient
import video.peach.android.data.PeachDao
import video.peach.android.data.PlaybackPosition
import video.peach.android.data.idOrRaw
import video.peach.android.data.isFollowRecord
import video.peach.android.data.mediaIdentity

/** 封装单次播放会话的观看时长累计、跳转计数、防重复上报锁及本地进度落库。 */
class WatchSessionTracker {
    private val reportLock = Mutex()
    private var elapsed: Double = 0.0
    private var seeks: Int = 0
    private var lastFlushedPosition: Long = -1L

    var loaded: Boolean = false
        private set
    var hadPlayed: Boolean = false
        private set
    var endedSession: Boolean = false
        private set

    fun reset() {
        elapsed = 0.0
        seeks = 0
        lastFlushedPosition = -1L
        loaded = false
        hadPlayed = false
        endedSession = false
    }

    fun markReady() {
        loaded = true
    }

    fun markFirstPlay(): Boolean {
        if (hadPlayed) return false
        hadPlayed = true
        return true
    }

    fun markEnded() {
        endedSession = true
    }

    fun recordElapsedDelta(deltaMs: Long) {
        if (deltaMs in 1..2500) {
            elapsed += deltaMs / 1000.0
        }
    }

    fun recordSeek() {
        seeks++
    }

    fun flush(
        scope: CoroutineScope,
        dao: PeachDao,
        client: PeachClient,
        item: JSONObject,
        positionMs: Long,
        durationMs: Long,
        ended: Boolean,
        onFailure: (Exception) -> Unit
    ): Job? {
        if (!loaded) return null
        val id = item.mediaIdentity().takeIf { it.isNotBlank() } ?: return null
        val rawId = id.idOrRaw()
        val delta = elapsed
        val seekCount = seeks
        val follow = item.isFollowRecord()
        val completed = ended || endedSession
        if (!completed && delta <= 0.0 && seekCount == 0 && positionMs == lastFlushedPosition) return null
        elapsed = 0.0
        seeks = 0
        lastFlushedPosition = positionMs
        val payload = JSONObject()
            .put(if (follow) "item" else "id", rawId)
            .put("position", positionMs / 1000.0)
            .put("duration", durationMs / 1000.0)
            .put("delta", delta)
            .put("ended", completed)
            .put("seeks", seekCount)
        return scope.launch {
            try {
                reportLock.withLock {
                    dao.position(
                        PlaybackPosition(
                            server = client.profile.id,
                            kind = if (follow) "follow" else "item",
                            asset = id,
                            edition = StreamResolver.editionKey(item),
                            milliseconds = if (completed) 0L else positionMs
                        )
                    )
                    withTimeout(20_000) {
                        client.post(if (follow) ApiRoutes.FOLLOW_ACTIVITY else ApiRoutes.ACTIVITY, payload)
                    }
                }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                onFailure(error)
            }
        }
    }
}
