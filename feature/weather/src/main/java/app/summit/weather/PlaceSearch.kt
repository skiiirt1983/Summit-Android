package app.summit.weather

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.summit.core.Dim
import app.summit.core.Ice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** A search hit: the Place plus the extra text shown under its name. */
data class PlaceHit(val place: Place, val detail: String)

/**
 * Hand-made names for places whose database names are confusing, keyed by the geocoding id:
 * id -> (name shown, line under it). Add more as they turn up.
 */
private val Renames: Map<Long, Pair<String, String>> = mapOf(
    6943588L to ("Big White Village" to "Ski resort base, British Columbia"),
    5901036L to ("Big White Summit" to "Top of the mountain, British Columbia"),
)

/** Open-Meteo's free geocoding (no key). Only what is typed is sent. */
object PlaceSearch {
    suspend fun search(query: String): List<PlaceHit> = withContext(Dispatchers.IO) {
        val q = URLEncoder.encode(query.trim(), "UTF-8")
        val url = "https://geocoding-api.open-meteo.com/v1/search?name=$q&count=8&language=en&format=json"
        app.summit.core.WeatherGuard.check()  // same company and address limit as the forecast
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 10_000
        conn.readTimeout = 10_000
        try {
            app.summit.core.WeatherGuard.answered(conn.responseCode)
            if (conn.responseCode != 200) error("Search answered ${conn.responseCode}")
            parse(conn.inputStream.bufferedReader().readText())
        } finally {
            conn.disconnect()
        }
    }

    fun parse(body: String): List<PlaceHit> {
        val arr = JSONObject(body).optJSONArray("results") ?: return emptyList()
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            val fix = Renames[o.optLong("id")]
            val name = fix?.first ?: o.getString("name")
            val detail = fix?.second ?: listOf(o.optString("admin1"), o.optString("country"))
                .filter { it.isNotBlank() }.joinToString(", ")
            val elev = if (o.has("elevation")) "  -  ${app.summit.core.Units.len(o.getDouble("elevation")).toInt()} ${app.summit.core.Units.lenUnit}" else ""
            PlaceHit(Place(name, o.getDouble("latitude"), o.getDouble("longitude")), detail + elev)
        }
    }
}

/** The chosen place survives restarts. */
object PlaceStore {
    private const val FILE = "summit"

    fun load(ctx: Context): Place {
        val p = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        val name = p.getString("place_name", null) ?: return DefaultPlace
        return Place(name, Double.fromBits(p.getLong("place_lat", 0)), Double.fromBits(p.getLong("place_lon", 0)))
    }

    /** [gps] = the place follows the phone: it is looked up again at every start. */
    fun save(ctx: Context, place: Place, gps: Boolean = false) {
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putString("place_name", place.name)
            .putLong("place_lat", place.lat.toRawBits())
            .putLong("place_lon", place.lon.toRawBits())
            .putBoolean("place_gps", gps)
            .apply()
        if (!gps) ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putString("manual_name", place.name)
            .putLong("manual_lat", place.lat.toRawBits())
            .putLong("manual_lon", place.lon.toRawBits())
            .apply()
    }

    /** The last place the user typed in or picked by hand (kept while the phone's GPS is in use). */
    fun loadManual(ctx: Context): Place? {
        val p = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        val name = p.getString("manual_name", null) ?: return null
        return Place(name, Double.fromBits(p.getLong("manual_lat", 0)), Double.fromBits(p.getLong("manual_lon", 0)))
    }

    fun followsPhone(ctx: Context) = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).getBoolean("place_gps", false)

    /** The permission question is asked once by itself; after that only the search row asks. */
    fun askedForLocation(ctx: Context) = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).getBoolean("asked_location", false)

    fun markAskedForLocation(ctx: Context) {
        ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putBoolean("asked_location", true).apply()
    }
}

/**
 * What kind of mountain place a [Resort] is. Only ski areas (controlled terrain) may get advice such as
 * "lifts could be held"; every other kind gets weather facts only. [Resort.controlled] is the one switch for that.
 */
enum class SpotKind(val label: String) {
    SKI_AREA("Ski resort"), PEAK("Peak"), PASS("Pass"), AREA("Sled area"), PIN("My place");

    companion object {
        fun of(s: String?) = entries.firstOrNull { it.name == s } ?: SKI_AREA
    }
}

/**
 * A mountain place the Mountain page can show: a ski area from the bundled OpenSkiMap list (assets/resorts.json,
 * made by tools/make_resorts.py) or, later, a peak, pass, area or the user's own pin. [lo] and [hi] are base and top heights in metres.
 */
data class Resort(
    val name: String, val region: String, val lat: Double, val lon: Double, val lo: Int?, val hi: Int?,
    val kind: SpotKind = SpotKind.SKI_AREA,
    /** The user's own middle height (null = halfway) and names for the top, middle and bottom heights (null = the kind's defaults). */
    val mid: Int? = null, val names: List<String>? = null,
) {
    /** True only for ski areas: they may get recommendations. Everything else gets facts only. */
    val controlled: Boolean get() = kind == SpotKind.SKI_AREA

    /** Names for the top, middle and bottom heights. Paul: "Summit" for every top (a peak implies a shape). */
    val bandLabels: Triple<String, String, String>
        get() = if (names != null && names.size == 3) Triple(names[0], names[1], names[2]) else when (kind) {
            SpotKind.PIN, SpotKind.AREA -> Triple("Summit", "Mid", "Base")
            else -> Triple("Summit", "Mid", "Base")
        }

    fun hit(): PlaceHit {
        val elev = if (lo != null && hi != null) "  -  ${app.summit.core.Units.len(lo.toDouble()).toInt()} to ${app.summit.core.Units.len(hi.toDouble()).toInt()} ${app.summit.core.Units.lenUnit}" else ""
        return PlaceHit(Place(name, lat, lon), "${kind.label}, $region$elev")
    }
}

