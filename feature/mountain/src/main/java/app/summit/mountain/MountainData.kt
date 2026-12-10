package app.summit.mountain

import android.content.Context
import app.summit.weather.Resort
import app.summit.weather.Resorts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.summit.weather.Place
import app.summit.weather.distanceKm
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDateTime
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt

/** One elevation band of the mountain with what the model says is happening there now. */
data class Band(
    val label: String,
    val elevationM: Int?,
    val tempC: Double,
    val feelsC: Double,
    val windKmh: Double,
    val windDir: Int,
    val code: Int,
)

data class SnowDay(val date: String, val snowCm: Double, val hiC: Double, val loC: Double, val isToday: Boolean)

/** Hour-by-hour series from a day back to two days ahead; [nowIdx] is "now". Bands are summit first; missing hours are null. */
class Hourly(
    val times: List<LocalDateTime>, val nowIdx: Int,
    val temp: List<List<Double?>>, val feels: List<Double?>, val freezing: List<Double?>,
    val wind: List<Double?>, val gust: List<Double?>, val snow: List<Double?>,
    val pressure: List<Double?>, val cloud: List<Double?>, val humidity: List<Double?>,
    val precipProb: List<Double?>, val visKm: List<Double?>, val depthCm: List<Double?>,
) {
    fun now(s: List<Double?>): Double? = s.getOrNull(nowIdx)
    fun peak(s: List<Double?>): Double? = s.drop(nowIdx).take(25).filterNotNull().maxOrNull()
}

data class Mountain(
    val resort: Resort,
    val bands: List<Band>,          // summit first, base last (one entry when elevations are unknown)
    val isDay: Boolean,
    val snowLast24Cm: Double,
    val snowNext24Cm: Double,
    val freezingLevelM: Int?,
    val snowDepthCm: Double?,
    val days: List<SnowDay>,        // 3 days back, today, then the days ahead
    val light: SkyLight,            // dawn, day, dusk or night at the resort
    val fall: Int,                  // 0 light, 1 steady, 2 heavy snow (for the falling-snow effect)
    val heads: () -> List<HeadsLine>, // what a skier should know about the next 24 hours (built when shown, in the chosen units)
    val hourly: Hourly,
)

object MountainRepository {
    /**
     * Open-Meteo corrects temperature for height when given `elevation=`, so the same grid cell
     * asked at base, middle and summit heights gives three different readings. The three
     * requests run side by side.
     */
    private fun levels(r: Resort): List<Pair<String, Int?>> {
        val hi = r.hi
        val lo = r.lo
        return if (hi != null && lo != null && hi > lo) r.bandLabels.let { (top, mid, low) -> listOf(top to hi, mid to (r.mid ?: ((lo + hi) / 2)), low to lo) }
        else listOf("Resort" to null)
    }

    /** The raw answers, one per height (kept on disk by the page as the last reading). */
    suspend fun fetchAll(r: Resort): List<String> = coroutineScope {
        levels(r).map { (_, e) -> async(Dispatchers.IO) { fetch(r, e) } }.map { it.await() }
    }

    suspend fun load(r: Resort): Mountain = build(r, fetchAll(r))

    /** Builds the page from answers, fresh or saved. */
    fun build(r: Resort, bodies: List<String>): Mountain {
        val levels = levels(r)
        val answers = bodies.map { JSONObject(it) }
        val mid = answers[answers.size / 2]
        val bands = levels.mapIndexed { i, (label, e) -> band(label, e, answers[i]) }
        val hourly = mid.getJSONObject("hourly")
        val times = hourly.getJSONArray("time")
        val now = mid.getJSONObject("current").getString("time")
        val idx = (0 until times.length()).firstOrNull { times.getString(it) >= now } ?: (times.length() - 1)
        fun sum(from: Int, to: Int): Double {
            val a = hourly.getJSONArray("snowfall")
            return (maxOf(0, from) until minOf(a.length(), to)).sumOf { a.optDouble(it, 0.0) }
        }
        val fl = hourly.getJSONArray("freezing_level_height").optDouble(idx, Double.NaN)
        val depth = hourly.optJSONArray("snow_depth")?.optDouble(idx, Double.NaN)
        val d = mid.getJSONObject("daily")
        val dt = d.getJSONArray("time")
        val today = now.substringBefore('T')
        val days = (0 until dt.length()).map {
            SnowDay(
                dt.getString(it), d.getJSONArray("snowfall_sum").optDouble(it, 0.0),
                d.getJSONArray("temperature_2m_max").optDouble(it, 0.0),
                d.getJSONArray("temperature_2m_min").optDouble(it, 0.0), dt.getString(it) == today,
            )
        }
        val todayIdx = days.indexOfFirst { it.isToday }.coerceAtLeast(0)
        fun dayTime(key: String) = runCatching { LocalDateTime.parse(d.getJSONArray(key).getString(todayIdx)) }.getOrNull()
        val isDay = mid.getJSONObject("current").optInt("is_day", 1) == 1
        val light = skyLight(LocalDateTime.parse(now), dayTime("sunrise"), dayTime("sunset"), isDay)
        val from = maxOf(0, idx - 24)
        val to = minOf(times.length(), idx + 49)
        fun ser(o: JSONObject, key: String, scale: Double = 1.0): List<Double?> {
            val a = o.getJSONObject("hourly").optJSONArray(key) ?: return List(to - from) { null }
            return (from until to).map { if (a.isNull(it)) null else a.optDouble(it) * scale }
        }
        val summitAnswer = answers.first()
        val hourlySeries = Hourly(
            times = (from until to).map { LocalDateTime.parse(times.getString(it)) }, nowIdx = idx - from,
            temp = answers.map { ser(it, "temperature_2m") }, feels = ser(summitAnswer, "apparent_temperature"),
            freezing = ser(mid, "freezing_level_height"), wind = ser(summitAnswer, "wind_speed_10m"),
            gust = ser(summitAnswer, "wind_gusts_10m"), snow = ser(mid, "snowfall"),
            pressure = ser(mid, "pressure_msl", 0.1), cloud = ser(mid, "cloud_cover"), humidity = ser(mid, "relative_humidity_2m"),
            precipProb = ser(mid, "precipitation_probability"), visKm = ser(mid, "visibility", 0.001), depthCm = ser(mid, "snow_depth", 100.0),
        )
        val midCode = mid.getJSONObject("current").optInt("weather_code", 0)
        return Mountain(
            resort = r,
            bands = bands,
            isDay = mid.getJSONObject("current").optInt("is_day", 1) == 1,
            snowLast24Cm = sum(idx - 24, idx),
            snowNext24Cm = sum(idx, idx + 24),
            freezingLevelM = fl.takeIf { !it.isNaN() }?.roundToInt(),
            snowDepthCm = depth?.takeIf { !it.isNaN() }?.times(100),
            days = days,
            light = light,
            fall = snowFall(midCode),
            heads = { buildHeads(levels.map { it.second }, answers, idx, dayTime("sunrise"), dayTime("sunset"), r.controlled, r.bandLabels) },
            hourly = hourlySeries,
        )
    }

