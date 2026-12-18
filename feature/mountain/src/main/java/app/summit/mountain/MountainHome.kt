package app.summit.mountain

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.foundation.layout.size
import android.os.Build
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import app.summit.core.DevOptions
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.summit.core.AuroraBackground
import app.summit.core.Dim
import app.summit.core.GlassCard
import app.summit.core.Ice
import app.summit.core.UnitPill
import app.summit.core.SettingsCorner
import app.summit.core.RefreshBadge
import app.summit.core.AuroraState
import app.summit.core.rememberAuroraState
import app.summit.weather.Place
import app.summit.weather.Elevation
import app.summit.weather.Resort
import kotlinx.coroutines.launch
import app.summit.weather.SharedPlace
import app.summit.weather.describe
import app.summit.weather.distanceKm
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.format.TextStyle as DateStyle
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

private fun cm(v: Double): String {
    val x = app.summit.core.Units.snow(v)
    return if (x < (if (app.summit.core.Units.inches) 0.2 else 0.5)) "0" else if (x < 10) "%.1f".format(x).removeSuffix(".0") else "${x.roundToInt()}"
}
private fun deg(v: Double) = "${app.summit.core.Units.t(v).roundToInt()}°"

internal fun compass(d: Int): String {
    val n = listOf("N", "NNE", "NE", "ENE", "E", "ESE", "SE", "SSE", "S", "SSW", "SW", "WSW", "W", "WNW", "NW", "NNW")
    return n[(((d % 360) + 360) % 360 / 22.5 + 0.5).toInt() % 16]
}

@Composable
private fun Big(text: String, size: Int = 40) =
    Text(text, color = Ice.White, fontSize = size.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)

@Composable
private fun Sub(text: String) = Text(text, color = Ice.Pale, fontSize = 13.sp, maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center)

