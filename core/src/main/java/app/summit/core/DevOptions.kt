package app.summit.core

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Switches for trying things that are hard to reach on a real phone (a night sky at noon, snow on a clear day).
 * They live in memory only: restarting the app puts everything back to the real thing.
 */
object DevOptions {
    /** "auto", "dawn", "day", "dusk" or "night". */
    var light by mutableStateOf("auto")

    /** "auto", "clear", "cloudy", "overcast", "fog", "snow" or "rain". */
    var weather by mutableStateOf("auto")

    /** Snow intensity: -1 follows the weather, 0 light, 1 steady, 2 heavy. */
    var fall by mutableIntStateOf(-1)

    /** Mountain shape: -1 follows the resort, 0..5 forces one of the six. */
    var kind by mutableIntStateOf(-1)

    /** Place kind: -1 as it is, 0..4 forces SpotKind (ski area, peak, pass, area, my place) to check the wording. */
    var spotKind by mutableIntStateOf(-1)

    /** True while every sky is being shown in turn. */
    var cycling by mutableStateOf(false)

    /** Bumped to make the pages fetch fresh data now. */
    var reloadTick by mutableIntStateOf(0)

    fun reset() { kind = -1; cycling = false; light = "auto"; weather = "auto"; fall = -1; spotKind = -1 }
}
