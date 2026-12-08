package app.summit.mountain

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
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
 * The next 24 hours: where rain could fall (the freezing level against the three heights), the strongest gusts,
 * the freezing level's range and the sun. [elevations] are top first; [labels] name them (top, mid, bottom).
 *
 * [controlled] is true only for ski areas. They may get advice ("lifts could be held", a warning colour). Every other
 * place (peaks, passes, the user's own pins) gets weather facts only: no advice, no warning colour. Keep it that way.
 */
internal fun buildHeads(
    elevations: List<Int?>, answers: List<JSONObject>, idx: Int, sunrise: LocalDateTime?, sunset: LocalDateTime?,
    controlled: Boolean, labels: Triple<String, String, String>,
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
        val heights = if (controlled) listOf("at the base", "up to mid-mountain", "up to the summit")
        else listOf("at ${labels.third.lowercase()} height", "up to ${labels.second.lowercase()} height", "up to ${labels.first.lowercase()} height")
        val where = if (elevations.size == 1) "here" else heights[(reach - 1).coerceIn(0, 2)]
        lines += HeadsLine("Rain possible $where, first ${whenText(firstRain)}", 1)
    } else lines += HeadsLine(if (controlled) "No rain expected on the mountain" else "No rain in the forecast", 0)

    val gusts = answers.first().getJSONObject("hourly").optJSONArray("wind_gusts_10m")
    if (gusts != null) {
        var best = 0.0
        var bestAt = idx
        for (i in idx until minOf(end, gusts.length())) if (gusts.optDouble(i, 0.0) > best) { best = gusts.optDouble(i, 0.0); bestAt = i }
        val speed = "${app.summit.core.Units.speed(best).roundToInt()}\u00A0${app.summit.core.Units.speedUnit}"
        lines += when {
            controlled && best >= 70 -> HeadsLine("Gusts to $speed ${whenText(bestAt)}: lifts could be held", 2)
            best >= 70 -> HeadsLine("${labels.first} gusts to $speed ${whenText(bestAt)}", 0)
            else -> HeadsLine("${labels.first} gusts up to $speed", 0)
        }
    }
    if (lo <= hi) lines += HeadsLine("Freezing level ${app.summit.core.Units.len(lo).roundToInt()} ${app.summit.core.Units.lenUnit} to ${app.summit.core.Units.len(hi).roundToInt()} ${app.summit.core.Units.lenUnit}", 0)
    if (sunrise != null) lines += HeadsLine("Sunrise ${sunrise.format(clockFmt)}", 3)
    if (sunset != null) lines += HeadsLine("Sunset ${sunset.format(clockFmt)}", 3)
    return lines
}

private fun tint(kind: Int) = when (kind) {
    1 -> Color(0xFF7CC4FF)
    2 -> Color(0xFFFF9A8A)
    3 -> Color(0xFFC3CEE0)
    else -> Color.White
}

val GoggleGreen = Color(0xFF34D399)

internal val GoggleW = 84.dp
internal val GoggleTop = 14.dp
internal val GoggleEnd = 22.dp  // from the tile's right edge: the goggles sit a little inside it

/**
 * The Heads Up panel: exactly the size of the mountain tile it covers, sliding in from the tile's right edge. [progress]
 * is 0 (closed, off to the right) to 1 (open). The goggles stay where they are (top right) and close it again.
 */
@Composable
internal fun HeadsUpPanel(lines: List<HeadsLine>, resortName: String, progress: Float, onClose: () -> Unit, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier.fillMaxSize().clipToBounds()) {
        val widthPx = constraints.maxWidth
        val shape = RoundedCornerShape(26.dp)
        Column(
            Modifier.fillMaxSize()
                .offset { IntOffset(((1f - progress) * widthPx).roundToInt(), 0) }
                .background(Color(0xF2061426), shape)
                .border(1.dp, GoggleGreen.copy(alpha = 0.45f), shape)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClose)
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column(Modifier.padding(end = GoggleW + GoggleEnd + 4.dp)) {
                Text("HEADS UP", color = GoggleGreen, fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                Text(resortName, color = Ice.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 2, lineHeight = 24.sp)
                Text("Next 24 hours", color = Ice.Pale, fontSize = 13.sp)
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

@Composable
internal fun Goggles(modifier: Modifier = Modifier, onClick: () -> Unit) {
    app.summit.core.GlassButton(onClick, modifier, RoundedCornerShape(18.dp), plate = false) {
        Image(painterResource(R.drawable.ic_drawer_goggles), "Heads up", Modifier.padding(8.dp).size(GoggleW, GoggleW * (103f / 160f)))
    }
}
