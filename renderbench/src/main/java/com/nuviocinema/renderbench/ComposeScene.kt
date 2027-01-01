package com.nuviocinema.renderbench

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.*
import kotlinx.coroutines.channels.Channel

/** Same persistent springs as the other renderers, stepped once per frame. */
class ComposeNav {
    private val nav = Nav()
    private val step = (Scene.CARD_W + Scene.GAP).toFloat()
    private val sy = Spring(0f)
    private val sx = Array(Scene.ROWS) { Spring(0f) }
    private val focus = Array(Scene.ROWS) { r -> Array(Scene.COLS) { c -> Spring(if (r == 0 && c == 0) 1f else 0f, .004f) } }
    val focusState = Array(Scene.ROWS) { r -> Array(Scene.COLS) { c -> mutableFloatStateOf(if (r == 0 && c == 0) 1f else 0f) } }
    val vertical = LazyListState()
    val rows = Array(Scene.ROWS) { LazyListState() }
    private val wake = Channel<Unit>(Channel.CONFLATED)

    fun key(code: Int): Boolean {
        val r0 = nav.row; val c0 = nav.col[r0]
        if (!nav.key(code)) return false
        focus[r0][c0].target = 0f
        focus[nav.row][nav.col[nav.row]].target = 1f
        sy.target = nav.row * Scene.ROW_STEP
        sx[nav.row].target = nav.col[nav.row] * step
        wake.trySend(Unit)
        return true
    }

    suspend fun run() {
        while (true) {
            wake.receive()
            var last = 0L
            var moving = true
            while (moving) withFrameNanos { now ->
                val dt = if (last == 0L) 1 / 60f else ((now - last) / 1e9f).coerceAtMost(.05f)
                last = now
                val y0 = sy.x
                moving = sy.step(dt)
                if (sy.x != y0) vertical.dispatchRawDelta(sy.x - y0)
                for (r in 0 until Scene.ROWS) {
                    val x0 = sx[r].x
                    moving = sx[r].step(dt) or moving
                    if (sx[r].x != x0) rows[r].dispatchRawDelta(sx[r].x - x0)
                    for (c in 0 until Scene.COLS) {
                        val f = focus[r][c]
                        if (f.x != f.target || f.v != 0f) { moving = f.step(dt) or moving; focusState[r][c].floatValue = f.x }
                    }
                }
            }
        }
    }
}

/** Lazy lists, stable keys, state read only in draw/layer lambdas: no per-frame recomposition. */
@Composable
fun ComposeScene(nav: ComposeNav) {
    val d = LocalDensity.current
    fun px(v: Float) = with(d) { v.toDp() }
    val hero = remember { Scene.hero.asImageBitmap() }
    val images = remember { Array(Scene.ART) { Scene.art[it].asImageBitmap() } }
    Box(Modifier.fillMaxSize().background(Color.Black).drawWithCache {
        val side = Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), 538f, 1100f)
        val bottom = Brush.verticalGradient(listOf(Color.Transparent, Color.Black), 300f, 580f)
        onDrawBehind {
            drawImage(hero, Offset(538f, 0f))
            drawRect(side, Offset(538f, 0f), Size(562f, 580f))
            drawRect(bottom, Offset(538f, 300f), Size(1382f, 280f))
        }
    }) {
        LaunchedEffect(nav) { nav.run() }
        LazyColumn(Modifier.padding(top = px(500f)).fillMaxSize().clipToBounds(), nav.vertical, userScrollEnabled = false,
            contentPadding = PaddingValues(bottom = px(1080f))) {
            items(Scene.ROWS, key = { it }, contentType = { 0 }) { r -> Row(r, nav, images, ::px) }
        }
    }
}

@Composable
private fun Row(r: Int, nav: ComposeNav, images: Array<ImageBitmap>, px: (Float) -> Dp) {
    Column(Modifier.height(px(Scene.ROW_STEP))) {
        BasicText(Scene.titles[r], Modifier.padding(start = px(Scene.LEFT), top = px(16f)).height(px(64f)),
            TextStyle(Color.White, 14.sp * 1f))
        LazyRow(state = nav.rows[r], userScrollEnabled = false, contentPadding = PaddingValues(start = px(Scene.LEFT), end = px(1700f)),
            horizontalArrangement = Arrangement.spacedBy(px(Scene.GAP.toFloat()))) {
            items(Scene.COLS, key = { it }, contentType = { 0 }) { c -> Card(r, c, nav, images[Scene.artIndex(r, c)], px) }
        }
    }
}

@Composable
private fun Card(r: Int, c: Int, nav: ComposeNav, image: ImageBitmap, px: (Float) -> Dp) {
    val focus = nav.focusState[r][c]
    val brush = remember(image) { ShaderBrush(ImageShader(image)) }
    Spacer(Modifier.size(px(Scene.CARD_W.toFloat()), px(Scene.CARD_H.toFloat()))
        .graphicsLayer { val k = 1f + (Scene.FOCUS_SCALE - 1f) * focus.floatValue; scaleX = k; scaleY = k }
        .drawBehind { drawRoundRect(brush, cornerRadius = CornerRadius(Scene.RADIUS)) })
}

