package app.summit.core

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.unit.dp

/** Temporary measuring switches (set from MainActivity intent extras). Remove once tuned. */
object Perf {
    @JvmField var blur = true
    @JvmField var animations = true
    @JvmField var shadow = true
    @JvmField var face = true
    @JvmField var ice = true
    @JvmField var step = true
}

/** True when cards are short (landscape): smaller numbers and titles, optional lines dropped. */
val LocalCompact = compositionLocalOf { false }

/** Shared sizes. Every module uses these so the whole app moves together when the style changes. */
object Dim {
    val cardRadius = 26.dp
    val cardPad = 16.dp
    val gap = 14.dp
    val screenPad = 16.dp
    val rim = 1.2.dp
    val titleGap = 8.dp
}
