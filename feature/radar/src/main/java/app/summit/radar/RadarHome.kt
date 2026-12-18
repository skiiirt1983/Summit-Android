package app.summit.radar

import android.content.Context
import android.content.res.Configuration
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.summit.core.AuroraBackground
import app.summit.core.Dim
import app.summit.core.GlassCard
import app.summit.core.Ice
import app.summit.core.UnitPill
import app.summit.core.RefreshBadge
import app.summit.core.SettingsCorner
import app.summit.core.Units
import app.summit.core.rememberAuroraState
import app.summit.weather.SharedPlace
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val RANGES_KM = listOf(100, 200, 400)
private val RANGES_MI = listOf(80, 161, 402)   // 50, 100 and 250 miles
private fun rangesFor(miles: Boolean) = if (miles) RANGES_MI else RANGES_KM
private fun nearestIdx(r: Int): Int = (0..2).minByOrNull { minOf(kotlin.math.abs(RANGES_KM[it] - r), kotlin.math.abs(RANGES_MI[it] - r)) } ?: 1
private val clock = DateTimeFormatter.ofPattern("h:mm a", Locale.US)

private fun loadRange(ctx: Context) = ctx.getSharedPreferences("summit_radar", Context.MODE_PRIVATE).getInt("range", 200)
private fun saveRange(ctx: Context, r: Int) = ctx.getSharedPreferences("summit_radar", Context.MODE_PRIVATE).edit().putInt("range", r).apply()
private fun loadFlag(ctx: Context, k: String) = ctx.getSharedPreferences("summit_radar", Context.MODE_PRIVATE).getBoolean(k, true)
private fun saveFlag(ctx: Context, k: String, v: Boolean) = ctx.getSharedPreferences("summit_radar", Context.MODE_PRIVATE).edit().putBoolean(k, v).apply()

/**
 * The Radar page: the last hour of rain and snow and the next hour (the weather service's own extrapolation) looping over
 * shaded relief around the place, with rings for distance and dashed (country) and dotted (province, state) borders. [active]
 * is true while this page is the one on screen: nothing is downloaded before that.
 */
