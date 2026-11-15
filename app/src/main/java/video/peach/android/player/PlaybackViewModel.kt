package video.peach.android.player

import android.app.Application
import android.os.SystemClock
import androidx.core.net.toUri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.*
import androidx.media3.common.util.UnstableApi
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.session.MediaSession
import androidx.media3.ui.AspectRatioFrameLayout
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import video.peach.android.PeachApplication
import video.peach.android.data.*
import java.io.File
import java.util.UUID

data class AudioTrackChoice(
    val id: String,
    val label: String,
    val language: String,
    val channels: Int,
    val mimeType: String,
    val selected: Boolean,
    val groupIndex: Int,
    val trackIndex: Int
)

@androidx.annotation.OptIn(UnstableApi::class)
data class PlayingState(
    val item: JSONObject? = null, val loading: Boolean = false, val error: String? = null, val fatalError: Boolean = false,
    val position: Long = 0, val duration: Long = 0, val buffered: Long = 0, val playing: Boolean = false,
    val full: Boolean = false, val mini: Boolean = false, val pip: Boolean = false,
    val locked: Boolean = false, val controls: Boolean = true, val boost: Boolean = false,
    val speed: Float = 1f, val boostSpeed: Float = 2f, val subtitleSize: Float = 22f,
    val subtitleColor: Int = android.graphics.Color.WHITE, val subtitleBackground: Int = 0x99000000.toInt(),
    val subtitleEdge: Int = 1, val subtitleFont: String = "sans-serif",
    val subtitles: List<JSONObject> = emptyList(), val qualities: List<JSONObject> = emptyList(),
    val editions: List<JSONObject> = emptyList(), val parts: List<JSONObject> = emptyList(), val subtitleLabel: String = "关闭字幕", val timeline: JSONObject? = null,
    val fastSeek: Boolean = true, val direct: Boolean = true,
    val resizeMode: Int = AspectRatioFrameLayout.RESIZE_MODE_FIT,
    val audioTracks: List<AudioTrackChoice> = emptyList(),
    val videoWidth: Int = 16, val videoHeight: Int = 9
)

internal fun inferSubtitleMimeType(path: String, formatOrName: String = ""): String {
    val hint = (formatOrName.ifBlank { path.substringBefore('?') }).lowercase()
    return when {
        hint == "srt" || hint == "subrip" || hint.endsWith(".srt") -> MimeTypes.APPLICATION_SUBRIP
        hint == "ass" || hint == "ssa" || hint.endsWith(".ass") || hint.endsWith(".ssa") -> MimeTypes.TEXT_SSA
        hint == "ttml" || hint == "dfxp" || hint.endsWith(".ttml") || hint.endsWith(".dfxp") -> MimeTypes.APPLICATION_TTML
        else -> MimeTypes.TEXT_VTT
    }
}

internal fun clampSeekPosition(requestedMs: Long, durationMs: Long): Long {
    if (durationMs <= 0L) return requestedMs.coerceAtLeast(0L)
    val maxSafe = if (durationMs > 1500L) durationMs - 500L else (durationMs - 100L).coerceAtLeast(0L)
    return requestedMs.coerceIn(0L, maxSafe)
}

internal fun resolveStreamPlanMime(protocol: String, mimeType: String): String? =
    if (protocol == "hls") MimeTypes.APPLICATION_M3U8 else mimeType.ifBlank { null }

internal fun shouldFlushOnPlayWhenReadyChange(
    playWhenReady: Boolean,
    playbackState: Int,
    loaded: Boolean,
    hadPlayed: Boolean,
    closing: Boolean
): Boolean = !playWhenReady && loaded && hadPlayed && !closing && playbackState != Player.STATE_ENDED

internal fun isDecoderOrContainerPlaybackError(errorCode: Int): Boolean = errorCode in setOf(
    PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
    PlaybackException.ERROR_CODE_DECODING_FAILED,
    PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
    PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
    PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
    PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED
)

internal fun shouldAutoRecoverPlayback(
    hadPlayed: Boolean,
    autoRecoveryCount: Int,
    maxRecoveries: Int,
    errorCode: Int,
    httpStatus: Int?,
    usedExternalTicket: Boolean
): Boolean {
    if (autoRecoveryCount >= maxRecoveries) return false
    if (httpStatus == 401 && !usedExternalTicket) return false
    if (usedExternalTicket && httpStatus in setOf(401, 403, 404, 410)) return true
    if (!hadPlayed) {
        return usedExternalTicket && isDecoderOrContainerPlaybackError(errorCode)
    }
    return httpStatus == null || httpStatus in setOf(408, 416, 429, 500, 502, 503, 504) || usedExternalTicket
}

