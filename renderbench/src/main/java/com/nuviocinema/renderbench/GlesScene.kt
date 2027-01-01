package com.nuviocinema.renderbench

import android.content.Context
import android.graphics.*
import android.opengl.GLES20.*
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

/** Render-on-demand GL surface: one textured quad per card, rounded corners from an SDF. */
class GlesScene(ctx: Context) : GLSurfaceView(ctx), GLSurfaceView.Renderer {
    private val nav = Nav()
    private val step = (Scene.CARD_W + Scene.GAP).toFloat()
    private val sy = Spring(0f)
    private val sx = Array(Scene.ROWS) { Spring(0f) }
    private val focus = Array(Scene.ROWS) { r -> Array(Scene.COLS) { c -> Spring(if (r == 0 && c == 0) 1f else 0f, .004f) } }
    private val cardTex = IntArray(Scene.ART); private val textTex = IntArray(Scene.ROWS); private var heroTex = 0
    private var uRect = 0; private var uRadius = 0; private var uFade = 0
    private var last = 0L

    init {
        setEGLContextClientVersion(2)
        setEGLConfigChooser(8, 8, 8, 0, 0, 0)
        setRenderer(this)
        renderMode = RENDERMODE_WHEN_DIRTY
    }

    fun key(code: Int): Boolean {
        if (code !in 19..22) return false
        queueEvent {
            val r0 = nav.row; val c0 = nav.col[r0]
            nav.key(code)
            focus[r0][c0].target = 0f
            focus[nav.row][nav.col[nav.row]].target = 1f
            sy.target = nav.row * Scene.ROW_STEP
            sx[nav.row].target = nav.col[nav.row] * step
        }
        requestRender()
        return true
    }

    private fun upload(b: Bitmap): Int {
        val t = IntArray(1); glGenTextures(1, t, 0); glBindTexture(GL_TEXTURE_2D, t[0])
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE)
        val sw = b.copy(Bitmap.Config.ARGB_8888, false)
        GLUtils.texImage2D(GL_TEXTURE_2D, 0, sw, 0); sw.recycle()
        return t[0]
    }

    override fun onSurfaceCreated(gl: GL10?, c: EGLConfig?) {
        fun sh(type: Int, s: String) = glCreateShader(type).also { glShaderSource(it, s); glCompileShader(it) }
        val p = glCreateProgram()
        glAttachShader(p, sh(GL_VERTEX_SHADER, """attribute vec2 a; uniform vec4 r; varying vec2 t; varying vec2 px;
            void main(){ t=a; px=(a-.5)*r.zw; vec2 q=r.xy+a*r.zw; gl_Position=vec4(q.x/960.-1.,1.-q.y/540.,0.,1.); }"""))
        glAttachShader(p, sh(GL_FRAGMENT_SHADER, """precision highp float; varying vec2 t; varying vec2 px; uniform sampler2D s;
            uniform vec4 r; uniform float rad; uniform float fade;
            void main(){ vec4 c=texture2D(s,t); vec2 q=abs(px)-r.zw*.5+rad; float d=length(max(q,0.))-rad;
            float a=clamp(.5-d,0.,1.); if(fade>0.) c.rgb*=smoothstep(0.,.4,t.x)*(1.-smoothstep(.52,1.,t.y));
            gl_FragColor=vec4(c.rgb,c.a)*a; }"""))
        glBindAttribLocation(p, 0, "a"); glLinkProgram(p); glUseProgram(p)
        uRect = glGetUniformLocation(p, "r"); uRadius = glGetUniformLocation(p, "rad"); uFade = glGetUniformLocation(p, "fade")
        val v = ByteBuffer.allocateDirect(32).order(ByteOrder.nativeOrder()).asFloatBuffer()
        v.put(floatArrayOf(0f, 0f, 1f, 0f, 0f, 1f, 1f, 1f)).position(0)
        glVertexAttribPointer(0, 2, GL_FLOAT, false, 0, v); glEnableVertexAttribArray(0)
        for (i in cardTex.indices) cardTex[i] = upload(Scene.art[i])
        heroTex = upload(Scene.hero)
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 28f }
        for (i in textTex.indices) {
            val b = Bitmap.createBitmap(512, 48, Bitmap.Config.ARGB_8888); Canvas(b).drawText(Scene.titles[i], 0f, 34f, tp)
            textTex[i] = upload(b); b.recycle()
        }
        glEnable(GL_BLEND); glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_ALPHA); glClearColor(0f, 0f, 0f, 1f)
    }
    override fun onSurfaceChanged(gl: GL10?, w: Int, h: Int) = glViewport(0, 0, w, h)

    private fun quad(tex: Int, x: Float, y: Float, w: Float, h: Float, rad: Float, fade: Float = 0f) {
        glBindTexture(GL_TEXTURE_2D, tex)
        glUniform4f(uRect, x, y, w, h); glUniform1f(uRadius, rad); glUniform1f(uFade, fade)
        glDrawArrays(GL_TRIANGLE_STRIP, 0, 4)
    }

    override fun onDrawFrame(gl: GL10?) {
        val now = System.nanoTime()
        val dt = if (last == 0L) 1 / 60f else ((now - last) / 1e9f).coerceAtMost(.05f)
        var moving = sy.step(dt)
        for (r in 0 until Scene.ROWS) {
            moving = sx[r].step(dt) or moving
            for (f in focus[r]) if (f.x != f.target || f.v != 0f) moving = f.step(dt) or moving
        }
        glClear(GL_COLOR_BUFFER_BIT)
        quad(heroTex, 538f, 0f, 1382f, 580f, 0f, 1f)
        glEnable(GL_SCISSOR_TEST); glScissor(0, 0, 1920, 560)
        for (r in 0 until Scene.ROWS) {
            val y = Scene.ROW_TOP + r * Scene.ROW_STEP - sy.x
            if (y > 1080 || y + Scene.CARD_H < 480) continue
            quad(textTex[r], Scene.LEFT, y - 70, 512f, 48f, 0f)
            val first = ((sx[r].x - Scene.LEFT) / step).toInt().coerceAtLeast(0)
            for (c in first until Scene.COLS) {
                val x = Scene.LEFT + c * step - sx[r].x
                if (x > 1920) break
                val g = (Scene.FOCUS_SCALE - 1f) * focus[r][c].x
                quad(cardTex[Scene.artIndex(r, c)], x - Scene.CARD_W * g / 2, y - Scene.CARD_H * g / 2,
                    Scene.CARD_W * (1 + g), Scene.CARD_H * (1 + g), Scene.RADIUS)
            }
        }
        glDisable(GL_SCISSOR_TEST)
        last = if (moving) now else 0L
        if (moving) requestRender()
    }
}