/**
 * The Mountain page: a painted mountain with live readings at base, middle and summit, then
 * snow cards and a snow graph. Everything is the model's answer for that elevation (Open-Meteo).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MountainHome(onMyLocation: () -> Unit = {}, onOpenSettings: () -> Unit = {}) {
    val ctx = LocalContext.current
    val resorts = remember { allResorts(ctx) }
    SharedPlace.init(ctx)
    ResortStore.init(ctx, resorts)
    val place = SharedPlace.place
    val pinned = ResortStore.pinned
    val found = remember(place, pinned, resorts) { pinned ?: ResortStore.nearest(resorts, place) }
    // Developer: show the place as another kind (peak, pin...) to check the facts-only wording.
    // Snowmobile mode: a ski area is shown as an open area, so it gets weather facts only (no lift advice).
    val sled = app.summit.core.RideMode.sled
    val resort = found?.let { if (DevOptions.spotKind >= 0) it.copy(kind = app.summit.weather.SpotKind.entries[DevOptions.spotKind]) else if (sled && it.kind == app.summit.weather.SpotKind.SKI_AREA) it.copy(kind = app.summit.weather.SpotKind.AREA) else it }
    // Lit only while the place follows the phone AND the resort shown is the one nearest to it (a resort picked by hand turns it off).
    val gpsOn = SharedPlace.following && (pinned == null || pinned.name == ResortStore.nearest(resorts, place)?.name)
    var searching by remember { mutableStateOf(false) }
    var editingHeights by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    var pickFromEditor by remember { mutableStateOf(false) }
    var editBase by remember { mutableStateOf<Resort?>(null) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var headsOpen by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf<GraphTile?>(null) }
    BackHandler(enabled = open != null) { open = null }
    androidx.compose.runtime.DisposableEffect(open != null) { app.summit.core.Chrome.hide(open != null); onDispose { app.summit.core.Chrome.hide(false) } }
    val headsP by animateFloatAsState(if (headsOpen) 1f else 0f, tween(380, easing = FastOutSlowInEasing), label = "heads")
    BackHandler(enabled = headsOpen) { headsOpen = false }
    var data by remember { mutableStateOf<Mountain?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var fails by remember { mutableStateOf(0) }
    var updatedAt by remember { mutableStateOf(0L) }
    val hz = rememberAuroraState()
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

    // Developer: run every test look one after the other, 3.5 s each: every sky, the snow strengths, the six mountain shapes.
    LaunchedEffect(DevOptions.cycling) {
        if (!DevOptions.cycling) return@LaunchedEffect
        val lights = listOf("dawn", "day", "dusk", "night")
        val skies = listOf("clear", "cloudy", "overcast", "fog", "snow", "rain")
        // each step: light, weather, snow strength (-1 auto), mountain shape (-1 auto)
        val steps = ArrayList<List<Any>>()
        for (l in lights) for (w in skies) steps += listOf(l, w, -1, -1)
        for (f in 0..2) steps += listOf("day", "snow", f, -1)
        for (k in 0..5) steps += listOf("day", "clear", -1, k)
        for (st in steps) {
            DevOptions.light = st[0] as String
            DevOptions.weather = st[1] as String
            DevOptions.fall = st[2] as Int
            DevOptions.kind = st[3] as Int
            delay(3_500L)
        }
        DevOptions.reset()
    }

    val scroll = rememberScrollState()
    var tick by remember { mutableStateOf(0) }
    val pull = app.summit.core.rememberPullRefresh { tick++ }
    LaunchedEffect(resort, DevOptions.reloadTick, tick) {
        val r = resort ?: return@LaunchedEffect
        // Saved reading for this exact place (name, kind, position): shown at once, replaced when fresh data comes.
        val key = "${r.kind}|${r.name}|${r.lat},${r.lon}|${r.lo},${r.hi}|${r.mid}"
        if (data?.resort != r) {
            app.summit.core.LastReading.load(ctx, "mountain", key)?.let { (bodies, at) ->
                runCatching { MountainRepository.build(r, bodies) }.getOrNull()?.let { data = it; updatedAt = at }
            }
        }
        // A reading younger than 10 minutes (1 minute after a pull to refresh) is not fetched again: swiping
        // between pages rebuilds this page, and that alone must never cause a request. (Developer "Reload" forces it.)
        val age = System.currentTimeMillis() - updatedAt
        val freshFor = if (tick > 0) 60_000L else 10 * 60_000L
        if (data?.resort == r && updatedAt > 0 && DevOptions.reloadTick == 0 && age < freshFor) delay(15 * 60_000L - age)
        while (true) {
            try {
                val bodies = MountainRepository.fetchAll(r)
                data = MountainRepository.build(r, bodies)
                app.summit.core.LastReading.save(ctx, "mountain", key, bodies)
                updatedAt = System.currentTimeMillis()
                error = null; fails = 0
                delay(15 * 60_000L)
            } catch (e: Exception) {
                error = e.message ?: "No connection"
                fails++
                delay(app.summit.core.WeatherGuard.retryDelay(fails))
            }
        }
    }

    val allTiles = remember(data, app.summit.core.Units.key) { data?.let { buildTiles(it) } ?: emptyList() }
    Box(Modifier.fillMaxSize()) {
        AuroraBackground(hz)
        val d = data
        if (d == null) {
            Text(
                if (resort != null && app.summit.core.WeatherGuard.busy) "The weather service is busy (too many requests).\nTrying again at ${app.summit.core.WeatherGuard.retryAtText()}."
                else if (resort != null && fails >= 2) "Can't reach the weather service.\n$error\nRetrying..." else "",
                color = Ice.Pale, fontSize = 16.sp,
                // End padding keeps the message clear of the cog and the C/F button.
                modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing).padding(start = 24.dp, top = 24.dp, bottom = 24.dp, end = 90.dp),
            )
        } else {
            BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                val cols = if (landscape) 4 else 2
                val headerH = if (landscape) 64.dp else 114.dp
                val cardW = (maxWidth - Dim.screenPad * 2 - Dim.gap * (cols - 1)) / cols - 1.dp
                val small = Modifier.width(cardW).aspectRatio(1f)
                val top = d.bands.first()
                val tiles = remember(d, app.summit.core.Units.key) { buildTiles(d) }
                Column(
                    Modifier.fillMaxSize().nestedScroll(pull.connection).verticalScroll(scroll)
                        .padding(start = Dim.screenPad, end = Dim.screenPad, bottom = Dim.screenPad),
                ) {
                    Column(Modifier.height(headerH).padding(bottom = if (landscape) 0.dp else 18.dp), verticalArrangement = if (landscape) Arrangement.Center else Arrangement.Bottom) {
                        // The name shrinks to fit on one line, clear of the GPS, snowmobile and settings buttons.
                        androidx.compose.foundation.text.BasicText(
                            d.resort.name, maxLines = 1,
                            style = androidx.compose.ui.text.TextStyle(color = Ice.White, fontWeight = FontWeight.Bold),
                            autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = 16.sp, maxFontSize = if (landscape) 26.sp else 30.sp, stepSize = 1.sp),
                            modifier = Modifier.padding(end = if (landscape) 232.dp else 172.dp, bottom = if (landscape) 0.dp else 12.dp).clickable { searching = true },
                        )
                        val range = if (d.resort.lo != null && d.resort.hi != null) "${app.summit.core.Units.len(d.resort.lo!!.toDouble()).roundToInt()} to ${app.summit.core.Units.len(d.resort.hi!!.toDouble()).roundToInt()} ${app.summit.core.Units.lenUnit}  -  " else ""
                        Text(range + describe(d.bands[d.bands.size / 2].code), color = Ice.Pale, fontSize = 16.sp, modifier = Modifier.padding(end = if (landscape) 64.dp else 76.dp))
                        if (error != null && updatedAt > 0) Text("Last updated ${app.summit.core.LastReading.timeText(updatedAt)}", color = Ice.Amber, fontSize = 12.sp)
                    }
                    notice(d.resort, place, pinned != null, SharedPlace.following)?.let { Notice(it, onOpenSettings) }

                    // The mountain, to scale, with a reading at each height placed on its slope
                    GlassCard(hz, Modifier.fillMaxWidth().height(if (landscape) 290.dp else 400.dp), index = 0, inset = 6.dp) {
                        HeroMountain(d, animate = headsP < 0.05f, headsP = headsP, onToggle = { headsOpen = !headsOpen }, onEditHeights = if (sled) ({ editingHeights = true }) else null)
                    }

                    FlowRow(
                        Modifier.padding(top = Dim.gap),
                        horizontalArrangement = Arrangement.spacedBy(Dim.gap),
                        verticalArrangement = Arrangement.spacedBy(Dim.gap),
                        maxItemsInEachRow = cols,
                    ) {
                        GlassCard(hz, small, "Snow, last 24 h", 1) { Stat(cm(d.snowLast24Cm), " ${app.summit.core.Units.snowUnit}", "Fell in the past day") }
                        GlassCard(hz, small, "Snow, next 24 h", 2) { Stat(cm(d.snowNext24Cm), " ${app.summit.core.Units.snowUnit}", "Forecast") }
                        GlassCard(hz, small, "Freezing level", 3) {
                            val f = d.freezingLevelM
                            Stat(f?.let { app.summit.core.Units.len(it.toDouble()).roundToInt().toString() } ?: "-", " ${app.summit.core.Units.lenUnit}", freezingNote(f, d))
                        }
                        val hr = d.hourly
                        GlassCard(hz, small, "Humidity", 9) { Stat(hr.now(hr.humidity)?.let { "${it.roundToInt()}" } ?: "-", " %", "Relative") }
                        GlassCard(hz, small, "Cloud cover", 11) { Stat(hr.now(hr.cloud)?.let { "${it.roundToInt()}" } ?: "-", " %", "Of the sky") }
                        GlassCard(hz, small, "Peak gust, 24 h", 12) { Stat(hr.peak(hr.gust)?.let { "${app.summit.core.Units.speed(it).roundToInt()}" } ?: "-", " ${app.summit.core.Units.speedUnit}", "At the summit") }
                        GlassCard(hz, small, "Today", 13) {
                            val td = d.days.firstOrNull { it.isToday }
                            Stat(td?.let { deg(it.hiC) } ?: "-", "", td?.let { "Low ${deg(it.loC)}" } ?: "")
                        }
                        GlassCard(hz, small, "Next storm", 6) {
                            val next = d.days.filter { it.date > (d.days.firstOrNull { x -> x.isToday }?.date ?: "") && it.snowCm >= 1.0 }
                                .maxByOrNull { it.snowCm }
                            if (next == null) Stat("None", "", "No real snow in the forecast")
                            else Stat(cm(next.snowCm), " ${app.summit.core.Units.snowUnit}", dayName(next.date))
                        }
                    }

                    FlowRow(
                        Modifier.padding(top = Dim.gap),
                        horizontalArrangement = Arrangement.spacedBy(Dim.gap),
                        verticalArrangement = Arrangement.spacedBy(Dim.gap),
                        maxItemsInEachRow = cols,
                    ) {
                        tiles.forEachIndexed { i, t ->
                            GlassCard(hz, small.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { open = t }, t.title, 20 + i) {
                                GraphBody(t, false)
                            }
                        }
                    }
                }
            }
        }
        RefreshBadge(pull)
        SettingsCorner(onOpenSettings) { scroll.value }
        UnitPill(extraEnd = if (landscape) 112.dp else 0.dp) { scroll.value }
        if (data != null && !app.summit.core.Chrome.hidden) {
            // GPS and snowmobile buttons: same size and row as the cog, lined up on the right and scrolling away with it.
            val gpsCtx = ctx
            Row(
                Modifier.align(Alignment.TopEnd).windowInsetsPadding(WindowInsets.safeDrawing)
                    .offset { androidx.compose.ui.unit.IntOffset(0, -scroll.value) }
                    .padding(top = if (landscape) 9.dp else 20.dp, end = 68.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                app.summit.core.GlassButton(
                    {
                        if (SharedPlace.locating) Unit
                        else if (gpsOn) SharedPlace.stopFollowing(gpsCtx)
                        else { ResortStore.followLocation(gpsCtx); onMyLocation() }
                    },
                    Modifier.size(44.dp), RoundedCornerShape(15.dp), lit = gpsOn || SharedPlace.locating,
                ) { app.summit.core.GpsIcon(gpsOn, searching = SharedPlace.locating) }
                // Snowmobile mode: full colour when on, faint when off; tap to switch between snowmobile and ski.
                app.summit.core.GlassButton(
                    { app.summit.core.RideMode.set(gpsCtx, if (sled) "ski" else "sled") },
                    Modifier.size(44.dp), RoundedCornerShape(15.dp), lit = sled,
                ) {
                    androidx.compose.foundation.Image(
                        androidx.compose.ui.res.painterResource(app.summit.core.R.drawable.ic_snowmobile), "Snowmobile mode",
                        Modifier.size(36.dp).graphicsLayer { alpha = if (sled) 1f else 0.4f },
                    )
                }
            }
        }
        open?.let { o ->
            val t = allTiles.firstOrNull { it.title == o.title } ?: o
            Box(
                Modifier.fillMaxSize().background(Color(0xD9030A14))
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { open = null },
                contentAlignment = Alignment.Center,
            ) {
                GlassCard(hz, Modifier.padding(16.dp).fillMaxWidth().height(if (landscape) 330.dp else 460.dp), t.title + t.unit, 0) {
                    Column(Modifier.fillMaxSize()) {
                        UnitToggle(o.title, Modifier.align(Alignment.End).padding(bottom = 6.dp))
                        Box(Modifier.weight(1f)) { GraphBody(t, true) }
                    }
                }
            }
        }
        if (editingHeights) {
            val shown = editBase ?: resort
            if (shown != null) HeightsEditor(shown, onClose = { editingHeights = false; editBase = null }, onPickMap = { editingHeights = false; pickFromEditor = true; picking = true })
        }
        if (picking) {
            val at = editBase ?: resort
            MapPicker(
                at?.lat ?: place.lat, at?.lon ?: place.lon, resorts,
                onUse = { lat, lon, spot ->
                    scope.launch {
                        // A known place keeps its own heights; a bare pin gets the ground height as its summit and the lowest ground nearby as its base.
                        editBase = spot ?: run {
                            val h = runCatching { Elevation.around(lat, lon) }.getOrNull()
                            Resort("My spot", "", lat, lon,
                                h?.let { minOf(it.low, it.base - 100).coerceAtLeast(0) }, h?.base, app.summit.weather.SpotKind.PIN)
                        }
                        picking = false
                        editingHeights = true
                    }
                },
                onClose = { picking = false; if (pickFromEditor) editingHeights = true },
            )
        }
        if (searching) {
            ResortSearchOverlay(
                resorts = resorts,
                onPick = { r ->
                    ResortStore.pin(ctx, r)
                    searching = false
                },
                onClose = { searching = false },
                onDropPin = { searching = false; pickFromEditor = false; picking = true },
            )
        }
    }
}

/** The tappable warning: location trouble first, then a ski area far from the place. */
private fun notice(r: Resort, place: Place, pinned: Boolean, following: Boolean): String? {
    SharedPlace.problem?.let { return it }
    // A ski area or place the user chose by hand is a decision, not a mismatch: no distance warning.
    if (pinned || !following || SharedPlace.locating) return null
    val raw = distanceKm(r.lat, r.lon, place.lat, place.lon)
    if (raw <= 60) return null
    val km = app.summit.core.Units.dist(raw).roundToInt()
    val u = app.summit.core.Units.distUnit
    return if (pinned) "Showing ${r.name}, $km $u from ${place.name}."
    else "The nearest ski area to ${place.name} is $km $u away."
}