@androidx.annotation.OptIn(UnstableApi::class)
class PlaybackViewModel(application: Application) : AndroidViewModel(application) {
    private companion object {
        const val MAX_AUTO_RECOVERIES = 2
        const val SEEK_COALESCE_MS = 180L
    }
    private val app = application as PeachApplication
    private val mutable = MutableStateFlow(PlayingState())
    val state = mutable.asStateFlow()
    var player: ExoPlayer? = null
        private set
    private var mediaSession: MediaSession? = null
    private var api: PeachClient? = null
    private var session = ""
    private var generation = 0
    private var mediaUri: String = ""
    private var mime: String? = null
    private var ticker: Job? = null
    private var load: Job? = null
    private var reporting: Job? = null
    private var seekDispatchJob: Job? = null
    private val reportLock = Mutex()
    private var lastTick = 0L
    private var elapsed = 0.0
    private var seeks = 0
    private var pendingSeekPosition: Long? = null
    private var lastTargetPosition: Long = 0L
    private var lastSeekDispatchRealtime: Long = 0L
    private var lastFlushedPosition: Long = -1L
    private var autoRecoveryCount: Int = 0
    private var usedExternalTicket: Boolean = false
    private var loaded = false
    private var hadPlayed = false
    private var closing = false
    private var endedSession = false
    private var requestedMode = "auto"
    private var reportPlayOnStart = true
    private var activeSubtitles: List<MediaItem.SubtitleConfiguration> = emptyList()
    private val tempSubtitleFiles = mutableListOf<File>()
    val gestures = GestureMachine()

    fun open(client: PeachClient, item: JSONObject, fixed: Float, boost: Float, mode: String = "auto", resumeOverride: Long? = null, countPlay: Boolean = true) {
        openInternal(client, item, fixed, boost, mode, resumeOverride, countPlay, preserveUi = false, initialRecoveryCount = 0)
    }

