package app.summit.core

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Lets a page that covers the screen (an opened graph, the full-window radar) hide the fixed cog and C/F button. */
object Chrome {
    var hidden by mutableStateOf(false)
        private set

    fun hide(h: Boolean) { hidden = h }
}
