package app.summit.weather

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.summit.core.GlassCard
import app.summit.core.Ice
import app.summit.core.LocalCompact
import app.summit.core.AuroraState
import java.time.LocalDate
import java.time.format.TextStyle as DateTextStyle
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

// ---------- small helpers ----------

private fun deg(v: Double) = "${app.summit.core.Units.t(v).roundToInt()}°"

private fun clock12(min: Int): String {
    val h = (min / 60) % 24
    val m = min % 60
    val h12 = if (h % 12 == 0) 12 else h % 12
    return "%d:%02d %s".format(h12, m, if (h < 12) "AM" else "PM")
}

private fun compass(d: Int): String {
    val names = listOf("N", "NNE", "NE", "ENE", "E", "ESE", "SE", "SSE", "S", "SSW", "SW", "WSW", "W", "WNW", "NW", "NNW")
    return names[(((d % 360) + 360) % 360 / 22.5 + 0.5).toInt() % 16]
}

@Composable
private fun Big(text: String, size: Int = 44, color: Color = Ice.White) {
    val s = size * if (LocalCompact.current) 0.72f else 1f
    Text(text, color = color, fontSize = s.sp, fontWeight = FontWeight.Bold, lineHeight = (s + 2f).sp)
}

@Composable
private fun Sub(text: String, color: Color = Ice.Pale, size: Int = 13, modifier: Modifier = Modifier) =
    Text(text, color = color, fontSize = size.sp, modifier = modifier)

/**
 * A looping 0..1 value, returned as State so it is read while DRAWING (not composing): the card
 * is not rebuilt every frame. Quantised to about 30 steps a second so a 120 Hz screen is not
 * asked to redraw every card (and re-blur its glass) 120 times a second.
 */
@Composable
private fun loop(ms: Int, reverse: Boolean = false): State<Float> {
    if (!app.summit.core.Perf.animations) return remember { androidx.compose.runtime.mutableFloatStateOf(0.3f) }
    val t = rememberInfiniteTransition(label = "loop")
    val v = t.animateFloat(
        0f, 1f,
        infiniteRepeatable(tween(ms, easing = LinearEasing), if (reverse) RepeatMode.Reverse else RepeatMode.Restart),
        label = "v",
    )
    val steps = (ms * 30 / 1000).coerceAtLeast(2)
    return remember { derivedStateOf { (v.value * steps).toInt() / steps.toFloat() } }
}

// ---------- 1. Sun (replaces the clock) ----------

@Composable
fun SunCard(w: Weather, hz: AuroraState, modifier: Modifier, index: Int) =
    GlassCard(hz, modifier, "Sun", index) {
        Canvas(Modifier.fillMaxSize().padding(bottom = 34.dp)) {
            val r = min(size.width / 2f - 6f, size.height * 0.95f)
            val c = Offset(size.width / 2f, size.height)
            val arc = Path().apply {
                addArc(androidx.compose.ui.geometry.Rect(c.x - r, c.y - r, c.x + r, c.y + r), 180f, 180f)
            }
            drawPath(arc, Ice.Pale.copy(alpha = 0.25f), style = Stroke(3f, cap = StrokeCap.Round))
            val span = (w.sunsetMin - w.sunriseMin).coerceAtLeast(1)
            val f = ((w.nowMin - w.sunriseMin).toFloat() / span).coerceIn(0f, 1f)
            val lit = Path().apply {
                addArc(androidx.compose.ui.geometry.Rect(c.x - r, c.y - r, c.x + r, c.y + r), 180f, 180f * f)
            }
            val day = w.nowMin in w.sunriseMin..w.sunsetMin
            drawPath(
                lit, Brush.horizontalGradient(listOf(Ice.Gold, Ice.Amber)),
                alpha = if (day) 1f else 0.3f, style = Stroke(5f, cap = StrokeCap.Round),
            )
            val ang = PI.toFloat() * (1f + f)
            val sun = Offset(c.x + r * cos(ang), c.y + r * sin(ang))
            val col = if (day) Ice.Gold else Ice.Pale.copy(alpha = 0.5f)
            drawCircle(Brush.radialGradient(listOf(col.copy(alpha = 0.55f), Color.Transparent), sun, 46f), 46f, sun)
            drawCircle(col, 11f, sun)
            drawLine(Ice.Pale.copy(alpha = 0.3f), Offset(c.x - r - 10, c.y), Offset(c.x + r + 10, c.y), 2f)
        }
        Row(Modifier.align(Alignment.BottomStart).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            val ts = if (LocalCompact.current) 11.sp else 13.sp
            Column { Sub("Sunrise", size = 10); Text(clock12(w.sunriseMin), color = Ice.White, fontSize = ts, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false) }
            Column(horizontalAlignment = Alignment.End) { Sub("Sunset", size = 10); Text(clock12(w.sunsetMin), color = Ice.White, fontSize = ts, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false) }
        }
    }

