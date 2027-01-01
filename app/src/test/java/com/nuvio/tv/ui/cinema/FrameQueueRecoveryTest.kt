package com.nuvio.tv.ui.cinema

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FrameQueueRecoveryTest {
    /** A display that takes one frame per refresh from a queue. Returns the refreshes at which a frame was held. */
    private fun run(
        frames: Int,
        queued: Int,
        recovery: FrameQueueRecovery = FrameQueueRecovery(),
        drains: Boolean = true,
        base: Float = 2.1f,
        lateAt: Set<Int> = emptySet()
    ): Pair<List<Int>, Int> {
        var depth = queued
        val held = ArrayList<Int>()
        val pending = ArrayList<Triple<Int, Int, Float>>()
        recovery.onMotionStart()
        for (i in 0 until frames) {
            pending.filter { it.first == i }.forEach { recovery.onLatched(it.second, it.third) }
            if (i in lateAt) depth++
            if (recovery.shouldHold()) {
                held += i
                if (drains && depth > 0) depth--
                continue
            }
            val token = recovery.probe()
            if (token >= 0) pending += Triple(i + 2 + depth, token, base + depth)
        }
        return held to depth
    }

    @Test
    fun `an empty queue is left alone`() {
        assertEquals(emptyList<Int>(), run(frames = 600, queued = 0).first)
    }

    @Test
    fun `one queued frame is drained once and quickly`() {
        val (held, depth) = run(frames = 600, queued = 1)
        assertEquals(1, held.size)
        assertTrue("held at $held", held.single() < 15)
        assertEquals(0, depth)
    }

    @Test
    fun `two queued frames are drained one at a time`() {
        val (held, depth) = run(frames = 600, queued = 2)
        assertEquals(2, held.size)
        assertEquals(0, depth)
    }

    @Test
    fun `a frame queued later is drained too`() {
        val (held, depth) = run(frames = 600, queued = 0, lateAt = setOf(300))
        assertEquals(1, held.size)
        assertEquals(0, depth)
    }

    @Test
    fun `a display where holding does not help is soon left alone`() {
        val held = run(frames = 3600, queued = 1, drains = false).first
        assertTrue("held ${held.size} times in a minute", held.size <= 8)
    }

    @Test
    fun `short motions do not reset the back-off`() {
        val recovery = FrameQueueRecovery()
        val held = (1..60).sumOf { run(frames = 60, queued = 1, recovery = recovery, drains = false).first.size }
        assertTrue("held $held times in a minute", held <= 8)
    }

    @Test
    fun `readings from an earlier motion are ignored`() {
        val recovery = FrameQueueRecovery()
        recovery.onMotionStart()
        repeat(2) { recovery.probe() }
        val token = recovery.probe()
        recovery.onMotionStart()
        recovery.onLatched(token, 3.1f)
        recovery.onLatched(token, 3.1f)
        assertEquals(false, recovery.shouldHold())
    }
}