@Composable
private fun Notice(text: String, onClick: () -> Unit) {
    Row(
        Modifier.padding(bottom = Dim.gap).fillMaxWidth()
            .background(Color(0x33F97316), RoundedCornerShape(16.dp))
            .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, color = Ice.White, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Text("Fix", color = Ice.Amber, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 10.dp))
    }
}

private fun freezingNote(f: Int?, d: Mountain): String {
    val lo = d.resort.lo
    val hi = d.resort.hi
    return when {
        f == null -> "Not available"
        lo != null && f < lo -> if (d.resort.controlled) "Below the base: snow all the way" else "Below ${d.resort.bandLabels.third.lowercase()} height"
        hi != null && f > hi -> if (d.resort.controlled) "Above the summit: rain possible" else "Above ${d.resort.bandLabels.first.lowercase()} height"
        lo != null && hi != null -> "On the mountain, ${(f - lo) * 100 / max(1, hi - lo)}% of the way up"
        else -> "Where rain turns to snow"
    }
}

private fun dayName(date: String) =
    LocalDate.parse(date).dayOfWeek.getDisplayName(DateStyle.FULL, Locale.getDefault())

@Composable
private fun Stat(value: String, unit: String, note: String) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.Bottom) {
            Big(value)
            if (unit.isNotEmpty()) Text(unit, color = Ice.Pale, fontSize = 16.sp, modifier = Modifier.padding(start = 3.dp, bottom = 6.dp))
        }
        Sub(note)
    }
}

