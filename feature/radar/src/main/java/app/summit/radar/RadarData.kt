package app.summit.radar

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import kotlin.math.cos

/** One picture of the loop: observed, or the weather service's own extrapolation of where the rain and snow go next. */
class RadarFrame(val time: Instant, val forecast: Boolean, val rain: Bitmap?, val snow: Bitmap?, val blank: Boolean, val rainPx: Int = 0, val snowPx: Int = 0, val failed: Boolean = false)

class Terrain(val lat: Double, val lon: Double, val rangeKm: Int, val bitmap: Bitmap)

class RadarSet(val frames: List<RadarFrame>, val latest: Instant, val lat: Double, val lon: Double, val rangeKm: Int) {
    /** True when no frame shows any rain or snow at all. */
    val allBlank: Boolean get() = frames.all { it.blank }
    /** How many pictures could not be fetched or decoded (a blank picture is a real answer, a failed one is not). */
    val failedCount: Int get() = frames.count { it.failed }
    /** True when snow covers more of the loop than rain does (the legend then shows snow, otherwise rain). */
    val mostlySnow: Boolean get() = frames.sumOf { it.snowPx.toLong() } > frames.sumOf { it.rainPx.toLong() }
}

/**
 * Radar from Environment Canada's GeoMet (open data, Open Government Licence - Canada; it includes the US NEXRAD composite)
 * over NASA GIBS shaded relief. Everything is fetched as small pictures for a square around the place: no map library.
 */
object RadarData {
    private const val GEOMET = "https://geo.weather.gc.ca/geomet"
    private const val GIBS = "https://gibs.earthdata.nasa.gov/wms/epsg4326/best/wms.cgi"
    private const val PX = 420
    const val STEP_MIN = 12
    const val PAST_FRAMES = 6      // now and the 5 before it: the last hour
    const val FUTURE_FRAMES = 5    // the next hour

    /** True if any pixel of the picture is not fully transparent. */
    private fun hasPixels(b: Bitmap?): Boolean = countPixels(b) > 0

    /** How many pixels of the picture show something (not transparent). */
    private fun countPixels(b: Bitmap?): Int {
        if (b == null) return 0
        val px = IntArray(b.width * b.height)
        b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
        return px.count { (it ushr 24) > 8 }
    }

    /** One picture or document. [guard] can refuse (throws NetBusy) and is told every answer. */
    private fun get(url: String, guard: app.summit.core.NetGuard): ByteArray? {
        guard.check()
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000; c.readTimeout = 30_000
        return try {
            val code = c.responseCode
            guard.answered(code)
            if (code == 200) c.inputStream.use { it.readBytes() } else null
        } catch (e: app.summit.core.NetBusy) { throw e } catch (e: Exception) { null } finally { c.disconnect() }
    }

    // The last loop and terrain, kept here so they outlive the page (the pager drops pages that are off screen).
    @Volatile private var lastSet: RadarSet? = null
    @Volatile private var lastSetAt = 0L
    @Volatile private var lastTerrain: Terrain? = null

    /** The last loop for this place and range if it is younger than [maxAgeMs]. */
    fun recent(lat: Double, lon: Double, rangeKm: Int, maxAgeMs: Long): RadarSet? =
        lastSet?.takeIf { it.lat == lat && it.lon == lon && it.rangeKm == rangeKm && System.currentTimeMillis() - lastSetAt < maxAgeMs }

    fun recentTerrain(lat: Double, lon: Double, rangeKm: Int): Terrain? =
        lastTerrain?.takeIf { it.lat == lat && it.lon == lon && it.rangeKm == rangeKm }

    /** How old the kept loop is, in ms (a big number if there is none). */
    fun ageMs(): Long = if (lastSet == null) Long.MAX_VALUE else System.currentTimeMillis() - lastSetAt

    /** The newest observed time the service has (rounded to its 6 minute steps), from the layer's capabilities. */
    private fun latest(): Instant? {
        val xml = get("$GEOMET?service=WMS&version=1.3.0&request=GetCapabilities&layer=RADAR_1KM_RRAI", app.summit.core.RadarGuard)?.toString(Charsets.UTF_8) ?: return null
        val m = Regex("""<Dimension name="time"[^>]*default="([^"]+)"""").find(xml) ?: return null
        return runCatching { Instant.parse(m.groupValues[1]) }.getOrNull()
    }

    /** The box around the place: [rangeKm] each way. Latitude/longitude degrees, equal distance on both sides. */
    internal fun box(lat: Double, lon: Double, rangeKm: Int): DoubleArray {
        val dLat = rangeKm / 111.0
        val dLon = rangeKm / (111.0 * cos(Math.toRadians(lat)).coerceAtLeast(0.2))
        return doubleArrayOf(lat - dLat, lon - dLon, lat + dLat, lon + dLon)
    }

    private fun layerUrl(layer: String, b: DoubleArray, time: Instant?): String =
        "$GEOMET?service=WMS&version=1.3.0&request=GetMap&layers=$layer&styles=&crs=EPSG:4326" +
            "&bbox=${b[0]},${b[1]},${b[2]},${b[3]}&width=$PX&height=$PX&format=image/png&transparent=true" +
            (time?.let { "&time=$it" } ?: "")

    /** The shaded relief with coastlines for the same box, or null if it could not be fetched. */
    suspend fun loadTerrain(lat: Double, lon: Double, rangeKm: Int): Terrain? = withContext(Dispatchers.IO) {
        val b = box(lat, lon, rangeKm)
        // GIBS 1.1.1 order is lon,lat
        get("$GIBS?SERVICE=WMS&VERSION=1.1.1&REQUEST=GetMap&LAYERS=BlueMarble_ShadedRelief,Coastlines_15m&STYLES=&SRS=EPSG:4326" +
            "&BBOX=${b[1]},${b[0]},${b[3]},${b[2]}&WIDTH=640&HEIGHT=640&FORMAT=image/jpeg", app.summit.core.TerrainGuard)
            ?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }?.let { Terrain(lat, lon, rangeKm, it) }?.also { lastTerrain = it }
    }

    suspend fun load(lat: Double, lon: Double, rangeKm: Int): RadarSet? = withContext(Dispatchers.IO) {
        val latest = latest() ?: return@withContext null
        val b = box(lat, lon, rangeKm)
        val pool = Semaphore(4)
        coroutineScope {
            val jobs = (-(PAST_FRAMES - 1)..FUTURE_FRAMES).map { k ->
                async {
                    val t = latest.plusSeconds(k * STEP_MIN * 60L)
                    val future = k > 0
                    val rainLayer = if (future) "Radar_1km_RainPrecipRate-Extrapolation" else "RADAR_1KM_RRAI"
                    val snowLayer = if (future) "Radar_1km_SnowPrecipRate-Extrapolation" else "RADAR_1KM_RSNO"
                    val r = pool.withPermit { get(layerUrl(rainLayer, b, t), app.summit.core.RadarGuard) }
                    val s = pool.withPermit { get(layerUrl(snowLayer, b, t), app.summit.core.RadarGuard) }
                    val rb = r?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
                    val sb = s?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
                    val rn = countPixels(rb); val sn = countPixels(sb)
                    val failed = rb == null || sb == null
                    RadarFrame(t, future, rb, sb, !failed && rn == 0 && sn == 0, rn, sn, failed)
                }
            }
            val frames = jobs.map { it.await() }
            if (frames.all { it.failed }) return@coroutineScope null   // nothing came back: report it as unreachable
            RadarSet(frames, latest, lat, lon, rangeKm).also { lastSet = it; lastSetAt = System.currentTimeMillis() }
        }
    }
}
