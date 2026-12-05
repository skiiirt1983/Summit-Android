package app.summit.mountain

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.summit.core.Ice
import org.json.JSONObject
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

/** One line of the Heads Up. [kind]: 0 plain, 1 rain, 2 warning, 3 sun. */
data class HeadsLine(val text: String, val kind: Int)

private val hourFmt = DateTimeFormatter.ofPattern("h a", Locale.US)
private val clockFmt = DateTimeFormatter.ofPattern("h:mm a", Locale.US)

/**
 * What a skier should know about the next 24 hours: where rain could fall (the freezing level against the three heights),
 * gusts that could hold the lifts (70 km/h), the freezing level's range and the sun. [elevations] are summit first.
 */
internal fun buildHeads(
    elevations: List<Int?>, answers: List<JSONObject>, idx: Int, sunrise: LocalDateTime?, sunset: LocalDateTime?,
): List<HeadsLine> {
    val mid = answers[answers.size / 2].getJSONObject("hourly")
    val times = mid.getJSONArray("time")
    val rain = mid.optJSONArray("rain")
    val showers = mid.optJSONArray("showers")
    val fl = mid.getJSONArray("freezing_level_height")
    val end = minOf(times.length(), idx + 24)
    fun whenText(i: Int): String =
        if (i == idx) "now" else runCatching { "around " + LocalDateTime.parse(times.getString(i)).format(hourFmt) }.getOrDefault("later")

    var reach = 0
    var firstRain = -1
    var lo = Double.MAX_VALUE
    var hi = -Double.MAX_VALUE
    for (i in idx until end) {
        val f = fl.optDouble(i, Double.NaN)
        if (!f.isNaN()) { lo = minOf(lo, f); hi = maxOf(hi, f) }
        val mm = (rain?.optDouble(i, 0.0) ?: 0.0) + (showers?.optDouble(i, 0.0) ?: 0.0)
        if (mm < 0.2) continue
        // Bands are summit first: rain falls on every band lower than the freezing level.
        val n = elevations.count { e -> e == null || f.isNaN() || f > e }
        if (n == 0) continue
        if (firstRain < 0) firstRain = i
        reach = max(reach, n)
    }
    val lines = ArrayList<HeadsLine>()
    if (firstRain >= 0) {
        val where = if (elevations.size == 1) "here" else listOf("at the base", "up to mid-mountain", "up to the summit")[(reach - 1).coerceIn(0, 2)]
        lines += HeadsLine("Rain possible $where, first ${whenText(firstRain)}", 1)
    } else lines += HeadsLine("No rain expected on the mountain", 0)

    val gusts = answers.first().getJSONObject("hourly").optJSONArray("wind_gusts_10m")
    if (gusts != null) {
        var best = 0.0
        var bestAt = idx
        for (i in idx until minOf(end, gusts.length())) if (gusts.optDouble(i, 0.0) > best) { best = gusts.optDouble(i, 0.0); bestAt = i }
        lines += if (best >= 70) HeadsLine("Gusts to ${best.roundToInt()} km/h ${whenText(bestAt)}: lifts could be held", 2)
        else HeadsLine("Summit gusts up to ${best.roundToInt()} km/h", 0)
    }
    if (lo <= hi) lines += HeadsLine("Freezing level ${lo.roundToInt()} m to ${hi.roundToInt()} m", 0)
    if (sunrise != null && sunset != null) lines += HeadsLine("Sunrise ${sunrise.format(clockFmt)}  -  sunset ${sunset.format(clockFmt)}", 3)
    return lines
}

private fun tint(kind: Int) = when (kind) {
    1 -> Color(0xFF7CC4FF)
    2 -> Color(0xFFFF9A8A)
    3 -> Color(0xFFC3CEE0)
    else -> Color.White
}

val GoggleGreen = Color(0xFF34D399)

