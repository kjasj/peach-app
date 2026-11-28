package video.peach.android.player

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.*
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.session.MediaSession
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONObject
import video.peach.android.data.*
import java.util.UUID

@androidx.annotation.OptIn(UnstableApi::class)
class PlaybackViewModel(application: Application) : AndroidViewModel(application) {
    private val context = application
    private val app = application as AppContainer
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
    private var autoRecoveryCount: Int = 0
    private var usedExternalTicket: Boolean = false
    private var closing = false
    private var requestedMode = "auto"
    private var reportPlayOnStart = true
    private val seekCoalescer = SeekCoalescer()
    private val subtitles = SubtitleManager(app.appCacheDir)
    private val watchTracker = WatchSessionTracker()
    val gestures = GestureMachine()

    fun open(client: PeachClient, item: JSONObject, fixed: Float, boost: Float, mode: String = "auto", resumeOverride: Long? = null, countPlay: Boolean = true) {
        openInternal(client, item, fixed, boost, mode, resumeOverride, countPlay, preserveUi = false, initialRecoveryCount = 0)
    }

    private fun openInternal(
        client: PeachClient, item: JSONObject, fixed: Float, boost: Float, mode: String = "auto",
        resumeOverride: Long? = null, countPlay: Boolean = true, preserveUi: Boolean = false, initialRecoveryCount: Int = 0
    ) {
        val currentSnapshot = mutable.value
        val preservedTracks = if (preserveUi) subtitles.activeTracks else emptyList()
        val prevSubtitleLabel = if (preserveUi) currentSnapshot.subtitleLabel else "关闭字幕"
        close()
        val currentGeneration = ++generation
        api = client; session = UUID.randomUUID().toString(); requestedMode = mode; reportPlayOnStart = countPlay
        watchTracker.reset(); closing = false; autoRecoveryCount = initialRecoveryCount; usedExternalTicket = false
        seekCoalescer.reset(resumeOverride ?: 0L)
        if (preserveUi && preservedTracks.isNotEmpty()) subtitles.restoreActive(preservedTracks)
        mutable.value = PlayingState(
            item = item, loading = true, speed = fixed, boostSpeed = boost,
            full = preserveUi && currentSnapshot.full, mini = preserveUi && currentSnapshot.mini,
            pip = preserveUi && currentSnapshot.pip, locked = preserveUi && currentSnapshot.locked,
            subtitleLabel = prevSubtitleLabel
        )
        val exo = createPlaybackExoPlayer(context, client) { watchTracker.hadPlayed }
        player = exo
        mediaSession = MediaSession.Builder(context, exo).build()
        attachListener(exo, client, item, currentGeneration)
        startLoad(exo, client, item, fixed, mode, resumeOverride, preservedTracks, currentGeneration)
    }

