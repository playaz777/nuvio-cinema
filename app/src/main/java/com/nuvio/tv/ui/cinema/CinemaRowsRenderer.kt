package com.nuvio.tv.ui.cinema

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.RenderNode
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.text.TextPaint
import android.text.TextUtils
import androidx.annotation.RequiresApi
import androidx.core.content.res.ResourcesCompat
import com.nuvio.tv.R
import kotlin.math.abs
import kotlin.math.max

/**
 * Draws the home rows straight into the frame's canvas.
 *
 * Every card is a [RenderNode] recorded once; motion only changes where nodes are placed, so a frame
 * costs a few dozen draw calls and no composition, layout or allocation. Main thread only.
 */
@RequiresApi(Build.VERSION_CODES.Q)
internal class CinemaRowsRenderer(
    context: Context,
    private val density: Float,
    private val cornerRadius: Float,
    private val showLabels: Boolean,
    private val cardColor: Int,
    private val accentColor: Int,
    private val loader: () -> CinemaArtLoader,
    private val expandedArt: (rowKey: String, index: Int) -> ExpandedArt?,
    private val wake: () -> Unit
) {
    private class FocusAnim(val row: RowMotion, val cardKey: String, var index: Int) {
        val amount = Spring(0f, 380f, 0.004f)
    }

    private class ExpandAnim(val row: RowMotion, val cardKey: String, var index: Int, val art: ExpandedArt) {
        val amount = Spring(0f, 210f, 0.004f)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        var ready = false
        var collapsing = false
    }

    private class CardNode(val card: CinemaCard) {
        val node = RenderNode("cinema-card").apply { setHasOverlappingRendering(false); clipToBounds = false }
        val appear = Spring(0f, 260f, 0.004f)
        var hasArt = false
        var hasLogo = false
        var recorded = false
        var lastFrame = 0L
    }

    var width = 0f
        private set
    val rows = ArrayList<RowMotion>()
    var activeRow = 0
        private set
    val budget = FrameBudget()

    private val startPadding = 52f * density
    private val gap = 12f * density
    private val rowGap = 26f * density
    private val titleHeight = 38f * density
    private val labelHeight = if (showLabels) 26f * density else 0f
    private val fadeDistance = 150f * density
    private val direction = intArrayOf(1, 0)

    private val scrollY = Spring(0f, RowMotion.SCROLL_STIFFNESS, 0.3f)
    private val focusAnims = ArrayList<FocusAnim>()
    private val expandAnims = ArrayList<ExpandAnim>()
    private val nodes = HashMap<CinemaCard, CardNode>()
    private var frame = 0L
    private var lastFrameNanos = 0L
    private var artLost = false

    private val font: Typeface = ResourcesCompat.getFont(context, R.font.inter_variable) ?: Typeface.DEFAULT
    private fun text(sizeSp: Float, weight: Int) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(font, weight, false)
        fontVariationSettings = "'wght' $weight"
        textSize = sizeSp * density
        color = Color.WHITE
    }
    private val rowTitlePaint = text(17f, 600)
    private val labelPaint = text(12f, 500)
    private val cardTitlePaint = text(14.5f, 600)
    private val cardCaptionPaint = text(11.5f, 500).apply { alpha = 190 }
    private val badgePaint = text(10f, 700)
    private val emojiPaint = text(48f, 400).apply { textAlign = Paint.Align.CENTER }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val artPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val glowPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val edgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.25f * density
        color = Color.WHITE
    }
    private val matrix = Matrix()
    private val rect = RectF()
    private val glow: Bitmap = buildGlow()
    private val glowMargin = GLOW_MARGIN_DP * density

    val focusedIndex: Int get() = rows.getOrNull(activeRow)?.focused ?: 0
    val focusedRowKey: String? get() = rows.getOrNull(activeRow)?.row?.key

    // region data

    fun setWidth(value: Float) {
        if (value == width) return
        width = value
        requestArt()
    }

    fun setRows(next: List<CinemaRow>, focusedIndexFor: (String) -> Int, preferredRowKey: String?) {
        val first = rows.isEmpty()
        val previousKey = focusedRowKey ?: preferredRowKey
        val byKey = rows.associateBy { it.row.key }
        val updated = next.map { row ->
            val motion = byKey[row.key]
            when {
                motion == null -> RowMotion(row, focusedIndexFor(row.key).coerceIn(0, max(0, row.cards.size - 1)))
                    .apply { measure(gap); scroll.snapTo(offsets[focused]) }
                motion.row === row -> motion
                else -> motion.apply { replace(row, gap) }
            }
        }
        rows.clear()
        rows.addAll(updated)
        var top = 0f
        for (motion in rows) {
            motion.top = top
            top += titleHeight + motion.row.height + labelHeight + rowGap
        }
        activeRow = rows.indexOfFirst { it.row.key == previousKey }.takeIf { it >= 0 }
            ?: activeRow.coerceIn(0, max(0, rows.size - 1))
        // The active row keeps its place on screen when rows are inserted above it.
        val target = rows.getOrNull(activeRow)?.top ?: 0f
        if (first) scrollY.snapTo(target) else scrollY.shift(target - scrollY.target)
        relocateAnims()
        if (first) focusAnims.clear()
        updateFocusAnims(snap = first)
        loader().retryFailed()
        requestArt()
        wake()
    }

    private fun relocateAnims() {
        val live = rows.toHashSet()
        focusAnims.removeAll { anim ->
            anim.index = anim.row.row.cards.indexOfFirst { it.key == anim.cardKey }
            anim.row !in live || anim.index < 0
        }
        expandAnims.removeAll { anim ->
            anim.index = anim.row.row.cards.indexOfFirst { it.key == anim.cardKey }
            anim.row !in live || anim.index < 0
        }
    }

    // endregion
    // region navigation

    var hasFocus = false
        set(value) {
            if (field == value) return
            field = value
            updateFocusAnims()
            wake()
        }

    /** Returns false when there is nowhere to go, so the caller can hand focus to its neighbours. */
    fun move(dx: Int, dy: Int): Boolean {
        if (dy != 0) {
            var next = activeRow + dy
            while (next in rows.indices && rows[next].row.cards.isEmpty()) next += dy
            if (next !in rows.indices) return false
            activeRow = next
            scrollY.target = rows[next].top
        } else {
            val motion = rows.getOrNull(activeRow) ?: return false
            val next = motion.focused + dx
            if (next !in motion.row.cards.indices) return false
            motion.focused = next
            motion.scroll.target = motion.offsets[next]
        }
        direction[0] = dx
        direction[1] = dy
        onFocusMoved()
        return true
    }

    fun focus(rowKey: String, index: Int) {
        val row = rows.indexOfFirst { it.row.key == rowKey }
        if (row < 0) return
        val motion = rows[row]
        activeRow = row
        motion.focused = index.coerceIn(0, max(0, motion.row.cards.size - 1))
        motion.scroll.target = motion.offsets[motion.focused]
        scrollY.target = motion.top
        onFocusMoved()
    }

    private fun onFocusMoved() {
        collapse()
        updateFocusAnims()
        requestArt()
        wake()
    }

    private fun updateFocusAnims(snap: Boolean = false) {
        for (anim in focusAnims) anim.amount.target = 0f
        val motion = rows.getOrNull(activeRow) ?: return
        val card = motion.row.cards.getOrNull(motion.focused) ?: return
        if (!hasFocus) return
        val anim = focusAnims.firstOrNull { it.row === motion && it.cardKey == card.key }
            ?: FocusAnim(motion, card.key, motion.focused).also(focusAnims::add)
        anim.amount.target = 1f
        if (snap) anim.amount.snapTo(1f)
    }

    fun expandFocused() {
        val motion = rows.getOrNull(activeRow) ?: return
        val card = motion.row.cards.getOrNull(motion.focused) ?: return
        if (expandAnims.any { it.row === motion && it.cardKey == card.key && !it.collapsing }) return
        val art = expandedArt(motion.row.key, motion.focused) ?: return
        val returning = expandAnims.firstOrNull { it.row === motion && it.cardKey == card.key }
        if (returning != null) {
            returning.collapsing = false
            returning.amount.target = 1f
            return wake()
        }
        expandAnims += ExpandAnim(motion, card.key, motion.focused, art)
        requestArt()
        wake()
    }

    fun collapse() {
        for (anim in expandAnims) {
            anim.collapsing = true
            anim.amount.target = 0f
        }
        wake()
    }

    // endregion
    // region artwork

    /** Orders artwork by how soon it can be on screen: focus, then travel direction, then around it. */
    fun requestArt() {
        if (width <= 0f || rows.isEmpty()) return
        val wanted = LinkedHashSet<ArtKey>()
        fun addRow(index: Int, screens: Float) {
            val motion = rows.getOrNull(index) ?: return
            val from = motion.scroll.target - startPadding
            var i = motion.firstVisible(from)
            while (i < motion.row.cards.size && motion.offsets[i] < from + width * screens) {
                motion.row.cards[i].art?.let(wanted::add)
                motion.row.cards[i].logo?.let(wanted::add)
                i++
            }
        }
        for (anim in expandAnims) if (!anim.collapsing) {
            wanted += anim.art.backdrop
            anim.art.logo?.let(wanted::add)
        }
        addRow(activeRow, 1f)
        addRow(activeRow + 1, 1f)
        val motion = rows[activeRow]
        if (direction[1] == 0) {
            addRow(activeRow, 1.6f)
        } else {
            addRow(activeRow + direction[1], 1f)
            addRow(activeRow + 2 * direction[1], 1f)
        }
        // Whoever turns around finds the previous cards ready.
        for (i in motion.focused - 1 downTo max(0, motion.focused - 4)) motion.row.cards[i].art?.let(wanted::add)
        addRow(activeRow - 1, 1f)
        addRow(activeRow + 2, 1f)
        expandedArt(motion.row.key, motion.focused)?.let { art ->
            wanted += art.backdrop
            art.logo?.let(wanted::add)
        }
        loader().request(wanted)
    }

    fun onArtLoaded() = wake()

    // endregion
    // region frame

    /** Advances every spring; returns false when the screen is still and no further frame is needed. */
    fun step(now: Long): Boolean {
        val delta = if (lastFrameNanos == 0L) 0L else now - lastFrameNanos
        lastFrameNanos = now
        if (delta > 0L) budget.onFrame(delta)
        val dt = if (delta == 0L) FIRST_STEP else (delta / 1e9f).coerceAtMost(MAX_STEP)
        frame++
        var moving = scrollY.step(dt)
        for (i in rows.indices) moving = rows[i].scroll.step(dt) or moving
        for (i in focusAnims.indices.reversed()) {
            val anim = focusAnims[i]
            moving = anim.amount.step(dt) or moving
            if (anim.amount.isAtRest && anim.amount.target == 0f) focusAnims.removeAt(i)
        }
        for (i in expandAnims.indices.reversed()) {
            val anim = expandAnims[i]
            if (!anim.ready) {
                // Waits for its backdrop: expanding into an empty frame would flash.
                if (anim.collapsing) expandAnims.removeAt(i) else anim.ready = prepareExpansion(anim)
                if (!anim.ready) continue
                anim.amount.target = 1f
            }
            moving = anim.amount.step(dt) or moving
            if (anim.collapsing && anim.amount.isAtRest) expandAnims.removeAt(i)
        }
        for (node in nodes.values) if (node.lastFrame >= frame - 1) moving = node.appear.step(dt) or moving
        if (!moving) lastFrameNanos = 0L
        return moving
    }

    /** Leaves one frame out. Motion resumes as if no time had passed, so it stays even on screen. */
    fun hold(now: Long) {
        if (lastFrameNanos != 0L) lastFrameNanos = now
    }

    fun draw(canvas: Canvas) {
        val viewWidth = width
        if (viewWidth <= 0f) return
        for (r in rows.indices) {
            val motion = rows[r]
            val y = motion.top - scrollY.value
            if (y > canvas.height || y < -fadeDistance) continue
            val leaving = if (y < 0f) (1f + y / fadeDistance).coerceIn(0f, 1f) else 1f
            val near = 1f - (abs(y) / (titleHeight + motion.row.height)).coerceIn(0f, 1f)
            val rowAlpha = leaving * leaving * (0.66f + 0.34f * near)
            drawRow(canvas, motion, y, rowAlpha, near)
        }
        if (artLost) {
            artLost = false
            requestArt()
        }
        if (nodes.size > MAX_NODES) nodes.values.removeAll { it.lastFrame < frame - 1 && dispose(it) }
    }

    private fun dispose(node: CardNode): Boolean {
        node.node.discardDisplayList()
        return true
    }

    private fun drawRow(canvas: Canvas, motion: RowMotion, y: Float, rowAlpha: Float, near: Float) {
        rowTitlePaint.alpha = (255 * rowAlpha * (0.72f + 0.28f * near)).toInt()
        // The title trails its cards by a few pixels while the page moves: a cheap sense of depth.
        val parallax = if (budget.simplified) 0f else (1f - near) * 7f * density * if (y > 0) 1f else -1f
        canvas.drawText(motion.row.title, startPadding, y + 20f * density + parallax, rowTitlePaint)

        val cards = motion.row.cards
        val cardTop = y + titleHeight
        val scroll = motion.scroll.value - startPadding
        var focusIndex = -1
        var i = max(0, motion.firstVisible(scroll) - 1)
        while (i < cards.size) {
            val x = cardX(motion, i, scroll)
            if (x > width) break
            if (focusAmount(motion, i) > 0f || expandAmount(motion, i) > 0f) {
                // Drawn last, above its neighbours. With several in flight the current one wins.
                if (focusIndex >= 0) drawCard(canvas, motion, focusIndex, scroll, cardTop, rowAlpha)
                focusIndex = i
            } else {
                drawCard(canvas, motion, i, scroll, cardTop, rowAlpha)
            }
            i++
        }
        if (focusIndex >= 0) drawCard(canvas, motion, focusIndex, scroll, cardTop, rowAlpha)
    }

    private fun focusAmount(motion: RowMotion, index: Int): Float {
        for (i in focusAnims.indices) {
            val anim = focusAnims[i]
            if (anim.row === motion && anim.index == index) return anim.amount.value
        }
        return 0f
    }

    private fun expandAmount(motion: RowMotion, index: Int): Float {
        for (i in expandAnims.indices) {
            val anim = expandAnims[i]
            if (anim.row === motion && anim.index == index) return anim.amount.value
        }
        return 0f
    }

    private fun expandedWidth(card: CinemaCard) = max(card.width, card.height * 16f / 9f)

    /** Neighbours make room for the focused card instead of being covered by it. */
    private fun cardX(motion: RowMotion, index: Int, scroll: Float): Float {
        var x = motion.offsets[index] - scroll
        val cards = motion.row.cards
        for (i in expandAnims.indices) {
            val anim = expandAnims[i]
            if (anim.row === motion && anim.index < index) {
                x += (expandedWidth(cards[anim.index]) - cards[anim.index].width) * anim.amount.value
            }
        }
        for (i in focusAnims.indices) {
            val anim = focusAnims[i]
            if (anim.row !== motion || anim.index == index) continue
            val room = cards[anim.index].width * (FOCUS_SCALE - 1f) * 0.5f * anim.amount.value
            x += if (anim.index < index) room else -room
        }
        return x
    }

    private fun drawCard(canvas: Canvas, motion: RowMotion, index: Int, scroll: Float, top: Float, rowAlpha: Float) {
        val card = motion.row.cards[index]
        val x = cardX(motion, index, scroll)
        if (x + card.width < 0f) return
        val focus = focusAmount(motion, index)
        val expansion = expandAnim(motion, index)
        val expand = expansion?.amount?.value ?: 0f
        val cardWidth = card.width + (expandedWidth(card) - card.width) * expand
        // Cards melt away at the leading edge instead of being cut by it.
        val edge = if (x < startPadding) ((x + card.width) / (startPadding + card.width)).coerceIn(0f, 1f) else 1f
        val alpha = rowAlpha * edge * (0.8f + 0.2f * focus)
        val scale = 1f + (FOCUS_SCALE - 1f) * focus * (1f - 0.45f * expand)

        val node = nodeFor(card)
        canvas.save()
        canvas.translate(x, top)
        canvas.scale(scale, scale, cardWidth / 2f, card.height / 2f)
        if (focus > 0f && !budget.simplified) {
            glowPaint.alpha = (70 * focus * alpha).toInt()
            drawGlow(canvas, cardWidth, card.height)
        }
        if (node.appear.value < 1f && expand < 1f) {
            fill.color = cardColor
            fill.alpha = (255 * alpha).toInt()
            canvas.drawRoundRect(0f, 0f, cardWidth, card.height, cornerRadius, cornerRadius, fill)
        }
        if (expansion != null && expand > 0f) {
            expansion.paint.alpha = (255 * alpha).toInt()
            canvas.drawRoundRect(0f, 0f, cardWidth, card.height, cornerRadius, cornerRadius, expansion.paint)
        }
        if (expand < 1f) {
            node.node.alpha = alpha * (1f - expand) * node.appear.value
            canvas.drawRenderNode(node.node)
        }
        if (expansion != null && expand > 0f) drawExpandedLogo(canvas, expansion, card, expand * alpha)
        if (focus > 0f) {
            edgePaint.alpha = (110 * focus * alpha).toInt()
            canvas.drawRoundRect(0f, 0f, cardWidth, card.height, cornerRadius, cornerRadius, edgePaint)
        }
        canvas.restore()
    }

    private fun expandAnim(motion: RowMotion, index: Int): ExpandAnim? {
        for (i in expandAnims.indices) {
            val anim = expandAnims[i]
            if (anim.row === motion && anim.index == index) return anim
        }
        return null
    }

    private fun drawExpandedLogo(canvas: Canvas, anim: ExpandAnim, card: CinemaCard, alpha: Float) {
        val inset = 12f * density
        val logo = anim.art.logo?.let { CinemaArtCache[it] }
        if (logo != null) {
            artPaint.shader = null
            artPaint.alpha = (255 * alpha).toInt()
            canvas.drawBitmap(logo, inset, card.height - inset - logo.height, artPaint)
            artPaint.alpha = 255
        } else {
            cardTitlePaint.alpha = (255 * alpha).toInt()
            canvas.drawText(card.title, inset, card.height - inset - 4f * density, cardTitlePaint)
            cardTitlePaint.alpha = 255
        }
    }

    // endregion
    // region recording

    private fun nodeFor(card: CinemaCard): CardNode {
        val node = nodes.getOrPut(card) { CardNode(card) }
        if (node.recorded && !node.node.hasDisplayList()) {
            // The system drops display lists while the app is hidden, and the artwork may be gone too.
            node.recorded = false
            node.hasArt = false
            node.hasLogo = false
            artLost = true
        }
        val firstDraw = !node.recorded
        // An unseen card with a cached texture appears at once; only late artwork fades in.
        val art = if (node.hasArt) null else card.art?.let { CinemaArtCache[it] }
        val logo = if (node.hasLogo) null else card.logo?.let { CinemaArtCache[it] }
        if (firstDraw || art != null || logo != null) {
            node.hasArt = node.hasArt || art != null
            node.hasLogo = node.hasLogo || logo != null
            record(node)
            val complete = node.hasArt || card.art == null
            if (complete && firstDraw) node.appear.snapTo(1f) else if (complete) node.appear.target = 1f
            else if (card.overlayText || showLabels) node.appear.snapTo(1f)
            node.recorded = true
            if (!node.appear.isAtRest) wake()
        }
        node.lastFrame = frame
        return node
    }

    private fun record(holder: CardNode) {
        val card = holder.card
        val w = card.width
        val h = card.height
        holder.node.setPosition(0, 0, w.toInt(), (h + labelHeight).toInt())
        val canvas = holder.node.beginRecording()
        try {
            val art = card.art?.let { CinemaArtCache[it] }
            if (art != null) {
                artPaint.shader = coverShader(art, w, h)
                canvas.drawRoundRect(0f, 0f, w, h, cornerRadius, cornerRadius, artPaint)
                artPaint.shader = null
            } else {
                fill.color = cardColor
                canvas.drawRoundRect(0f, 0f, w, h, cornerRadius, cornerRadius, fill)
            }
            if (card.emoji != null) canvas.drawText(card.emoji, w / 2f, h / 2f + 17f * density, emojiPaint)
            if (card.overlayText || card.logo != null) drawScrim(canvas, w, h)
            card.logo?.let { CinemaArtCache[it] }?.let {
                canvas.drawBitmap(it, 10f * density, h - 8f * density - it.height, null)
            }
            if (card.overlayText) drawOverlay(canvas, card)
            card.badge?.let { drawBadge(canvas, it, card.badgeColor, w) }
            if (card.watched || card.inLibrary) drawMarkers(canvas, card)
            if (showLabels && !card.isPlaceholder) {
                val label = TextUtils.ellipsize(card.title, labelPaint, w, TextUtils.TruncateAt.END)
                canvas.drawText(label.toString(), 0f, h + 18f * density, labelPaint)
            }
        } finally {
            holder.node.endRecording()
        }
    }

    private fun drawScrim(canvas: Canvas, w: Float, h: Float) {
        fill.color = Color.BLACK
        fill.shader = LinearGradient(0f, h * 0.4f, 0f, h, Color.TRANSPARENT, 0xD9000000.toInt(), Shader.TileMode.CLAMP)
        canvas.drawRoundRect(0f, 0f, w, h, cornerRadius, cornerRadius, fill)
        fill.shader = null
    }

    private fun drawOverlay(canvas: Canvas, card: CinemaCard) {
        val inset = 12f * density
        val room = card.width - 2 * inset
        var baseline = card.height - inset
        if (card.progress >= 0f) {
            val bar = 3f * density
            fill.color = 0x4DFFFFFF
            canvas.drawRoundRect(inset, baseline - bar, inset + room, baseline, bar, bar, fill)
            fill.color = accentColor
            canvas.drawRoundRect(inset, baseline - bar, inset + room * card.progress.coerceIn(0f, 1f), baseline, bar, bar, fill)
            baseline -= bar + 9f * density
        } else {
            baseline -= 3f * density
        }
        if (!card.caption.isNullOrBlank()) {
            val caption = TextUtils.ellipsize(card.caption, cardCaptionPaint, room, TextUtils.TruncateAt.END)
            canvas.drawText(caption.toString(), inset, baseline, cardCaptionPaint)
            baseline -= 17f * density
        }
        val title = TextUtils.ellipsize(card.title, cardTitlePaint, room, TextUtils.TruncateAt.END)
        canvas.drawText(title.toString(), inset, baseline, cardTitlePaint)
    }

    private fun drawBadge(canvas: Canvas, badge: String, color: Int, w: Float) {
        val pad = 7f * density
        val inset = 8f * density
        val text = TextUtils.ellipsize(badge, badgePaint, w - 2 * (inset + pad), TextUtils.TruncateAt.END).toString()
        val textWidth = badgePaint.measureText(text)
        rect.set(w - inset - textWidth - 2 * pad, inset, w - inset, inset + 19f * density)
        fill.color = color
        canvas.drawRoundRect(rect, rect.height() / 2f, rect.height() / 2f, fill)
        canvas.drawText(text, rect.left + pad, rect.bottom - 6f * density, badgePaint)
    }

    private fun drawMarkers(canvas: Canvas, card: CinemaCard) {
        val r = 9f * density
        var cx = card.width - 8f * density - r
        val cy = 8f * density + r
        fun disc() { fill.color = 0xF2FFFFFF.toInt(); canvas.drawCircle(cx, cy, r, fill) }
        val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            style = Paint.Style.STROKE
            strokeWidth = 1.8f * density
            strokeCap = Paint.Cap.ROUND
        }
        val u = density
        if (card.watched) {
            disc()
            canvas.drawLine(cx - 4f * u, cy, cx - 1f * u, cy + 3f * u, ink)
            canvas.drawLine(cx - 1f * u, cy + 3f * u, cx + 4f * u, cy - 3f * u, ink)
            cx -= 2 * r + 5f * density
        }
        if (card.inLibrary) {
            disc()
            val x = cx - 3f * u
            canvas.drawLines(floatArrayOf(
                x, cy - 4f * u, x + 6f * u, cy - 4f * u, x + 6f * u, cy - 4f * u, x + 6f * u, cy + 4f * u,
                x + 6f * u, cy + 4f * u, cx, cy + 1f * u, cx, cy + 1f * u, x, cy + 4f * u, x, cy + 4f * u, x, cy - 4f * u
            ), ink)
        }
    }

    private fun coverShader(bitmap: Bitmap, w: Float, h: Float): BitmapShader {
        val scale = max(w / bitmap.width, h / bitmap.height)
        matrix.setScale(scale, scale)
        matrix.postTranslate((w - bitmap.width * scale) / 2f, (h - bitmap.height * scale) / 2f)
        return BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { setLocalMatrix(matrix) }
    }

    private fun prepareExpansion(anim: ExpandAnim): Boolean {
        val backdrop = CinemaArtCache[anim.art.backdrop] ?: return false
        val card = anim.row.row.cards.getOrNull(anim.index) ?: return false
        anim.paint.shader = coverShader(backdrop, expandedWidth(card), card.height)
        return true
    }

    /** One small blurred texture, stretched as a nine-patch; there is no blur at draw time. */
    private fun buildGlow(): Bitmap {
        val margin = GLOW_MARGIN_DP * density
        val size = (margin * 2 + cornerRadius * 2 + 4).toInt()
        val software = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            maskFilter = BlurMaskFilter(margin * 0.8f, BlurMaskFilter.Blur.NORMAL)
        }
        Canvas(software).drawRoundRect(margin, margin, size - margin, size - margin, cornerRadius, cornerRadius, paint)
        return software.copy(Bitmap.Config.HARDWARE, false) ?: software
    }

    private val sx = IntArray(4)
    private val dx = FloatArray(4)
    private val dy = FloatArray(4)
    private val source = android.graphics.Rect()

    private fun drawGlow(canvas: Canvas, w: Float, h: Float) {
        val m = glowMargin
        val c = m + cornerRadius
        sx[0] = 0; sx[1] = glow.width / 2 - 1; sx[2] = glow.width / 2 + 1; sx[3] = glow.width
        dx[0] = -m; dx[1] = c - m; dx[2] = w + m - c; dx[3] = w + m
        dy[0] = -m; dy[1] = c - m; dy[2] = h + m - c; dy[3] = h + m
        for (row in 0..2) for (col in 0..2) {
            if (row == 1 && col == 1) continue
            source.set(sx[col], sx[row], sx[col + 1], sx[row + 1])
            rect.set(dx[col], dy[row], dx[col + 1], dy[row + 1])
            canvas.drawBitmap(glow, source, rect, glowPaint)
        }
    }

    // endregion

    fun release() {
        nodes.values.forEach { it.node.discardDisplayList() }
        nodes.clear()
    }

    private companion object {
        const val FOCUS_SCALE = 1.09f
        const val GLOW_MARGIN_DP = 22f
        const val FIRST_STEP = 1f / 60f
        const val MAX_STEP = 0.05f
        const val MAX_NODES = 96
    }
}
