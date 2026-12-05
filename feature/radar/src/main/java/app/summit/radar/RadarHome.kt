package app.summit.radar

import android.content.Context
import android.content.res.Configuration
import androidx.compose.foundation.Canvas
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

private val RANGES = listOf(100, 200, 400)
private val clock = DateTimeFormatter.ofPattern("h:mm a", Locale.US)

private fun loadRange(ctx: Context) = ctx.getSharedPreferences("summit_radar", Context.MODE_PRIVATE).getInt("range", 200)
private fun saveRange(ctx: Context, r: Int) = ctx.getSharedPreferences("summit_radar", Context.MODE_PRIVATE).edit().putInt("range", r).apply()

/**
 * The Radar page: the last hour of rain and snow and the next hour (the weather service's own extrapolation) looping over
 * shaded relief around the place, with rings for distance. [active] is true while this page is the one on screen: nothing is
 * downloaded before that.
 */
@Composable
fun RadarHome(active: Boolean, onOpenSettings: () -> Unit = {}) {
    val ctx = LocalContext.current
    val hz = rememberAuroraState()
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val place = SharedPlace.place
    var range by remember { mutableIntStateOf(loadRange(ctx)) }
    var set by remember { mutableStateOf<RadarSet?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    var idx by remember { mutableIntStateOf(0) }
    var playing by remember { mutableStateOf(true) }

    LaunchedEffect(place.lat, place.lon, range, active) {
        if (!active) return@LaunchedEffect
        while (true) {
            loading = true
            try {
                val s = RadarData.load(place.lat, place.lon, range)
                if (s == null) error = "Can't reach the radar service" else { set = s; error = null; idx = 0 }
                loading = false
                delay(if (s == null) 30_000L else 6 * 60_000L)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: "No connection"; loading = false
                delay(30_000L)
            }
        }
    }
    val cur = set
    val n = cur?.frames?.size ?: 0
    LaunchedEffect(cur, playing, active) {
        if (!playing || !active || n == 0) return@LaunchedEffect
        while (true) {
            delay(if (idx >= n - 1) 1600L else 450L)
            idx = if (idx >= n - 1) 0 else idx + 1
        }
    }
    val images = remember(cur) { cur?.frames?.map { f -> f.rain?.asImageBitmap() to f.snow?.asImageBitmap() } ?: emptyList() }
    val terrain = remember(cur) { cur?.terrain?.asImageBitmap() }

    Box(Modifier.fillMaxSize()) {
        AuroraBackground(hz)
        BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            val headerH = if (landscape) 64.dp else 104.dp
            val mapSize = if (landscape) (maxHeight - headerH - Dim.screenPad).coerceAtMost(maxWidth * 0.6f) else maxWidth - Dim.screenPad * 2
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Dim.screenPad)) {
                Column(Modifier.height(headerH), verticalArrangement = Arrangement.Center) {
                    Text("Radar", color = Ice.White, fontSize = if (landscape) 26.sp else 30.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    Text(place.name + "  -  " + Units.dist(range.toDouble()).roundToInt() + " " + Units.distUnit, color = Ice.Pale, fontSize = 16.sp, maxLines = 1)
                }
                val map: @Composable () -> Unit = {
                    GlassCard(hz, Modifier.width(mapSize).height(mapSize), index = 0, inset = 6.dp) {
                        Box(Modifier.fillMaxSize().clip(RoundedCornerShape(22.dp))) {
                            MapCanvas(terrain, images.getOrNull(idx), range)
                            val f = cur?.frames?.getOrNull(idx)
                            if (f != null) {
                                val k = ((f.time.epochSecond - cur.latest.epochSecond) / 60).toInt()
                                val rel = if (k == 0) "Now" else if (k < 0) "${-k} min ago" else "in $k min"
                                Column(Modifier.align(Alignment.TopStart).padding(12.dp).background(Color(0x99061426), RoundedCornerShape(12.dp)).padding(horizontal = 10.dp, vertical = 6.dp)) {
                                    Text(if (f.forecast) "FORECAST" else "OBSERVED", color = if (f.forecast) Ice.Amber else Ice.Cyan, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
                                    Text(f.time.atZone(ZoneId.systemDefault()).format(clock) + "  -  " + rel, color = Ice.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                            if (cur != null && cur.allBlank) {
                                Text("No rain or snow within ${Units.dist(range.toDouble()).roundToInt()} ${Units.distUnit}", color = Ice.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 14.dp).background(Color(0x99061426), RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 6.dp))
                            }
                            if (cur == null || loading) {
                                Text(if (cur == null && error != null) "$error\nRetrying..." else "Loading radar...", color = Ice.Pale, fontSize = 13.sp,
                                    modifier = Modifier.align(Alignment.TopEnd).padding(12.dp).background(Color(0x99061426), RoundedCornerShape(12.dp)).padding(horizontal = 10.dp, vertical = 6.dp))
                            }
                        }
                    }
                }
                val controls: @Composable (Modifier) -> Unit = { mod ->
                    Column(mod, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Pill(if (playing) "Pause" else "Play", on = false) { playing = !playing }
                                            RANGES.forEach { r -> Pill("${Units.dist(r.toDouble()).roundToInt()} ${Units.distUnit}", on = r == range) { range = r; saveRange(ctx, r) } }
                        }
                        Scrubber(cur?.frames?.map { it.forecast } ?: emptyList(), idx) { i -> playing = false; idx = i }
                        Text(
                            "Radar: Environment Canada and NOAA (Open Government Licence - Canada). Terrain: NASA GIBS. The next hour is the weather service's own extrapolation of the last pictures.",
                            color = Ice.Pale.copy(alpha = 0.6f), fontSize = 11.sp,
                        )
                    }
                }
                if (landscape) {
                    Row(horizontalArrangement = Arrangement.spacedBy(Dim.gap)) { map(); controls(Modifier.weight(1f)) }
                } else {
                    map(); Box(Modifier.height(Dim.gap)); controls(Modifier.fillMaxWidth()); Box(Modifier.height(Dim.screenPad + 24.dp))
                }
            }
        }
        SettingsCorner(onOpenSettings)
    }
}

@Composable
private fun MapCanvas(terrain: androidx.compose.ui.graphics.ImageBitmap?, frame: Pair<androidx.compose.ui.graphics.ImageBitmap?, androidx.compose.ui.graphics.ImageBitmap?>?, range: Int) {
    Canvas(Modifier.fillMaxSize()) {
        val s = IntSize(size.width.roundToInt(), size.height.roundToInt())
        drawRect(Color(0xFF0A1626))
        if (terrain != null) drawImage(terrain, dstSize = s, dstOffset = IntOffset.Zero)
        drawRect(Color(0x66030A14))   // darken the land so the rain stands out
        frame?.first?.let { drawImage(it, dstSize = s, dstOffset = IntOffset.Zero) }
        frame?.second?.let { drawImage(it, dstSize = s, dstOffset = IntOffset.Zero) }
        val c = Offset(size.width / 2, size.height / 2)
        val half = size.width / 2
        val ring = Color(0x88DDF2FF)
        val label = android.graphics.Paint().apply { color = 0xFFDDF2FF.toInt(); textSize = 11.sp.toPx(); isAntiAlias = true; setShadowLayer(4f, 0f, 0f, 0xFF000000.toInt()) }
        listOf(0.5f, 0.98f).forEach { f ->
            drawCircle(ring, half * f, c, style = Stroke(1.2.dp.toPx(), pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(10f, 10f))))
            val km = (range * f).let { if (f > 0.9f) range.toDouble() else it.toDouble() }
            val txt = "${Units.dist(km).roundToInt()} ${Units.distUnit}"
            drawContext.canvas.nativeCanvas.drawText(txt, c.x - label.measureText(txt) / 2, c.y - half * f + 14.dp.toPx(), label)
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