    private fun band(label: String, e: Int?, o: JSONObject): Band {
        val c = o.getJSONObject("current")
        return Band(
            label, e, c.getDouble("temperature_2m"), c.getDouble("apparent_temperature"),
            c.optDouble("wind_speed_10m", 0.0), c.optInt("wind_direction_10m", 0), c.optInt("weather_code", 0),
        )
    }

    private fun fetch(r: Resort, elevation: Int?): String {
        app.summit.core.WeatherGuard.check()
        val url = "https://api.open-meteo.com/v1/forecast?latitude=${r.lat}&longitude=${r.lon}" +
            (if (elevation != null) "&elevation=$elevation" else "") +
            "&current=temperature_2m,apparent_temperature,wind_speed_10m,wind_direction_10m,weather_code,is_day" +
            "&hourly=snowfall,freezing_level_height,snow_depth,rain,showers,wind_gusts_10m,temperature_2m,apparent_temperature," +
            "wind_speed_10m,pressure_msl,cloud_cover,relative_humidity_2m,visibility,precipitation_probability" +
            "&daily=snowfall_sum,temperature_2m_max,temperature_2m_min,sunrise,sunset" +
            "&past_days=3&forecast_days=8&timezone=auto"
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 15_000
        conn.readTimeout = 15_000
        try {
            app.summit.core.WeatherGuard.answered(conn.responseCode)
            if (conn.responseCode != 200) error("Weather service answered ${conn.responseCode}")
            return conn.inputStream.bufferedReader().readText()
        } finally {
            conn.disconnect()
        }
    }
}

/**
 * Which ski area the Mountain page shows. By default the one nearest the shared place, so the
 * location is only set once. A ski area the user picks by hand is "pinned" and stays until they
 * choose to follow the location again.
 */
object ResortStore {
    private const val FILE = "summit"

    /** The pinned ski area, or null when the page follows the location. */
    var pinned by mutableStateOf<Resort?>(null)
        private set

    private var ready = false

    fun init(ctx: Context, all: List<Resort>) {
        if (ready) return
        ready = true
        MyPlaces.init(ctx)
        val prefs = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        val name = prefs.getString("resort_name", null)
        // Old installs saved only the name; those were always ski areas.
        val kind = app.summit.weather.SpotKind.of(prefs.getString("spot_kind", null))
        val same = (MyPlaces.list + all).filter { it.name == name && it.kind == kind }
        // Several places can share a name (three "Frisby Ridge" points): the saved position picks the right one.
        pinned = if (prefs.contains("spot_lat") && same.size > 1) {
            val lat = Double.fromBits(prefs.getLong("spot_lat", 0)); val lon = Double.fromBits(prefs.getLong("spot_lon", 0))
            same.minByOrNull { distanceKm(it.lat, it.lon, lat, lon) }
        } else same.firstOrNull()
    }

    fun pin(ctx: Context, r: Resort) {
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString("resort_name", r.name).putString("spot_kind", r.kind.name)
            .putLong("spot_lat", r.lat.toBits()).putLong("spot_lon", r.lon.toBits()).apply()
        pinned = r
    }

    fun followLocation(ctx: Context) {
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().remove("resort_name").remove("spot_kind").remove("spot_lat").remove("spot_lon").apply()
        pinned = null
    }

    /** The nearest ski area. "Nearest resort" follows ski areas only; peaks, passes and My places are chosen by hand in the chooser. */
    fun nearest(all: List<Resort>, p: Place): Resort? =
        all.filter { it.kind == app.summit.weather.SpotKind.SKI_AREA }.minByOrNull { distanceKm(it.lat, it.lon, p.lat, p.lon) }
}

fun allResorts(ctx: Context): List<Resort> = Resorts.load(ctx)
