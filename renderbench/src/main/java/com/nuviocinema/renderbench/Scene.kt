package com.nuviocinema.renderbench

import android.graphics.*
import kotlin.math.*

/** Geometry (1080p px) and artwork shared by every renderer. Artwork is synthetic but full-size. */
object Scene {
    const val ROWS = 10
    const val COLS = 30
    const val CARD_W = 230
    const val CARD_H = 344
    const val GAP = 24
    const val LEFT = 212f
    const val ROW_TOP = 580f
    const val ROW_STEP = 452f
    const val RADIUS = 24f
    const val FOCUS_SCALE = 1.08f
    const val ART = 40
    const val STIFFNESS = 320f

    lateinit var art: Array<Bitmap>
    lateinit var hero: Bitmap
    val titles = Array(ROWS) { "Popular collection ${it + 1}" }
    fun artIndex(r: Int, c: Int) = (r * 7 + c) % ART

    fun load() {
        art = Array(ART) { i -> picture(CARD_W, CARD_H, i) }
        hero = picture(1382, 580, 99)
    }

    private fun picture(w: Int, h: Int, seed: Int): Bitmap {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val rnd = java.util.Random(seed.toLong())
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        fun col() = Color.HSVToColor(floatArrayOf(rnd.nextFloat() * 360, .6f, .3f + rnd.nextFloat() * .6f))
        p.shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), col(), col(), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p); p.shader = null
        repeat(40) {
            p.color = col(); p.alpha = 120
            c.drawCircle(rnd.nextFloat() * w, rnd.nextFloat() * h, rnd.nextFloat() * w / 5, p)
        }
        return b.copy(Bitmap.Config.HARDWARE, false).also { b.recycle() }
    }
}

class Nav {
    var row = 0
    val col = IntArray(Scene.ROWS)
    fun key(code: Int): Boolean {
        when (code) {
            19 -> row = max(0, row - 1)
            20 -> row = min(Scene.ROWS - 1, row + 1)
            21 -> col[row] = max(0, col[row] - 1)
            22 -> col[row] = min(Scene.COLS - 1, col[row] + 1)
            else -> return false
        }
        return true
    }
}

/** Critically damped spring, closed form: keeps velocity when retargeted mid-flight. */
class Spring(var x: Float, private val rest: Float = .3f) {
    var v = 0f
    var target = x
    private val w = sqrt(Scene.STIFFNESS)
    fun step(dt: Float): Boolean {
        val d = x - target
        if (abs(d) < rest && abs(v) < rest * w) { x = target; v = 0f; return false }
        val b = v + w * d
        val e = exp(-w * dt)
        x = target + (d + b * dt) * e
        v = (b - w * (d + b * dt)) * e
        return true
    }
}
