package com.nuvio.tv.ui.cinema

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CinemaSceneTest {
    private fun card(key: String, width: Float = 230f) =
        CinemaCard(key, key, width, 344f, null, null, isPlaceholder = false)

    private fun row(vararg keys: String) = CinemaRow("r", "Row", keys.map { card(it) })

    private fun motion(row: CinemaRow, focused: Int) =
        RowMotion(row, focused).apply { measure(24f); scroll.snapTo(offsets[focused]) }

    @Test
    fun `focus follows its card when a refresh inserts items in front`() {
        val motion = motion(row("a", "b", "c"), focused = 1)
        motion.replace(row("new", "a", "b", "c"), 24f)
        assertEquals(2, motion.focused)
        assertEquals(508f, motion.scroll.value, 0f)
    }

    @Test
    fun `focus stays in range when its card disappears`() {
        val motion = motion(row("a", "b", "c"), focused = 2)
        motion.replace(row("a", "b"), 24f)
        assertEquals(1, motion.focused)
        motion.replace(CinemaRow("r", "Row", emptyList()), 24f)
        assertEquals(0, motion.focused)
    }

    @Test
    fun `a refresh during a scroll does not stop the motion`() {
        val motion = motion(row("a", "b", "c"), focused = 0)
        motion.focused = 2
        motion.scroll.target = motion.offsets[2]
        repeat(3) { motion.scroll.step(1f / 60f) }
        val velocity = motion.scroll.velocity
        motion.replace(row("a", "b", "c", "d"), 24f)
        assertEquals(velocity, motion.scroll.velocity, 0f)
        assertEquals(508f, motion.scroll.target, 0f)
    }

    @Test
    fun `items inserted in front do not move the focused card on screen`() {
        val motion = motion(row("a", "b", "c"), focused = 0)
        motion.focused = 2
        motion.scroll.target = motion.offsets[2]
        repeat(3) { motion.scroll.step(1f / 60f) }
        val onScreen = motion.offsets[2] - motion.scroll.value
        val velocity = motion.scroll.velocity
        motion.replace(row("new", "a", "b", "c"), 24f)
        assertEquals(onScreen, motion.offsets[3] - motion.scroll.value, 0.01f)
        assertEquals(velocity, motion.scroll.velocity, 0f)
    }

    @Test
    fun `first visible card is found with mixed widths`() {
        val motion = RowMotion(CinemaRow("r", "", listOf(card("a", 100f), card("b", 300f), card("c", 100f))), 0)
        motion.measure(10f)
        assertEquals(0, motion.firstVisible(-50f))
        assertEquals(1, motion.firstVisible(100f))
        assertEquals(1, motion.firstVisible(409f))
        assertEquals(2, motion.firstVisible(410f))
        assertEquals(3, motion.firstVisible(9999f))
    }

    @Test
    fun `effects are simplified only after sustained misses`() {
        val spike = FrameBudget()
        repeat(120) { spike.onFrame(50_000_000L) }
        repeat(1000) { spike.onFrame(16_683_333L) }
        assertFalse(spike.simplified)
        val slow = FrameBudget()
        repeat(360) { slow.onFrame(if (it % 5 == 0) 33_366_666L else 16_683_333L) }
        assertTrue(slow.simplified)
    }
}
