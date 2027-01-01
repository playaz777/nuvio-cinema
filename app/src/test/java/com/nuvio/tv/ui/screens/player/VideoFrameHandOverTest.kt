package com.nuvio.tv.ui.screens.player

import android.content.Context
import androidx.media3.common.util.Clock
import androidx.media3.exoplayer.video.VideoFrameReleaseControl
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The bundled ExoPlayer is patched by scripts/patch_exoplayer_frame_release.py. Fails if the
 * library is replaced by an unpatched one, which skips frames of 24 fps video on a 24 Hz display.
 */
class VideoFrameHandOverTest {
    @Test
    fun `a frame is held until it is at most 40 ms early`() {
        assertEquals(VideoFrameReleaseControl.FRAME_RELEASE_TRY_AGAIN_LATER, actionFor(earlyUs = 49_000))
        assertEquals(VideoFrameReleaseControl.FRAME_RELEASE_TRY_AGAIN_LATER, actionFor(earlyUs = 41_000))
        assertEquals(VideoFrameReleaseControl.FRAME_RELEASE_SCHEDULED, actionFor(earlyUs = 40_000))
        assertEquals(VideoFrameReleaseControl.FRAME_RELEASE_SCHEDULED, actionFor(earlyUs = 30_000))
    }

    private fun actionFor(earlyUs: Long): Int {
        val context = mockk<Context>(relaxed = true)
        every { context.applicationContext } returns context
        every { context.getSystemService(any<String>()) } returns null
        val clock = mockk<Clock>(relaxed = true)
        every { clock.elapsedRealtime() } returns 1_000L
        every { clock.nanoTime() } returns 1_000_000_000L
        val evaluator = object : VideoFrameReleaseControl.FrameTimingEvaluator {
            override fun shouldForceReleaseFrame(earlyUs: Long, elapsedSinceLastReleaseUs: Long) = false
            override fun shouldDropFrame(earlyUs: Long, elapsedRealtimeUs: Long, isLastFrame: Boolean) = false
            override fun shouldIgnoreFrame(
                earlyUs: Long,
                positionUs: Long,
                elapsedRealtimeUs: Long,
                isLastFrame: Boolean,
                treatDroppedBuffersAsSkipped: Boolean,
            ) = false
        }
        val control = VideoFrameReleaseControl(context, evaluator, 0L)
        control.setClock(clock)
        control.setOutputSurface(mockk(relaxed = true))
        control.onStarted()
        val info = VideoFrameReleaseControl.FrameReleaseInfo()
        // The first frame goes out at once; later ones are scheduled.
        control.getFrameReleaseAction(0L, 0L, 1_000_000L, 0L, false, false, info)
        control.onFrameReleasedIsFirstFrame()
        return control.getFrameReleaseAction(100_000L + earlyUs, 100_000L, 1_000_000L, 0L, false, false, info)
    }
}
