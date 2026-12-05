package app.summit.core

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Display units, shared by every page. All data is fetched metric; this only changes what is shown.
 * Two switches in Settings: temperature, and distance (which carries wind, snow, heights and pressure). The °C/°F button
 * on the pages sets both at once and shows the temperature's state.
 */
object Units {
    var fahrenheit by mutableStateOf(false); private set   // temperature
    var mph by mutableStateOf(false); private set          // wind
    var inches by mutableStateOf(false); private set       // snow, snow depth, rain
    var feet by mutableStateOf(false); private set         // heights
    var miles by mutableStateOf(false); private set        // distances, visibility
    var inHg by mutableStateOf(false); private set         // pressure

    private var ready = false
    private const val FILE = "summit_units"

    fun init(ctx: Context) {
        if (ready) return
        ready = true
        val p = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        val main = p.getBoolean("fahrenheit", false)   // older versions saved only this one: it is the default for the rest
        fahrenheit = main
        mph = p.getBoolean("mph", main)
        inches = p.getBoolean("inches", main)
        feet = p.getBoolean("feet", main)
        miles = p.getBoolean("miles", main)
        inHg = p.getBoolean("inhg", main)
    }

    private fun save(ctx: Context) {
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putBoolean("fahrenheit", fahrenheit).putBoolean("mph", mph).putBoolean("inches", inches)
            .putBoolean("feet", feet).putBoolean("miles", miles).putBoolean("inhg", inHg).apply()
    }

    /** The main setting: every measurement metric (false) or imperial / US (true). */
    fun set(ctx: Context, imperial: Boolean) {
        fahrenheit = imperial; mph = imperial; inches = imperial; feet = imperial; miles = imperial; inHg = imperial
        save(ctx)
    }

    fun setTemp(ctx: Context, v: Boolean) { fahrenheit = v; save(ctx) }
    // Per-measurement choices, from the big graphs. Saved; the Distance switch in Settings sets them all again.
    fun setWind(ctx: Context, v: Boolean) { mph = v; save(ctx) }
    fun setSnow(ctx: Context, v: Boolean) { inches = v; save(ctx) }
    fun setHeight(ctx: Context, v: Boolean) { feet = v; save(ctx) }
    fun setMiles(ctx: Context, v: Boolean) { miles = v; save(ctx) }
    fun setPressure(ctx: Context, v: Boolean) { inHg = v; save(ctx) }

    /** The second switch: distance, visibility, wind, snow, rain, heights and pressure together. */
    fun setDistance(ctx: Context, v: Boolean) { miles = v; mph = v; inches = v; feet = v; inHg = v; save(ctx) }

    /** Changes whenever any unit changes: use as a `remember` key for anything built from converted values. */
    val key: Int get() = listOf(fahrenheit, mph, inches, feet, miles, inHg).fold(0) { a, b -> a * 2 + if (b) 1 else 0 }

    /** A temperature in Celsius, in the chosen unit. */
    fun t(c: Double): Double = if (fahrenheit) c * 9.0 / 5.0 + 32.0 else c

    /** A temperature DIFFERENCE in Celsius, in the chosen unit (no 32 offset). */
    fun delta(c: Double): Double = if (fahrenheit) c * 9.0 / 5.0 else c

    val symbol: String get() = if (fahrenheit) "°F" else "°C"

    fun speed(kmh: Double) = if (mph) kmh * 0.621371 else kmh
    val speedUnit: String get() = if (mph) "mph" else "km/h"
    fun snow(cm: Double) = if (inches) cm / 2.54 else cm
    val snowUnit: String get() = if (inches) "in" else "cm"
    fun len(m: Double) = if (feet) m * 3.28084 else m
    val lenUnit: String get() = if (feet) "ft" else "m"
    fun dist(km: Double) = if (miles) km * 0.621371 else km
    val distUnit: String get() = if (miles) "mi" else "km"
    fun press(kPa: Double) = if (inHg) kPa * 0.2953 else kPa
    val pressUnit: String get() = if (inHg) "inHg" else "kPa"
    fun rain(mm: Double) = if (inches) mm / 25.4 else mm
}
