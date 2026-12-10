package app.summit.mountain

import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.summit.core.Dim
import app.summit.core.Ice
import app.summit.core.NetBusy
import app.summit.core.TerrainGuard
import app.summit.core.Units
import app.summit.weather.Elevation
import app.summit.weather.Resort
import app.summit.weather.SpotKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt

private const val GIBS = "https://gibs.earthdata.nasa.gov/wms/epsg4326/best/wms.cgi"
private const val PX = 720
private val RADII = listOf(1, 3, 10, 25, 50)   // km from the middle to the edge of the picture

private class Shot(val image: ImageBitmap, val lat: Double, val lon: Double, val halfKm: Int)

private fun fetchMap(lat: Double, lon: Double, halfKm: Int, relief: Boolean): Bitmap {
    TerrainGuard.check()
    val dLat = halfKm / 111.0
    val dLon = halfKm / (111.0 * cos(Math.toRadians(lat)).coerceAtLeast(0.2))
    // Landsat true colour (30 m a pixel) shows roads, cut blocks, lakes and ridges; ASTER shaded relief shows the shape of the land.
    val layer = if (relief) "ASTER_GDEM_Greyscale_Shaded_Relief" else "Landsat_WELD_CorrectedReflectance_TrueColor_Global_Annual"
    val url = "$GIBS?SERVICE=WMS&VERSION=1.1.1&REQUEST=GetMap&LAYERS=$layer&STYLES=&SRS=EPSG:4326" +
        "&BBOX=${lon - dLon},${lat - dLat},${lon + dLon},${lat + dLat}&WIDTH=$PX&HEIGHT=$PX&FORMAT=image/jpeg"
    val conn = URL(url).openConnection() as HttpURLConnection
    conn.connectTimeout = 10_000
    conn.readTimeout = 25_000
    try {
        TerrainGuard.answered(conn.responseCode)
        if (conn.responseCode != 200) error("The map service answered ${conn.responseCode}")
        return conn.inputStream.use { BitmapFactory.decodeStream(it) } ?: error("Could not read the map picture")
    } finally {
        conn.disconnect()
    }
}

/**
 * Pick a spot on a satellite picture: drag to move, tap to drop a pin (tapping a known place snaps the pin to it), choose how
 * far the picture reaches. The ground height at the pin is shown. Downloads one picture per view (about 100 KB) through
 * [TerrainGuard] and only while open.
 */
