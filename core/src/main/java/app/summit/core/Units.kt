package app.summit.core

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Temperature unit, shared by every page. The weather is fetched in Celsius; this only changes what is shown. */
object Units {
    var fahrenheit by mutableStateOf(false)
        private set

    private var ready = false
    private const val FILE = "summit_units"

    fun init(ctx: Context) {
        if (ready) return
        ready = true
        fahrenheit = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).getBoolean("fahrenheit", false)
    }

    fun set(ctx: Context, f: Boolean) {
        fahrenheit = f
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putBoolean("fahrenheit", f).apply()
    }

    /** A temperature in Celsius, in the chosen unit. */
    fun t(c: Double): Double = if (fahrenheit) c * 9.0 / 5.0 + 32.0 else c

    /** A temperature DIFFERENCE in Celsius, in the chosen unit (no 32 offset). */
    fun delta(c: Double): Double = if (fahrenheit) c * 9.0 / 5.0 else c

    val symbol: String get() = if (fahrenheit) "°F" else "°C"
}