package video.peach.android

import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.ui.AspectRatioFrameLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import video.peach.android.player.clampPipAspectRatio
import video.peach.android.player.clampSeekPosition
import video.peach.android.player.nextResizeMode
import video.peach.android.player.resizeModeLabel
import video.peach.android.player.resolveStreamPlanMime
import video.peach.android.player.shouldAutoRecoverPlayback
import video.peach.android.player.shouldFlushOnPlayWhenReadyChange

class PlaybackSeekResilienceTest {

    @Test fun clampSeekPositionLeavesEofMarginAndHandlesShortOrUnknownDurations() {
        assertEquals(0L, clampSeekPosition(-5000L, 60_000L))
        assertEquals(12_345L, clampSeekPosition(12_345L, 60_000L))
        assertEquals(59_500L, clampSeekPosition(60_000L, 60_000L))
        assertEquals(59_500L, clampSeekPosition(75_000L, 60_000L))

        assertEquals(900L, clampSeekPosition(1_000L, 1_000L))
        assertEquals(0L, clampSeekPosition(1_000L, 50L))

        assertEquals(0L, clampSeekPosition(-10L, 0L))
        assertEquals(25_000L, clampSeekPosition(25_000L, 0L))
        assertEquals(25_000L, clampSeekPosition(25_000L, -1L))
    }

    @Test fun resolveStreamPlanMimeRespectsActualProtocolAndFallbackMimeType() {
        assertEquals(MimeTypes.APPLICATION_M3U8, resolveStreamPlanMime("hls", ""))
        assertEquals(MimeTypes.APPLICATION_M3U8, resolveStreamPlanMime("hls", "video/mp4"))
        assertEquals("video/mp4", resolveStreamPlanMime("range", "video/mp4"))
        assertNull(resolveStreamPlanMime("range", ""))
        assertNull(resolveStreamPlanMime("", "   "))
    }

    @Test fun flushTriggersOnlyOnGenuinePauseNotSeekBufferingOrEnded() {
        // Seeking pushes exo into STATE_BUFFERING -> isPlaying becomes false while playWhenReady stays true.
        assertFalse(
            shouldFlushOnPlayWhenReadyChange(
                playWhenReady = true,
                playbackState = Player.STATE_BUFFERING,
                loaded = true,
                hadPlayed = true,
                closing = false
            )
        )
        // Normal ended session is flushed explicitly in STATE_ENDED branch.
        assertFalse(
            shouldFlushOnPlayWhenReadyChange(
                playWhenReady = false,
                playbackState = Player.STATE_ENDED,
                loaded = true,
                hadPlayed = true,
                closing = false
            )
        )
        // Genuine pause while loaded and active should flush.
        assertTrue(
            shouldFlushOnPlayWhenReadyChange(
                playWhenReady = false,
                playbackState = Player.STATE_READY,
                loaded = true,
                hadPlayed = true,
                closing = false
            )
        )
        assertTrue(
            shouldFlushOnPlayWhenReadyChange(
                playWhenReady = false,
                playbackState = Player.STATE_BUFFERING,
                loaded = true,
                hadPlayed = true,
                closing = false
            )
        )
        assertFalse(
            shouldFlushOnPlayWhenReadyChange(
                playWhenReady = false,
                playbackState = Player.STATE_READY,
                loaded = false,
                hadPlayed = true,
                closing = false
            )
        )
        assertFalse(
            shouldFlushOnPlayWhenReadyChange(
                playWhenReady = false,
                playbackState = Player.STATE_READY,
                loaded = true,
                hadPlayed = true,
                closing = true
            )
        )
    }