// ---------- 2. Date ----------

@Composable
fun DateCard(hz: AuroraState, modifier: Modifier, index: Int) {
    val d = LocalDate.now()
    GlassCard(hz, modifier, null, index) {
        Column(Modifier.align(Alignment.CenterStart)) {
            Text(
                d.dayOfWeek.getDisplayName(DateTextStyle.FULL, Locale.getDefault()).uppercase(),
                color = Ice.Cyan, fontSize = if (LocalCompact.current) 12.sp else 14.sp, fontWeight = FontWeight.Bold,
                letterSpacing = if (LocalCompact.current) 0.8.sp else 2.sp, maxLines = 1, softWrap = false,
            )
            Big(d.month.getDisplayName(DateTextStyle.FULL, Locale.getDefault()), 26)
            Big("${d.dayOfMonth}", 56)
            if (!LocalCompact.current) Sub("${d.year}")
        }
    }
}

// ---------- 3. Temperature ----------

@Composable
fun TemperatureCard(w: Weather, hz: AuroraState, modifier: Modifier, index: Int) =
    GlassCard(hz, modifier, "Temperature", index) {
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Big(deg(w.tempC), 50)
                Sub("H ${deg(w.hiC)}   L ${deg(w.loC)}")
            }
            Canvas(Modifier.width(22.dp).fillMaxHeight()) {
                val track = Brush.verticalGradient(listOf(Ice.Amber, Ice.Cyan))
                drawRoundRect(track, size = size, cornerRadius = CornerRadius(size.width / 2), alpha = 0.9f)
                val range = (w.hiC - w.loC).coerceAtLeast(0.1)
                val frac = ((w.tempC - w.loC) / range).toFloat().coerceIn(0f, 1f)
                val y = size.height * (1f - frac)
                val c = Offset(size.width / 2, y.coerceIn(size.width / 2, size.height - size.width / 2))
                drawCircle(Color.Black.copy(alpha = 0.35f), size.width * 0.62f, c)
                drawCircle(Ice.White, size.width * 0.46f, c)
            }
        }
    }

// ---------- 4. Feels like ----------

@Composable
fun FeelsLikeCard(w: Weather, hz: AuroraState, modifier: Modifier, index: Int) {
    val f = w.feelsC
    val label = when {
        f < -20 -> "Dangerously cold"; f < -10 -> "Very cold"; f < 0 -> "Cold"; f < 10 -> "Chilly"
        f < 18 -> "Cool"; f < 25 -> "Comfortable"; f < 30 -> "Warm"; f < 35 -> "Hot"; else -> "Very hot"
    }
    val delta = app.summit.core.Units.delta(f - w.tempC).roundToInt()
    val tone = when { f < 0 -> Ice.Cyan; f < 25 -> Ice.Pale; else -> Ice.Amber }
    GlassCard(hz, modifier, "Feels like", index) {
        Column(Modifier.align(Alignment.CenterStart)) {
            Big(deg(f), if (LocalCompact.current) 40 else 50)
            Text(
                label, color = Color.Black, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.background(tone, RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 3.dp),
            )
            Sub(
                when {
                    delta == 0 -> "Same as actual"
                    delta < 0 -> "${abs(delta)}° colder" + if (LocalCompact.current) "" else " than actual"
                    else -> "$delta° warmer" + if (LocalCompact.current) "" else " than actual"
                },
                size = 12,
            )
        }
    }
}

// ---------- 5. Cloud cover ----------

private fun DrawScope.cloud(cx: Float, cy: Float, wd: Float, top: Color, bottom: Color, alpha: Float) {
    if (alpha <= 0.01f) return
    val b = Brush.verticalGradient(listOf(top, bottom), startY = cy - wd * 0.3f, endY = cy + wd * 0.2f)
    drawCircle(b, wd * 0.20f, Offset(cx - wd * 0.24f, cy), alpha)
    drawCircle(b, wd * 0.27f, Offset(cx + 0.00f * wd, cy - wd * 0.10f), alpha)
    drawCircle(b, wd * 0.20f, Offset(cx + wd * 0.26f, cy), alpha)
    drawRoundRect(b, Offset(cx - wd * 0.44f, cy - wd * 0.03f), Size(wd * 0.88f, wd * 0.20f), CornerRadius(wd * 0.1f), alpha)
}

