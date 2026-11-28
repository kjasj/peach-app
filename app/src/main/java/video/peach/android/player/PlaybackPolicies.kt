package video.peach.android.player

import android.content.Context
import android.os.SystemClock
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.ui.AspectRatioFrameLayout
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject
import video.peach.android.data.MediaErrors
import video.peach.android.data.PeachClient
import video.peach.android.data.PlaybackPreferences
import video.peach.android.data.text
import java.util.Locale

internal const val MAX_SUBTITLE_BYTES = 4 * 1024 * 1024
internal const val MAX_AUTO_RECOVERIES = 2
internal const val SEEK_COALESCE_MS = 180L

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
) {
    fun withPreferences(prefs: PlaybackPreferences): PlayingState = copy(
        fastSeek = prefs.fastSeek,
        resizeMode = prefs.resizeMode,
        subtitleSize = prefs.subtitleSize,
        subtitleColor = prefs.subtitleColor,
        subtitleBackground = prefs.subtitleBackground,
        subtitleEdge = prefs.subtitleEdge,
        subtitleFont = prefs.subtitleFont
    )
}

internal data class RecoveryPlan(
    val safePositionMs: Long,
    val decoderOrContainer: Boolean,
    val needSessionRefresh: Boolean,
    val nextMode: String
)

internal fun computeRecoveryPlan(
    rawPos: Long,
    durationMs: Long,
    errorCode: Int,
    httpStatus: Int?,
    autoRecoveryCount: Int,
    maxRecoveries: Int,
    usedExternalTicket: Boolean,
    hadPlayed: Boolean,
    isFollow: Boolean,
    requestedMode: String
): RecoveryPlan {
    val isRangeOutOfBounds = errorCode == PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE || httpStatus == 416
    val safePos = if (isRangeOutOfBounds && durationMs > 2500L) {
        rawPos.coerceAtMost(durationMs - 2000L).coerceAtLeast(0L)
    } else {
        clampSeekPosition(rawPos, durationMs)
    }
    val decoderOrContainer = isDecoderOrContainerPlaybackError(errorCode)
    val needSessionRefresh = autoRecoveryCount >= maxRecoveries ||
        (usedExternalTicket && httpStatus in setOf(401, 403, 404, 410)) ||
        (!hadPlayed && usedExternalTicket && decoderOrContainer)
    val nextMode = if (!isFollow && decoderOrContainer) "hls" else requestedMode
    return RecoveryPlan(safePos, decoderOrContainer, needSessionRefresh, nextMode)
}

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
internal fun extractHttpError(error: Throwable, maxDepth: Int = 12): HttpDataSource.InvalidResponseCodeException? =
    generateSequence<Throwable>(error) { it.cause }
        .take(maxDepth)
        .filterIsInstance<HttpDataSource.InvalidResponseCodeException>()
        .firstOrNull()

@androidx.annotation.OptIn(UnstableApi::class)
internal fun formatPlaybackError(
    error: PlaybackException,
    http: HttpDataSource.InvalidResponseCodeException?
): String {
    val message = if (http != null) {
        val body = runCatching { JSONObject(http.responseBody.toString(Charsets.UTF_8)).text("error", "message") }.getOrDefault("")
        MediaErrors.http(http.responseCode, body)
    } else when (error.errorCode) {
        PlaybackException.ERROR_CODE_DECODER_INIT_FAILED, PlaybackException.ERROR_CODE_DECODING_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED, PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES ->
            "当前设备无法解码该视频，可尝试 HLS 播放或在详情页选择其他播放器。"
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED, PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
            "媒体连接中断或超时，请检查网络后重试。"
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED, PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED ->
            "无法解析视频容器，可尝试 HLS 播放或其他播放器。"
        else -> "播放器未能读取视频，请重试或尝试 HLS 播放。"
    }
    return "$message\n诊断编号：${error.errorCode}"
}

@androidx.annotation.OptIn(UnstableApi::class)
internal fun buildAudioTrackChoices(tracks: Tracks): List<AudioTrackChoice> {
    val list = mutableListOf<AudioTrackChoice>()
    for ((groupIdx, group) in tracks.groups.withIndex()) {
        if (group.type == C.TRACK_TYPE_AUDIO) {
            for (i in 0 until group.length) {
                if (group.isTrackSupported(i)) {
                    val format = group.getTrackFormat(i)
                    val lang = format.language?.takeIf { it.isNotBlank() && it != "und" } ?: ""
                    val name = format.label?.takeIf { it.isNotBlank() }
                        ?: (if (lang.isNotBlank()) Locale.forLanguageTag(lang).getDisplayLanguage(Locale.CHINESE).ifBlank { lang } else "音轨 ${list.size + 1}")
                    val details = buildString {
                        append(name)
                        if (format.channelCount > 0) {
                            append(
                                when (format.channelCount) {
                                    1 -> " · 单声道"
                                    2 -> " · 立体声"
                                    6 -> " · 5.1声道"
                                    8 -> " · 7.1声道"
                                    else -> " · ${format.channelCount}声道"
                                }
                            )
                        }
                        format.sampleMimeType?.substringAfterLast('/')?.uppercase()?.takeIf { it.isNotBlank() }?.let {
                            append(" ($it)")
                        }
                    }
                    list.add(
                        AudioTrackChoice(
                            id = "${groupIdx}_$i",
                            label = details,
                            language = lang,
                            channels = format.channelCount,
                            mimeType = format.sampleMimeType.orEmpty(),
                            selected = group.isTrackSelected(i),
                            groupIndex = groupIdx,
                            trackIndex = i
                        )
                    )
                }
            }
        }
    }
    return list
}

