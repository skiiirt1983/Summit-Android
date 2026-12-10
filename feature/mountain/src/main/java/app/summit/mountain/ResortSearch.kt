package app.summit.mountain

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.summit.core.Dim
import app.summit.core.Ice
import app.summit.core.Units
import app.summit.weather.Elevation
import app.summit.weather.Place
import app.summit.weather.Resort
import app.summit.weather.Resorts
import app.summit.weather.SharedPlace
import app.summit.weather.SpotKind
import app.summit.weather.distanceKm
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt

/** A known place this close to the spot counts as the same place. */
private const val SAME_KM = 3.0
/** How far to look for a known place to offer instead of a bare spot. */
private const val OFFER_KM = 50.0

private sealed interface Step {
    data object List : Step
    /** No known place at [spot]; [near] is the closest one within [OFFER_KM], if any. */
    data class Offer(val spot: Place, val near: Resort, val km: Double) : Step
    /** Name and heights for a new spot ([old] == null) or one of My places. */
    data class Edit(val spot: Place, val old: Resort?) : Step
}

/**
 * Pick the place the Mountain page shows: a ski area, a peak or pass from the bundled lists, one of My places, or
 * the weather location as a new spot. Every line says how far and which way the place is from the weather location.
 * Works offline except for the heights of a new spot (terrain tiles, [Elevation]).
 */
@Composable
fun ResortSearchOverlay(resorts: List<Resort>, onPick: (Resort) -> Unit, onClose: () -> Unit, onDropPin: (() -> Unit)? = null) {
    val ctx = LocalContext.current
    MyPlaces.init(ctx)
    var query by remember { mutableStateOf("") }
    var step by remember { mutableStateOf<Step>(Step.List) }
    val focus = remember { FocusRequester() }
    BackHandler { if (step == Step.List) onClose() else step = Step.List }
    val here = SharedPlace.place
    val mine = MyPlaces.list.toList()
    val shown = remember(query, mine, here) {
        val km = { r: Resort -> distanceKm(r.lat, r.lon, here.lat, here.lon) }
        // Nothing typed: ski areas and sled areas, nearest first (the peaks list is long). Typing searches peaks, passes and
        // My places too: ski areas, then sled areas and My places, then peaks and passes; within that names that start with
        // the word, then the nearest (so same-name rows sort by distance).
        if (query.isBlank()) resorts.filter { it.kind == SpotKind.SKI_AREA || it.kind == SpotKind.AREA }.sortedBy(km)
        else {
            val first = query.trim().lowercase().substringBefore(' ')
            Resorts.match(mine + resorts, query, limit = 200).sortedWith(
                compareBy<Resort>({ when (it.kind) { SpotKind.SKI_AREA -> 0; SpotKind.AREA, SpotKind.PIN -> 1; else -> 2 } }, { if (it.name.lowercase().startsWith(first)) 0 else 1 }, km),
            ).take(30)
        }
    }

    Box(
        Modifier.fillMaxSize().background(Color(0xFA030A14))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                if (step == Step.List) onClose()
            },
    ) {
        Column(
            Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).imePadding()
                .padding(horizontal = Dim.screenPad, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (val s = step) {
                Step.List -> {
                    LaunchedEffect(Unit) { focus.requestFocus() }
                    Field(query, { query = it }, "Search ski areas, sled areas, peaks and my places", Modifier.focusRequester(focus))
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (query.isBlank()) {
                            if (onDropPin != null) item { Row1("Drop a pin on the map", "Pick any spot on a satellite picture.", accent = true) { onDropPin() } }
                            item {
                                Row1("Use ${here.name} as a spot", "Your weather location. Loads the place there, or offers the nearest one.", accent = true) {
                                    val known = resolve(here, mine + resorts)
                                    if (known != null) onPick(known) else step = offerOrEdit(here, mine + resorts)
                                }
                            }
                            if (mine.isNotEmpty()) item { Heading("My places") }
                            items(mine) { r -> PlaceRow(r, here, onEdit = { step = Step.Edit(Place(r.name, r.lat, r.lon), r) }) { onPick(r) } }
                            item { Heading("Ski and sled areas") }
                        }
                        items(shown) { r ->
                            PlaceRow(r, here, onEdit = if (r.kind == SpotKind.PIN) ({ step = Step.Edit(Place(r.name, r.lat, r.lon), r) }) else null) { onPick(r) }
                        }
                    }
                }
                is Step.Offer -> OfferCard(s, onUse = { onPick(s.near) }, onAnyway = { step = Step.Edit(s.spot, null) }, onCancel = { step = Step.List })
                is Step.Edit -> EditCard(s, onSaved = { onPick(it) }, onCancel = { step = Step.List })
            }
        }
    }
}

