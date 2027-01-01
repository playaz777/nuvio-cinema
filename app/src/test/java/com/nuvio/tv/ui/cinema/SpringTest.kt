package com.nuvio.tv.ui.cinema

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpringTest {
    private val frame = 1f / 60f

    @Test
    fun `settles on the target without overshoot and then rests`() {
        val spring = Spring(0f, 320f, 0.5f).apply { target = 254f }
        var frames = 0
        while (spring.step(frame)) {
            assertTrue(spring.value <= 254f)
            assertTrue(++frames < 60)
        }
        assertEquals(254f, spring.value, 0f)
        assertTrue(spring.isAtRest)
        assertFalse(spring.step(frame))
    }

    @Test
    fun `retargeting keeps position and velocity`() {
        val spring = Spring(0f, 320f, 0.5f).apply { target = 254f }
        repeat(4) { spring.step(frame) }
        val position = spring.value
        val velocity = spring.velocity
        assertTrue(velocity > 0f)
        spring.target = 508f
        assertEquals(position, spring.value, 0f)
        assertEquals(velocity, spring.velocity, 0f)
        spring.step(frame)
        assertTrue(spring.value > position)
    }

    @Test
    fun `reversing carries momentum before turning back`() {
        val spring = Spring(0f, 320f, 0.5f).apply { target = 254f }
        repeat(3) { spring.step(frame) }
        val position = spring.value
        spring.target = 0f
        spring.step(0.002f)
        assertTrue(spring.value > position)
        while (spring.step(frame)) Unit
        assertEquals(0f, spring.value, 0f)
    }

    @Test
    fun `result does not depend on frame spacing`() {
        val steady = Spring(0f, 320f, 0.5f).apply { target = 254f }
        val janky = Spring(0f, 320f, 0.5f).apply { target = 254f }
        repeat(6) { steady.step(frame) }
        janky.step(frame); janky.step(frame * 4); janky.step(frame)
        assertEquals(steady.value, janky.value, 0.01f)
        assertEquals(steady.velocity, janky.velocity, 0.1f)
    }
}
