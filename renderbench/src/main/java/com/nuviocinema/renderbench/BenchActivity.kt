package com.nuviocinema.renderbench

import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent

/** am start -n .../.BenchActivity --es mode compose|canvas|gles */
class BenchActivity : ComponentActivity() {
    private var onKey: (Int) -> Boolean = { false }
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        Scene.load()
        when (intent.getStringExtra("mode") ?: "canvas") {
            "compose" -> { val n = ComposeNav(); onKey = n::key; setContent { ComposeScene(n) } }
            "gles" -> GlesScene(this).also { onKey = it::key; setContentView(it) }
            else -> CanvasScene(this).also { onKey = it::key; setContentView(it as View) }
        }
    }
    override fun dispatchKeyEvent(e: KeyEvent): Boolean =
        if (e.action == KeyEvent.ACTION_DOWN && onKey(e.keyCode)) true else super.dispatchKeyEvent(e)
}