/** A pair of ski goggles with green lenses: the pull-out tab's picture. */
@Composable
private fun Goggles(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val strap = Color(0xFF0B3B33)
        // strap round the head, behind
        drawRoundRect(strap, Offset(0f, h * 0.30f), Size(w, h * 0.40f), CornerRadius(h * 0.2f))
        // the frame
        drawRoundRect(Color(0xFF0E1F2E), Offset(w * 0.10f, h * 0.08f), Size(w * 0.80f, h * 0.84f), CornerRadius(h * 0.40f))
        drawRoundRect(Color(0xFF6EE7B7), Offset(w * 0.10f, h * 0.08f), Size(w * 0.80f, h * 0.84f), CornerRadius(h * 0.40f), style = Stroke(w * 0.035f))
        // two lenses
        for (k in 0..1) {
            val x = w * (0.16f + 0.37f * k)
            val lw = w * 0.31f
            val tl = Offset(x, h * 0.18f)
            drawRoundRect(
                Brush.verticalGradient(listOf(Color(0xFF6EE7B7), Color(0xFF059669)), startY = tl.y, endY = h * 0.82f),
                tl, Size(lw, h * 0.64f), CornerRadius(h * 0.28f),
            )
            drawRoundRect(Color.White.copy(alpha = 0.55f), Offset(x + lw * 0.16f, h * 0.26f), Size(lw * 0.38f, h * 0.10f), CornerRadius(h * 0.05f))
        }
        // nose bridge
        drawRoundRect(Color(0xFF0E1F2E), Offset(w * 0.455f, h * 0.30f), Size(w * 0.09f, h * 0.40f), CornerRadius(h * 0.1f))
    }
}

/**
 * The Heads Up pull-out: green goggles on the right edge; tapping them slides the panel out. [progress] is 0 (closed, only
 * the tab shows) to 1 (open); the page behind fades to dots while it is open.
 */
@Composable
internal fun HeadsUpDrawer(
    lines: List<HeadsLine>, resortName: String, progress: Float, panelWidth: Dp, onToggle: () -> Unit, modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val panelPx = with(density) { panelWidth.toPx() }
    val tabShape = RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp)
    Row(
        modifier.offset { IntOffset(((1f - progress) * panelPx).roundToInt(), 0) },
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            Modifier.padding(top = 26.dp).size(width = 60.dp, height = 70.dp)
                .background(Color(0xF2071626), tabShape)
                .border(1.dp, GoggleGreen.copy(alpha = 0.55f), tabShape)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onToggle),
            contentAlignment = Alignment.Center,
        ) { Goggles(Modifier.size(width = 46.dp, height = 30.dp)) }

        val panelShape = RoundedCornerShape(topStart = 0.dp, bottomStart = 26.dp)
        Column(
            Modifier.width(panelWidth)
                .background(Color(0xF2061426), panelShape)
                .border(1.dp, GoggleGreen.copy(alpha = 0.40f), panelShape)
                .padding(horizontal = 20.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column {
                Text("HEADS UP", color = GoggleGreen, fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                Text(resortName, color = Ice.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                Text("The next 24 hours on the mountain", color = Ice.Pale, fontSize = 13.sp)
            }
            lines.forEach { line ->
                Row(verticalAlignment = Alignment.Top) {
                    Box(Modifier.padding(top = 7.dp, end = 12.dp).size(8.dp).background(tint(line.kind), RoundedCornerShape(4.dp)))
                    Text(line.text, color = tint(line.kind), fontSize = 16.sp, fontWeight = FontWeight.Medium, lineHeight = 22.sp)
                }
            }
        }
    }
}

/** The page's cards, seen from far away: one dot for each, while the Heads Up is open. */
@Composable
internal fun CardDots(count: Int, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val gap = size.height * 0.62f / (count - 1).coerceAtLeast(1)
        val top = size.height * 0.19f
        for (i in 0 until count) {
            val r = (if (i == 0) 6.dp else 3.5.dp).toPx()
            val c = Offset(22.dp.toPx(), top + gap * i)
            drawCircle(Brush.radialGradient(listOf(Ice.Cyan.copy(alpha = 0.45f), Color.Transparent), c, r * 3.2f), r * 3.2f, c)
            drawCircle(Ice.Pale.copy(alpha = 0.85f), r, c)
        }
    }
}
