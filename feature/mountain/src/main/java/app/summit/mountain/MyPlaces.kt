package app.summit.mountain

import android.content.Context
import androidx.compose.runtime.mutableStateListOf
import app.summit.weather.Resort
import app.summit.weather.SpotKind
import org.json.JSONArray
import org.json.JSONObject

/**
 * The user's own spots ("My places"): a staging area, a riding area, anywhere without bundled heights.
 * Saved as JSON in the "summit" prefs. Every one is a [SpotKind.PIN], so it only ever gets facts, never advice.
 */
object MyPlaces {
    private const val FILE = "summit"
    private const val KEY = "my_places"

    val list = mutableStateListOf<Resort>()
    private var ready = false

    fun init(ctx: Context) {
        if (ready) return
        ready = true
        val s = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(KEY, null) ?: return
        runCatching {
            val arr = JSONArray(s)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                list += Resort(o.getString("n"), "", o.getDouble("lat"), o.getDouble("lon"), o.getInt("lo"), o.getInt("hi"), SpotKind.PIN,
                    if (o.has("mid")) o.getInt("mid") else null,
                    o.optJSONArray("names")?.let { a -> List(a.length()) { i -> a.getString(i) } })
            }
        }
    }

    /** Adds [r], or puts it in place of [old] (an edit). Newest first. */
    fun save(ctx: Context, r: Resort, old: Resort? = null) {
        val i = if (old != null) list.indexOf(old) else -1
        if (i >= 0) list[i] = r else list.add(0, r)
        write(ctx)
        if (old != null && ResortStore.pinned == old) ResortStore.pin(ctx, r)
    }

    fun remove(ctx: Context, r: Resort) {
        list.remove(r)
        write(ctx)
        if (ResortStore.pinned == r) ResortStore.followLocation(ctx)
    }

    private fun write(ctx: Context) {
        val arr = JSONArray()
        list.forEach { r -> arr.put(JSONObject().put("n", r.name).put("lat", r.lat).put("lon", r.lon).put("lo", r.lo ?: 0).put("hi", r.hi ?: 0)
            .also { o -> r.mid?.let { o.put("mid", it) }; r.names?.let { o.put("names", JSONArray(it)) } }) }
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString(KEY, arr.toString()).apply()
    }
}