@Composable
fun CloudCard(w: Weather, hz: AuroraState, modifier: Modifier, index: Int) {
    val drift = loop(9000, reverse = true)
    val cover = w.cloud / 100f
    GlassCard(hz, modifier, "Cloud cover", index) {
        Canvas(Modifier.fillMaxSize()) {
            val s = size.width
            val sun = Offset(s * 0.30f, size.height * 0.30f)
            val sunCol = if (w.isDay) Ice.Gold else Ice.Glow
            val obscured = 1f - 0.8f * (cover * 1.2f).coerceIn(0f, 1f) // clouds dim the sun
            drawCircle(Brush.radialGradient(listOf(sunCol.copy(alpha = 0.65f * obscured), Color.Transparent), sun, s * 0.40f), s * 0.40f, sun)
            // slowly turning rays
            rotate(drift.value * 45f, sun) {
                for (i in 0 until 8) rotate(i * 45f, sun) {
                    drawLine(sunCol.copy(alpha = 0.55f * obscured), Offset(sun.x, sun.y - s * 0.17f), Offset(sun.x, sun.y - s * 0.24f), 3.5f, StrokeCap.Round)
                }
            }
            drawCircle(sunCol.copy(alpha = obscured.coerceAtLeast(0.35f)), s * 0.12f, sun)
            val dark = 1f - 0.35f * cover
            val topC = Ice.Pale.copy(red = Ice.Pale.red * dark, green = Ice.Pale.green * dark, blue = Ice.Pale.blue * dark)
            val botC = Color(0xFF64748B)
            val slide = (1f - cover) * s * 0.55f
            val sway = (drift.value - 0.5f) * s * 0.07f
            cloud(s * 0.46f + slide + sway, size.height * 0.46f, s * 1.00f, topC, botC, (cover * 2.2f).coerceIn(0f, 0.95f))
            cloud(s * 0.72f + slide * 1.3f - sway, size.height * 0.60f, s * 0.80f, topC, botC, (cover * 1.8f - 0.2f).coerceIn(0f, 0.95f))
            cloud(s * 0.40f + slide * 1.6f + sway, size.height * 0.34f, s * 0.70f, topC, botC, (cover * 1.8f - 0.5f).coerceIn(0f, 0.95f))
        }
        Column(Modifier.align(Alignment.BottomStart)) { Big("${w.cloud}%", 40) }
    }
}

// ---------- 6. Precipitation ----------

@Composable
fun PrecipCard(w: Weather, hz: AuroraState, modifier: Modifier, index: Int) {
    val fall = loop(1100)
    val waveP = loop(3600)
    val level = (w.precipProb / 100f * 0.6f + (w.precipMm.toFloat().coerceAtMost(5f) / 5f) * 0.4f).coerceIn(0f, 1f)
    val compact = LocalCompact.current
    GlassCard(hz, modifier, "Precipitation", index) {
        Canvas(Modifier.fillMaxSize()) {
            val streaks = (w.precipProb / 100f * 18).roundToInt()
            val waveTop = size.height * (0.92f - (if (compact) 0.26f else 0.40f) * level)
            for (i in 0 until streaks) {
                val seed = (i * 0.6180339f) % 1f
                val x = seed * size.width * 1.1f - 10f
                val phase = (fall.value + (i * 0.37f) % 1f) % 1f
                val y = phase * (waveTop + 30f) - 20f
                if (y < waveTop) {
                    val len = 16f + (i % 3) * 6f
                    drawLine(Ice.Pale.copy(alpha = 0.55f), Offset(x, y), Offset(x - len * 0.3f, y + len), 2.4f, StrokeCap.Round)
                }
            }
            val amp = 4f + 10f * level
            val path = Path().apply {
                moveTo(0f, size.height)
                var x = 0f
                while (x <= size.width + 6f) {
                    lineTo(x, waveTop + amp * sin((x / size.width) * 6.28f * 1.5f + waveP.value * 6.28f))
                    x += 6f
                }
                lineTo(size.width, size.height); close()
            }
            drawPath(path, Brush.verticalGradient(listOf(Ice.Cyan.copy(alpha = 0.85f), Ice.Blue.copy(alpha = 0.9f)), startY = waveTop - amp, endY = size.height))
            val crest = Path().apply {
                var x = 0f
                moveTo(0f, waveTop + amp * sin(waveP.value * 6.28f))
                while (x <= size.width + 6f) {
                    lineTo(x, waveTop + amp * sin((x / size.width) * 6.28f * 1.5f + waveP.value * 6.28f)); x += 6f
                }
            }
            drawPath(crest, Ice.Glow, style = Stroke(3f, cap = StrokeCap.Round))
        }
        Column(Modifier.align(Alignment.TopStart)) {
            Big("${w.precipProb}%", if (LocalCompact.current) 32 else 38)
            Sub(if (w.precipMm > 0.0) (if (app.summit.core.Units.inches) "%.2f in now".format(app.summit.core.Units.rain(w.precipMm)) else "%.1f mm now".format(w.precipMm)) else "Chance today", size = 12)
        }
    }
}