object Resorts {
    @Volatile private var cached: List<Resort>? = null

    /**
     * Ski areas (assets/resorts.json) followed by named peaks and passes (assets/spots.json, made by tools/make_spots.py).
     * Read once and kept: the peaks list is about ten thousand rows.
     */
    fun load(ctx: Context): List<Resort> = cached ?: (read(ctx, "resorts.json") + read(ctx, "spots.json") + read(ctx, "areas.json")).also { cached = it }

    private fun read(ctx: Context, file: String): List<Resort> = try {
        val arr = org.json.JSONArray(ctx.assets.open(file).bufferedReader().use { it.readText() })
        (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            Resort(
                o.getString("n"), o.getString("r"), o.getDouble("lat"), o.getDouble("lon"),
                if (o.isNull("lo")) null else o.getInt("lo"), if (o.isNull("hi")) null else o.getInt("hi"),
                when (o.optString("k")) { "peak" -> SpotKind.PEAK; "pass" -> SpotKind.PASS; "area" -> SpotKind.AREA; else -> SpotKind.SKI_AREA },
            )
        }
    } catch (e: Exception) {
        emptyList()
    }

    /** Every word typed must appear in the name. Ski areas first, then names that start with the text, then the rest. */
    fun match(all: List<Resort>, query: String, limit: Int = 6): List<Resort> {
        val words = query.lowercase().split(' ', '.').filter { it.isNotBlank() }
        if (words.isEmpty()) return emptyList()
        return all.filter { r -> val n = r.name.lowercase(); words.all { it in n || (r.kind == SpotKind.AREA && it in "sled area snowmobile") } }
            .sortedWith(compareBy({ if (it.kind == SpotKind.SKI_AREA) 0 else 1 }, { if (it.name.lowercase().startsWith(words.first())) 0 else 1 }))
            .take(limit)
    }
}

/** Full-screen search: type, pick a result, done. Back or a tap outside the list cancels. */
@Composable
fun PlaceSearchOverlay(onPick: (Place) -> Unit, onMyLocation: () -> Unit, onClose: () -> Unit) {
    var query by remember { mutableStateOf("") }
    var hits by remember { mutableStateOf<List<PlaceHit>>(emptyList()) }
    var note by remember { mutableStateOf("Type a town, city or ski resort") }
    val focus = remember { FocusRequester() }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val resorts = remember { Resorts.load(ctx) }
    // Ski areas answer instantly from the bundled list, above the online place results.
    val resortHits = remember(query) { Resorts.match(resorts, query).map { it.hit() } }

    BackHandler(onBack = onClose)
    LaunchedEffect(Unit) { focus.requestFocus() }
    LaunchedEffect(query) {
        if (query.trim().length < 2) {
            hits = emptyList(); note = "Type a town, city or ski resort"; return@LaunchedEffect
        }
        delay(350) // wait for a pause in typing; a new keystroke cancels this
        try {
            hits = PlaceSearch.search(query)
            note = if (hits.isEmpty()) "Nothing found" else ""
        } catch (e: app.summit.core.NetBusy) {
            hits = emptyList(); note = "Search is paused to go easy on the service. Try again after ${app.summit.core.WeatherGuard.retryAtText()}."
        } catch (e: Exception) {
            hits = emptyList(); note = "Can't reach the search service"
        }
    }

    Box(
        Modifier.fillMaxSize().background(Color(0xFA030A14))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClose),
    ) {
        Column(
            Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).imePadding()
                .padding(horizontal = Dim.screenPad, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                placeholder = { Text("Search place", color = Ice.Pale.copy(alpha = 0.6f)) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                shape = RoundedCornerShape(20.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Ice.White, unfocusedTextColor = Ice.White,
                    focusedBorderColor = Ice.Cyan, unfocusedBorderColor = Ice.Pale.copy(alpha = 0.4f),
                    cursorColor = Ice.Cyan,
                ),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
            Column(
                Modifier.fillMaxWidth()
                    .background(Color(0x4438BDF8), RoundedCornerShape(18.dp))
                    .clickable { onMyLocation() }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                Text("Use my location", color = Ice.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Text("Your phone's approximate position", color = Ice.Pale, fontSize = 13.sp)
            }
            if (note.isNotEmpty() && (resortHits.isEmpty() || query.trim().length < 2)) {
                Text(note, color = Ice.Pale, fontSize = 14.sp, modifier = Modifier.padding(start = 6.dp))
            }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(resortHits + hits) { h ->
                    Column(
                        Modifier.fillMaxWidth()
                            .background(Color(0x33A8D8FF), RoundedCornerShape(18.dp))
                            .clickable { onPick(h.place) }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                    ) {
                        Text(h.place.name, color = Ice.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                        if (h.detail.isNotBlank()) Text(h.detail, color = Ice.Pale, fontSize = 13.sp)
                    }
                }
            }
        }
    }
}
