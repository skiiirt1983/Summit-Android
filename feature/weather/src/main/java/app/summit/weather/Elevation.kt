package app.summit.weather

import app.summit.core.WeatherGuard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Ground heights for a place nobody has measured (a dropped pin): one Open-Meteo Elevation call
 * (Copernicus 90 m terrain model) for the pin and two rings around it.
 *
 * base = the height at the pin (where you park or start), top = the highest point found within [FAR] km.
 * Open-Meteo counts every point as one call, so a lookup costs [POINTS] against [WeatherGuard]; answers are kept
 * for the session so the same pin is never asked twice. Never use this for bulk lookups (the 2026-12-08 block).
 */
object Elevation {
    data class Heights(val base: Int, val top: Int)

    const val NEAR = 3.0   // km
    const val FAR = 6.0    // km
    private const val RING = 8
    const val POINTS = 1 + 2 * RING

    private val cache = HashMap<String, Heights>()

    suspend fun around(lat: Double, lon: Double): Heights = withContext(Dispatchers.IO) {
        val key = String.format(Locale.US, "%.3f,%.3f", lat, lon)
        synchronized(cache) { cache[key] }?.let { return@withContext it }
        val pts = ArrayList<Pair<Double, Double>>(POINTS)
        pts += lat to lon
        val kmPerLon = 111.32 * cos(Math.toRadians(lat)).coerceAtLeast(0.05)
        for (r in listOf(NEAR, FAR)) for (i in 0 until RING) {
            val a = 2 * Math.PI * i / RING
            pts += (lat + r * cos(a) / 110.57) to (lon + r * sin(a) / kmPerLon)
        }
        val url = "https://api.open-meteo.com/v1/elevation?latitude=" +
            pts.joinToString(",") { String.format(Locale.US, "%.5f", it.first) } + "&longitude=" + pts.joinToString(",") { String.format(Locale.US, "%.5f", it.second) }
        WeatherGuard.check(POINTS)
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 10_000
        conn.readTimeout = 15_000
        val heights = try {
            WeatherGuard.answered(conn.responseCode)
            if (conn.responseCode != 200) error("Elevation service answered ${conn.responseCode}")
            val arr = JSONObject(conn.inputStream.bufferedReader().readText()).getJSONArray("elevation")
            (0 until arr.length()).map { arr.optDouble(it, Double.NaN) }
        } finally {
            conn.disconnect()
        }
        val base = heights.firstOrNull()?.takeIf { !it.isNaN() } ?: error("No height for this spot")
        val top = heights.filter { !it.isNaN() }.maxOrNull() ?: base
        Heights(base.roundToInt(), top.roundToInt()).also { synchronized(cache) { cache[key] = it } }
    }
}