@Composable
fun RadarHome(active: Boolean, onOpenSettings: () -> Unit = {}) {
    val ctx = LocalContext.current
    val hz = rememberAuroraState()
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val place = SharedPlace.place
    var range by remember { mutableIntStateOf(rangesFor(Units.miles)[nearestIdx(loadRange(ctx))]) }
    // Changing the distance unit moves to the same step in the other list (100 km <-> 50 mi, and so on).
    LaunchedEffect(Units.miles) { val r = rangesFor(Units.miles)[nearestIdx(range)]; if (r != range) { range = r; saveRange(ctx, r) } }
    var terrainOn by remember { mutableStateOf(loadFlag(ctx, "terrain")) }
    var ringsOn by remember { mutableStateOf(loadFlag(ctx, "rings")) }
    var set by remember { mutableStateOf(RadarData.recent(place.lat, place.lon, loadRange(ctx), 60 * 60_000L)) }
    var terrain by remember { mutableStateOf(RadarData.recentTerrain(place.lat, place.lon, loadRange(ctx))) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    var terrainError by remember { mutableStateOf(false) }
    var idx by remember { mutableIntStateOf(0) }
    var playing by remember { mutableStateOf(true) }
    var expanded by remember { mutableStateOf(false) }
    val pageScroll = rememberScrollState()
    androidx.activity.compose.BackHandler(enabled = expanded) { expanded = false }
    androidx.compose.runtime.DisposableEffect(expanded) { app.summit.core.Chrome.hide(expanded); onDispose { app.summit.core.Chrome.hide(false) } }
    val borders = remember { Borders.load(ctx) }
    // Pulling the page down asks for everything again at once (a saved loop is not reused, the retry wait is skipped).
    var tick by remember { mutableIntStateOf(0) }
    val pull = app.summit.core.rememberPullRefresh { tick++ }

    LaunchedEffect(place.lat, place.lon, range, active, tick) {
        if (!active) return@LaunchedEffect
        var fails = 0
        // A loop fetched less than 6 minutes ago (before swiping away and back) is reused, not fetched again.
        if (tick == 0) RadarData.recent(place.lat, place.lon, range, 6 * 60_000L)?.let { set = it; error = null; delay(6 * 60_000L - RadarData.ageMs()) }
        while (true) {
            loading = true
            try {
                val s = RadarData.load(place.lat, place.lon, range)
                if (s == null) { error = "Can't reach the radar service"; fails++ } else { set = s; error = null; idx = 0; fails = 0 }
                loading = false
                // A loop with missing pictures is tried again sooner than a complete one.
                delay(if (s == null) app.summit.core.RadarGuard.retryDelay(fails) else if (s.failedCount > 0) 90_000L else 6 * 60_000L)
            } catch (e: CancellationException) {
                throw e
            } catch (e: app.summit.core.NetBusy) {
                fails++; loading = false
                error = "The radar service is busy. Trying again at ${app.summit.core.RadarGuard.retryAtText()}"
                delay(app.summit.core.RadarGuard.retryDelay(fails))
            } catch (e: Exception) {
                fails++
                error = e.message ?: "No connection"; loading = false
                delay(app.summit.core.RadarGuard.retryDelay(fails))
            }
        }
    }
    // The terrain picture is fetched only while it is switched on, once per place and range.
    LaunchedEffect(place.lat, place.lon, range, terrainOn, active, tick) {
        if (!active || !terrainOn) return@LaunchedEffect
        val t = terrain
        if (t != null && t.lat == place.lat && t.lon == place.lon && t.rangeKm == range) return@LaunchedEffect
        if (tick == 0) RadarData.recentTerrain(place.lat, place.lon, range)?.let { terrain = it; return@LaunchedEffect }
        terrainError = false
        terrain = try { RadarData.loadTerrain(place.lat, place.lon, range).also { if (it == null) terrainError = true } }
            catch (e: CancellationException) { throw e } catch (e: Exception) { terrainError = true; null }
    }
    val cur = set
    val legendSnow = cur?.mostlySnow == true
    val n = cur?.frames?.size ?: 0
    LaunchedEffect(cur, playing, active) {
        if (!playing || !active || n == 0) return@LaunchedEffect
        while (true) {
            delay(if (idx >= n - 1) 1600L else 450L)
            idx = if (idx >= n - 1) 0 else idx + 1
        }
    }
    val images = remember(cur) { cur?.frames?.map { f -> f.rain?.asImageBitmap() to f.snow?.asImageBitmap() } ?: emptyList() }
    val terrainImage = remember(terrain) { terrain?.bitmap?.asImageBitmap() }
    // Borders and terrain only need the place and the range, so they show while the rain and snow are still loading.
    val mapLat = cur?.lat ?: place.lat; val mapLon = cur?.lon ?: place.lon; val mapRange = cur?.rangeKm ?: range
    val fitted = remember(mapLat, mapLon, mapRange) {
        val box = RadarData.box(mapLat, mapLon, mapRange)
        Borders.fit(borders.international, box) to Borders.fit(borders.provincial, box)
    }
    val showTerrain = terrainOn && terrain != null && terrain!!.lat == mapLat && terrain!!.lon == mapLon && terrain!!.rangeKm == mapRange

    Box(Modifier.fillMaxSize()) {
        AuroraBackground(hz)
        BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            val headerH = if (landscape) 64.dp else 114.dp
            // The map is as big as the screen allows: the full height in landscape, the full width in portrait.
            val mapSize = if (landscape) (maxHeight - 12.dp).coerceAtMost(maxWidth - 240.dp) else maxWidth - Dim.screenPad * 2
            val title: @Composable (Modifier) -> Unit = { mod ->
                Column(mod, verticalArrangement = Arrangement.Center) {
                    Text("Radar", color = Ice.White, fontSize = if (landscape) 26.sp else 30.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    Text(place.name + "  -  " + Units.dist(range.toDouble()).roundToInt() + " " + Units.distUnit, color = Ice.Pale, fontSize = 16.sp, maxLines = 1)
                }
            }
            val map: @Composable () -> Unit = {
                GlassCard(
                    hz, Modifier.width(mapSize).height(mapSize).clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { expanded = true },
                    index = 0, inset = 6.dp,
                ) {
                    Box(Modifier.fillMaxSize().clip(RoundedCornerShape(22.dp))) {
                        MapCanvas(if (showTerrain) terrainImage else null, images.getOrNull(idx), cur?.rangeKm ?: range, ringsOn, fitted)
                    }
                }
            }
            val controls: @Composable (Modifier) -> Unit = { mod ->
                Column(mod, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Pill(if (playing) "Pause" else "Play", on = false) { playing = !playing }
                        rangesFor(Units.miles).forEach { r -> Pill("${Units.dist(r.toDouble()).roundToInt()} ${Units.distUnit}", on = r == range) { range = r; saveRange(ctx, r) } }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Pill("Terrain", on = terrainOn) { terrainOn = !terrainOn; saveFlag(ctx, "terrain", terrainOn) }
                        Pill("Rings", on = ringsOn) { ringsOn = !ringsOn; saveFlag(ctx, "rings", ringsOn) }
                    }
                    // What the picture shows, kept off the map so the map stays for the radar
                    val f = cur?.frames?.getOrNull(idx)
                    Column {
                        if (f != null && cur != null) {
                            val k = ((f.time.epochSecond - cur.latest.epochSecond) / 60).toInt()
                            val rel = if (k == 0) "Now" else if (k < 0) "${-k} min ago" else "in $k min"
                            Text(if (f.forecast) "FORECAST" else "OBSERVED", color = if (f.forecast) Ice.Amber else Ice.Cyan, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
                            Text(f.time.atZone(ZoneId.systemDefault()).format(clock) + "  -  " + rel, color = Ice.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        }
                        val status = when {
                            cur == null && error != null -> "$error - retrying..."
                            cur == null || loading -> "Loading radar..."
                            cur != null && error != null -> "Could not refresh ($error) - showing the last pictures"
                            cur.failedCount > 0 -> "${cur.failedCount} of ${cur.frames.size} pictures could not be loaded - trying again soon"
                            terrainOn && terrainError -> "The terrain picture could not be loaded"
                            cur.allBlank -> "No rain or snow within ${Units.dist(cur.rangeKm.toDouble()).roundToInt()} ${Units.distUnit}"
                            else -> null
                        }
                        if (status != null) Text(status, color = Ice.Pale, fontSize = 13.sp)
                    }
                    Scrubber(cur?.frames?.map { it.forecast } ?: emptyList(), idx) { i -> playing = false; idx = i }
                    RadarLegend(legendSnow)
                    Text(
                        "The next hour is the weather service's own extrapolation of the last pictures.",
                        color = Ice.Pale.copy(alpha = 0.6f), fontSize = 11.sp,
                    )
                }
            }
            if (landscape) {
                Row(Modifier.fillMaxSize().padding(horizontal = Dim.screenPad, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(Dim.gap)) {
                    map()
                    Column(Modifier.weight(1f).fillMaxSize().nestedScroll(pull.connection).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Dim.gap)) {
                        title(Modifier.padding(end = 130.dp))
                        controls(Modifier.fillMaxWidth())
                    }
                }
            } else {
                Column(Modifier.fillMaxSize().nestedScroll(pull.connection).verticalScroll(pageScroll).padding(horizontal = Dim.screenPad)) {
                    title(Modifier.height(headerH))
                    map(); Box(Modifier.height(Dim.gap)); controls(Modifier.fillMaxWidth()); Box(Modifier.height(Dim.screenPad + 24.dp))
                }
            }
        }
        RefreshBadge(pull)
        SettingsCorner(onOpenSettings) { pageScroll.value }
        UnitPill(if (legendSnow) Units.snowUnit else if (Units.inches) "in" else "mm") { pageScroll.value }
        if (expanded) {
            // Tap the map: it fills the window, like the opened graphs. Tap again (or Back) to return.
            Box(
                Modifier.fillMaxSize().background(Color(0xFF030A14)).windowInsetsPadding(WindowInsets.safeDrawing)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { expanded = false },
                contentAlignment = Alignment.Center,
            ) {
                BoxWithConstraints(Modifier.fillMaxSize().padding(8.dp), contentAlignment = Alignment.Center) {
                    val side = minOf(maxWidth, maxHeight)
                    GlassCard(hz, Modifier.size(side), index = 0, inset = 6.dp) {
                        Box(Modifier.fillMaxSize().clip(RoundedCornerShape(22.dp))) {
                            MapCanvas(if (showTerrain) terrainImage else null, images.getOrNull(idx), cur?.rangeKm ?: range, ringsOn, fitted)
                            val f = cur?.frames?.getOrNull(idx)
                            if (f != null && cur != null) {
                                val k = ((f.time.epochSecond - cur.latest.epochSecond) / 60).toInt()
                                val rel = if (k == 0) "Now" else if (k < 0) "${-k} min ago" else "in $k min"
                                Text(
                                    (if (f.forecast) "Forecast " else "") + f.time.atZone(ZoneId.systemDefault()).format(clock) + "  -  " + rel,
                                    color = if (f.forecast) Ice.Amber else Ice.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.align(Alignment.BottomStart).padding(10.dp).background(Color(0x99061426), RoundedCornerShape(10.dp)).padding(horizontal = 8.dp, vertical = 4.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MapCanvas(
    terrain: androidx.compose.ui.graphics.ImageBitmap?,
    frame: Pair<androidx.compose.ui.graphics.ImageBitmap?, androidx.compose.ui.graphics.ImageBitmap?>?,
    range: Int, rings: Boolean, borders: Pair<List<FloatArray>, List<FloatArray>>?,
) {
    Canvas(Modifier.fillMaxSize()) {
        val s = IntSize(size.width.roundToInt(), size.height.roundToInt())
        drawRect(Color(0xFF0A1626))
        if (terrain != null) {
            drawImage(terrain, dstSize = s, dstOffset = IntOffset.Zero)
            drawRect(Color(0x66030A14))   // darken the land so the rain stands out
        }
        frame?.first?.let { drawImage(it, dstSize = s, dstOffset = IntOffset.Zero) }
        frame?.second?.let { drawImage(it, dstSize = s, dstOffset = IntOffset.Zero) }
        if (borders != null) {
            fun draw(lines: List<FloatArray>, color: Color, width: Float, effect: androidx.compose.ui.graphics.PathEffect, cap: androidx.compose.ui.graphics.StrokeCap) {
                val p = androidx.compose.ui.graphics.Path()
                for (l in lines) {
                    p.moveTo(l[0] * size.width, l[1] * size.height)
                    for (i in 2 until l.size step 2) p.lineTo(l[i] * size.width, l[i + 1] * size.height)
                }
                drawPath(p, color, style = Stroke(width, cap = cap, pathEffect = effect))
            }
            val w = 1.6.dp.toPx()
            // Provinces and states: dotted. Countries: dashed.
            draw(borders.second, Color(0xCCFFFFFF), w, androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(0.1f, w * 2.6f)), androidx.compose.ui.graphics.StrokeCap.Round)
            draw(borders.first, Color(0xF2FFFFFF), w * 1.15f, androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(w * 6f, w * 3.5f)), androidx.compose.ui.graphics.StrokeCap.Butt)
        }
        val c = Offset(size.width / 2, size.height / 2)
        val half = size.width / 2
        if (rings) {
            val ring = Color(0x88DDF2FF)
            val label = android.graphics.Paint().apply { color = 0xFFDDF2FF.toInt(); textSize = 11.sp.toPx(); isAntiAlias = true; setShadowLayer(4f, 0f, 0f, 0xFF000000.toInt()) }
            listOf(0.5f, 0.98f).forEach { f ->
                drawCircle(ring, half * f, c, style = Stroke(1.2.dp.toPx(), pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(4f, 14f)), cap = androidx.compose.ui.graphics.StrokeCap.Round))
                val km = if (f > 0.9f) range.toDouble() else range * f.toDouble()
                val txt = "${Units.dist(km).roundToInt()} ${Units.distUnit}"
                drawContext.canvas.nativeCanvas.drawText(txt, c.x - label.measureText(txt) / 2, c.y - half * f + 14.dp.toPx(), label)
            }
        }
        drawCircle(Color(0xFF031018), 7.dp.toPx(), c)
        drawCircle(Ice.Cyan, 5.dp.toPx(), c)
        drawCircle(Color.White, 2.dp.toPx(), c)
    }
}
@Composable
private fun Pill(text: String, on: Boolean, onClick: () -> Unit) {
    Text(
        text, color = if (on) Color(0xFF031018) else Ice.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false,
        modifier = Modifier.background(if (on) Ice.Cyan else Color(0x33A8D8FF), RoundedCornerShape(14.dp))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
    )
}

/** One segment per picture: tap one to stop the loop on it. The forecast ones are amber. */
@Composable
private fun Scrubber(forecast: List<Boolean>, idx: Int, onPick: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        forecast.forEachIndexed { i, fc ->
            val base = if (fc) Ice.Amber else Ice.Cyan
            Box(
                Modifier.weight(1f).height(26.dp)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onPick(i) },
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.fillMaxWidth().height(if (i == idx) 12.dp else 6.dp).background(base.copy(alpha = if (i == idx) 1f else if (abs(i - idx) < 1) 0.8f else 0.4f), RoundedCornerShape(6.dp)))
            }
        }
    }
}

private val LEGEND = listOf(
    0xFF55AAFF, 0xFF00E8C0, 0xFF00E040, 0xFF00C000, 0xFF008000, 0xFF006000, 0xFFFFFF00,
    0xFFFFB000, 0xFFFF8000, 0xFFFF0000, 0xFFFF0090, 0xFFA000C0, 0xFF600090, 0xFF300060,
).map { Color(it) }
private val RAIN_TICKS = listOf(0.1 to 0f, 2.0 to 2f, 8.0 to 4f, 16.0 to 6f, 32.0 to 8f, 64.0 to 10f, 200.0 to 13f)   // mm/h at colour position
private val SNOW_TICKS = listOf(0.1 to 0f, 0.5 to 2f, 1.0 to 4f, 2.0 to 6f, 4.0 to 8f, 7.5 to 10f, 20.0 to 13f)       // cm/h

/** What the colours mean: the weather service's own scale, one bar that switches between rain (mm/h) and snow (cm/h). */
@Composable
private fun RadarLegend(snow: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(if (snow) "Snow" else "Rain", color = Ice.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Text(if (snow) "per hour (${Units.snowUnit})" else "per hour (${if (Units.inches) "in" else "mm"})", color = Ice.Pale, fontSize = 13.sp)
        }
        if (snow) LegendBar(SNOW_TICKS) { Units.snow(it) } else LegendBar(RAIN_TICKS) { Units.rain(it) }
    }
}

@Composable
private fun LegendBar(ticks: List<Pair<Double, Float>>, conv: (Double) -> Double) {
    Canvas(Modifier.fillMaxWidth().height(34.dp)) {
        val barH = 10.dp.toPx()
        drawRoundRect(Brush.horizontalGradient(LEGEND), size = androidx.compose.ui.geometry.Size(size.width, barH), cornerRadius = androidx.compose.ui.geometry.CornerRadius(5.dp.toPx()))
        val paint = android.graphics.Paint().apply { color = 0xFFDDF2FF.toInt(); textSize = 11.sp.toPx(); isAntiAlias = true }
        ticks.forEach { (v, pos) ->
            val x = size.width * pos / (LEGEND.size - 1)
            val c = conv(v)
            val txt = if (c < 0.01) "<0.01" else if (c >= 10) c.roundToInt().toString() else if (c >= 1) "%.1f".format(c).removeSuffix(".0") else "%.2f".format(c).removeSuffix("0")
            val w = paint.measureText(txt)
            drawContext.canvas.nativeCanvas.drawText(txt, (x - w / 2).coerceIn(0f, size.width - w), barH + 16.dp.toPx(), paint)
        }
    }
}
