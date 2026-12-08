package app.summit.mountain

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.summit.core.Ice
import app.summit.core.Units
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.TextStyle as DateStyle
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private val Warm = Color(0xFFFFB454)
private val Rose = Color(0xFFFF8A8A)
private val Mint = Color(0xFF5EE6B0)
private val Violet = Color(0xFFB69CFF)
private val Sky = Color(0xFF7CC4FF)

/** One line (or the bars) of a chart. Missing hours are null. */
internal class Line(val name: String, val color: Color, val values: List<Double?>)

/** A reference level drawn as a dashed line (a ski area's heights, the 70 km/h lift limit). */
internal class Ref(val value: Double, val color: Color)

/** One tile of the graphs section. [content] draws the chart; `big` is true in the opened view. */
internal class GraphTile(val title: String, val legend: List<Pair<String, Color>>, val unit: String = "", val content: @Composable (Boolean) -> Unit)

@Composable
internal fun GraphBody(t: GraphTile, big: Boolean) {
    Column(Modifier.fillMaxSize()) {
        if (t.legend.isNotEmpty() && !big) {
            // Small tiles: one line that shrinks its text to fit, so long names ("Staging") are never cut off.
            val text = androidx.compose.ui.text.buildAnnotatedString {
                t.legend.forEachIndexed { i, (name, c) ->
                    if (i > 0) append("   ")
                    pushStyle(androidx.compose.ui.text.SpanStyle(color = c)); append("● "); pop()
                    append(name)
                }
            }
            androidx.compose.foundation.text.BasicText(
                text, Modifier.fillMaxWidth(), style = androidx.compose.ui.text.TextStyle(color = Ice.Pale, fontSize = 10.sp), maxLines = 1,
                autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = 7.sp, maxFontSize = 10.sp, stepSize = 0.5.sp),
            )
        } else if (t.legend.isNotEmpty()) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(if (big) 14.dp else 8.dp)) {
                t.legend.forEach { (name, c) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(if (big) 10.dp else 7.dp).background(c, CircleShape))
                        Spacer(Modifier.width(4.dp))
                        Text(name, color = Ice.Pale, fontSize = if (big) 13.sp else 10.sp, maxLines = 1)
                    }
                }
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) { t.content(big) }
    }
}

/**
 * A time chart over the hours in [times]: lines or (with [bars]) bars, a faint shade over the past, a marker at now,
 * a gridline and weekday letter at each midnight, dashed [refs]. [range] fixes the vertical scale (percentages).
 */
