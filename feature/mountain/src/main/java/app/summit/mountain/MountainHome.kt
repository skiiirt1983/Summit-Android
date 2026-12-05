package app.summit.mountain

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.offset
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
import app.summit.core.AuroraState
import app.summit.core.rememberAuroraState
import app.summit.weather.Place
import app.summit.weather.Resort
import app.summit.weather.SharedPlace
import app.summit.weather.describe
import app.summit.weather.distanceKm
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.format.TextStyle as DateStyle
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

private fun cm(v: Double) = if (v < 0.5) "0" else if (v < 10) "%.1f".format(v).removeSuffix(".0") else "${v.roundToInt()}"
private fun deg(v: Double) = "${v.roundToInt()}°"

private fun compass(d: Int): String {
    val n = listOf("N", "NNE", "NE", "ENE", "E", "ESE", "SE", "SSE", "S", "SSW", "SW", "WSW", "W", "WNW", "NW", "NNW")
    return n[(((d % 360) + 360) % 360 / 22.5 + 0.5).toInt() % 16]
}

@Composable
private fun Big(text: String, size: Int = 40) =
    Text(text, color = Ice.White, fontSize = size.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)

@Composable
private fun Sub(text: String) = Text(text, color = Ice.Pale, fontSize = 13.sp, maxLines = 2)