// ---------- 7. Visibility ----------

@Composable
fun VisibilityCard(w: Weather, hz: AuroraState, modifier: Modifier, index: Int) {
    val km = w.visibilityM / 1000.0
    val lit = ceil((km / 20.0).coerceIn(0.0, 1.0) * 6).toInt().coerceAtLeast(if (km > 0.05) 1 else 0)
    GlassCard(hz, modifier, "Visibility", index) {
        Canvas(Modifier.fillMaxSize().padding(bottom = 44.dp)) {
            val rows = 6
            val gap = 7f
            val h = (size.height - gap * (rows - 1)) / rows
            for (i in 0 until rows) {
                val widthF = 0.45f + 0.55f * (i / (rows - 1f))
                val on = (rows - 1 - i) < lit
                val wd = size.width * widthF
                drawRoundRect(
                    Brush.horizontalGradient(
                        listOf(Ice.Pale.copy(alpha = if (on) 0.9f else 0.12f), Ice.Cyan.copy(alpha = if (on) 0.35f else 0.05f)),
                        startX = (size.width - wd) / 2, endX = (size.width + wd) / 2,
                    ),
                    Offset((size.width - wd) / 2, i * (h + gap)), Size(wd, h), CornerRadius(h / 2),
                )
            }
        }
        Row(Modifier.align(Alignment.BottomStart), verticalAlignment = Alignment.Bottom) {
            Big(app.summit.core.Units.dist(km).let { if (it >= 10) "%.0f".format(it) else "%.1f".format(it) }, 32)
            Sub(" ${app.summit.core.Units.distUnit}", size = 14)
        }
    }
}

// ---------- 8. Wind ----------