private val ChipW = 198.dp
private val ChipH = 54.dp
private val ChipMargin = 10.dp

/**
 * The mountain with its three readings. Each reading sits at the row of its own elevation (the base on the foot line,
 * the summit on the peak, the middle halfway up) and a line with a dot joins it to that spot on the slope.
 */
@Composable
private fun HeroMountain(d: Mountain, animate: Boolean, headsP: Float, onToggle: () -> Unit, onEditHeights: (() -> Unit)? = null) {
    BoxWithConstraints(Modifier.fillMaxSize().clip(RoundedCornerShape(Dim.cardRadius - 6.dp))) {
        val density = LocalDensity.current
        val wPx = constraints.maxWidth.toFloat()
        val hPx = constraints.maxHeight.toFloat()
        val lo = d.resort.lo
        val hi = d.resort.hi
        val drop = if (lo != null && hi != null) hi - lo else 700
        val shape = remember(d.resort.name, wPx, hPx, drop, DevOptions.kind) { MountainShape(d.resort.name, wPx, hPx, drop, DevOptions.kind) }
        // The developer switches (Settings) can force a sky to look at.
        val light = when (DevOptions.light) { "dawn" -> SkyLight.Dawn; "day" -> SkyLight.Day; "dusk" -> SkyLight.Dusk; "night" -> SkyLight.Night; else -> d.light }
        val code = when (DevOptions.weather) { "clear" -> 0; "cloudy" -> 2; "overcast" -> 3; "fog" -> 45; "snow" -> 73; "rain" -> 63; else -> d.bands[d.bands.size / 2].code }
        val fall = if (DevOptions.fall >= 0) DevOptions.fall else d.fall
        MountainArt(shape, code, light, fall, animate)
        if (DevOptions.light != "auto" || DevOptions.weather != "auto" || DevOptions.fall >= 0 || DevOptions.kind >= 0) {
            val extra = (if (DevOptions.fall >= 0) " - snow ${listOf("light", "steady", "heavy")[DevOptions.fall.coerceIn(0, 2)]}" else "") +
                (if (DevOptions.kind >= 0) " - shape ${DevOptions.kind + 1}" else "")
            Text("${DevOptions.light} - ${DevOptions.weather}$extra", color = Ice.Amber, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.align(Alignment.BottomStart).padding(12.dp).background(Color(0x99061426), RoundedCornerShape(10.dp)).padding(horizontal = 8.dp, vertical = 3.dp))
        }

        val chipWPx = with(density) { ChipW.toPx() }
        val chipHPx = with(density) { ChipH.toPx() }
        val marginPx = with(density) { ChipMargin.toPx() }
        // the row of each reading's elevation, and where its chip sits (kept inside the picture)
        val spots = d.bands.map { b ->
            val y = if (b.elevationM != null && lo != null && hi != null) shape.yFor(b.elevationM, lo, hi) else (shape.summitY + shape.footY) / 2f
            y to y.coerceIn(chipHPx / 2 + marginPx, hPx - chipHPx / 2 - marginPx)
        }
        Canvas(Modifier.fillMaxSize()) {
            spots.forEach { (y, cy) ->
                val dotX = max(shape.flankX(y), marginPx + chipWPx + 18.dp.toPx())
                val from = Offset(marginPx + chipWPx, cy)
                drawLine(Color.White.copy(alpha = 0.55f), from, Offset(dotX, y), strokeWidth = 1.2.dp.toPx())
                drawCircle(Color(0xFF38BDF8).copy(alpha = 0.35f), 9.dp.toPx(), Offset(dotX, y))
                drawCircle(Color.White, 4.dp.toPx(), Offset(dotX, y))
            }
        }
        d.bands.forEachIndexed { i, b ->
            Box(
                Modifier.offset { IntOffset(marginPx.roundToInt(), (spots[i].second - chipHPx / 2).roundToInt()) }
                    .width(ChipW).height(ChipH)
                    .then(if (onEditHeights != null) Modifier.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onEditHeights() } else Modifier),
            ) { BandChip(b) }
        }
        // The Heads Up slides out of the tile's right edge over the mountain; only this tile changes, not the page.
        HeadsUpPanel(remember(d, app.summit.core.Units.key) { d.heads() }, d.resort.name, headsP, onClose = onToggle)
        Goggles(Modifier.align(Alignment.TopEnd).padding(top = GoggleTop - 8.dp, end = GoggleEnd - 8.dp), onToggle)
    }
}

