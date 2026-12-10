package app.summit.weather

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import app.summit.core.TileGuard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Ground heights for a place nobody has measured (a dropped pin), from AWS Terrain Tiles (terrarium PNGs, open data:
 * SRTM, GMTED, NRCan CDEM; the same source tools/make_spots.py uses for the bundled peaks).
 *
 * base = the height at the pin (where you park or start), top = the highest ground within [RADIUS_KM].
 * Zoom 11 tiles are about 50 m a pixel in BC, so every high point in the circle is seen (sampling a few points missed
 * Big White's summit). A lookup reads 1 to 4 tiles through [TileGuard]; tiles and answers are kept for the session.
 * It does not use Open-Meteo at all (Open-Meteo counts every point as a call: never bulk-call it).
 */
object Elevation {
    data class Heights(val base: Int, val top: Int, val low: Int = base)

    const val RADIUS_KM = 6.0
    private const val Z = 11
    private const val N = 1 shl Z

    private val answers = HashMap<String, Heights>()
    private val tiles = HashMap<Long, IntArray>()  // heights in metres, 256 x 256, per tile

    suspend fun around(lat: Double, lon: Double): Heights = withContext(Dispatchers.IO) {
        val key = String.format(Locale.US, "%.3f,%.3f", lat, lon)
        synchronized(answers) { answers[key] }?.let { return@withContext it }

        // Pin position in global pixels at zoom Z (Web Mercator, 256 px tiles).
        val px = (lon + 180.0) / 360.0 * N * 256
        val latR = Math.toRadians(lat)
        val py = (1 - ln(tan(latR) + 1 / cos(latR)) / PI) / 2 * N * 256
        // Metres per pixel at this latitude, and the circle's radius in pixels.
        val mPerPx = 40_075_016.7 * cos(latR) / (N * 256)
        val rPx = RADIUS_KM * 1000 / mPerPx

        val base = heightAt(px, py)
        var top = base
        var low = base
        val x0 = floor(px - rPx).toInt(); val x1 = floor(px + rPx).toInt()
        val y0 = floor(py - rPx).toInt(); val y1 = floor(py + rPx).toInt()
        for (gy in y0..y1) for (gx in x0..x1) {
            val dx = gx + 0.5 - px; val dy = gy + 0.5 - py
            if (sqrt(dx * dx + dy * dy) > rPx) continue
            val h = heightAt(gx.toDouble(), gy.toDouble())
            if (h > top) top = h
            if (h < low) low = h
        }
        Heights(base.roundToInt(), top.roundToInt(), low.roundToInt()).also { synchronized(answers) { answers[key] = it } }
    }

    private fun heightAt(gx: Double, gy: Double): Double {
        val tx = Math.floorMod(floor(gx / 256).toInt(), N)
        val ty = floor(gy / 256).toInt().coerceIn(0, N - 1)
        val ix = Math.floorMod(floor(gx).toInt(), 256)
        val iy = Math.floorMod(floor(gy).toInt(), 256)
        return tile(tx, ty)[iy * 256 + ix] / 10.0
    }

    /** Heights of one tile in decimetres (so an IntArray holds them exactly enough). */
    private fun tile(tx: Int, ty: Int): IntArray {
        val k = tx.toLong() * N + ty
        synchronized(tiles) { tiles[k] }?.let { return it }
        TileGuard.check()
        val conn = URL("https://s3.amazonaws.com/elevation-tiles-prod/terrarium/$Z/$tx/$ty.png").openConnection() as HttpURLConnection
        conn.connectTimeout = 10_000
        conn.readTimeout = 20_000
        val bmp: Bitmap = try {
            TileGuard.answered(conn.responseCode)
            if (conn.responseCode != 200) error("Terrain tiles answered ${conn.responseCode}")
            conn.inputStream.use { BitmapFactory.decodeStream(it) } ?: error("Could not read a terrain tile")
        } finally {
            conn.disconnect()
        }
        val px = IntArray(256 * 256)
        bmp.getPixels(px, 0, 256, 0, 0, 256, 256)
        bmp.recycle()
        // Terrarium: height = R * 256 + G + B / 256 - 32768 metres.
        val out = IntArray(px.size) { i ->
            val c = px[i]
            val m = ((c shr 16) and 0xFF) * 256.0 + ((c shr 8) and 0xFF) + (c and 0xFF) / 256.0 - 32768.0
            (m * 10).roundToInt()
        }
        synchronized(tiles) { tiles[k] = out }
        return out
    }
}