@Composable
fun WindCard(w: Weather, hz: AuroraState, modifier: Modifier, index: Int) {
    val measurer = rememberTextMeasurer()
    // Gusts close to the steady wind = it is blowing hard and constantly (big swings);
    // a big gap = calm with the odd gust (barely moves); in between = medium.
    // The swing follows the gust speed itself (a gentle 4 degrees when calm, about 40 at 80 km/h and up),
    // so strong gusts always show. A big gap between steady wind and gusts adds a little more.
    val strength = (w.gustKmh / 80.0).coerceIn(0.0, 1.0)
    val gap = ((w.gustKmh - w.windKmh) / 40.0).coerceIn(0.0, 1.0)
    val gustAmp = (4.0 + 36.0 * strength + 6.0 * gap * strength).toFloat()
    val t1 = loop(2300, reverse = true)
    val t2 = loop(1370, reverse = true)
    GlassCard(hz, modifier, "Wind", index) {
        Canvas(Modifier.fillMaxSize()) {
            val swayDeg = (t1.value - 0.5f) * 1.4f + (t2.value - 0.5f) * 0.6f
            val r = min(size.width, size.height) / 2 * 0.66f
            val c = Offset(size.width * 0.5f, size.height * 0.5f)
            drawCircle(Ice.Pale.copy(alpha = 0.28f), r, c, style = Stroke(2f))
            for (i in 0 until 36) {
                val a = i * 10f
                val big = i % 9 == 0
                val inner = r - if (big) 14f else if (i % 3 == 0) 8f else 5f
                rotate(a, c) { drawLine(Ice.Pale.copy(alpha = if (big) 0.9f else 0.4f), Offset(c.x, c.y - r), Offset(c.x, c.y - inner), if (big) 3f else 1.5f) }
            }
            val style = TextStyle(color = Ice.Pale, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            listOf("N" to 0f, "E" to 90f, "S" to 180f, "W" to 270f).forEach { (t, a) ->
                val m = measurer.measure(t, style)
                val rad = (a - 90f) * PI.toFloat() / 180f
                val p = Offset(c.x + (r - 34f) * cos(rad) - m.size.width / 2, c.y + (r - 34f) * sin(rad) - m.size.height / 2)
                drawText(m, topLeft = p)
            }
            // Gusts: bottom-right, centred vertically between the bottom of the compass and the bottom of the tile
            val gm = measurer.measure("Gusts ${app.summit.core.Units.speed(w.gustKmh).roundToInt()} ${app.summit.core.Units.speedUnit}",
                TextStyle(color = Ice.Pale, fontSize = 10.sp))
            // the card's own padding lies below this canvas, so measure to the card's visible bottom edge
            val tileBottom = size.height + 14.dp.toPx()
            val gy = ((c.y + r) + tileBottom) / 2f - gm.size.height / 2f
            drawText(gm, topLeft = Offset(size.width - gm.size.width, gy))
            // arrow points where the wind is going; it sways more the gustier the wind is
            val sway = swayDeg * gustAmp
            rotate((w.windDir + 180f) % 360f + sway, c) {
                val arrow = Path().apply {
                    moveTo(c.x, c.y - r * 0.80f); lineTo(c.x + 30f, c.y - r * 0.22f); lineTo(c.x, c.y - r * 0.40f); lineTo(c.x - 30f, c.y - r * 0.22f); close()
                }
                drawPath(arrow, Ice.Cyan)
                drawLine(Ice.Cyan.copy(alpha = 0.55f), Offset(c.x, c.y - r * 0.36f), Offset(c.x, c.y), 13f, cap = StrokeCap.Round)
            }
        }
        Column(Modifier.align(Alignment.TopEnd).offset(y = (-30).dp), horizontalAlignment = Alignment.End) {
            Big("${app.summit.core.Units.speed(w.windKmh).roundToInt()}", 26)
            Sub("${app.summit.core.Units.speedUnit} ${compass(w.windDir)}", size = 10)
        }
    }
}

// ---------- 9. UV index ----------

@Composable
fun UvCard(w: Weather, hz: AuroraState, modifier: Modifier, index: Int) {
    val label = when {
        w.uv < 3 -> "Low"; w.uv < 6 -> "Moderate"; w.uv < 8 -> "High"; w.uv < 11 -> "Very high"; else -> "Extreme"
    }
    val colors = listOf(0xFF22C55E, 0xFF84CC16, 0xFFEAB308, 0xFFF59E0B, 0xFFF97316, 0xFFEF4444, 0xFFDC2626, 0xFFA855F7)
        .map { Color(it) }
    GlassCard(hz, modifier, "UV index", index) {
        val compact = LocalCompact.current
        // In landscape the tile is short: the number and word sit at the top and the bar is thinner, so "Low" is never covered.
        Column(Modifier.align(if (compact) Alignment.TopStart else Alignment.CenterStart).padding(bottom = if (compact) 0.dp else 26.dp)) {
            Big("${w.uv.roundToInt()}", 44)
            Sub(label)
        }
        Canvas(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(if (compact) 14.dp else 22.dp)) {
            val segW = size.width / colors.size
            colors.forEachIndexed { i, col ->
                drawRoundRect(col, Offset(i * segW + 1.5f, size.height * 0.45f), Size(segW - 3f, size.height * 0.55f), CornerRadius(5f), alpha = 0.9f)
            }
            val x = (w.uv / 11.0).toFloat().coerceIn(0f, 1f) * size.width
            drawCircle(Color.Black.copy(alpha = 0.4f), 9f, Offset(x, size.height * 0.2f))
            drawCircle(Ice.White, 7f, Offset(x, size.height * 0.2f))
        }
    }
}

// ---------- 10. Humidity ----------

@Composable
fun HumidityCard(w: Weather, hz: AuroraState, modifier: Modifier, index: Int) {
    val waveP = loop(3000)
    val level = w.humidity / 100f
    GlassCard(hz, modifier, "Humidity", index) {
        Box(Modifier.align(Alignment.Center), contentAlignment = Alignment.Center) {
            Canvas(Modifier.width(64.dp).fillMaxHeight()) {
                val pill = Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(0f, 0f, size.width, size.height, CornerRadius(size.width / 2))) }
                drawPath(pill, Ice.Pale.copy(alpha = 0.10f))
                clipPath(pill) {
                    val top = size.height * (1f - level)
                    val amp = 5f
                    val wave = Path().apply {
                        moveTo(0f, size.height)
                        var x = 0f
                        while (x <= size.width + 4f) { lineTo(x, top + amp * sin((x / size.width) * 6.28f + waveP.value * 6.28f)); x += 4f }
                        lineTo(size.width, size.height); close()
                    }
                    drawPath(wave, Brush.verticalGradient(listOf(Ice.Pale.copy(alpha = 0.9f), Ice.Blue), startY = top, endY = size.height))
                }
                drawPath(pill, Ice.Glow.copy(alpha = 0.55f), style = Stroke(2f))
            }
            Text("${w.humidity}%", color = Ice.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
    }
}