@androidx.annotation.OptIn(UnstableApi::class)
internal fun nextResizeMode(current: Int): Int = when (current) {
    AspectRatioFrameLayout.RESIZE_MODE_FIT -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
    AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_FILL
    else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
}

@androidx.annotation.OptIn(UnstableApi::class)
internal fun resizeModeLabel(mode: Int): String = when (mode) {
    AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> "裁剪铺满 (Crop)"
    AspectRatioFrameLayout.RESIZE_MODE_FILL -> "拉伸全屏 (Fill)"
    else -> "适应屏幕 (Fit)"
}

fun clampPipAspectRatio(width: Int, height: Int): Pair<Int, Int> {
    val w = width.coerceAtLeast(1)
    val h = height.coerceAtLeast(1)
    val ratio = w.toFloat() / h.toFloat()
    return when {
        ratio < 0.42f -> 100 to 239
        ratio > 2.38f -> 239 to 100
        else -> w to h
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
internal fun createPlaybackExoPlayer(
    context: Context,
    client: PeachClient,
    hadPlayedProvider: () -> Boolean
): ExoPlayer {
    val retryPolicy = createPlaybackRetryPolicy(hadPlayedProvider)
    val sourceFactory = DefaultMediaSourceFactory(DefaultDataSource.Factory(context, OkHttpDataSource.Factory(client.mediaHttp)))
        .setLoadErrorHandlingPolicy(retryPolicy)
    val loadControl = DefaultLoadControl.Builder()
        .setBufferDurationsMs(15_000, 50_000, 1_000, 1_500)
        .setPrioritizeTimeOverSizeThresholds(true)
        .setBackBuffer(10_000, true)
        .build()
    return ExoPlayer.Builder(context, DefaultRenderersFactory(context).setEnableDecoderFallback(true))
        .setLoadControl(loadControl)
        .setMediaSourceFactory(sourceFactory)
        .build()
        .apply {
            setSeekParameters(SeekParameters.CLOSEST_SYNC)
            setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
            setHandleAudioBecomingNoisy(true)
        }
}

@androidx.annotation.OptIn(UnstableApi::class)
internal fun createPlaybackRetryPolicy(hadPlayedProvider: () -> Boolean): LoadErrorHandlingPolicy =
    object : DefaultLoadErrorHandlingPolicy(6) {
        override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
            val http = extractHttpError(loadErrorInfo.exception, maxDepth = 8)
            if (http != null) {
                if (http.responseCode in setOf(408, 429, 500, 502, 503, 504) && loadErrorInfo.errorCount <= 6) {
                    val exponent = (loadErrorInfo.errorCount - 1).coerceIn(0, 4)
                    return minOf(400L * (1L shl exponent), 4000L)
                }
                if (!hadPlayedProvider() && http.responseCode in setOf(401, 403, 404, 410)) {
                    return C.TIME_UNSET
                }
            }
            return super.getRetryDelayMsFor(loadErrorInfo)
        }
    }

@androidx.annotation.OptIn(UnstableApi::class)
internal class SeekCoalescer {
    private var dispatchJob: Job? = null
    var pendingPosition: Long? = null
        private set
    var lastTargetPosition: Long = 0L
        private set
    private var lastDispatchRealtime: Long = 0L

    fun reset(initialTarget: Long = 0L) {
        dispatchJob?.cancel()
        dispatchJob = null
        pendingPosition = null
        lastTargetPosition = initialTarget
        lastDispatchRealtime = 0L
    }

    fun consumePendingOr(fallback: Long): Long {
        dispatchJob?.cancel()
        dispatchJob = null
        return (pendingPosition ?: fallback).also { pendingPosition = null }
    }

    fun updatePlayingPosition(position: Long) {
        if (pendingPosition == null) lastTargetPosition = position.coerceAtLeast(0L)
    }

    fun onSeekDispatched(target: Long) {
        pendingPosition = null
        lastTargetPosition = target
        lastDispatchRealtime = SystemClock.elapsedRealtime()
    }

    fun resumePosition(playerPosition: Long?, statePosition: Long): Long =
        pendingPosition ?: lastTargetPosition.takeIf { it > 0 } ?: playerPosition?.coerceAtLeast(0)?.takeIf { it > 0 } ?: statePosition

    fun enqueue(scope: CoroutineScope, exo: ExoPlayer, target: Long, isClosing: () -> Boolean) {
        lastTargetPosition = target
        pendingPosition = target
        val now = SystemClock.elapsedRealtime()
        val elapsed = now - lastDispatchRealtime
        val busyBuffering = exo.playbackState == Player.STATE_BUFFERING && elapsed < 400L
        if (elapsed >= SEEK_COALESCE_MS && !busyBuffering) {
            dispatchJob?.cancel(); dispatchJob = null
            onSeekDispatched(target)
            exo.seekTo(target)
        } else {
            dispatchJob?.cancel()
            val waitMs = if (busyBuffering) 220L else (SEEK_COALESCE_MS - elapsed).coerceAtLeast(60L)
            dispatchJob = scope.launch {
                delay(waitMs)
                val next = pendingPosition ?: return@launch
                if (!isClosing()) {
                    onSeekDispatched(next)
                    exo.seekTo(next)
                }
            }
        }
    }
}
