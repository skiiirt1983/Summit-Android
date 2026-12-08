package app.summit.core

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The last weather answers that arrived, kept on disk so the app opens with them instead of a blank screen
 * (no connection, or the weather service refusing us). Stored as the raw answers, so the pages rebuild them
 * exactly as before. [key] says what they are for (a place or a ski area); a different key means "not saved".
 */
object LastReading {
    fun save(ctx: Context, name: String, key: String, bodies: List<String>) {
        runCatching {
            val o = JSONObject().put("key", key).put("at", System.currentTimeMillis()).put("bodies", JSONArray(bodies))
            val f = file(ctx, name)
            val tmp = File(f.path + ".tmp")
            tmp.writeText(o.toString())
            tmp.renameTo(f)
        }
    }

    /** The saved answers and when they arrived (epoch ms), or null if none are saved for [key]. */
    fun load(ctx: Context, name: String, key: String): Pair<List<String>, Long>? = runCatching {
        val o = JSONObject(file(ctx, name).readText())
        if (o.getString("key") != key) return null
        val a = o.getJSONArray("bodies")
        (0 until a.length()).map { a.getString(it) } to o.getLong("at")
    }.getOrNull()

    private fun file(ctx: Context, name: String) = File(ctx.filesDir, "last_$name.json")

    /** "2:15 PM" today, "Dec 7, 2:15 PM" on another day. */
    fun timeText(at: Long): String {
        val t = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault())
        val clock = t.format(DateTimeFormatter.ofPattern("h:mm a", Locale.US))
        return if (t.toLocalDate() == LocalDate.now()) clock else t.format(DateTimeFormatter.ofPattern("MMM d", Locale.US)) + ", " + clock
    }
}

/**
 * One switch for every Open-Meteo request in the app. When the service answers 429 (too many requests from this
 * internet address), nothing asks again for 5 minutes, then 10, 20, up to an hour, so the app never adds to the load.
 */
object WeatherGuard {
    @Volatile private var blockedUntil = 0L
    @Volatile private var streak = 0
    private var prefs: android.content.SharedPreferences? = null

    class Busy(msg: String) : Exception(msg)

    /** Called once at start: the wait survives an app restart, so reopening the app does not ask again too early. */
    fun init(ctx: Context) {
        if (prefs != null) return
        val p = ctx.applicationContext.getSharedPreferences("summit_guard", Context.MODE_PRIVATE)
        prefs = p
        blockedUntil = p.getLong("until", 0L)
        streak = p.getInt("streak", 0)
    }

    private fun persist() { prefs?.edit()?.putLong("until", blockedUntil)?.putInt("streak", streak)?.apply() }

    /** Call before a request: throws [Busy] while backing off. */
    fun check() {
        if (System.currentTimeMillis() < blockedUntil) throw Busy("The weather service is busy. Trying again later.")
    }

    /** Call with every answer's HTTP code. */
    fun answered(code: Int) {
        if (code == 429) {
            streak++
            blockedUntil = System.currentTimeMillis() + minOf(60L, 5L shl (streak - 1).coerceAtMost(4)) * 60_000L
            persist()
            throw Busy("The weather service is busy (too many requests). Trying again later.")
        }
        if (code == 200 && streak != 0) { streak = 0; persist() }
    }

    /** True while backing off after a 429. Read on recomposition, which happens when a page's error state changes. */
    val busy: Boolean get() = System.currentTimeMillis() < blockedUntil

    fun retryAtText(): String = LastReading.timeText(blockedUntil)

    /** How long a page should wait before trying again after a failure. */
    fun retryDelay(fails: Int): Long {
        val wait = blockedUntil - System.currentTimeMillis()
        if (wait > 0) return wait + 5_000L
        return when {
            fails < 2 -> 4_000L
            else -> minOf(30_000L * (fails - 1), 10 * 60_000L)  // 30 s, 60 s, 90 s ... up to 10 min
        }
    }
}