/**
 * The Mountain page: a painted mountain with live readings at base, middle and summit, then
 * snow cards and a snow graph. Everything is the model's answer for that elevation (Open-Meteo).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MountainHome(onOpenSettings: () -> Unit = {}) {
    val ctx = LocalContext.current
    val resorts = remember { allResorts(ctx) }
    SharedPlace.init(ctx)
    ResortStore.init(ctx, resorts)
    val place = SharedPlace.place
    val pinned = ResortStore.pinned
    val resort = remember(place, pinned, resorts) { pinned ?: ResortStore.nearest(resorts, place) }
    var searching by remember { mutableStateOf(false) }
    var headsOpen by remember { mutableStateOf(false) }
    val headsP by animateFloatAsState(if (headsOpen) 1f else 0f, tween(380, easing = FastOutSlowInEasing), label = "heads")
    BackHandler(enabled = headsOpen) { headsOpen = false }
    var data by remember { mutableStateOf<Mountain?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val hz = rememberAuroraState()
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

    // Developer: step through every time of day and weather, a few seconds each.
    LaunchedEffect(DevOptions.cycling) {
        if (!DevOptions.cycling) return@LaunchedEffect
        val lights = listOf("dawn", "day", "dusk", "night")
        val skies = listOf("clear", "cloudy", "overcast", "fog", "snow", "rain")
        var i = 0
        while (true) {
            DevOptions.light = lights[(i / skies.size) % lights.size]
            DevOptions.weather = skies[i % skies.size]
            delay(3_000L)
            i++
        }
    }

    LaunchedEffect(resort, DevOptions.reloadTick) {
        val r = resort ?: return@LaunchedEffect
        while (true) {
            try {
                data = MountainRepository.load(r)
                error = null
                delay(15 * 60_000L)
            } catch (e: Exception) {
                error = e.message ?: "No connection"
                delay(30_000L)
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        AuroraBackground(hz)
        val d = data
        if (d == null) {
            Text(
                if (resort == null) "No ski area found" else error?.let { "Can't reach the weather service.\n$it\nRetrying..." } ?: "Loading the mountain...",
                color = Ice.Pale, fontSize = 16.sp,
                modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing).padding(24.dp),
            )
        } else {
            var boxOrigin by remember { mutableStateOf(Offset.Zero) }
            var heroRect by remember { mutableStateOf(Rect.Zero) }
            BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).onGloballyPositioned { boxOrigin = it.positionInWindow() }) {
                val cols = if (landscape) 3 else 2
                val headerH = if (landscape) 64.dp else 104.dp
                val cardW = (maxWidth - Dim.screenPad * 2 - Dim.gap * (cols - 1)) / cols - 1.dp
                val small = Modifier.width(cardW).aspectRatio(1f)
                val top = d.bands.first()
                Column(
                    Modifier.fillMaxSize().graphicsLayer {
                        // everything behind the Heads Up blurs out (the blur needs Android 12; older phones just dim)
                        if (Build.VERSION.SDK_INT >= 31) {
                            alpha = 1f - headsP * 0.40f
                            val r = 28f * density * headsP
                            renderEffect = if (headsP > 0.01f) BlurEffect(r, r, TileMode.Decal) else null
                        } else alpha = 1f - headsP * 0.9f
                    }.verticalScroll(rememberScrollState())
                        .padding(start = Dim.screenPad, end = Dim.screenPad, bottom = Dim.screenPad),
                ) {
                    Column(Modifier.height(headerH).clickable { searching = true }, verticalArrangement = Arrangement.Center) {
                        Text(d.resort.name, color = Ice.White, fontSize = if (landscape) 26.sp else 30.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        val range = if (d.resort.lo != null && d.resort.hi != null) "${d.resort.lo} to ${d.resort.hi} m  -  " else ""
                        Text(range + describe(d.bands[d.bands.size / 2].code), color = Ice.Pale, fontSize = 16.sp)
                        if (error != null) Text("Offline - showing the last reading", color = Ice.Amber, fontSize = 12.sp)
                    }
                    notice(d.resort, place, pinned != null, SharedPlace.following)?.let { Notice(it, onOpenSettings) }

                    // The mountain, to scale, with a reading at each height placed on its slope
                    GlassCard(hz, Modifier.fillMaxWidth().height(if (landscape) 290.dp else 400.dp).onGloballyPositioned { heroRect = Rect(it.positionInWindow(), it.size.toSize()) }, index = 0, inset = 6.dp) {
                        HeroMountain(d, animate = headsP < 0.05f, gogglesHidden = headsP > 0.01f, onGoggles = { headsOpen = true })
                    }

                    FlowRow(
                        Modifier.padding(top = Dim.gap),
                        horizontalArrangement = Arrangement.spacedBy(Dim.gap),
                        verticalArrangement = Arrangement.spacedBy(Dim.gap),
                        maxItemsInEachRow = cols,
                    ) {
                        GlassCard(hz, small, "Snow, last 24 h", 1) { Stat(cm(d.snowLast24Cm), " cm", "Fell in the past day") }
                        GlassCard(hz, small, "Snow, next 24 h", 2) { Stat(cm(d.snowNext24Cm), " cm", "Forecast") }
                        GlassCard(hz, small, "Freezing level", 3) {
                            val f = d.freezingLevelM
                            Stat(f?.toString() ?: "-", " m", freezingNote(f, d))
                        }
                        GlassCard(hz, small, if (d.bands.size > 1) "Summit wind" else "Wind", 4) {
                            Stat("${top.windKmh.roundToInt()}", " km/h", "From the ${compass(top.windDir)}")
                        }
                        GlassCard(hz, small, "Snow depth", 5) {
                            Stat(d.snowDepthCm?.let { cm(it) } ?: "-", " cm", "Model estimate")
                        }
                        GlassCard(hz, small, "Next storm", 6) {
                            val next = d.days.filter { it.date > (d.days.firstOrNull { x -> x.isToday }?.date ?: "") && it.snowCm >= 1.0 }
                                .maxByOrNull { it.snowCm }
                            if (next == null) Stat("None", "", "No real snow in the forecast")
                            else Stat(cm(next.snowCm), " cm", dayName(next.date))
                        }
                    }

                    GlassCard(hz, Modifier.padding(top = Dim.gap).fillMaxWidth().height(220.dp), "Snow, 3 days back and 7 ahead", 7) {
                        SnowGraph(d.days)
                    }
                }
                if (headsP > 0.01f) {
                    Box(Modifier.fillMaxSize().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { headsOpen = false })
                }
                if (headsP > 0.01f) {  // the panel covers exactly the mountain tile and slides in from its right edge
                    val density = LocalDensity.current
                    Box(
                        Modifier.offset { IntOffset((heroRect.left - boxOrigin.x).roundToInt(), (heroRect.top - boxOrigin.y).roundToInt()) }
                            .size(with(density) { heroRect.width.toDp() }, with(density) { heroRect.height.toDp() })
                            .clip(RoundedCornerShape(Dim.cardRadius)),
                    ) {
                        HeadsUpPanel(d.heads, d.resort.name, headsP, onClose = { headsOpen = false })
                    }
                }            }
        }
        if (searching) {
            ResortSearchOverlay(
                resorts = resorts,
                onPick = { r ->
                    ResortStore.pin(ctx, r)
                    searching = false
                },
                onClose = { searching = false },
            )
        }
    }
}

/** The tappable warning: location trouble first, then a ski area far from the place. */
private fun notice(r: Resort, place: Place, pinned: Boolean, following: Boolean): String? {
    SharedPlace.problem?.let { return it }
    // A ski area or place the user chose by hand is a decision, not a mismatch: no distance warning.
    if (pinned || !following) return null
    val km = distanceKm(r.lat, r.lon, place.lat, place.lon).roundToInt()
    if (km <= 60) return null
    return if (pinned) "Showing ${r.name}, $km km from ${place.name}."
    else "The nearest ski area to ${place.name} is $km km away."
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
        lo != null && f < lo -> "Below the base: snow all the way"
        hi != null && f > hi -> "Above the summit: rain possible"
        lo != null && hi != null -> "On the mountain, ${(f - lo) * 100 / max(1, hi - lo)}% of the way up"
        else -> "Where rain turns to snow"
    }
}

