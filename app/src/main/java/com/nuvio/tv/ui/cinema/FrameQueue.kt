package com.nuvio.tv.ui.cinema

import android.os.Build
import android.util.Log
import android.view.SurfaceControl
import android.view.View
import androidx.annotation.RequiresApi

/**
 * Decides when to hold back one frame so that the display can catch up.
 *
 * One late frame during a continuous animation leaves a finished frame waiting in the queue, and every
 * frame after it is shown a refresh too late until the motion stops. Producing nothing for a single
 * refresh drains that frame: the display shows the waiting one, so nothing is dropped on screen.
 */
internal class FrameQueueRecovery {
    private var generation = 0
    private var framesSinceProbe = 0
    private var probing = false
    private var high = 0
    private var wait = 0
    private var latest = 0f
    private var every = PROBE_EVERY
    private var before = 0f
    private var failures = 0

    /** Call when motion starts. An idle screen has an empty queue, so older readings no longer count. */
    fun onMotionStart() {
        generation++
        framesSinceProbe = 0
        probing = false
        high = 0
        every = PROBE_EVERY
        before = 0f
    }

    /** True when this frame should be left out. */
    fun shouldHold(): Boolean {
        if (wait > 0) wait--
        if (high < CONFIRMATIONS || wait > 0) return false
        generation++
        probing = false
        high = 0
        before = latest
        // The frame after the gap is the first one that can show whether it worked.
        every = PROBE_EVERY
        framesSinceProbe = every - 1
        return true
    }

    /** Returns a token when the frame being produced should be timed, or -1. */
    fun probe(): Int {
        framesSinceProbe++
        if (framesSinceProbe >= PROBE_TIMEOUT) probing = false
        if (probing || framesSinceProbe < every) return -1
        framesSinceProbe = 0
        probing = true
        return ++generation
    }

    /** [refreshes] is the time from the frame's start until the display took it, in refresh intervals. */
    fun onLatched(token: Int, refreshes: Float) {
        if (token != generation || !probing) return
        probing = false
        if (before > 0f) {
            // Holding a frame must pay off. Where it does not, try less and less often.
            if (refreshes > before - 0.5f) {
                failures = (failures + 1).coerceAtMost(MAX_FAILURES)
                wait = BACKOFF_FRAMES shl failures
            } else {
                failures = 0
            }
            before = 0f
        }
        if (refreshes > QUEUED_ABOVE) {
            high++
            latest = refreshes
            every = PROBE_EVERY
        } else {
            high = 0
            every = PROBE_EVERY_WHEN_CLEAR
        }
    }

    internal companion object {
        /**
         * Measured on the Chromecast with Google TV: 2.1 refreshes with an empty queue, 3.1 with one frame
         * waiting. Where an empty queue reads higher than this, holding does not help and backs off.
         */
        const val QUEUED_ABOVE = 2.6f
        const val CONFIRMATIONS = 2
        const val PROBE_EVERY = 3
        const val PROBE_EVERY_WHEN_CLEAR = 10
        const val PROBE_TIMEOUT = 20
        const val BACKOFF_FRAMES = 30
        const val MAX_FAILURES = 6
    }
}

/** Times frames with SurfaceFlinger's own commit callback. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal class FrameLatchProbe(private val view: View, private val onLatched: (token: Int, refreshes: Float) -> Unit) {
    /** Call while producing a frame that is certain to draw. */
    fun attach(token: Int, frameNanos: Long) {
        val root = view.rootSurfaceControl ?: return
        val interval = 1e9f / (view.display?.refreshRate?.takeIf { it > 1f } ?: 60f)
        val transaction = SurfaceControl.Transaction()
        transaction.addTransactionCommittedListener({ it.run() }) {
            val refreshes = (System.nanoTime() - frameNanos) / interval
            if (Log.isLoggable(TAG, Log.DEBUG)) Log.d(TAG, "latched after $refreshes refreshes")
            view.post { onLatched(token, refreshes) }
        }
        if (!root.applyTransactionOnDraw(transaction)) transaction.close()
    }

    companion object {
        /** `adb shell setprop log.tag.CinemaFrames DEBUG` prints every reading. */
        const val TAG = "CinemaFrames"
    }
}