    private fun openInternal(
        client: PeachClient,
        item: JSONObject,
        fixed: Float,
        boost: Float,
        mode: String = "auto",
        resumeOverride: Long? = null,
        countPlay: Boolean = true,
        preserveUi: Boolean = false,
        initialRecoveryCount: Int = 0
    ) {
        val currentSnapshot = mutable.value
        val prevSubtitles = if (preserveUi) activeSubtitles else emptyList()
        val prevSubtitleLabel = if (preserveUi) currentSnapshot.subtitleLabel else "关闭字幕"
        close()
        val currentGeneration = ++generation
        api = client; session = UUID.randomUUID().toString()
        requestedMode = mode; reportPlayOnStart = countPlay
        elapsed = 0.0; seeks = 0; loaded = false; hadPlayed = false; closing = false; endedSession = false
        autoRecoveryCount = initialRecoveryCount
        usedExternalTicket = false
        lastFlushedPosition = -1L
        lastTargetPosition = resumeOverride ?: 0L
        activeSubtitles = prevSubtitles
        mutable.value = PlayingState(
            item = item,
            loading = true,
            speed = fixed,
            boostSpeed = boost,
            full = preserveUi && currentSnapshot.full,
            mini = preserveUi && currentSnapshot.mini,
            pip = preserveUi && currentSnapshot.pip,
            locked = preserveUi && currentSnapshot.locked,
            subtitleLabel = prevSubtitleLabel
        )
        val retryPolicy = object : DefaultLoadErrorHandlingPolicy(6) {
            override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
                val http = generateSequence<Throwable>(loadErrorInfo.exception) { it.cause }
                    .take(8)
                    .filterIsInstance<HttpDataSource.InvalidResponseCodeException>()
                    .firstOrNull()
                if (http != null) {
                    if (http.responseCode in setOf(408, 429, 500, 502, 503, 504) && loadErrorInfo.errorCount <= 6) {
                        val exponent = (loadErrorInfo.errorCount - 1).coerceIn(0, 4)
                        return minOf(400L * (1L shl exponent), 4000L)
                    }
                    if (!hadPlayed && http.responseCode in setOf(401, 403, 404, 410)) {
                        return C.TIME_UNSET
                    }
                }
                return super.getRetryDelayMsFor(loadErrorInfo)
            }
        }
        val sourceFactory = DefaultMediaSourceFactory(DefaultDataSource.Factory(app, OkHttpDataSource.Factory(client.mediaHttp)))
            .setLoadErrorHandlingPolicy(retryPolicy)
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs = */ 15_000,
                /* maxBufferMs = */ 50_000,
                /* bufferForPlaybackMs = */ 1_000,
                /* bufferForPlaybackAfterRebufferMs = */ 1_500
            )
            .setPrioritizeTimeOverSizeThresholds(true)
            .setBackBuffer(10_000, true)
            .build()
        val exo = ExoPlayer.Builder(app, DefaultRenderersFactory(app).setEnableDecoderFallback(true))
            .setLoadControl(loadControl)
            .setMediaSourceFactory(sourceFactory)
            .build()
        exo.setSeekParameters(SeekParameters.CLOSEST_SYNC)
        exo.setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
        exo.setHandleAudioBecomingNoisy(true)
        player = exo
        mediaSession = MediaSession.Builder(app, exo).build()
        exo.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                mutable.update { it.copy(playing = isPlaying) }
                if (isPlaying) autoRecoveryCount = 0
                if (isPlaying && !hadPlayed) {
                    hadPlayed = true
                    val rawId = identity(item).takeIf { it.isNotBlank() }?.idOrRaw()
                    if (countPlay && rawId != null) viewModelScope.launch {
                        val follow = isFollow(item)
                        runCatching { client.post(if (follow) "/api/follow/play" else "/api/play", JSONObject().put(if (follow) "item" else "id", rawId)) }
                            .onFailure { error -> mutable.update { it.copy(error = "播放次数未保存：${error.localizedMessage}") } }
                    }
                }
            }
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (shouldFlushOnPlayWhenReadyChange(playWhenReady, exo.playbackState, loaded, hadPlayed, closing)) {
                    flush(false)
                }
            }
            override fun onPlaybackStateChanged(playbackState: Int) {
                mutable.update { it.copy(loading = playbackState == Player.STATE_BUFFERING) }
                if (playbackState == Player.STATE_READY) loaded = true
                if (playbackState == Player.STATE_ENDED) { endedSession = true; flush(true) }
            }
            override fun onPlayerError(error: PlaybackException) {
                val causes = generateSequence<Throwable>(error) { it.cause }.take(12).toList()
                val http = causes.filterIsInstance<HttpDataSource.InvalidResponseCodeException>().firstOrNull()
                val httpStatus = http?.responseCode
                if (!closing && currentGeneration == generation && shouldAutoRecoverPlayback(
                        hadPlayed = hadPlayed,
                        autoRecoveryCount = autoRecoveryCount,
                        maxRecoveries = MAX_AUTO_RECOVERIES,
                        errorCode = error.errorCode,
                        httpStatus = httpStatus,
                        usedExternalTicket = usedExternalTicket
                    )
                ) {
                    autoRecoveryCount++
                    val rawPos = resumePositionForReopen()
                    val dur = exo.duration.takeIf { it > 0 && it != C.TIME_UNSET } ?: mutable.value.duration
                    val isRangeOutOfBounds = error.errorCode == PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE || httpStatus == 416
                    val safePos = if (isRangeOutOfBounds && dur > 2500L) {
                        rawPos.coerceAtMost(dur - 2000L).coerceAtLeast(0L)
                    } else {
                        clampSeekPosition(rawPos, dur)
                    }
                    val shouldPlay = exo.playWhenReady
                    val decoderOrContainer = isDecoderOrContainerPlaybackError(error.errorCode)
                    val needSessionRefresh = autoRecoveryCount >= MAX_AUTO_RECOVERIES ||
                        (usedExternalTicket && httpStatus in setOf(401, 403, 404, 410)) ||
                        (!hadPlayed && usedExternalTicket && decoderOrContainer)
                    releaseGesture()
                    mutable.update { it.copy(loading = true, error = null, fatalError = false) }
                    viewModelScope.launch {
                        if (!needSessionRefresh) {
                            delay(250)
                            if (currentGeneration != generation || player !== exo || closing) return@launch
                            if (decoderOrContainer) exo.stop()
                            pendingSeekPosition = null
                            lastTargetPosition = safePos
                            lastSeekDispatchRealtime = SystemClock.elapsedRealtime()
                            exo.seekTo(safePos)
                            exo.prepare()
                            exo.playWhenReady = shouldPlay
                        } else {
                            delay(400)
                            if (currentGeneration != generation || closing) return@launch
                            val nextMode = if (!isFollow(item) && decoderOrContainer) "hls" else requestedMode
                            openInternal(
                                client = client,
                                item = item,
                                fixed = mutable.value.speed,
                                boost = mutable.value.boostSpeed,
                                mode = nextMode,
                                resumeOverride = safePos,
                                countPlay = reportPlayOnStart && !hadPlayed,
                                preserveUi = true,
                                initialRecoveryCount = autoRecoveryCount
                            )
                        }
                    }
                    return
                }
                val message = if (http != null) {
                    val body = runCatching { JSONObject(http.responseBody.toString(Charsets.UTF_8)).text("error", "message") }.getOrDefault("")
                    MediaErrors.http(http.responseCode, body)
                } else when (error.errorCode) {
                    PlaybackException.ERROR_CODE_DECODER_INIT_FAILED, PlaybackException.ERROR_CODE_DECODING_FAILED,
                    PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED, PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES -> "当前设备无法解码该视频，可尝试 HLS 播放或在详情页选择其他播放器。"
                    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED, PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT -> "媒体连接中断或超时，请检查网络后重试。"
                    PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED, PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED -> "无法解析视频容器，可尝试 HLS 播放或其他播放器。"
                    else -> "播放器未能读取视频，请重试或尝试 HLS 播放。"
                }
                mutable.update { it.copy(loading = false, fatalError = true, error = "$message\n诊断编号：${error.errorCode}") }
                releaseGesture()
            }
            override fun onTracksChanged(tracks: Tracks) {
                updateAudioTracks(tracks)
            }
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    mutable.update { it.copy(videoWidth = videoSize.width, videoHeight = videoSize.height) }
                }
            }
        })
        load = viewModelScope.launch {
            try {
                val isFastSeek = app.preferences.get("fastSeek", "true") == "true"
                val savedResize = app.preferences.get("resizeMode", "0").toIntOrNull() ?: AspectRatioFrameLayout.RESIZE_MODE_FIT
                exo.setSeekParameters(if (isFastSeek) SeekParameters.CLOSEST_SYNC else SeekParameters.EXACT)
                mutable.update { it.copy(fastSeek = isFastSeek, resizeMode = savedResize,
                    subtitleSize = app.preferences.get("subtitleSize", "22").toFloatOrNull() ?: 22f,
                    subtitleColor = app.preferences.get("subtitleColor", "-1").toIntOrNull() ?: -1,
                    subtitleBackground = app.preferences.get("subtitleBackground", "-1728053248").toIntOrNull() ?: 0x99000000.toInt(),
                    subtitleEdge = app.preferences.get("subtitleEdge", "1").toIntOrNull() ?: 1,
                    subtitleFont = app.preferences.get("subtitleFont", "sans-serif")) }
                val follow = isFollow(item)
                val id = identity(item)
                var isDirect = false
                if (follow) {
                    mediaUri = client.resolve("/follow-stream?id=$id${mediaParameter(item)}")
                    mime = null
                    usedExternalTicket = false
                } else if (mode == "hls") {
                    val plan = client.get("/api/stream-plan", mapOf("id" to id, "session" to session, "mode" to "hls"))
                    mediaUri = client.resolve(plan.getString("src"))
                    val protocol = plan.optString("protocol")
                    mime = resolveStreamPlanMime(protocol, plan.optString("mime_type"))
                    isDirect = protocol != "hls"
                    usedExternalTicket = false
                } else {
                    val plan = client.get("/api/stream-plan", mapOf("id" to id, "session" to session, "mode" to mode))
                    val protocol = plan.optString("protocol")
                    if (protocol != "hls") {
                        mediaUri = client.resolve(plan.getString("src"))
                        mime = resolveStreamPlanMime(protocol, plan.optString("mime_type"))
                        isDirect = true
                        usedExternalTicket = false
                    } else {
                        val directUrl = runCatching {
                            val ticket = client.post("/api/external-playback?id=$id")
                            client.resolve(ticket.getString("url"))
                        }.getOrNull()

                        if (directUrl != null) {
                            val unusedSession = session
                            session = ""
                            if (unusedSession.isNotEmpty()) {
                                app.outgoing.launch {
                                    runCatching { withTimeout(20000) { client.post("/api/stream-cancel?session=$unusedSession") } }
                                }
                            }
                            mediaUri = directUrl
                            mime = null
                            isDirect = true
                            usedExternalTicket = true
                        } else {
                            mediaUri = client.resolve(plan.getString("src"))
                            mime = MimeTypes.APPLICATION_M3U8
                            isDirect = false
                            usedExternalTicket = false
                        }
                    }
                }
                if (currentGeneration != generation) return@launch
                mutable.update { it.copy(direct = isDirect) }
                if (currentGeneration != generation) return@launch
                val saved = app.database.dao().position(client.profile.id, if (follow) "follow" else "item", id, edition(item))
                val metaDuration = (item.optDouble("duration", 0.0) * 1000).toLong()
                val rawResume = resumeOverride ?: saved?.milliseconds ?: (item.optDouble("leave_ratio", 0.0) * item.optDouble("duration", 0.0) * 1000).toLong()
                val resume = if (rawResume > 0) clampSeekPosition(rawResume, metaDuration) else 0L
                lastTargetPosition = resume
                exo.setMediaItem(buildMediaItem(item, activeSubtitles))
                exo.setPlaybackSpeed(fixed)
                exo.prepare(); if (resume > 0) exo.seekTo(resume)
                exo.playWhenReady = true
                mutable.update { it.copy(loading = false, position = resume) }
                ticker = viewModelScope.launch {
                    lastTick = SystemClock.elapsedRealtime()
                    var nextReport = lastTick + 10000
                    var lastMediaPosition = exo.currentPosition
                    while (isActive && player === exo) {
                        delay(500)
                        val now = SystemClock.elapsedRealtime()
                        val mediaPosition = exo.currentPosition
                        val deltaPosition = mediaPosition - lastMediaPosition
                        if (exo.isPlaying && deltaPosition in 1..2500) elapsed += deltaPosition / 1000.0
                        lastMediaPosition = mediaPosition
                        lastTick = now
                        val currentPending = pendingSeekPosition
                        if (currentPending == null && exo.isPlaying) {
                            lastTargetPosition = mediaPosition.coerceAtLeast(0)
                        }
                        mutable.update {
                            it.copy(
                                position = currentPending ?: exo.currentPosition.coerceAtLeast(0),
                                duration = exo.duration.takeIf { value -> value > 0 && value != C.TIME_UNSET } ?: metaDuration.coerceAtLeast(0),
                                buffered = exo.bufferedPosition.coerceAtLeast(0)
                            )
                        }
                        if (now >= nextReport) { flush(false); nextReport = now + 10000 }
                    }
                }
                if (!follow) {
                    launch { runCatching { client.get("/api/timeline", mapOf("id" to id)) }.onSuccess { meta -> if (currentGeneration == generation) mutable.update { it.copy(timeline = meta) } } }
                    launch { runCatching { client.get("/api/assets/$id/subtitles").optJSONArray("subtitles")?.objects().orEmpty() }.onSuccess { rows -> if (currentGeneration == generation) mutable.update { it.copy(subtitles = rows) } } }
                    for ((path, parts) in listOf("/api/editions" to false, "/api/parts" to true)) {
                        launch { runCatching { client.get(path, mapOf("id" to id)).optJSONArray("items")?.objects().orEmpty() }.onSuccess { rows -> if (currentGeneration == generation) mutable.update { if (parts) it.copy(parts = rows) else it.copy(editions = rows) } } }
                    }
                } else launch { runCatching { client.get("/follow-qualities", mapOf("id" to id)).optJSONArray("qualities")?.objects().orEmpty() }.onSuccess { rows -> if (currentGeneration == generation) mutable.update { it.copy(qualities = rows) } } }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                val message = if (error is PeachError) MediaErrors.http(error.status, error.message.orEmpty()) else "无法连接播放来源，请检查网络后重试。"
                if (currentGeneration == generation) mutable.update { it.copy(loading = false, fatalError = true, error = "获取播放地址失败：$message") }
            }
        }
    }
    private fun buildMediaItem(item: JSONObject, subtitles: List<MediaItem.SubtitleConfiguration>): MediaItem = MediaItem.Builder().setUri(mediaUri)
        .setMimeType(mime).setMediaId(identity(item)).setSubtitleConfigurations(subtitles)
        .setMediaMetadata(MediaMetadata.Builder().setTitle(item.text("catalog_title", "title", "name", "code")).build()).build()
    private fun edition(item: JSONObject) = item.text("version_id", "edition_id", "id") + mediaParameter(item)
    private fun mediaParameter(item: JSONObject) = if (item.has("_media_index")) "&media=${item.optInt("_media_index")}" else ""
    fun isFollow(item: JSONObject) = item.optBoolean("_follow") || item.text("follow_item_id").isNotBlank() || item.optString("location") == "online"
    fun identity(item: JSONObject) = if (isFollow(item)) item.text("follow_item_id", "id") else item.text("id")
    private fun resumePositionForReopen(): Long =
        pendingSeekPosition
            ?: lastTargetPosition.takeIf { it > 0 }
            ?: player?.currentPosition?.coerceAtLeast(0)?.takeIf { it > 0 }
            ?: mutable.value.position
    fun chooseSubtitle(path: String?, label: String = "关闭字幕", format: String = "") {
        val exo = player ?: return
        val item = mutable.value.item ?: return
        seekDispatchJob?.cancel(); seekDispatchJob = null
        val position = pendingSeekPosition ?: exo.currentPosition
        pendingSeekPosition = null
        val playing = exo.playWhenReady
        val tracks = path?.let {
            val resolved = if (it.startsWith("file:")) it else api!!.resolve(it)
            listOf(
                MediaItem.SubtitleConfiguration.Builder(resolved.toUri())
                    .setMimeType(inferSubtitleMimeType(it, format))
                    .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                    .setLabel(label)
                    .build()
            )
        }.orEmpty()
        activeSubtitles = tracks
        exo.setMediaItem(buildMediaItem(item, tracks), position)
        exo.prepare(); exo.playWhenReady = playing
        mutable.update { it.copy(subtitleLabel = label) }
    }
    fun importSubtitle(name: String, bytes: ByteArray) {
        val client = api ?: return
        viewModelScope.launch {
            try {
                require(bytes.size <= 4 * 1024 * 1024) { "字幕文件不能超过 4 MiB" }
                val text = withContext(Dispatchers.IO) {
                    val url = client.base.resolve("/api/subtitles/convert")!!.newBuilder().addQueryParameter("name", name).build()
                    val body = bytes.toRequestBody("application/octet-stream".toMediaType())
                    client.http.newCall(okhttp3.Request.Builder().url(url).post(body).build()).execute().use { response ->
                        val value = response.body?.string().orEmpty()
                        if (!response.isSuccessful) throw PeachError(response.code, "字幕转换失败")
                        value
                    }
                }
                val dir = File(app.cacheDir, "subtitles").apply { mkdirs() }
                val file = withContext(Dispatchers.IO) {
                    File(dir, "subtitle-${UUID.randomUUID()}.vtt").apply { writeText(text) }
                }
                tempSubtitleFiles.add(file)
                chooseSubtitle(file.toUri().toString(), name, "vtt")
            } catch (error: Exception) { if (error is CancellationException) throw error; mutable.update { it.copy(error = error.localizedMessage) } }
        }
    }
    suspend fun searchSubtitles(query: String) = api?.get("/api/subtitles/search", mapOf("q" to query)) ?: JSONObject()
    suspend fun subtitleFiles(id: String) = api?.get("/api/subtitles/subtitlecat/$id") ?: JSONObject()
    fun quality(height: Int) {
        val item = mutable.value.item ?: return
        if (!isFollow(item)) return
        val client = api ?: return
        val exo = player ?: return
        seekDispatchJob?.cancel(); seekDispatchJob = null
        flush(false)
        mediaUri = client.resolve("/follow-stream?id=${identity(item)}&quality=$height${mediaParameter(item)}")
        val position = pendingSeekPosition ?: exo.currentPosition
        pendingSeekPosition = null
        exo.setMediaItem(buildMediaItem(item, activeSubtitles), position)
        exo.setPlaybackSpeed(mutable.value.speed)
        exo.prepare(); exo.play()
    }
    fun compatibility() {
        val client = api ?: return
        val item = mutable.value.item ?: return
        val position = resumePositionForReopen()
        openInternal(client, item, mutable.value.speed, mutable.value.boostSpeed, "hls", position, countPlay = false, preserveUi = true, initialRecoveryCount = 0)
    }
    fun direct() {
        val client = api ?: return
        val item = mutable.value.item ?: return
        val position = resumePositionForReopen()
        openInternal(client, item, mutable.value.speed, mutable.value.boostSpeed, "auto", position, countPlay = false, preserveUi = true, initialRecoveryCount = 0)
    }
    fun currentClient(): PeachClient? = api
    fun retry() {
        val client = api ?: return
        val item = mutable.value.item ?: return
        val position = resumePositionForReopen()
        val count = reportPlayOnStart && !hadPlayed
        openInternal(client, item, mutable.value.speed, mutable.value.boostSpeed, requestedMode, resumeOverride = position, countPlay = count, preserveUi = true, initialRecoveryCount = 0)
    }
    fun speed(value: Float) {
        releaseGesture()
        player?.setPlaybackSpeed(value)
        mutable.update { it.copy(speed = value) }
        viewModelScope.launch { app.preferences.put("fixedSpeed", value.toString()) }
    }
    fun setFastSeek(enabled: Boolean) {
        player?.setSeekParameters(if (enabled) SeekParameters.CLOSEST_SYNC else SeekParameters.EXACT)
        mutable.update { it.copy(fastSeek = enabled) }
        viewModelScope.launch { app.preferences.put("fastSeek", enabled.toString()) }
    }
    fun toggle() { player?.let { if (it.isPlaying) it.pause() else it.play() } }
    fun seek(value: Long) {
        releaseGesture()
        val exoDur = player?.duration?.takeIf { it > 0 && it != C.TIME_UNSET } ?: 0L
        val total = if (exoDur > 0L) exoDur else mutable.value.duration
        val target = clampSeekPosition(value, total)
        seeks++
        lastTargetPosition = target
        pendingSeekPosition = target
        mutable.update { it.copy(position = target) }
        val exo = player ?: return
        val now = SystemClock.elapsedRealtime()
        val elapsedSinceLast = now - lastSeekDispatchRealtime
        val busyBuffering = exo.playbackState == Player.STATE_BUFFERING && elapsedSinceLast < 400L
        if (elapsedSinceLast >= SEEK_COALESCE_MS && !busyBuffering) {
            seekDispatchJob?.cancel()
            seekDispatchJob = null
            pendingSeekPosition = null
            lastSeekDispatchRealtime = now
            exo.seekTo(target)
        } else {
            seekDispatchJob?.cancel()
            val waitMs = if (busyBuffering) 220L else (SEEK_COALESCE_MS - elapsedSinceLast).coerceAtLeast(60L)
            seekDispatchJob = viewModelScope.launch {
                delay(waitMs)
                val next = pendingSeekPosition ?: return@launch
                if (player === exo && !closing) {
                    pendingSeekPosition = null
                    lastSeekDispatchRealtime = SystemClock.elapsedRealtime()
                    exo.seekTo(next)
                }
            }
        }
    }
    fun press() { gestures.down(player?.playbackParameters?.speed ?: mutable.value.speed) }
    fun hold() { if (gestures.hold()) { player?.setPlaybackSpeed(mutable.value.boostSpeed); mutable.update { it.copy(boost = true) } } }
    fun releaseGesture() { gestures.release()?.let { player?.setPlaybackSpeed(it) }; mutable.update { it.copy(boost = false) } }
    fun controls() { mutable.update { it.copy(controls = !it.controls) } }
    fun hideControls() { if (!mutable.value.locked) mutable.update { it.copy(controls = false) } }
    fun lock() { releaseGesture(); mutable.update { it.copy(locked = !it.locked, controls = false) } }
    fun full(value: Boolean) { releaseGesture(); mutable.update { it.copy(full = value, mini = false, controls = true) } }
    fun mini(value: Boolean) { releaseGesture(); mutable.update { it.copy(mini = value, full = false) } }
    fun pip(value: Boolean) { releaseGesture(); mutable.update { it.copy(pip = value) } }
    fun background() { releaseGesture(); if (!mutable.value.pip) player?.pause() }
    fun subtitleStyle(size: Float = mutable.value.subtitleSize, color: Int = mutable.value.subtitleColor, background: Int = mutable.value.subtitleBackground, edge: Int = mutable.value.subtitleEdge, font: String = mutable.value.subtitleFont) {
        mutable.update { it.copy(subtitleSize = size, subtitleColor = color, subtitleBackground = background, subtitleEdge = edge, subtitleFont = font) }
        viewModelScope.launch { app.preferences.put("subtitleSize", size.toString()); app.preferences.put("subtitleColor", color.toString()); app.preferences.put("subtitleBackground", background.toString()); app.preferences.put("subtitleEdge", edge.toString()); app.preferences.put("subtitleFont", font) }
    }
    fun cycleResizeMode(): String {
        val next = when (mutable.value.resizeMode) {
            AspectRatioFrameLayout.RESIZE_MODE_FIT -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_FILL
            else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
        }
        mutable.update { it.copy(resizeMode = next) }
        viewModelScope.launch { app.preferences.put("resizeMode", next.toString()) }
        return resizeModeLabel(next)
    }
    fun setResizeMode(mode: Int) {
        mutable.update { it.copy(resizeMode = mode) }
        viewModelScope.launch { app.preferences.put("resizeMode", mode.toString()) }
    }
    fun resizeModeLabel(mode: Int = mutable.value.resizeMode): String = when (mode) {
        AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> "裁剪铺满 (Crop)"
        AspectRatioFrameLayout.RESIZE_MODE_FILL -> "拉伸全屏 (Fill)"
        else -> "适应屏幕 (Fit)"
    }
    private fun updateAudioTracks(tracks: Tracks) {
        val list = mutableListOf<AudioTrackChoice>()
        for ((groupIdx, group) in tracks.groups.withIndex()) {
            if (group.type == C.TRACK_TYPE_AUDIO) {
                for (i in 0 until group.length) {
                    if (group.isTrackSupported(i)) {
                        val format = group.getTrackFormat(i)
                        val lang = format.language?.takeIf { it.isNotBlank() && it != "und" } ?: ""
                        val name = format.label?.takeIf { it.isNotBlank() }
                            ?: (if (lang.isNotBlank()) java.util.Locale.forLanguageTag(lang).getDisplayLanguage(java.util.Locale.CHINESE).ifBlank { lang } else "音轨 ${list.size + 1}")
                        val details = buildString {
                            append(name)
                            if (format.channelCount > 0) {
                                append(when (format.channelCount) {
                                    1 -> " · 单声道"
                                    2 -> " · 立体声"
                                    6 -> " · 5.1声道"
                                    8 -> " · 7.1声道"
                                    else -> " · ${format.channelCount}声道"
                                })
                            }
                            format.sampleMimeType?.substringAfterLast('/')?.uppercase()?.takeIf { it.isNotBlank() }?.let {
                                append(" ($it)")
                            }
                        }
                        list.add(AudioTrackChoice(
                            id = "${groupIdx}_$i",
                            label = details,
                            language = lang,
                            channels = format.channelCount,
                            mimeType = format.sampleMimeType.orEmpty(),
                            selected = group.isTrackSelected(i),
                            groupIndex = groupIdx,
                            trackIndex = i
                        ))
                    }
                }
            }
        }
        mutable.update { it.copy(audioTracks = list) }
    }
    fun selectAudioTrack(track: AudioTrackChoice) {
        val exo = player ?: return
        val targetGroup = exo.currentTracks.groups.getOrNull(track.groupIndex) ?: return
        val override = TrackSelectionOverride(targetGroup.mediaTrackGroup, track.trackIndex)
        exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
            .setOverrideForType(override)
            .build()
    }
    private fun flush(ended: Boolean) {
        val item = mutable.value.item ?: return
        val exo = player ?: return
        if (!loaded) return
        val client = api ?: return
        val id = identity(item).takeIf { it.isNotBlank() } ?: return
        val rawId = id.idOrRaw()
        val position = (pendingSeekPosition ?: exo.currentPosition).coerceAtLeast(0)
        val duration = exo.duration.takeIf { it > 0 && it != C.TIME_UNSET } ?: mutable.value.duration
        val delta = elapsed
        val seekCount = seeks
        val follow = isFollow(item)
        val completed = ended || endedSession
        if (!completed && delta <= 0.0 && seekCount == 0 && position == lastFlushedPosition) return
        elapsed = 0.0
        seeks = 0
        lastFlushedPosition = position
        val payload = JSONObject().put(if (follow) "item" else "id", rawId).put("position", position / 1000.0).put("duration", duration / 1000.0).put("delta", delta).put("ended", completed).put("seeks", seekCount)
        val reportGeneration = generation
        reporting = app.outgoing.launch {
            try {
                reportLock.withLock {
                    app.database.dao().position(PlaybackPosition(client.profile.id, if (follow) "follow" else "item", id, edition(item), if (completed) 0 else position))
                    withTimeout(20000) { client.post(if (follow) "/api/follow/activity" else "/api/activity", payload) }
                }
            } catch (error: Exception) {
                if (reportGeneration == generation && mutable.value.item != null)
                    mutable.update { it.copy(error = "观看记录未保存：${error.localizedMessage}。为避免重复累计，未自动重试。") }
            }
        }
    }
    private fun cleanupSubtitleCache() {
        val tracked = tempSubtitleFiles.toList()
        tempSubtitleFiles.clear()
        val dir = File(app.cacheDir, "subtitles")
        app.outgoing.launch {
            tracked.forEach { runCatching { it.delete() } }
            val cutoff = System.currentTimeMillis() - 24L * 60 * 60 * 1000
            dir.listFiles()?.forEach { file ->
                if (file.lastModified() < cutoff) runCatching { file.delete() }
            }
        }
    }
    fun close() {
        closing = true
        generation++; releaseGesture(); load?.cancel(); ticker?.cancel(); seekDispatchJob?.cancel(); seekDispatchJob = null
        flush(false)
        pendingSeekPosition = null
        lastTargetPosition = 0L
        lastSeekDispatchRealtime = 0L
        lastFlushedPosition = -1L
        autoRecoveryCount = 0
        usedExternalTicket = false
        val client = api; val previousSession = session
        player?.pause(); mediaSession?.release(); mediaSession = null; player?.release(); player = null
        if (client != null && previousSession.isNotEmpty()) app.outgoing.launch {
            runCatching { withTimeout(20000) { client.post("/api/stream-cancel?session=$previousSession") } }
        }
        cleanupSubtitleCache()
        activeSubtitles = emptyList()
        api = null; session = ""; loaded = false
        mutable.value = PlayingState()
    }
    override fun onCleared() { close(); super.onCleared() }
}