/** A known place within [SAME_KM] of [p], nearest first. */
private fun resolve(p: Place, all: List<Resort>): Resort? =
    all.filter { distanceKm(it.lat, it.lon, p.lat, p.lon) <= SAME_KM }.minByOrNull { distanceKm(it.lat, it.lon, p.lat, p.lon) }

private fun offerOrEdit(p: Place, all: List<Resort>): Step {
    val near = all.minByOrNull { distanceKm(it.lat, it.lon, p.lat, p.lon) }
    val km = near?.let { distanceKm(it.lat, it.lon, p.lat, p.lon) }
    return if (near != null && km != null && km <= OFFER_KM) Step.Offer(p, near, km) else Step.Edit(p, null)
}

/** "19 km NE" from [from] to the place at lat/lon, in the chosen distance unit. */
fun distanceText(from: Place, lat: Double, lon: Double): String {
    val km = distanceKm(from.lat, from.lon, lat, lon)
    val d = Units.dist(km)
    val n = if (d < 10) "%.1f".format(java.util.Locale.US, d) else d.roundToInt().toString()
    if (km < 0.5) return "here"
    val dy = lat - from.lat
    val dx = (lon - from.lon) * cos(Math.toRadians(from.lat))
    val deg = (Math.toDegrees(atan2(dx, dy)) + 360) % 360
    val dir = listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")[((deg + 22.5) / 45).toInt() % 8]
    return "$n ${Units.distUnit} $dir"
}

private fun heights(r: Resort): String =
    if (r.lo != null && r.hi != null) "${Units.len(r.lo!!.toDouble()).roundToInt()} to ${Units.len(r.hi!!.toDouble()).roundToInt()} ${Units.lenUnit}" else ""

@Composable
private fun PlaceRow(r: Resort, here: Place, onEdit: (() -> Unit)?, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(Color(0x33A8D8FF), RoundedCornerShape(18.dp)).clickable(onClick = onClick)
            .padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(r.name, color = Ice.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            val where = when {
                r.kind == SpotKind.PIN -> r.kind.label
                r.region == "BC" -> "${r.kind.label}, British Columbia"
                else -> "${r.kind.label}, Alberta"
            }
            Text(listOf(where, heights(r), distanceText(here, r.lat, r.lon)).filter { it.isNotEmpty() }.joinToString("  -  "), color = Ice.Pale, fontSize = 13.sp)
        }
        if (onEdit != null) {
            Text("Edit", color = Ice.Cyan, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable(onClick = onEdit).padding(horizontal = 10.dp, vertical = 8.dp))
        }
    }
}

@Composable
private fun Row1(title: String, sub: String, accent: Boolean = false, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().background(if (accent) Color(0x4D22D3EE) else Color(0x33A8D8FF), RoundedCornerShape(18.dp))
            .clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Text(title, color = Ice.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        Text(sub, color = Ice.Pale, fontSize = 13.sp)
    }
}

@Composable
private fun Heading(text: String) =
    Text(text.uppercase(), color = Ice.Cyan, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.5.sp,
        modifier = Modifier.padding(start = 6.dp, top = 6.dp))

@Composable
internal fun Field(value: String, onChange: (String) -> Unit, hint: String, modifier: Modifier = Modifier, number: Boolean = false) =
    OutlinedTextField(
        value = value, onValueChange = onChange, singleLine = true,
        placeholder = { Text(hint, color = Ice.Pale.copy(alpha = 0.6f)) },
        keyboardOptions = KeyboardOptions(keyboardType = if (number) KeyboardType.Number else KeyboardType.Text, imeAction = ImeAction.Done),
        shape = RoundedCornerShape(20.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = Ice.White, unfocusedTextColor = Ice.White,
            focusedBorderColor = Ice.Cyan, unfocusedBorderColor = Ice.Pale.copy(alpha = 0.4f), cursorColor = Ice.Cyan,
        ),
        modifier = modifier.fillMaxWidth(),
    )