    @Test fun autoRecoveryHandlesMidPlaybackTransientErrorsWithoutMaskingInitialMissingFiles() {
        // Transient network/range/429/503/decoder errors after playback started -> recover silently
        assertTrue(
            shouldAutoRecoverPlayback(
                hadPlayed = true,
                autoRecoveryCount = 0,
                maxRecoveries = 2,
                errorCode = PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                httpStatus = null,
                usedExternalTicket = false
            )
        )
        assertTrue(
            shouldAutoRecoverPlayback(
                hadPlayed = true,
                autoRecoveryCount = 0,
                maxRecoveries = 2,
                errorCode = PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE,
                httpStatus = 416,
                usedExternalTicket = false
            )
        )
        assertTrue(
            shouldAutoRecoverPlayback(
                hadPlayed = true,
                autoRecoveryCount = 1,
                maxRecoveries = 2,
                errorCode = PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
                httpStatus = 503,
                usedExternalTicket = false
            )
        )
        assertTrue(
            shouldAutoRecoverPlayback(
                hadPlayed = true,
                autoRecoveryCount = 0,
                maxRecoveries = 2,
                errorCode = PlaybackException.ERROR_CODE_DECODING_FAILED,
                httpStatus = null,
                usedExternalTicket = false
            )
        )
        // Bounded retries -> stop after maxRecoveries
        assertFalse(
            shouldAutoRecoverPlayback(
                hadPlayed = true,
                autoRecoveryCount = 2,
                maxRecoveries = 2,
                errorCode = PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
                httpStatus = null,
                usedExternalTicket = false
            )
        )
        // Session auth expiry must prompt user rather than loop
        assertFalse(
            shouldAutoRecoverPlayback(
                hadPlayed = true,
                autoRecoveryCount = 0,
                maxRecoveries = 2,
                errorCode = PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
                httpStatus = 401,
                usedExternalTicket = false
            )
        )
        // Initial missing file (404) fails fast
        assertFalse(
            shouldAutoRecoverPlayback(
                hadPlayed = false,
                autoRecoveryCount = 0,
                maxRecoveries = 2,
                errorCode = PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
                httpStatus = 404,
                usedExternalTicket = false
            )
        )
        // External ticket expiry/rejection refreshes session cleanly
        assertTrue(
            shouldAutoRecoverPlayback(
                hadPlayed = true,
                autoRecoveryCount = 0,
                maxRecoveries = 2,
                errorCode = PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
                httpStatus = 403,
                usedExternalTicket = true
            )
        )
        // Initial raw external ticket decoder/container failure falls back to HLS
        assertTrue(
            shouldAutoRecoverPlayback(
                hadPlayed = false,
                autoRecoveryCount = 0,
                maxRecoveries = 2,
                errorCode = PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
                httpStatus = null,
                usedExternalTicket = true
            )
        )
    }

    @Test fun pipAspectRatioClampsToSystemBoundsAndResizeModeCycles() {
        assertEquals(100 to 239, clampPipAspectRatio(100, 400))
        assertEquals(239 to 100, clampPipAspectRatio(1000, 100))
        assertEquals(1920 to 1080, clampPipAspectRatio(1920, 1080))
        assertEquals(1 to 1, clampPipAspectRatio(0, -5))

        assertEquals(AspectRatioFrameLayout.RESIZE_MODE_ZOOM, nextResizeMode(AspectRatioFrameLayout.RESIZE_MODE_FIT))
        assertEquals(AspectRatioFrameLayout.RESIZE_MODE_FILL, nextResizeMode(AspectRatioFrameLayout.RESIZE_MODE_ZOOM))
        assertEquals(AspectRatioFrameLayout.RESIZE_MODE_FIT, nextResizeMode(AspectRatioFrameLayout.RESIZE_MODE_FILL))
        assertTrue(resizeModeLabel(AspectRatioFrameLayout.RESIZE_MODE_FIT).contains("Fit"))
        assertTrue(resizeModeLabel(AspectRatioFrameLayout.RESIZE_MODE_ZOOM).contains("Crop"))
        assertTrue(resizeModeLabel(AspectRatioFrameLayout.RESIZE_MODE_FILL).contains("Fill"))
    }
}
