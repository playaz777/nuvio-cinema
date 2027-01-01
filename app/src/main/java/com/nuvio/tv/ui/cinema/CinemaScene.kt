package com.nuvio.tv.ui.cinema

import kotlin.math.max

internal class ExpandedArt(val backdrop: ArtKey, val logo: ArtKey?)

/** What the renderer needs to know about one card. Built once per data change, never per frame. */
internal class CinemaCard(
    val key: String,
    val title: String,
    val width: Float,
    val height: Float,
    val art: ArtKey?,
    val logo: ArtKey?,
    val isPlaceholder: Boolean,
    val emoji: String? = null,
    val badge: String? = null,
    val badgeColor: Int = 0,
    val caption: String? = null,
    val progress: Float = -1f,
    val watched: Boolean = false,
    val inLibrary: Boolean = false,
    /** Continue Watching cards carry their text on the artwork; catalogue posters stay clean. */
    val overlayText: Boolean = false
)

internal class CinemaRow(val key: String, val title: String, val cards: List<CinemaCard>) {
    val height: Float = cards.maxOfOrNull { it.height } ?: 0f
}

/** One row's live state; survives data refreshes as long as the row's key does. */
internal class RowMotion(var row: CinemaRow, var focused: Int) {
    val scroll = Spring(0f, SCROLL_STIFFNESS, 0.3f)
    /** Left edge of each card in row space; one extra entry holds the end. */
    var offsets: FloatArray = FloatArray(1)
        private set
    var top = 0f

    init { measure() }

    fun replace(next: CinemaRow, gap: Float) {
        // Follow the card, not the index: refreshes insert items in front of the focused one. The
        // motion shifts with it, so the focused card stays where it is on screen.
        val focusedKey = row.cards.getOrNull(focused)?.key
        row = next
        val moved = next.cards.indexOfFirst { it.key == focusedKey }
        focused = (if (moved >= 0) moved else focused).coerceIn(0, max(0, next.cards.size - 1))
        measure(gap)
        scroll.shift(offsets[focused] - scroll.target)
    }

    fun measure(gap: Float = 0f) {
        val cards = row.cards
        val next = FloatArray(cards.size + 1)
        var x = 0f
        for (i in cards.indices) {
            next[i] = x
            x += cards[i].width + gap
        }
        next[cards.size] = x
        offsets = next
    }

    /** First card whose right edge is past [position]. */
    fun firstVisible(position: Float): Int {
        var low = 0
        var high = row.cards.size
        while (low < high) {
            val mid = (low + high) ushr 1
            if (offsets[mid] + row.cards[mid].width <= position) low = mid + 1 else high = mid
        }
        return low
    }

    companion object {
        const val SCROLL_STIFFNESS = 300f
    }
}

/**
 * Decides, from real frame spacing, whether decorative work has to go. Only a sustained miss counts:
 * one slow frame while a page of data lands must not change how the screen looks.
 */
internal class FrameBudget(private val frameNanos: Long = 16_683_333L) {
    var simplified = false
        private set
    private var frames = 0
    private var late = 0
    private var badWindows = 0

    fun onFrame(deltaNanos: Long) {
        frames++
        if (deltaNanos > frameNanos * 3 / 2) late++
        if (frames < WINDOW) return
        badWindows = if (late * 100 > frames * MAX_LATE_PERCENT) badWindows + 1 else 0
        if (badWindows >= BAD_WINDOWS) simplified = true
        frames = 0
        late = 0
    }

    private companion object {
        const val WINDOW = 120
        const val MAX_LATE_PERCENT = 8
        const val BAD_WINDOWS = 3
    }
}