@Composable
internal fun Card(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().background(Color(0x33A8D8FF), RoundedCornerShape(22.dp))
            // Taps inside the card must not fall through to the backdrop.
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
            .padding(18.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) { content() }
}

@Composable
internal fun Button(text: String, primary: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().background(if (primary) Ice.Cyan else Color(0x33A8D8FF), RoundedCornerShape(16.dp))
            .clickable(onClick = onClick).padding(vertical = 13.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = if (primary) Color(0xFF031018) else Ice.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }
}

@Composable
private fun OfferCard(s: Step.Offer, onUse: () -> Unit, onAnyway: () -> Unit, onCancel: () -> Unit) = Card {
    Text("No mountain data at ${s.spot.name}", color = Ice.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
    val h = heights(s.near).let { if (it.isEmpty()) "" else " ($it)" }
    Text("The nearest known place is ${s.near.name}$h, ${distanceText(s.spot, s.near.lat, s.near.lon)}. Use the weather from there?",
        color = Ice.Pale, fontSize = 15.sp)
    Button("Use ${s.near.name}", primary = true, onClick = onUse)
    Button("Use my spot anyway", onClick = onAnyway)
    Button("Cancel", onClick = onCancel)
}

@Composable
private fun EditCard(s: Step.Edit, onSaved: (Resort) -> Unit, onCancel: () -> Unit) {
    val ctx = LocalContext.current
    val old = s.old
    var name by remember { mutableStateOf(old?.name ?: s.spot.name) }
    fun show(m: Int?) = m?.let { Units.len(it.toDouble()).roundToInt().toString() } ?: ""
    var base by remember { mutableStateOf(show(old?.lo)) }
    var top by remember { mutableStateOf(show(old?.hi)) }
    var note by remember { mutableStateOf(if (old == null) "Finding the heights..." else "") }
    var problem by remember { mutableStateOf<String?>(null) }
    if (old == null) LaunchedEffect(s.spot) {
        note = try {
            val h = Elevation.around(s.spot.lat, s.spot.lon)
            if (base.isEmpty()) base = show(h.base)
            if (top.isEmpty()) top = show(h.top)
            "Base is the ground height at the spot; summit is the highest ground within 6 km. Change them to where you ride."
        } catch (e: app.summit.core.NetBusy) {
            "Heights are paused to go easy on the service. Type them in, or try again after ${app.summit.core.TileGuard.retryAtText()}."
        } catch (e: Exception) {
            "Couldn't look up the heights. Type them in."
        }
    }
    Card {
        Text(if (old == null) "New spot" else "Edit ${old.name}", color = Ice.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        if (note.isNotEmpty()) Text(note, color = Ice.Pale, fontSize = 14.sp)
        Text("Name", color = Ice.White, fontSize = 14.sp)
        Field(name, { name = it }, "Name")
        Text("Base height (${Units.lenUnit})", color = Ice.White, fontSize = 14.sp)
        Field(base, { v -> base = v.filter { it.isDigit() }.take(5) }, "Where you start", number = true)
        Text("Summit height (${Units.lenUnit})", color = Ice.White, fontSize = 14.sp)
        Field(top, { v -> top = v.filter { it.isDigit() }.take(5) }, "Highest point you go", number = true)
        problem?.let { Text(it, color = Ice.Amber, fontSize = 14.sp) }
        Button("Save and show it", primary = true) {
            val toM = { v: String -> v.toIntOrNull()?.let { if (Units.feet) (it / 3.28084).roundToInt() else it } }
            val lo = toM(base); val hi = toM(top)
            problem = when {
                name.isBlank() -> "Give it a name."
                lo == null || hi == null -> "Fill in both heights."
                hi < lo + 50 -> "The summit has to be at least ${show(50)} ${Units.lenUnit} above staging."
                hi > 5000 -> "That summit is higher than any mountain here."
                else -> null
            }
            if (problem == null) {
                val r = Resort(name.trim(), "", s.spot.lat, s.spot.lon, lo, hi, SpotKind.PIN)
                MyPlaces.save(ctx, r, old)
                onSaved(r)
            }
        }
        if (old != null) Button("Remove from my places") { MyPlaces.remove(ctx, old); onCancel() }
        Button("Cancel", onClick = onCancel)
    }
}