    private fun attachListener(exo: ExoPlayer, client: PeachClient, item: JSONObject, currentGeneration: Int) {
        exo.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                mutable.update { it.copy(playing = isPlaying) }
                if (isPlaying) autoRecoveryCount = 0
                if (isPlaying && watchTracker.markFirstPlay()) {
                    val rawId = identity(item).takeIf { it.isNotBlank() }?.idOrRaw()
                    if (reportPlayOnStart && rawId != null) viewModelScope.launch {
                        val follow = isFollow(item)
                        runCatching { client.post(if (follow) ApiRoutes.FOLLOW_PLAY else ApiRoutes.PLAY, JSONObject().put(if (follow) "item" else "id", rawId)) }
                            .onFailure { error -> mutable.update { it.copy(error = "播放次数未保存：${error.localizedMessage}") } }
                    }
                }
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (shouldFlushOnPlayWhenReadyChange(playWhenReady, exo.playbackState, watchTracker.loaded, watchTracker.hadPlayed, closing)) {
                    flush(false)
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                mutable.update { it.copy(loading = playbackState == Player.STATE_BUFFERING) }
                if (playbackState == Player.STATE_READY) watchTracker.markReady()
                if (playbackState == Player.STATE_ENDED) {
                    watchTracker.markEnded()
                    flush(true)
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                val http = extractHttpError(error)
                val httpStatus = http?.responseCode
                if (!closing && currentGeneration == generation && shouldAutoRecoverPlayback(
                        watchTracker.hadPlayed, autoRecoveryCount, MAX_AUTO_RECOVERIES, error.errorCode, httpStatus, usedExternalTicket
                    )
                ) {
                    scheduleAutoRecovery(exo, client, item, currentGeneration, error.errorCode, httpStatus)
                    return
                }
                mutable.update { it.copy(loading = false, fatalError = true, error = formatPlaybackError(error, http)) }
                releaseGesture()
            }

            override fun onTracksChanged(tracks: Tracks) {
                mutable.update { it.copy(audioTracks = buildAudioTrackChoices(tracks)) }
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    mutable.update { it.copy(videoWidth = videoSize.width, videoHeight = videoSize.height) }
                }
            }
        })
    }

    private fun scheduleAutoRecovery(
        exo: ExoPlayer,
        client: PeachClient,
        item: JSONObject,
        currentGeneration: Int,
        errorCode: Int,
        httpStatus: Int?
    ) {
        autoRecoveryCount++
        val dur = exo.duration.takeIf { it > 0 && it != C.TIME_UNSET } ?: mutable.value.duration
        val plan = computeRecoveryPlan(
            rawPos = resumePositionForReopen(),
            durationMs = dur,
            errorCode = errorCode,
            httpStatus = httpStatus,
            autoRecoveryCount = autoRecoveryCount,
            maxRecoveries = MAX_AUTO_RECOVERIES,
            usedExternalTicket = usedExternalTicket,
            hadPlayed = watchTracker.hadPlayed,
            isFollow = isFollow(item),
            requestedMode = requestedMode
        )
        val shouldPlay = exo.playWhenReady
        releaseGesture()
        mutable.update { it.copy(loading = true, error = null, fatalError = false) }
        viewModelScope.launch {
            if (!plan.needSessionRefresh) {
                delay(250)
                if (currentGeneration != generation || player !== exo || closing) return@launch
                if (plan.decoderOrContainer) exo.stop()
                seekCoalescer.onSeekDispatched(plan.safePositionMs)
                exo.seekTo(plan.safePositionMs)
                exo.prepare()
                exo.playWhenReady = shouldPlay
            } else {
                delay(400)
                if (currentGeneration != generation || closing) return@launch
                openInternal(client, item, mutable.value.speed, mutable.value.boostSpeed, plan.nextMode, plan.safePositionMs, reportPlayOnStart && !watchTracker.hadPlayed, preserveUi = true, initialRecoveryCount = autoRecoveryCount)
            }
        }
    }

    private fun startLoad(
        exo: ExoPlayer,
        client: PeachClient,
        item: JSONObject,
        fixed: Float,
        mode: String,
        resumeOverride: Long?,
        preservedTracks: List<MediaItem.SubtitleConfiguration>,
        currentGeneration: Int
    ) {
        load = viewModelScope.launch {
            try {
                val prefs = app.preferences.readPlaybackPreferences()
                exo.setSeekParameters(if (prefs.fastSeek) SeekParameters.CLOSEST_SYNC else SeekParameters.EXACT)
                mutable.update { it.withPreferences(prefs) }
                val resolved = StreamResolver.resolve(client, item, mode, session) { unusedSession ->
                    app.outgoing.launch { runCatching { withTimeout(20_000) { client.cancelStreamSession(unusedSession) } } }
                }
                if (currentGeneration != generation) return@launch
                mediaUri = resolved.uri
                mime = resolved.mimeType
                usedExternalTicket = resolved.usedExternalTicket
                session = resolved.activeSession
                mutable.update { it.copy(direct = resolved.isDirect) }

                val follow = isFollow(item)
                val id = identity(item)
                val saved = app.database.dao().position(client.profile.id, if (follow) "follow" else "item", id, StreamResolver.editionKey(item))
                val metaDuration = (item.optDouble("duration", 0.0) * 1000).toLong()
                val rawResume = resumeOverride ?: saved?.milliseconds ?: (item.optDouble("leave_ratio", 0.0) * item.optDouble("duration", 0.0) * 1000).toLong()
                val resume = if (rawResume > 0) clampSeekPosition(rawResume, metaDuration) else 0L
                seekCoalescer.reset(resume)
                exo.setMediaItem(buildMediaItem(item, preservedTracks))
                exo.setPlaybackSpeed(fixed)
                exo.prepare()
                if (resume > 0) exo.seekTo(resume)
                exo.playWhenReady = true
                mutable.update { it.copy(loading = false, position = resume) }

                startTicker(exo, metaDuration)
                StreamResolver.launchMetadataLoads(
                    scope = this, client = client, follow = follow, id = id,
                    onTimeline = { meta -> if (currentGeneration == generation) mutable.update { it.copy(timeline = meta) } },
                    onSubtitles = { rows -> if (currentGeneration == generation) mutable.update { it.copy(subtitles = rows) } },
                    onEditions = { rows -> if (currentGeneration == generation) mutable.update { it.copy(editions = rows) } },
                    onParts = { rows -> if (currentGeneration == generation) mutable.update { it.copy(parts = rows) } },
                    onQualities = { rows -> if (currentGeneration == generation) mutable.update { it.copy(qualities = rows) } }
                )
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                val message = if (error is PeachError) MediaErrors.http(error.status, error.message.orEmpty()) else "无法连接播放来源，请检查网络后重试。"
                if (currentGeneration == generation) mutable.update { it.copy(loading = false, fatalError = true, error = "获取播放地址失败：$message") }
            }
        }
    }

    private fun startTicker(exo: ExoPlayer, metaDuration: Long) {
        ticker = viewModelScope.launch {
            var nextReport = SystemClock.elapsedRealtime() + 10_000
            var lastMediaPosition = exo.currentPosition
            while (isActive && player === exo) {
                delay(500)
                val now = SystemClock.elapsedRealtime()
                val mediaPosition = exo.currentPosition
                if (exo.isPlaying) {
                    watchTracker.recordElapsedDelta(mediaPosition - lastMediaPosition)
                    seekCoalescer.updatePlayingPosition(mediaPosition)
                }
                lastMediaPosition = mediaPosition
                mutable.update {
                    it.copy(
                        position = seekCoalescer.pendingPosition ?: exo.currentPosition.coerceAtLeast(0),
                        duration = exo.duration.takeIf { value -> value > 0 && value != C.TIME_UNSET } ?: metaDuration.coerceAtLeast(0),
                        buffered = exo.bufferedPosition.coerceAtLeast(0)
                    )
                }
                if (now >= nextReport) { flush(false); nextReport = now + 10_000 }
            }
        }
    }

    private fun buildMediaItem(item: JSONObject, subtitleTracks: List<MediaItem.SubtitleConfiguration>): MediaItem =
        MediaItem.Builder().setUri(mediaUri).setMimeType(mime).setMediaId(identity(item)).setSubtitleConfigurations(subtitleTracks)
            .setMediaMetadata(MediaMetadata.Builder().setTitle(item.displayTitle()).build()).build()

    fun isFollow(item: JSONObject) = item.isFollowRecord()
    fun identity(item: JSONObject) = item.mediaIdentity()

    private fun resumePositionForReopen(): Long =
        seekCoalescer.resumePosition(player?.currentPosition, mutable.value.position)

    fun chooseSubtitle(path: String?, label: String = "关闭字幕", format: String = "") {
        val exo = player ?: return
        val item = mutable.value.item ?: return
        val position = seekCoalescer.consumePendingOr(exo.currentPosition)
        val playing = exo.playWhenReady
        val tracks = subtitles.select(api, path, label, format)
        exo.setMediaItem(buildMediaItem(item, tracks), position)
        exo.prepare(); exo.playWhenReady = playing
        mutable.update { it.copy(subtitleLabel = label) }
    }

    fun importSubtitle(name: String, bytes: ByteArray) {
        val client = api ?: return
        viewModelScope.launch {
            try {
                val uri = subtitles.import(client, name, bytes)
                chooseSubtitle(uri.toString(), name, "vtt")
            } catch (error: Exception) { if (error is CancellationException) throw error; mutable.update { it.copy(error = error.localizedMessage) } }
        }
    }

    suspend fun searchSubtitles(query: String) = subtitles.search(api, query)
    suspend fun subtitleFiles(id: String) = subtitles.files(api, id)

    fun quality(height: Int) {
        val item = mutable.value.item ?: return
        if (!isFollow(item)) return
        val client = api ?: return
        val exo = player ?: return
        flush(false)
        mediaUri = client.resolve("${ApiRoutes.FOLLOW_STREAM}?id=${identity(item)}&quality=$height${StreamResolver.mediaParameter(item)}")
        val position = seekCoalescer.consumePendingOr(exo.currentPosition)
        exo.setMediaItem(buildMediaItem(item, subtitles.activeTracks), position)
        exo.setPlaybackSpeed(mutable.value.speed)
        exo.prepare(); exo.play()
    }

    fun compatibility() {
        val client = api ?: return; val item = mutable.value.item ?: return
        openInternal(client, item, mutable.value.speed, mutable.value.boostSpeed, "hls", resumePositionForReopen(), countPlay = false, preserveUi = true, initialRecoveryCount = 0)
    }

    fun direct() {
        val client = api ?: return; val item = mutable.value.item ?: return
        openInternal(client, item, mutable.value.speed, mutable.value.boostSpeed, "auto", resumePositionForReopen(), countPlay = false, preserveUi = true, initialRecoveryCount = 0)
    }

    fun currentClient(): PeachClient? = api

    fun retry() {
        val client = api ?: return; val item = mutable.value.item ?: return
        openInternal(client, item, mutable.value.speed, mutable.value.boostSpeed, requestedMode, resumeOverride = resumePositionForReopen(), countPlay = reportPlayOnStart && !watchTracker.hadPlayed, preserveUi = true, initialRecoveryCount = 0)
    }

    fun speed(value: Float) {
        releaseGesture(); player?.setPlaybackSpeed(value); mutable.update { it.copy(speed = value) }
        viewModelScope.launch { app.preferences.setFixedSpeed(value) }
    }

    fun setFastSeek(enabled: Boolean) {
        player?.setSeekParameters(if (enabled) SeekParameters.CLOSEST_SYNC else SeekParameters.EXACT)
        mutable.update { it.copy(fastSeek = enabled) }
        viewModelScope.launch { app.preferences.setFastSeek(enabled) }
    }

    fun toggle() { player?.let { if (it.isPlaying) it.pause() else it.play() } }

    fun seek(value: Long) {
        releaseGesture()
        val exoDur = player?.duration?.takeIf { it > 0 && it != C.TIME_UNSET } ?: 0L
        val target = clampSeekPosition(value, if (exoDur > 0L) exoDur else mutable.value.duration)
        watchTracker.recordSeek()
        mutable.update { it.copy(position = target) }
        val exo = player ?: return
        seekCoalescer.enqueue(viewModelScope, exo, target) { player !== exo || closing }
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
        viewModelScope.launch { app.preferences.setSubtitleStyle(size, color, background, edge, font) }
    }

    fun cycleResizeMode(): String {
        val next = nextResizeMode(mutable.value.resizeMode)
        mutable.update { it.copy(resizeMode = next) }
        viewModelScope.launch { app.preferences.setResizeMode(next) }
        return resizeModeLabel(next)
    }

    fun setResizeMode(mode: Int) {
        mutable.update { it.copy(resizeMode = mode) }
        viewModelScope.launch { app.preferences.setResizeMode(mode) }
    }

    fun resizeModeLabel(mode: Int = mutable.value.resizeMode): String = video.peach.android.player.resizeModeLabel(mode)

    fun selectAudioTrack(track: AudioTrackChoice) {
        val exo = player ?: return
        val targetGroup = exo.currentTracks.groups.getOrNull(track.groupIndex) ?: return
        exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon().setOverrideForType(TrackSelectionOverride(targetGroup.mediaTrackGroup, track.trackIndex)).build()
    }

    private fun flush(ended: Boolean) {
        val item = mutable.value.item ?: return; val exo = player ?: return; val client = api ?: return
        val position = (seekCoalescer.pendingPosition ?: exo.currentPosition).coerceAtLeast(0)
        val duration = exo.duration.takeIf { it > 0 && it != C.TIME_UNSET } ?: mutable.value.duration
        val reportGeneration = generation
        reporting = watchTracker.flush(app.outgoing, app.database.dao(), client, item, position, duration, ended) { error ->
            if (reportGeneration == generation && mutable.value.item != null) {
                mutable.update { it.copy(error = "观看记录未保存：${error.localizedMessage}。为避免重复累计，未自动重试。") }
            }
        } ?: reporting
    }

    fun close() {
        closing = true
        generation++; releaseGesture(); load?.cancel(); ticker?.cancel()
        flush(false)
        seekCoalescer.reset()
        autoRecoveryCount = 0; usedExternalTicket = false
        val client = api; val previousSession = session
        player?.pause(); mediaSession?.release(); mediaSession = null; player?.release(); player = null
        if (client != null && previousSession.isNotEmpty()) app.outgoing.launch {
            runCatching { withTimeout(20_000) { client.cancelStreamSession(previousSession) } }
        }
        subtitles.cleanupCache(app.outgoing)
        subtitles.resetActive()
        api = null; session = ""; watchTracker.reset()
        mutable.value = PlayingState()
    }

    override fun onCleared() { close(); super.onCleared() }
}