@Composable
internal fun LineChart(
    times: List<LocalDateTime>, nowIdx: Int, lines: List<Line>, big: Boolean,
    bars: Boolean = false, fill: Boolean = false, zeroBase: Boolean = false,
    refs: List<Ref> = emptyList(), range: Pair<Double, Double>? = null, decimals: Int = -1,
    suffix: String = "", nowLabelSmall: Boolean = false,
) {
    val measurer = rememberTextMeasurer()
    Canvas(Modifier.fillMaxSize()) {
        val fs = if (big) 12.sp else 9.sp
        val label = TextStyle(color = Ice.Pale, fontSize = fs)
        val vals = lines.flatMap { it.values }.filterNotNull()
        if (vals.isEmpty() || times.size < 2) {
            val t = measurer.measure("No data", TextStyle(color = Ice.Pale, fontSize = fs))
            drawText(t, topLeft = Offset((size.width - t.size.width) / 2, (size.height - t.size.height) / 2))
            return@Canvas
        }
        var lo = vals.min()
        var hi = vals.max()
        refs.forEach { lo = min(lo, it.value); hi = max(hi, it.value) }
        if (zeroBase) lo = min(lo, 0.0)
        if (range != null) { lo = range.first; hi = range.second }
        if (hi - lo < 1e-6) hi = lo + 1
        val pad = (hi - lo) * 0.08
        if (range == null) { if (!zeroBase) lo -= pad; hi += pad }
        val dec = if (decimals >= 0) decimals else if (hi - lo < 6) 1 else 0
        fun fmt(v: Double) = if (dec == 0) "${v.roundToInt()}" else "%.${dec}f".format(v)

        val hiT = measurer.measure(fmt(hi), label)
        val loT = measurer.measure(fmt(lo), label)
        val left = max(hiT.size.width, loT.size.width) + 4.dp.toPx()
        val bottom = hiT.size.height + 3.dp.toPx()
        val x0 = left
        val x1 = size.width - 2.dp.toPx()
        val y0 = hiT.size.height / 2f
        val y1 = size.height - bottom
        val n = times.size
        fun xOf(i: Int) = x0 + (x1 - x0) * i / (n - 1)
        fun yOf(v: Double) = (y1 - (y1 - y0) * ((v - lo) / (hi - lo))).toFloat()

        // The past is a little darker
        val nowX = xOf(nowIdx.coerceIn(0, n - 1))
        drawRect(Color.Black.copy(alpha = 0.16f), Offset(x0, y0), Size(nowX - x0, y1 - y0))
        // Gridlines with the scale on the left
        for (k in 0..2) {
            val v = lo + (hi - lo) * k / 2.0
            val y = yOf(v)
            drawLine(Color.White.copy(alpha = 0.12f), Offset(x0, y), Offset(x1, y), 1f)
            val t = measurer.measure(fmt(v), label)
            drawText(t, topLeft = Offset(left - 4.dp.toPx() - t.size.width, (y - t.size.height / 2f).coerceIn(0f, size.height - bottom - t.size.height / 2f)))
        }
        // Midnights
        for (i in 1 until n) if (times[i].hour == 0) {
            val x = xOf(i)
            drawLine(Color.White.copy(alpha = 0.12f), Offset(x, y0), Offset(x, y1), 1f)
            val dn = times[i].dayOfWeek.getDisplayName(DateStyle.SHORT, Locale.getDefault()).take(if (big) 3 else 2)
            val t = measurer.measure(dn, label)
            drawText(t, topLeft = Offset((x - t.size.width / 2f).coerceIn(0f, size.width - t.size.width), size.height - t.size.height))
        }
        drawLine(Color.White.copy(alpha = 0.55f), Offset(nowX, y0), Offset(nowX, y1), 1.5.dp.toPx())
        // Reference levels
        refs.forEach {
            val y = yOf(it.value)
            drawLine(it.color.copy(alpha = 0.8f), Offset(x0, y), Offset(x1, y), 1.2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)))
        }
        // The data
        lines.forEachIndexed { li, line ->
            if (bars && li == 0) {
                val bw = (x1 - x0) / (n - 1) * 0.72f
                line.values.forEachIndexed { i, v ->
                    if (v == null || v <= 0.0) return@forEachIndexed
                    val top = yOf(v)
                    drawRoundRect(
                        Brush.verticalGradient(listOf(Ice.Cyan, Color(0xFF2563EB)), startY = top, endY = y1),
                        Offset(xOf(i) - bw / 2, top), Size(bw, max(y1 - top, 2f)), CornerRadius(min(bw / 2, 3.dp.toPx())),
                    )
                }
                return@forEachIndexed
            }
            // Contiguous runs, so a missing hour leaves a gap
            var run = ArrayList<Int>()
            val runs = ArrayList<List<Int>>()
            line.values.forEachIndexed { i, v -> if (v != null) run.add(i) else { if (run.isNotEmpty()) runs.add(run); run = ArrayList() } }
            if (run.isNotEmpty()) runs.add(run)
            runs.forEach { r ->
                val p = Path()
                r.forEachIndexed { k, i -> val y = yOf(line.values[i]!!); if (k == 0) p.moveTo(xOf(i), y) else p.lineTo(xOf(i), y) }
                if (fill && li == 0 && r.size > 1) {
                    val f = Path().apply { addPath(p); lineTo(xOf(r.last()), y1); lineTo(xOf(r.first()), y1); close() }
                    drawPath(f, Brush.verticalGradient(listOf(line.color.copy(alpha = 0.35f), Color.Transparent), startY = y0, endY = y1))
                }
                drawPath(p, line.color, style = Stroke(if (big) 2.6.dp.toPx() else 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
        // The value now: a ringed dot on each line where the "now" line crosses it, with the number beside it
        if (!bars) {
            val pts = lines.mapNotNull { l -> l.values.getOrNull(nowIdx)?.let { v -> Triple(yOf(v), l.color, fmt(v)) } }.sortedBy { it.first }
            val r = if (big) 5.dp.toPx() else 3.5.dp.toPx()
            pts.forEach { (y, c, _) ->
                drawCircle(c, r * 0.6f, Offset(nowX, y))
                drawCircle(Color.White, r, Offset(nowX, y), style = Stroke(if (big) 2.dp.toPx() else 1.5.dp.toPx()))
            }
            if (big || nowLabelSmall) {
                val ts = TextStyle(color = Color.White, fontSize = if (big) 13.sp else 10.sp, fontWeight = FontWeight.Bold)
                var lastBottom = -1e9f
                pts.forEach { (y, c, txt) ->
                    val m = measurer.measure(txt + if (big) suffix else "", ts)
                    var ty = y - m.size.height / 2f
                    if (ty < lastBottom + 2f) ty = lastBottom + 2f
                    ty = ty.coerceIn(0f, size.height - m.size.height)
                    lastBottom = ty + m.size.height
                    val tx = (nowX + r + 6.dp.toPx()).coerceAtMost(size.width - m.size.width - 4.dp.toPx())
                    val bw = m.size.width + 6.dp.toPx()
                    val bh = m.size.height + 2.dp.toPx()
                    drawRoundRect(Color(0xE6061426), Offset(tx - 3.dp.toPx(), ty - 1.dp.toPx()), Size(bw, bh), CornerRadius(4.dp.toPx()))
                    drawRoundRect(c, Offset(tx - 3.dp.toPx(), ty - 1.dp.toPx()), Size(bw, bh), CornerRadius(4.dp.toPx()), style = Stroke(1.dp.toPx()))
                    drawText(m, topLeft = Offset(tx, ty))
                }
            }
        }
    }
}

/** Each day's low to high as a capsule; values written on the capsules only in the opened view. */
@Composable
internal fun DayRangeChart(days: List<SnowDay>, big: Boolean) {
    val measurer = rememberTextMeasurer()
    Canvas(Modifier.fillMaxSize()) {
        if (days.isEmpty()) return@Canvas
        val fs = if (big) 12.sp else 9.sp
        val labelH = measurer.measure("Mo", TextStyle(fontSize = fs)).size.height.toFloat()
        val valueH = if (big) labelH else 2.dp.toPx()
        val plotTop = valueH
        val plotH = size.height - labelH - valueH * 2
        val lo = days.minOf { it.loC }
        val hi = days.maxOf { it.hiC }
        val span = max(1.0, hi - lo)
        val n = days.size
        val gap = if (big) 8.dp.toPx() else 4.dp.toPx()
        val bw = (size.width - gap * (n - 1)) / n
        fun yOf(v: Double) = plotTop + valueH + (plotH * (1 - (v - lo) / span)).toFloat()
        val today = days.firstOrNull { it.isToday }?.date ?: ""
        days.forEachIndexed { i, d ->
            val x = i * (bw + gap)
            val yTop = yOf(d.hiC)
            val yBot = max(yOf(d.loC), yTop + 6.dp.toPx())
            val past = d.date < today
            drawRoundRect(
                Brush.verticalGradient(listOf(Warm, Sky), startY = yTop, endY = yBot),
                Offset(x, yTop), Size(bw, yBot - yTop), CornerRadius(bw / 2), alpha = if (past) 0.45f else 1f,
            )
            if (big) {
                val th = measurer.measure("${d.hiC.roundToInt()}", TextStyle(color = Ice.White, fontSize = fs))
                drawText(th, topLeft = Offset(x + (bw - th.size.width) / 2, yTop - th.size.height - 1.dp.toPx()))
                val tl = measurer.measure("${d.loC.roundToInt()}", TextStyle(color = Ice.Pale, fontSize = fs))
                drawText(tl, topLeft = Offset(x + (bw - tl.size.width) / 2, yBot + 1.dp.toPx()))
            }
            val name = LocalDate.parse(d.date).dayOfWeek.getDisplayName(DateStyle.SHORT, Locale.getDefault()).take(if (big) 3 else 1)
            val l = measurer.measure(name, TextStyle(color = if (d.isToday) Ice.White else Ice.Pale, fontSize = fs, fontWeight = if (d.isToday) FontWeight.Bold else FontWeight.Normal))
            drawText(l, topLeft = Offset(x + (bw - l.size.width) / 2, size.height - l.size.height))
        }
    }
}

/** Every graph tile of the Mountain page, in the order they are shown. */
internal fun buildTiles(d: Mountain): List<GraphTile> {
    val h = d.hourly
    fun cv(l: List<Double?>) = l.map { v -> v?.let { Units.t(it) } }
    val tu = Units.symbol
    fun mp(l: List<Double?>, f: (Double) -> Double) = l.map { v -> v?.let(f) }
    val dayF = d.days.map { it.copy(hiC = Units.t(it.hiC), loC = Units.t(it.loC)) }
    val t = h.times
    val n = h.nowIdx
    val single = d.bands.size == 1
    val bandColors = listOf(Sky, Color.White, Warm)
    val tiles = ArrayList<GraphTile>()

    tiles += GraphTile("Snow, 10 days", emptyList(), " (${Units.snowUnit})") { big -> SnowGraph(d.days, big) }
    tiles += GraphTile("Snow by hour", emptyList(), " (${Units.snowUnit})") { big -> LineChart(t, n, listOf(Line("Snow", Ice.Cyan, mp(h.snow, Units::snow))), big, bars = true, zeroBase = true) }
    tiles += GraphTile("Temperature",
        d.bands.mapIndexed { i, b -> b.label to bandColors[i.coerceAtMost(2)] }, " ($tu)") { big ->
        LineChart(t, n, d.bands.indices.map { Line(d.bands[it].label, bandColors[it.coerceAtMost(2)], cv(h.temp[it])) }, big, suffix = "°")
    }
    tiles += GraphTile("Freezing level",
        if (single) emptyList() else d.bands.mapIndexed { i, b -> b.label to bandColors[i.coerceAtMost(2)] }, " (${Units.lenUnit})") { big ->
        LineChart(t, n, listOf(Line("Freezing level", Mint, mp(h.freezing, Units::len))), big, fill = true, suffix = " ${Units.lenUnit}",
            refs = d.bands.mapIndexedNotNull { i, b -> b.elevationM?.let { Ref(Units.len(it.toDouble()), bandColors[i.coerceAtMost(2)]) } })
    }
    // The dashed 70 km/h line is the lift limit: ski areas only. Other places get the plain wind and gusts.
    val lifts = d.resort.controlled
    tiles += GraphTile(if (single) "Wind" else "${d.resort.bandLabels.first} wind",
        listOf("Wind ${compass(d.bands.first().windDir)}" to Sky, "Gusts" to Warm) + (if (lifts) listOf("70" to Rose) else emptyList()), " (${Units.speedUnit})") { big ->
        LineChart(t, n, listOf(Line("Wind", Sky, mp(h.wind, Units::speed)), Line("Gusts", Warm, mp(h.gust, Units::speed))), big, zeroBase = true,
            refs = if (lifts) listOf(Ref(Units.speed(70.0), Rose)) else emptyList(), suffix = " ${Units.speedUnit}", nowLabelSmall = true)
    }
    tiles += GraphTile("Feels like", listOf("Air" to Sky, "Feels" to Violet), " ($tu)") { big ->
        LineChart(t, n, listOf(Line("Air", Sky, cv(h.temp.first())), Line("Feels", Violet, cv(h.feels))), big, suffix = "°")
    }
    tiles += GraphTile("Pressure", emptyList(), " (${Units.pressUnit})") { big -> LineChart(t, n, listOf(Line("Pressure", Violet, mp(h.pressure, Units::press))), big, fill = true, decimals = if (Units.inHg) 2 else 1, suffix = " ${Units.pressUnit}") }
    tiles += GraphTile("Precip chance", emptyList(), " (%)") { big -> LineChart(t, n, listOf(Line("Chance", Ice.Cyan, h.precipProb)), big, fill = true, range = 0.0 to 100.0, suffix = "%") }
    tiles += GraphTile("Humidity", emptyList(), " (%)") { big -> LineChart(t, n, listOf(Line("Humidity", Mint, h.humidity)), big, fill = true, range = 0.0 to 100.0, suffix = "%") }
    tiles += GraphTile("Visibility", emptyList(), " (${Units.distUnit})") { big -> LineChart(t, n, listOf(Line("Visibility", Warm, mp(h.visKm, Units::dist))), big, fill = true, zeroBase = true, suffix = " ${Units.distUnit}") }
    tiles += GraphTile("Snow depth", emptyList(), " (${Units.snowUnit})") { big -> LineChart(t, n, listOf(Line("Depth", Color.White, mp(h.depthCm, Units::snow))), big, fill = true, zeroBase = true, suffix = " ${Units.snowUnit}") }
    tiles += GraphTile("Highs and lows", emptyList(), " ($tu)") { big -> DayRangeChart(dayF, big) }
    return tiles
}

/** The unit choice for one graph, shown in its opened view: (first, second, which is on, setter). Null for graphs with no unit. */
@Composable
internal fun UnitToggle(title: String, modifier: Modifier = Modifier) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val u = Units
    val c: Quad? = when (if (title.endsWith(" wind")) "Wind" else title) {
        "Temperature", "Feels like", "Highs and lows" -> Quad("°C", "°F", u.fahrenheit) { u.setTemp(ctx, it) }
        "Wind" -> Quad("km/h", "mph", u.mph) { u.setWind(ctx, it) }
        "Snow, 10 days", "Snow by hour", "Snow depth" -> Quad("cm", "in", u.inches) { u.setSnow(ctx, it) }
        "Freezing level" -> Quad("m", "ft", u.feet) { u.setHeight(ctx, it) }
        "Pressure" -> Quad("kPa", "inHg", u.inHg) { u.setPressure(ctx, it) }
        "Visibility" -> Quad("km", "mi", u.miles) { u.setMiles(ctx, it) }
        else -> null
    }
    if (c == null) return
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(c.a to false, c.b to true).forEach { (name, v) ->
            val on = c.on == v
            Text(
                name, color = if (on) Color(0xFF031018) else Ice.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.background(if (on) Ice.Cyan else Color(0x33A8D8FF), RoundedCornerShape(12.dp))
                    .clickable { c.set(v) }.padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
    }
}

private class Quad(val a: String, val b: String, val on: Boolean, val set: (Boolean) -> Unit)