@Composable
private fun BandChip(b: Band) {
    Row(
        Modifier.fillMaxSize().background(Color(0xB3061426), RoundedCornerShape(16.dp)).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(deg(b.tempC), color = Ice.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
        // Both lines shrink to fit, so long custom names, feet and big numbers are never cut off.
        Column(Modifier.padding(start = 8.dp).weight(1f)) {
            androidx.compose.foundation.text.BasicText(
                b.label.uppercase() + (b.elevationM?.let { "  ${app.summit.core.Units.len(it.toDouble()).roundToInt()} ${app.summit.core.Units.lenUnit}" } ?: ""),
                maxLines = 1, softWrap = false,
                style = androidx.compose.ui.text.TextStyle(color = Ice.Cyan, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp),
                autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = 6.sp, maxFontSize = 10.sp, stepSize = 0.5.sp),
            )
            androidx.compose.foundation.text.BasicText(
                "Feels ${deg(b.feelsC)}  -  ${app.summit.core.Units.speed(b.windKmh).roundToInt()} ${app.summit.core.Units.speedUnit}",
                maxLines = 1, softWrap = false,
                style = androidx.compose.ui.text.TextStyle(color = Ice.Pale),
                autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = 7.sp, maxFontSize = 11.sp, stepSize = 0.5.sp),
            )
        }
    }
}
/** Daily snowfall bars: the three days before today dimmer, today outlined, the rest of the week ahead. */
@Composable
internal fun SnowGraph(days: List<SnowDay>, big: Boolean = true) {
    val measurer = rememberTextMeasurer()
    Canvas(Modifier.fillMaxSize()) {
        if (days.isEmpty()) return@Canvas
        val labelH = 18.dp.toPx()
        val valueH = 16.dp.toPx()
        val plotH = size.height - labelH - valueH
        val n = days.size
        val gap = 6.dp.toPx()
        val bw = (size.width - gap * (n - 1)) / n
        val peak = max(5.0, days.maxOf { it.snowCm })
        days.forEachIndexed { i, day ->
            val x = i * (bw + gap)
            val bh = (plotH * (day.snowCm / peak)).toFloat().coerceAtLeast(3.dp.toPx())
            val past = !day.isToday && day.date < (days.first { it.isToday }.date)
            val top = valueH + plotH - bh
            drawRoundRect(
                Brush.verticalGradient(listOf(Ice.Cyan, Color(0xFF2563EB)), startY = top, endY = top + bh),
                Offset(x, top), Size(bw, bh), CornerRadius(6.dp.toPx()),
                alpha = if (past) 0.45f else 1f,
            )
            if (day.isToday) drawRoundRect(Ice.White, Offset(x, top), Size(bw, bh), CornerRadius(6.dp.toPx()),
                style = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx()))
            if (day.snowCm >= 0.5) {
                val t = measurer.measure(cm(day.snowCm), TextStyle(color = Ice.White, fontSize = if (big) 11.sp else 8.sp, fontWeight = FontWeight.SemiBold))
                drawText(t, topLeft = Offset(x + (bw - t.size.width) / 2, top - t.size.height - 1.dp.toPx()))
            }
            val label = LocalDate.parse(day.date).dayOfWeek.getDisplayName(DateStyle.SHORT, Locale.getDefault()).take(if (big) 3 else 1)
            val l = measurer.measure(label, TextStyle(color = if (day.isToday) Ice.White else Ice.Pale, fontSize = if (big) 11.sp else 9.sp))
            drawText(l, topLeft = Offset(x + (bw - l.size.width) / 2, size.height - l.size.height))
        }
    }
}
