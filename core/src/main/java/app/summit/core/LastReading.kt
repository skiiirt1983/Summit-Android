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
