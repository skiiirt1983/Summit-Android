package app.summit.core

import android.content.Context
import android.content.SharedPreferences

/** Thrown instead of making a request when a [NetGuard] says no. */
class NetBusy(msg: String) : Exception(msg)

/**
 * One guard per server the app talks to. Every request goes through [check] before it is sent and [answered] after.
 * It stops the app from ever hammering a server (Paul's whole household shares one internet address, and an Open-Meteo
 * block on 2026-12-08 took his other devices down too):
 *
 * 1. A hard ceiling per minute, hour and day, far below each server's own limit. Even a bug cannot go past it.
 * 2. When the server answers 429 (too many requests) or 503 (busy), nothing is sent for 5 minutes, then 10, 20, 40, 60.
 *    GitHub's rate limit answers 403 with no requests left; that counts too.
 * 3. The wait and the request counts are saved, so closing and reopening the app does not start a fresh burst.
 */
open class NetGuard(private val id: String, private val perMinute: Int, private val perHour: Int, private val perDay: Int) {
    // Compose state, so a "busy, trying again at ..." message updates when the wait changes.
    private val untilState = androidx.compose.runtime.mutableLongStateOf(0L)
    private var blockedUntil: Long
        get() = untilState.longValue
        set(v) { untilState.longValue = v }
    @Volatile private var streak = 0
    private val sent = ArrayDeque<Long>()  // send times of the last day, oldest first
    private var prefs: SharedPreferences? = null

    @Synchronized
    fun init(ctx: Context) {
        if (prefs != null) return
        val p = ctx.applicationContext.getSharedPreferences("summit_guard", Context.MODE_PRIVATE)
        prefs = p
        blockedUntil = p.getLong("${id}_until", 0L)
        streak = p.getInt("${id}_streak", 0)
        p.getString("${id}_sent", null)?.split(',')?.mapNotNull { it.toLongOrNull() }?.let { sent.addAll(it) }
    }

    /**
     * Call right before sending. Throws [NetBusy] while waiting, or when this request would pass a ceiling.
     * [cost] = how many calls the server counts it as (Open-Meteo counts every location in one request).
     */
    @Synchronized
    fun check(cost: Int = 1) {
        val now = System.currentTimeMillis()
        if (now < blockedUntil) throw NetBusy("busy")
        while (sent.isNotEmpty() && sent.first() < now - DAY) sent.removeFirst()
        val lastMinute = sent.count { it > now - MINUTE }
        val lastHour = sent.count { it > now - HOUR }
        if (lastMinute + cost > perMinute || lastHour + cost > perHour || sent.size + cost > perDay) {
            // Our own ceiling: wait until the oldest request in the full window has aged out.
            blockedUntil = when {
                sent.size + cost > perDay -> (sent.firstOrNull() ?: now) + DAY
                lastHour + cost > perHour -> (sent.firstOrNull { it > now - HOUR } ?: now) + HOUR
                else -> (sent.firstOrNull { it > now - MINUTE } ?: now) + MINUTE
            }
            persist()
            throw NetBusy("limit")
        }
        repeat(cost) { sent.addLast(now) }
        persist()  // every send, so a force-stop cannot reset the ceilings
    }

    /** Call with the HTTP code of every answer. Throws [NetBusy] when the server asked us to slow down. */
    @Synchronized
    fun answered(code: Int, rateLimited: Boolean = false) {
        if (code == 429 || code == 503 || rateLimited) {
            streak++
            blockedUntil = maxOf(blockedUntil, System.currentTimeMillis() + minOf(60L, 5L shl (streak - 1).coerceAtMost(4)) * MINUTE)
            persist()
            throw NetBusy("busy")
        }
        if (code in 200..299 && streak != 0) { streak = 0; persist() }
    }

    /** For the Developer block: requests sent in the last hour and day, and any wait. */
    @Synchronized
    fun stats(): String {
        val now = System.currentTimeMillis()
        val h = sent.count { it > now - HOUR }
        val d = sent.count { it > now - DAY }
        return "$h in the last hour (limit $perHour), $d today (limit $perDay)" + if (busy) ", waiting until ${retryAtText()}" else ""
    }

    /** True while waiting (after a 429, or at our own ceiling). */
    val busy: Boolean get() = System.currentTimeMillis() < blockedUntil

    fun retryAtText(): String = LastReading.timeText(blockedUntil)

    /** How long to wait before trying again after a failure: the guard's wait if there is one, else 4 s, then 30 s, 60 s ... 10 min. */
    fun retryDelay(fails: Int): Long {
        val wait = blockedUntil - System.currentTimeMillis()
        if (wait > 0) return wait + 5_000L
        return if (fails < 2) 4_000L else minOf(30_000L * (fails - 1), 10 * MINUTE)
    }

    private fun persist() {
        prefs?.edit()?.putLong("${id}_until", blockedUntil)?.putInt("${id}_streak", streak)
            ?.putString("${id}_sent", sent.joinToString(","))?.apply()
    }

    companion object {
        const val MINUTE = 60_000L
        const val HOUR = 60 * MINUTE
        const val DAY = 24 * HOUR

        fun initAll(ctx: Context) = listOf(WeatherGuard, RadarGuard, TerrainGuard, TileGuard, GitHubGuard).forEach { it.init(ctx) }
    }
}

/**
 * Open-Meteo (forecast and place search). Its free limit is 600 a minute, 5,000 an hour, 10,000 a day per internet
 * address, and it counts every location in a request. Normal use here is about 16 an hour (both pages every 15 min).
 */
object WeatherGuard : NetGuard("openmeteo", perMinute = 20, perHour = 120, perDay = 800)

/** Environment Canada GeoMet radar pictures: one loop is 23 requests; normal use is one loop every 6 min while Radar is on screen. */
object RadarGuard : NetGuard("geomet", perMinute = 60, perHour = 400, perDay = 2500)

/** NASA GIBS pictures: the radar terrain (one per place and range) and the map picker (one per view). */
object TerrainGuard : NetGuard("gibs", perMinute = 8, perHour = 50, perDay = 250)

/** AWS Terrain Tiles (ground heights for a dropped pin, [app.summit.weather.Elevation]): 1 to 4 tiles per new pin. */
object TileGuard : NetGuard("terraintiles", perMinute = 12, perHour = 60, perDay = 200)

/** GitHub (update check and download). Its limit without an account is 60 an hour. */
object GitHubGuard : NetGuard("github", perMinute = 4, perHour = 20, perDay = 60)