private fun dayName(date: String) =
    LocalDate.parse(date).dayOfWeek.getDisplayName(DateStyle.FULL, Locale.getDefault())

@Composable
private fun Stat(value: String, unit: String, note: String) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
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
private fun HeroMountain(d: Mountain, animate: Boolean, gogglesHidden: Boolean, onGoggles: () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize().clip(RoundedCornerShape(Dim.cardRadius - 6.dp))) {
        val density = LocalDensity.current
        val wPx = constraints.maxWidth.toFloat()
        val hPx = constraints.maxHeight.toFloat()
        val lo = d.resort.lo
        val hi = d.resort.hi
        val drop = if (lo != null && hi != null) hi - lo else 700
        val shape = remember(d.resort.name, wPx, hPx, drop) { MountainShape(d.resort.name, wPx, hPx, drop) }
        // The developer switches (Settings) can force a sky to look at.
        val light = when (DevOptions.light) { "dawn" -> SkyLight.Dawn; "day" -> SkyLight.Day; "dusk" -> SkyLight.Dusk; "night" -> SkyLight.Night; else -> d.light }
        val code = when (DevOptions.weather) { "clear" -> 0; "cloudy" -> 2; "overcast" -> 3; "fog" -> 45; "snow" -> 73; "rain" -> 63; else -> d.bands[d.bands.size / 2].code }
        val fall = if (DevOptions.fall >= 0) DevOptions.fall else d.fall
        MountainArt(shape, code, light, fall, animate)
        Goggles(Modifier.align(Alignment.TopEnd).padding(top = GoggleTop, end = GoggleEnd).graphicsLayer { alpha = if (gogglesHidden) 0f else 1f }, onGoggles)
        if (DevOptions.light != "auto" || DevOptions.weather != "auto") {
            Text("${DevOptions.light} - ${DevOptions.weather}", color = Ice.Amber, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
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
                    .width(ChipW).height(ChipH),
            ) { BandChip(b) }
        }
    }
}

@Composable
private fun BandChip(b: Band) {
    Row(
        Modifier.fillMaxSize().background(Color(0xB3061426), RoundedCornerShape(16.dp)).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(deg(b.tempC), color = Ice.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
        Column(Modifier.padding(start = 8.dp)) {
            Text(
                b.label.uppercase() + (b.elevationM?.let { "  $it m" } ?: ""),
                color = Ice.Cyan, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp, maxLines = 1,
            )
            Text("Feels ${deg(b.feelsC)}  -  ${b.windKmh.roundToInt()} km/h", color = Ice.Pale, fontSize = 11.sp, maxLines = 1)
        }
    }
}
/** Daily snowfall bars: the three days before today dimmer, today outlined, the rest of the week ahead. */
@Composable
private fun SnowGraph(days: List<SnowDay>) {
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
                val t = measurer.measure(cm(day.snowCm), TextStyle(color = Ice.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold))
                drawText(t, topLeft = Offset(x + (bw - t.size.width) / 2, top - t.size.height - 1.dp.toPx()))
            }
            val label = LocalDate.parse(day.date).dayOfWeek.getDisplayName(DateStyle.SHORT, Locale.getDefault()).take(2)
            val l = measurer.measure(label, TextStyle(color = if (day.isToday) Ice.White else Ice.Pale, fontSize = 11.sp))
            drawText(l, topLeft = Offset(x + (bw - l.size.width) / 2, size.height - l.size.height))
        }
    }
}
