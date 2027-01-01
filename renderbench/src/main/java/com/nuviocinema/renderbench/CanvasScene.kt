package com.nuviocinema.renderbench

import android.content.Context
import android.graphics.*
import android.view.Choreographer
import android.view.View
import com.nuviocinema.renderbench.Scene.CARD_H
import com.nuviocinema.renderbench.Scene.CARD_W
import com.nuviocinema.renderbench.Scene.GAP

/** One View; cards and rows are RenderNodes, so motion only changes transform properties. */
class CanvasScene(ctx: Context) : View(ctx), Choreographer.FrameCallback {
    private val nav = Nav()
    private val step = (CARD_W + GAP).toFloat()
    private val sy = Spring(0f)
    private val sx = Array(Scene.ROWS) { Spring(0f) }
    private val focus = Array(Scene.ROWS) { r -> Array(Scene.COLS) { c -> Spring(if (r == 0 && c == 0) 1f else 0f, .004f) } }
    private val cards = Array(Scene.ART) { i -> RenderNode("card").apply {
        setPosition(0, 0, CARD_W, CARD_H)
        val c = beginRecording()
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        p.shader = BitmapShader(Scene.art[i], Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        c.drawRoundRect(0f, 0f, CARD_W.toFloat(), CARD_H.toFloat(), Scene.RADIUS, Scene.RADIUS, p)
        endRecording()
    } }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 28f }
    private val heroNode = RenderNode("hero").apply {
        setPosition(0, 0, 1920, 580)
        val c = beginRecording()
        c.drawBitmap(Scene.hero, 538f, 0f, null)
        val p = Paint()
        p.shader = LinearGradient(538f, 0f, 1100f, 0f, Color.BLACK, 0, Shader.TileMode.CLAMP)
        c.drawRect(538f, 0f, 1100f, 580f, p)
        p.shader = LinearGradient(0f, 300f, 0f, 580f, 0, Color.BLACK, Shader.TileMode.CLAMP)
        c.drawRect(538f, 300f, 1920f, 580f, p)
        endRecording()
    }
    private var last = 0L
    private var running = false

    fun key(code: Int): Boolean {
        val r0 = nav.row; val c0 = nav.col[r0]
        if (!nav.key(code)) return false
        focus[r0][c0].target = 0f
        focus[nav.row][nav.col[nav.row]].target = 1f
        sy.target = nav.row * Scene.ROW_STEP
        sx[nav.row].target = nav.col[nav.row] * step
        if (!running) { running = true; last = 0L; Choreographer.getInstance().postFrameCallback(this) }
        return true
    }

    override fun doFrame(now: Long) {
        val dt = if (last == 0L) 1 / 60f else ((now - last) / 1e9f).coerceAtMost(.05f)
        last = now
        var moving = sy.step(dt)
        for (r in 0 until Scene.ROWS) {
            moving = sx[r].step(dt) or moving
            for (f in focus[r]) if (f.x != f.target || f.v != 0f) moving = f.step(dt) or moving
        }
        invalidate()
        running = moving
        if (moving) Choreographer.getInstance().postFrameCallback(this)
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(Color.BLACK)
        canvas.drawRenderNode(heroNode)
        canvas.clipRect(0f, 520f, 1920f, 1080f)
        for (r in 0 until Scene.ROWS) {
            val y = Scene.ROW_TOP + r * Scene.ROW_STEP - sy.x
            if (y > 1080 || y + CARD_H < 480) continue
            canvas.drawText(Scene.titles[r], Scene.LEFT, y - 36, text)
            val first = ((sx[r].x - Scene.LEFT) / step).toInt().coerceAtLeast(0)
            for (c in first until Scene.COLS) {
                val x = Scene.LEFT + c * step - sx[r].x
                if (x > 1920) break
                val s = 1f + (Scene.FOCUS_SCALE - 1f) * focus[r][c].x
                canvas.save()
                canvas.translate(x, y)
                canvas.scale(s, s, CARD_W / 2f, CARD_H / 2f)
                canvas.drawRenderNode(cards[Scene.artIndex(r, c)])
                canvas.restore()
            }
        }
    }
}
