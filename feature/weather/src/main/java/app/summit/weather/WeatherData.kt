package app.summit.weather

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class Place(val name: String, val lat: Double, val lon: Double)

/** Placeholder until the place search exists (Big White is next door). */
val DefaultPlace = Place("Kelowna", 49.888, -119.496)

data class Weather(
    val place: String,
    val tempC: Double,
    val feelsC: Double,
    val humidity: Int,
    val cloud: Int,
    val precipMm: Double,
    val precipProb: Int,
    val visibilityM: Double,
    val windKmh: Double,
    val windDir: Int,
    val gustKmh: Double,
    val uv: Double,
    val code: Int,
    val isDay: Boolean,
    val hiC: Double,
    val loC: Double,
    val sunriseMin: Int,
    val sunsetMin: Int,
    val nowMin: Int,
)

private fun minutesOf(iso: String): Int {
    // "2026-12-04T07:42" -> minutes since midnight
    val t = iso.substringAfter('T')
    return t.substring(0, 2).toInt() * 60 + t.substring(3, 5).toInt()
}

object WeatherRepository {
    suspend fun load(place: Place): Weather = parse(place, fetchBody(place))

    /** The raw answer for [place] (kept on disk by the page as the last reading). */
    suspend fun fetchBody(place: Place): String = withContext(Dispatchers.IO) {
        app.summit.core.WeatherGuard.check()
        val url = "https://api.open-meteo.com/v1/forecast?latitude=${place.lat}&longitude=${place.lon}" +
            "&current=temperature_2m,relative_humidity_2m,apparent_temperature,is_day,precipitation," +
            "weather_code,cloud_cover,wind_speed_10m,wind_direction_10m,wind_gusts_10m,visibility,uv_index" +
            "&daily=temperature_2m_max,temperature_2m_min,sunrise,sunset,precipitation_probability_max" +
            "&timezone=auto&forecast_days=1"
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 15_000
        conn.readTimeout = 15_000
        try {
            app.summit.core.WeatherGuard.answered(conn.responseCode)
            if (conn.responseCode != 200) error("Weather service answered ${conn.responseCode}")
            conn.inputStream.bufferedReader().readText()
        } finally {
            conn.disconnect()
        }
    }

    fun parse(place: Place, body: String): Weather {
        val root = JSONObject(body)
        val c = root.getJSONObject("current")
        val d = root.getJSONObject("daily")
        return Weather(
            place = place.name,
            tempC = c.getDouble("temperature_2m"),
            feelsC = c.getDouble("apparent_temperature"),
            humidity = c.optInt("relative_humidity_2m", 0),
            cloud = c.optInt("cloud_cover", 0),
            precipMm = c.optDouble("precipitation", 0.0),
            precipProb = d.getJSONArray("precipitation_probability_max").optInt(0, 0),
            visibilityM = c.optDouble("visibility", 24_000.0),
            windKmh = c.optDouble("wind_speed_10m", 0.0),
            windDir = c.optInt("wind_direction_10m", 0),
            gustKmh = c.optDouble("wind_gusts_10m", c.optDouble("wind_speed_10m", 0.0)),
            uv = c.optDouble("uv_index", 0.0),
            code = c.optInt("weather_code", 0),
            isDay = c.optInt("is_day", 1) == 1,
            hiC = d.getJSONArray("temperature_2m_max").getDouble(0),
            loC = d.getJSONArray("temperature_2m_min").getDouble(0),
            sunriseMin = minutesOf(d.getJSONArray("sunrise").getString(0)),
            sunsetMin = minutesOf(d.getJSONArray("sunset").getString(0)),
            nowMin = minutesOf(c.getString("time")),
        )
    }
}

fun describe(code: Int): String = when (code) {
    0 -> "Clear sky"
    1 -> "Mostly clear"
    2 -> "Partly cloudy"
    3 -> "Overcast"
    45, 48 -> "Fog"
    51, 53, 55 -> "Drizzle"
    56, 57 -> "Freezing drizzle"
    61 -> "Light rain"
    63 -> "Rain"
    65 -> "Heavy rain"
    66, 67 -> "Freezing rain"
    71 -> "Light snow"
    73 -> "Snow"
    75 -> "Heavy snow"
    77 -> "Snow grains"
    80, 81, 82 -> "Rain showers"
    85, 86 -> "Snow showers"
    95 -> "Thunderstorm"
    96, 99 -> "Thunderstorm with hail"
    else -> "Unknown"
}