@Composable
fun MapPicker(startLat: Double, startLon: Double, spots: List<Resort>, onUse: (lat: Double, lon: Double, spot: Resort?) -> Unit, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    var viewLat by remember { mutableDoubleStateOf(startLat) }
    var viewLon by remember { mutableDoubleStateOf(startLon) }
    var halfKm by remember { mutableIntStateOf(12) }
    var relief by remember { mutableStateOf(false) }
    var req by remember { mutableIntStateOf(0) }
    var gestureLive by remember { mutableStateOf(false) }
    var pinch by remember { mutableFloatStateOf(1f) }   // while two fingers are down: how far the picture is stretched
    var shot by remember { mutableStateOf<Shot?>(null) }
    var loading by remember { mutableStateOf(true) }
    var msg by remember { mutableStateOf<String?>(null) }
    var pin by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    var pinSpot by remember { mutableStateOf<Resort?>(null) }
    var ground by remember { mutableStateOf<String?>(null) }
    var mapPx by remember { mutableStateOf(IntSize.Zero) }

    LaunchedEffect(req, halfKm, relief) {
        val la = viewLat; val lo = viewLon
        loading = true; msg = null
        try {
            val bmp = withContext(Dispatchers.IO) { fetchMap(la, lo, halfKm, relief) }
            shot = Shot(bmp.asImageBitmap(), la, lo, halfKm)
        } catch (e: NetBusy) {
            msg = "Going easy on the map service. Try again after ${TerrainGuard.retryAtText()}."
        } catch (e: Exception) {
            msg = "Couldn't load the map: ${e.message ?: "no connection"}"
        }
        loading = false
    }
    // A beat after the last movement (all fingers up): keep the new centre and zoom, and fetch the picture for them.
    LaunchedEffect(viewLat, viewLon, pinch) {
        if (!gestureLive) return@LaunchedEffect
        kotlinx.coroutines.delay(350)
        val s = shot
        if (s != null && pinch != 1f) halfKm = (s.halfKm / pinch).roundToInt().coerceIn(1, 100)
        pinch = 1f
        gestureLive = false
        req++
    }
    LaunchedEffect(pin) {
        val p = pin ?: return@LaunchedEffect
        ground = "Looking up the ground height..."
        ground = try {
            val h = Elevation.around(p.first, p.second)
            "Ground at the pin: ${Units.len(h.base.toDouble()).roundToInt()} ${Units.lenUnit}"
        } catch (e: NetBusy) { "Ground height paused (busy). You can type it in next." } catch (e: Exception) { "Couldn't look up the ground height. You can type it in next." }
    }

    fun dLatOf(s: Shot) = s.halfKm / 111.0
    fun dLonOf(s: Shot) = s.halfKm / (111.0 * cos(Math.toRadians(s.lat)).coerceAtLeast(0.2))

    val map: @Composable (Modifier) -> Unit = { mod ->
        Canvas(
            mod.clip(RoundedCornerShape(22.dp)).background(Color(0xFF0A1626))
                .onSizeChanged { mapPx = it }
                .pointerInput(Unit) {
                    detectTapGestures { t ->
                        val s = shot ?: return@detectTapGestures
                        val w = size.width.toFloat(); val h = size.height.toFloat()
                        val lat = viewLat - (t.y - h / 2) / h * 2 * dLatOf(s)
                        val lon = viewLon + (t.x - w / 2) / w * 2 * dLonOf(s)
                        // A known place close to the tap wins: the pin snaps onto it.
                        val reach = 26.dp.toPx()
                        val hit = spots.filter { abs(it.lat - lat) < dLatOf(s) && abs(it.lon - lon) < dLonOf(s) }.minByOrNull {
                            val dx = (it.lon - lon) / (2 * dLonOf(s)) * w; val dy = (it.lat - lat) / (2 * dLatOf(s)) * h
                            dx * dx + dy * dy
                        }?.takeIf {
                            val dx = (it.lon - lon) / (2 * dLonOf(s)) * w; val dy = (it.lat - lat) / (2 * dLatOf(s)) * h
                            dx * dx + dy * dy <= reach * reach
                        }
                        pinSpot = hit
                        pin = if (hit != null) hit.lat to hit.lon else lat to lon
                    }
                }
                .pointerInput(Unit) {
                    // One finger moves the map, two fingers zoom it (the picture is stretched while they move, then fetched sharp on release).
                    detectTransformGestures { _, pan, zoom, _ ->
                        val s = shot ?: return@detectTransformGestures
                        pinch = (pinch * zoom).coerceIn(0.25f, 12f)
                        viewLon -= pan.x / size.width * 2 * dLonOf(s) / pinch
                        viewLat += pan.y / size.height * 2 * dLatOf(s) / pinch
                        gestureLive = true
                    }
                }
        ) {
            val s = shot ?: return@Canvas
            val w = size.width; val h = size.height
            val dLat = dLatOf(s); val dLon = dLonOf(s)
            val ox = ((s.lon - viewLon) / (2 * dLon) * w).roundToInt()
            val oy = ((viewLat - s.lat) / (2 * dLat) * h).roundToInt()
            withTransform({ scale(pinch, pinch, Offset(w / 2, h / 2)) }) {
            drawImage(s.image, dstOffset = IntOffset(ox, oy), dstSize = IntSize(w.roundToInt(), h.roundToInt()))
            fun px(lat: Double, lon: Double) = Offset((w / 2 + (lon - viewLon) / (2 * dLon) * w).toFloat(), (h / 2 - (lat - viewLat) / (2 * dLat) * h).toFloat())
            val label = android.graphics.Paint().apply { color = 0xFFFFFFFF.toInt(); textSize = 11.sp.toPx(); isAntiAlias = true; setShadowLayer(5f, 0f, 0f, 0xFF000000.toInt()) }
            for (r in spots) {
                if (abs(r.lat - viewLat) > dLat * 1.05 || abs(r.lon - viewLon) > dLon * 1.05) continue
                val p = px(r.lat, r.lon)
                if (p.x < 0 || p.y < 0 || p.x > w || p.y > h) continue
                val named = r.kind == SpotKind.SKI_AREA || r.kind == SpotKind.AREA || r.kind == SpotKind.PIN
                if (named) {
                    drawCircle(Color(0xFF031018), 6.dp.toPx(), p)
                    drawCircle(Ice.Cyan, 4.dp.toPx(), p)
                    drawContext.canvas.nativeCanvas.drawText(r.name, p.x + 9.dp.toPx(), p.y + 4.dp.toPx(), label)
                } else if (halfKm <= 25) {
                    drawCircle(Color.White.copy(alpha = 0.85f), 2.5.dp.toPx(), p)
                }
            }
            pin?.let { (la, lo) ->
                val p = px(la, lo)
                drawCircle(Color(0x66000000), 17.dp.toPx(), p)
                drawCircle(Color.White, 13.dp.toPx(), p, style = Stroke(2.5.dp.toPx()))
                drawCircle(Ice.Cyan, 5.dp.toPx(), p)
            }
            }
            // The middle of the screen, so a drag is easy to judge
            drawLine(Color.White.copy(alpha = 0.35f), Offset(w / 2 - 8.dp.toPx(), h / 2), Offset(w / 2 + 8.dp.toPx(), h / 2), 1.dp.toPx())
            drawLine(Color.White.copy(alpha = 0.35f), Offset(w / 2, h / 2 - 8.dp.toPx()), Offset(w / 2, h / 2 + 8.dp.toPx()), 1.dp.toPx())
        }
    }
    val controls: @Composable (Modifier) -> Unit = { mod ->
        Column(mod, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Pick a spot", color = Ice.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Text("Drag to move, pinch to zoom. Tap to drop a pin; tap a dot to use that place.", color = Ice.Pale, fontSize = 14.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                RADII.forEach { r -> MapChip("${Units.dist(r.toDouble()).roundToInt()} ${Units.distUnit}", halfKm == r) { halfKm = r } }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                MapChip("Satellite", !relief) { relief = false }
                MapChip("Relief", relief) { relief = true }
            }
            Text(
                msg ?: if (loading) "Loading the map..." else pin?.let { (pinSpot?.name?.plus(": ") ?: "") + (ground ?: "") } ?: "No pin yet.",
                color = if (msg != null) Ice.Amber else Ice.Pale, fontSize = 14.sp,
            )
            val p = pin
            Button("Use this spot", primary = p != null) { if (p != null) onUse(p.first, p.second, pinSpot) }
            Button("Cancel", onClick = onClose)
            Text("Imagery: Landsat (USGS/NASA) and ASTER GDEM (NASA/METI) through NASA GIBS.", color = Ice.Pale.copy(alpha = 0.6f), fontSize = 11.sp)
        }
    }

    Box(
        Modifier.fillMaxSize().background(Color(0xFA030A14))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
    ) {
        BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(Dim.screenPad)) {
            val mw = maxWidth; val mh = maxHeight
            if (landscape) {
                val side = mh.coerceAtMost(mw - 280.dp)
                Row(horizontalArrangement = Arrangement.spacedBy(Dim.gap)) {
                    map(Modifier.size(side))
                    controls(Modifier.weight(1f).fillMaxSize().verticalScroll(rememberScrollState()))
                }
            } else {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Dim.gap)) {
                    map(Modifier.size(mw))
                    controls(Modifier.fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun MapChip(text: String, on: Boolean, onClick: () -> Unit) {
    Text(
        text, color = if (on) Color(0xFF031018) else Ice.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false,
        modifier = Modifier.background(if (on) Ice.Cyan else Color(0x33A8D8FF), RoundedCornerShape(14.dp))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
    )
}
