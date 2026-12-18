package app.summit.mountain

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas as GCanvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/** The time of day at the resort: each has its own colours (dawn peach, day blue, dusk magenta, night navy). */
enum class SkyLight { Dawn, Day, Dusk, Night }

internal enum class SkyWx { Clear, Cloudy, Overcast, Fog, Snow, Storm }

internal fun skyWx(code: Int): SkyWx = when {
    code == 0 || code == 1 -> SkyWx.Clear
    code == 2 -> SkyWx.Cloudy
    code == 45 || code == 48 -> SkyWx.Fog
    code in 71..77 || code == 85 || code == 86 -> SkyWx.Snow
    code in 51..67 || code in 80..82 || code in 95..99 -> SkyWx.Storm
    else -> SkyWx.Overcast
}

/** 0 light, 1 steady, 2 heavy snow. */
fun snowFall(code: Int): Int = when (code) { 71, 77 -> 0; 75, 86 -> 2; else -> 1 }

/** Dawn runs from 40 minutes before sunrise to 50 after it; dusk from 50 before sunset to 40 after. */
fun skyLight(now: LocalDateTime, rise: LocalDateTime?, set: LocalDateTime?, isDay: Boolean): SkyLight {
    if (rise == null || set == null) return if (isDay) SkyLight.Day else SkyLight.Night
    val sinceRise = ChronoUnit.MINUTES.between(rise, now)
    val untilSet = ChronoUnit.MINUTES.between(now, set)
    return when {
        sinceRise < -40 || untilSet < -40 -> SkyLight.Night
        sinceRise < 50 -> SkyLight.Dawn
        untilSet < 50 -> SkyLight.Dusk
        else -> SkyLight.Day
    }
}

// ---------------------------------------------------------------------------------------------
// Small deterministic noise: the same resort always gets the same mountain.

private fun scramble(x0: Int): Int {
    var x = x0
    x = x xor (x ushr 16); x *= 0x7feb352d
    x = x xor (x ushr 15); x *= 0x846ca68bL.toInt()
    return x xor (x ushr 16)
}

private fun unit(a: Int, b: Int): Float = (scramble(a * -1640531535 xor b) and 0xFFFFFF) / 16777216f

private fun noise(x: Float, seed: Int): Float {
    val f = floor(x)
    val i = f.toInt()
    val t = x - f
    val s = t * t * (3 - 2 * t)
    val a = unit(i, seed)
    val b = unit(i + 1, seed)
    return a + (b - a) * s
}

private fun jagged(x: Float, seed: Int): Float {
    var sum = 0f
    var amp = 0.55f
    var freq = 1f
    for (o in 0 until 5) {
        sum += amp * (1f - abs(2 * noise(x * freq, seed + o * 101) - 1f))
        amp *= 0.46f
        freq *= 2.17f
    }
    return sum
}

private fun seedOf(name: String): Int {
    var h = 0x811C9DC5.toInt()
    for (c in name) h = (h xor c.code) * 16777619
    return h
}

private class Peak(val x: Float, val h: Float, val w: Float, val power: Float = 1.25f, val flat: Float = 0f, val round: Boolean = false)

private fun makeRidge(w: Int, h: Int, base: Float, height: Float, features: Float, seed: Int, peaks: List<Peak> = emptyList()): IntArray {
    val top = IntArray(w)
    for (x in 0 until w) {
        val u = x.toFloat() / w
        var rise = height * jagged(u * features, seed)
        var lift = 0f
        var cover = 0f
        for (k in peaks) {
            val d = max(0f, abs(u - k.x) - k.flat) / k.w
            if (d >= 1f) continue
            val shape = if (k.round) 1f - d.pow(k.power) else (1f - d).pow(k.power)
            if (k.h * shape > lift) { lift = k.h * shape; cover = shape }
        }
        if (cover > 0) rise = rise * (1 - 0.55f * cover) + lift * (0.9f + 0.2f * jagged(u * 9, seed + 7))
        top[x] = (h * (base - rise)).toInt()
    }
    return top
}

private fun fallingLine(h: Int, x0: Int, y0: Int, lean: Float, rough: Float, seed: Int): IntArray {
    val xs = IntArray(max(0, h - y0))
    val big = h * 0.085f
    val small = h * 0.022f
    val offBig = noise(0f, seed)
    val offSmall = noise(0f, seed + 1)
    for (y in y0 until h) {
        val d = (y - y0).toFloat()
        val grow = min(1f, d / (h * 0.09f))
        val zig = (noise(d / big, seed) - offBig) * big * 0.9f + (noise(d / small, seed + 1) - offSmall) * small * 0.9f
        xs[y - y0] = (x0 + lean * d + zig * grow * rough).toInt()
    }
    return xs
}

internal class Sliver(val y0: Int, val left: IntArray, val right: IntArray, val kind: Int)

/**
 * The geometry of one resort's mountain in a box of w x h pixels. One of six kinds (a peak, a horn, a dome, twin summits,
 * a long crest, a massif with a shoulder), picked by the resort's name. The summit is stretched to the height the resort's
 * vertical drop deserves, and [yFor] gives the row of any elevation so readings can be placed ON the slope.
 */
class MountainShape(val name: String, val w: Float, val h: Float, dropM: Int, kindOverride: Int = -1) {
    internal val wi = max(2, w.roundToInt())
    internal val hi = max(2, h.roundToInt())
    internal val seed = seedOf(name)
    val kind = if (kindOverride in 0..5) kindOverride else Math.floorMod(scramble(seed xor 0x5EED5EED), 6)
    val footY = hi * 0.86f
    internal val wide = w / h > 1f
    internal val peakX: Float
    internal val far: IntArray
    internal val main: IntArray
    internal val near: IntArray
    internal val divide: IntArray
    internal val slivers: List<Sliver>
    var summitX = 0
        private set
    var summitY = 0
        private set

    init {
        peakX = (if (wide) 0.57f else 0.61f) + (if (wide) 0.18f else 0.11f) * unit(seed, 1)
        val tall = (if (wide) 0.58f else 0.37f) * (0.90f + 0.13f * unit(seed, 2))
        val broad = (if (wide) 0.42f else 0.92f) * (0.88f + 0.28f * unit(seed, 3))
        var second = -1f
        val peaks: List<Peak> = when (kind) {
            1 -> listOf(Peak(peakX, tall * 1.02f, broad * 0.90f, 2.0f), Peak(peakX - broad * 0.30f, tall * 0.42f, broad * 0.75f, 1.1f))
            2 -> listOf(Peak(peakX, tall * 0.83f, broad * 1.05f, 1.5f, 0.02f, true))
            3 -> {
                second = peakX - (if (wide) 0.21f else 0.30f)
                listOf(Peak(peakX, tall, broad * 0.70f, 1.3f), Peak(second, tall * (0.68f + 0.14f * unit(seed, 4)), broad * 0.66f, 1.2f))
            }
            4 -> {
                second = peakX - (if (wide) 0.15f else 0.24f)
                listOf(
                    Peak(peakX, tall * 0.86f, broad * 0.80f, 1.15f, 0.03f), Peak(second, tall * 0.76f, broad * 0.62f, 1.2f, 0.02f),
                    Peak(peakX + (if (wide) 0.13f else 0.20f), tall * 0.72f, broad * 0.60f, 1.2f, 0.02f),
                )
            }
            5 -> listOf(Peak(peakX, tall * 0.95f, broad * 0.85f, 1.35f), Peak(peakX + (if (wide) 0.16f else 0.20f), tall * 0.55f, broad * 0.70f, 1.1f))
            else -> listOf(Peak(peakX, tall, broad, 1.25f))
        }
        val spread = if (wide) (w / h) / 1.9f else 0.75f
        val small = if (wide) 1f else 0.6f
        far = makeRidge(wi, hi, 0.76f, (0.19f + 0.10f * unit(seed, 5)) * small, (3.2f + 2.2f * unit(seed, 6)) * spread, seed + 11)
        main = makeRidge(wi, hi, 0.88f, 0.20f * small, 3.1f * spread, seed + 23, peaks)
        near = makeRidge(wi, hi, 0.99f, 0.20f * small, 2.4f * spread, seed + 37)

        // To scale: the summit stands as high as this resort's vertical drop deserves, its foot on the foot line.
        val foot = footY.toInt()
        val highest = main.min()
        val target = (0.50f + 0.28f * ((dropM - 300) / 1200f).coerceIn(0f, 1f)) * hi
        if (highest < foot) {
            val k = target / (foot - highest)
            for (x in main.indices) if (main[x] < foot) main[x] = foot - ((foot - main[x]) * k).toInt()
        }
        var sx = 0
        for (x in 1 until wi) if (main[x] < main[sx]) sx = x
        summitX = sx
        summitY = main[sx].coerceIn(0, hi - 1)

        divide = fallingLine(hi, summitX, summitY, 0.20f, 1.5f, seed + 53)
        val reach = (if (wide) 0.40f else 0.72f) * wi
        val list = ArrayList<Sliver>()
        for (i in 0 until 22) {
            val rock = i >= 12
            val n = if (rock) i - 12 else i
            val leftSide = n % 2 == 0
            val out = 0.04f + 0.90f * unit(seed + 55, i)
            val x0 = (summitX + ((if (leftSide) -1f else 1f) * out * reach).toInt()).coerceIn(0, wi - 1)
            val lean = (if (leftSide) -1f else 1f) * (0.22f + 0.5f * unit(seed + 56, i)) + 0.1f
            val widen = if (rock) 0.015f + 0.04f * unit(seed + 57, i) else 0.10f + 0.30f * unit(seed + 57, i)
            val y0 = main[x0].coerceIn(0, hi - 1)
            val es = seed + 200 + i * 31
            list += Sliver(
                y0, fallingLine(hi, x0, y0, lean - widen / 2, 1f, es), fallingLine(hi, x0, y0, lean + widen / 2, 1f, es + 17),
                if (rock) (if (leftSide) 2 else 3) else (if (leftSide) 0 else 1),
            )
        }
        if (second >= 0f) {  // the second summit casts its own long shadow
            val x0 = (second * wi).toInt().coerceIn(0, wi - 1)
            val y0 = main[x0].coerceIn(0, hi - 1)
            list += Sliver(y0, fallingLine(hi, x0, y0, 0.05f, 1.2f, seed + 91), fallingLine(hi, x0, y0, 0.52f, 1.2f, seed + 92), 0)
        }
        slivers = list
    }

    /** The row of an elevation: the base elevation sits on the foot line, the summit at the top of the mountain. */
    fun yFor(elev: Int, lo: Int, hi: Int): Float {
        val f = ((elev - lo).toFloat() / max(1, hi - lo)).coerceIn(0f, 1f)
        return footY - f * (footY - summitY)
    }

    /** Going west from the summit, the first column where the slope has come down to row y: that height's spot on the face. */
    fun flankX(y: Float): Float {
        for (x in min(summitX, wi - 1) downTo 0) if (main[x] >= y) return x.toFloat()
        return 0f
    }
}

// ---------------------------------------------------------------------------------------------
// Colours of one sky over the land under it.

internal data class Pal(
    val sky: List<Color>, val glow: Color, val glowAmt: Float,
    val farHi: Color, val farLo: Color, val litHi: Color, val litLo: Color, val shadeHi: Color, val shadeLo: Color,
    val rockLit: Color, val rockDark: Color, val haze: Color, val nearHi: Color, val nearLo: Color, val pine: Color,
    val cloud: Color, val cloudDark: Color, val lidTop: Color, val lidLow: Color, val fog: Color,
)

private fun c(hex: Long) = Color(0xFF000000L or hex)

private fun basePal(glowAmt: Float, h: LongArray): Pal = Pal(
    listOf(c(h[0]), c(h[1]), c(h[2]), c(h[3])), c(h[4]), glowAmt,
    c(h[5]), c(h[6]), c(h[7]), c(h[8]), c(h[9]), c(h[10]), c(h[11]), c(h[12]), c(h[13]), c(h[14]), c(h[15]), c(h[16]),
    c(h[17]), c(h[18]), c(h[19]), c(h[20]), c(h[21]),
)

private fun grade(col: Color, grey: Float, bright: Float): Color {
    val l = 0.30f * col.red + 0.59f * col.green + 0.11f * col.blue
    val m = lerp(col, Color((l * 0.96f).coerceIn(0f, 1f), l.coerceIn(0f, 1f), (l * 1.07f).coerceIn(0f, 1f)), grey)
    return Color((m.red * bright).coerceIn(0f, 1f), (m.green * bright).coerceIn(0f, 1f), (m.blue * bright).coerceIn(0f, 1f))
}

private fun lum(c: Color) = 0.30f * c.red + 0.59f * c.green + 0.11f * c.blue

/** Moves [col] darker or lighter until its brightness is at least [minD] away from [ref] (the sky it is seen against). */
private fun pushApart(col: Color, ref: Color, minD: Float): Color {
    val lc = lum(col); val lr = lum(ref)
    if (kotlin.math.abs(lc - lr) >= minD) return col
    return if (lc <= lr) {
        val target = (lr - minD).coerceAtLeast(0.015f)
        val k = if (lc > 0.002f) target / lc else 1f
        Color((col.red * k).coerceIn(0f, 1f), (col.green * k).coerceIn(0f, 1f), (col.blue * k).coerceIn(0f, 1f))
    } else {
        val target = (lr + minD).coerceAtMost(0.97f)
        lerp(col, Color.White, ((target - lc) / (1f - lc)).coerceIn(0f, 1f))
    }
}

/**
 * The mountain and the sky behind it are two separate palettes: wherever a face of the mountain would be nearly the same
 * brightness as the sky next to it (a lit slope against a pale overcast sky), the face is pushed away so the ridge never
 * reads as a hole in the mountain.
 */
private fun apart(p: Pal): Pal {
    val skyAtPeak = lerp(p.sky[1], p.sky[2], 0.5f)
    val skyAtFar = lerp(p.sky[2], p.sky[3], 0.5f)
    return p.copy(
        farHi = pushApart(p.farHi, skyAtFar, 0.06f), farLo = pushApart(p.farLo, skyAtFar, 0.06f),
        litHi = pushApart(p.litHi, skyAtPeak, 0.11f), litLo = pushApart(p.litLo, skyAtPeak, 0.11f),
        shadeHi = pushApart(p.shadeHi, skyAtPeak, 0.11f), shadeLo = pushApart(p.shadeLo, skyAtPeak, 0.11f),
        // the bare rock near the summit is seen against the sky too
        rockLit = pushApart(p.rockLit, skyAtPeak, 0.11f), rockDark = pushApart(p.rockDark, skyAtPeak, 0.08f),
    )
}

internal fun palette(light: SkyLight, wx: SkyWx): Pal {
    val b = when (light) {
        SkyLight.Dawn -> basePal(0.85f, longArrayOf(
            0x0A1230, 0x3B3E7A, 0xC9738B, 0xFFC48A, 0xFFC48A, 0x7C6C9E, 0x8F7FA6, 0xFFD9CF, 0xA9A6CC, 0x6C74B0, 0x2E3A68,
            0x94707F, 0x1F2750, 0x8A78A8, 0x1E2B4D, 0x0C1428, 0x070D1C, 0xD9A0A4, 0x6A527E, 0x3A3A5C, 0x9A8798, 0xB7A3B4))
        SkyLight.Day -> basePal(0.55f, longArrayOf(
            0x1251B4, 0x2A78D4, 0x6CAEEA, 0xCBE6FA, 0xFFF4D6, 0x6C90C2, 0xA2BEE0, 0xFFFFFF, 0xDCE8F6, 0x92B0DE, 0x50709F,
            0x8C8794, 0x35466E, 0xB6CDE9, 0x23456E, 0x122642, 0x0D1E33, 0xF4F8FD, 0xA9BDD6, 0x7E8DA6, 0xC2CCD9, 0xD5DEE9))
        SkyLight.Dusk -> basePal(0.95f, longArrayOf(
            0x141043, 0x4A2872, 0xC6456A, 0xFF9A4D, 0xFFB35C, 0x664176, 0x88587F, 0xFFC29E, 0xB583A8, 0x5E4F96, 0x262459,
            0x9B5A66, 0x1C1A48, 0x8C5884, 0x1C1A40, 0x0B0A22, 0x07061A, 0xE98A78, 0x553468, 0x302A4C, 0x8C6478, 0x92708C))
        SkyLight.Night -> basePal(0.38f, longArrayOf(
            0x02050F, 0x07102A, 0x101F47, 0x1D3262, 0x7492D0, 0x162448, 0x1F2F57, 0x9DB2DE, 0x58709F, 0x2B3B69, 0x121C3B,
            0x4A5578, 0x0B122E, 0x1C2B52, 0x0A1126, 0x040814, 0x02050C, 0x34466E, 0x111A33, 0x0C1222, 0x222C44, 0x28344F))
    }
    var lid = 0f; var grey = 0f; var bright = 1f; var flat = 0f
    when (wx) {
        SkyWx.Clear -> {}
        SkyWx.Cloudy -> { lid = 0.12f; grey = 0.08f }
        SkyWx.Overcast -> { lid = 0.78f; grey = 0.40f; bright = 0.93f; flat = 0.35f }
        SkyWx.Fog -> { lid = 0.72f; grey = 0.35f; bright = 0.97f; flat = 0.30f }
        SkyWx.Snow -> { lid = 0.86f; grey = 0.38f; bright = 0.96f; flat = 0.35f }
        SkyWx.Storm -> { lid = 0.92f; grey = 0.55f; bright = 0.68f; flat = 0.45f }
    }
    if (lid == 0f) return apart(b)
    val sky = b.sky.mapIndexed { i, s -> lerp(s, lerp(b.lidTop, b.lidLow, i / 3f), lid) }
    val midLit = lerp(b.litLo, b.shadeHi, 0.5f)
    val litHi = lerp(b.litHi, midLit, flat)
    val litLo = lerp(b.litLo, midLit, flat)
    val shadeHi = lerp(b.shadeHi, midLit, flat)
    fun g(x: Color) = grade(x, grey, bright)
    return apart(Pal(
        sky, b.glow, b.glowAmt * (1 - lid),
        g(b.farHi), g(b.farLo), g(litHi), g(litLo), g(shadeHi), g(b.shadeLo), g(b.rockLit), g(b.rockDark), g(b.haze),
        g(b.nearHi), g(b.nearLo), g(b.pine),
        grade(lerp(b.cloud, b.lidLow, 0.6f), grey, bright), grade(lerp(b.cloudDark, b.lidTop, 0.5f), grey, bright),
        b.lidTop, b.lidLow, grade(b.fog, 0.2f, bright),
    ))
}

// ---------------------------------------------------------------------------------------------

/**
 * The painted mountain. The still scenery (sky for the time of day and weather, the resort's own mountain with lit and
 * shaded faces, three rows of little 3-D pines) is painted once into a bitmap; only the things that move (snow, rain,
 * drifting cloud and fog, twinkling stars) are drawn each frame on top, and only while [animate] is true.
 */
@Composable
fun MountainArt(shape: MountainShape, code: Int, light: SkyLight, fall: Int, animate: Boolean = true, modifier: Modifier = Modifier) {
    val wx = skyWx(code)
    val pal = remember(light, wx) { palette(light, wx) }
    Box(modifier.fillMaxSize()) {
        Box(
            Modifier.fillMaxSize().drawWithCache {
                val bmp = ImageBitmap(shape.wi, shape.hi)
                val canvas = GCanvas(bmp)
                CanvasDrawScope().draw(Density(density, fontScale), LayoutDirection.Ltr, canvas, Size(shape.wi.toFloat(), shape.hi.toFloat())) {
                    paintScene(shape, pal, light, wx, density)
                }
                onDrawBehind { drawImage(bmp, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt())) }
            },
        )
        SkyMotion(shape, pal, light, wx, fall, animate)
    }
}

private fun DrawScope.paintScene(s: MountainShape, p: Pal, light: SkyLight, wx: SkyWx, px: Float) {
    val w = size.width
    val h = size.height
    val openSky = wx == SkyWx.Clear || wx == SkyWx.Cloudy
    drawRect(Brush.verticalGradient(0f to p.sky[0], 0.34f to p.sky[1], 0.60f to p.sky[2], 0.80f to p.sky[3]))

    // Glow along the horizon at dawn and dusk, around the sun or the moon by day and night.
    val orbX = w * 0.15f  // sun and moon sit top left: the top right belongs to the goggles
    val orbY = h * 0.11f
    val horizon = Offset((s.peakX - 0.42f) * w, 0.62f * h)
    val twilight = light == SkyLight.Dawn || light == SkyLight.Dusk
    val glowAt = if (twilight) horizon else Offset(orbX, orbY)
    val glowR = (if (twilight) 0.62f else 0.42f) * max(w, h)
    if (p.glowAmt > 0.01f) {
        drawCircle(Brush.radialGradient(listOf(p.glow.copy(alpha = p.glowAmt), Color.Transparent), glowAt, glowR), glowR, glowAt)
    }
    if (openSky) {
        when (light) {
            SkyLight.Day -> orb(orbX, orbY, min(w, h) / 17f, Color(0xFFFFFBEA), Color(0xFFFFF2C4), 0.75f)
            SkyLight.Night -> moon(orbX, orbY, min(w, h) / 15f)            else -> orb(horizon.x, horizon.y, min(w, h) / 12f, p.glow, p.glow, 0.5f)  // the sun, half behind the far hills
        }
    }

    // Far ridge, hazy.
    val air = p.sky[2]
    val farPath = ridgePath(s.far, w, h)
    drawPath(farPath, Brush.verticalGradient(listOf(lerp(p.farHi, air, 0.22f), lerp(p.farLo, air, 0.22f)), startY = s.far.min().toFloat(), endY = s.footY))

    // The main mountain: shade underneath, the lit face and slivers of the other light clipped to it.
    val mainPath = ridgePath(s.main, w, h)
    val top = s.summitY.toFloat()
    drawPath(mainPath, Brush.verticalGradient(listOf(p.shadeHi, p.shadeLo), startY = top, endY = s.footY + 0.10f * h))
    clipPath(mainPath) {
        val lit = Path().apply {
            moveTo(0f, 0f); lineTo(s.summitX.toFloat(), 0f); lineTo(s.summitX.toFloat(), s.summitY.toFloat())
            for (y in s.summitY until s.hi step 3) lineTo(s.divide[y - s.summitY].toFloat(), y.toFloat())
            lineTo(0f, h); close()
        }
        drawPath(lit, Brush.verticalGradient(listOf(p.litHi, p.litLo), startY = top, endY = s.footY))
        for (sl in s.slivers) {
            val path = Path()
            val n = sl.left.size
            if (n < 2) continue
            path.moveTo(sl.left[0].toFloat(), sl.y0.toFloat())
            for (k in 0 until n step 3) path.lineTo(sl.left[k].toFloat(), (sl.y0 + k).toFloat())
            for (k in n - 1 downTo 0 step 3) path.lineTo(sl.right[k].toFloat(), (sl.y0 + k).toFloat())
            path.close()
            val col = when (sl.kind) {
                0 -> lerp(p.shadeHi, p.shadeLo, 0.25f)
                1 -> lerp(p.litHi, p.litLo, 0.2f)
                2 -> lerp(p.litLo, p.rockLit, 0.65f)
                else -> lerp(p.shadeLo, p.rockDark, 0.55f)
            }
            drawPath(path, col.copy(alpha = 0.92f))
        }
        // Valley haze climbs the lower slope.
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, p.haze.copy(alpha = 0.55f)), startY = h * 0.55f, endY = s.footY + 0.06f * h))
    }
    // A thin light along the crest.
    val crest = Path()
    for (x in 0 until s.wi step 2) if (x == 0) crest.moveTo(0f, s.main[0].toFloat()) else crest.lineTo(x.toFloat(), s.main[x].toFloat())
    drawPath(crest, p.litHi.copy(alpha = 0.55f), style = Stroke(1.2f * px))

    // The near hills, with one row of small dark spruces along them (as on the board).
    drawPath(ridgePath(s.near, w, h), Brush.verticalGradient(listOf(p.nearHi, p.nearLo), startY = s.near.min().toFloat(), endY = h))
    pines(s, p)
}
/** A real crescent: a soft halo, then the lit disc with a second disc cut out of it (no painted-over circle). */
private fun DrawScope.moon(x: Float, y: Float, r: Float) {
    val halo = r * 3.2f
    drawCircle(Brush.radialGradient(listOf(Color(0xFF9FB8EE).copy(alpha = 0.38f), Color.Transparent), Offset(x, y), halo), halo, Offset(x, y))
    val disc = Path().apply { addOval(androidx.compose.ui.geometry.Rect(Offset(x, y), r)) }
    val bite = Path().apply { addOval(androidx.compose.ui.geometry.Rect(Offset(x + r * 0.55f, y - r * 0.20f), r * 0.88f)) }
    val crescent = Path.combine(PathOperation.Difference, disc, bite)
    drawPath(crescent, Brush.linearGradient(listOf(Color.White, Color(0xFFC9D8FF)), Offset(x - r, y - r), Offset(x + r, y + r)))
}

private fun DrawScope.orb(x: Float, y: Float, r: Float, disc: Color, around: Color, strength: Float) {
    val halo = r * 3.4f
    drawCircle(Brush.radialGradient(listOf(around.copy(alpha = strength), Color.Transparent), Offset(x, y), halo), halo, Offset(x, y))
    drawCircle(disc, r, Offset(x, y))
}

private fun ridgePath(top: IntArray, w: Float, h: Float): Path = Path().apply {
    moveTo(0f, h)
    for (x in top.indices step 2) lineTo(x.toFloat(), top[x].toFloat())
    lineTo(w, top[top.size - 1].toFloat())
    lineTo(w, h)
    close()
}

/**
 * One row of spruces along the near hills: flat dark silhouettes, stacked boughs that widen down the tree, each its own
 * size, close together, so they read as a forest edge rather than as separate trees.
 */
private fun DrawScope.pines(s: MountainShape, p: Pal) {
    val w = size.width
    val small = if (s.wide) 1f else 0.6f
    val treeH = max(6f, size.height / 13f * small)
    val path = Path()
    var x = 0
    var i = 0
    while (x < w) {
        val th = (treeH * (0.45f + 0.75f * unit(s.seed + 81, i))).toInt()
        val half = max(2, th / 4)
        val foot = s.near[x.coerceIn(0, s.wi - 1)] + (unit(s.seed + 82, i) * treeH * 0.6f).toInt() + th / 6
        val cx = x.toFloat()
        val tip = foot - th.toFloat()
        fun reach(t: Float) = half * t * (0.55f + 0.45f * ((t * 4f) % 1f))
        val rights = ArrayList<Offset>()
        for (k in 0 until 4) {
            val t0 = k / 4f
            val t1 = (k + 1) / 4f - 0.001f
            rights += Offset(cx + reach(t0), tip + th * t0)
            rights += Offset(cx + reach(t1), tip + th * t1)
        }
        path.moveTo(cx, tip)
        for (o in rights) path.lineTo(o.x, o.y)
        for (o in rights.asReversed()) path.lineTo(2 * cx - o.x, o.y)
        path.close()
        path.addRect(androidx.compose.ui.geometry.Rect(cx - 1.5f, foot.toFloat(), cx + 1.5f, foot + 3f))
        x += max(2, (half * (0.7f + 1.5f * unit(s.seed + 83, i))).toInt())
        i++
    }
    drawPath(path, p.pine)
}
// ---------------------------------------------------------------------------------------------
// Things that move.

private class Star(val x: Float, val y: Float, val r: Float, val phase: Float, val base: Float)
private class Puff(val x: Float, val y: Float, val rx: Float, val speed: Float, val seed: Int)

@Composable
private fun SkyMotion(s: MountainShape, p: Pal, light: SkyLight, wx: SkyWx, fall: Int, running: Boolean) {
    val stars = remember(s, light, wx) {
        val open = wx == SkyWx.Clear || wx == SkyWx.Cloudy
        val n = if (!open) 0 else when (light) { SkyLight.Night -> 200; SkyLight.Dawn -> 60; SkyLight.Dusk -> 40; else -> 0 }
        val floor = if (light == SkyLight.Night) 0.62f else 0.34f
        (0 until n).mapNotNull { i ->
            val x = (unit(s.seed + 71, i) * s.wi).toInt().coerceIn(0, s.wi - 1)
            val y = unit(s.seed + 72, i) * s.hi * floor
            if (y >= s.far[x] || y >= s.main[x]) null
            else Star(x.toFloat(), y, 0.5f + 1.1f * unit(s.seed + 74, i), unit(s.seed + 75, i) * 6.28f,
                (0.35f + 0.65f * unit(s.seed + 73, i)) * (1f - y / (s.hi * (floor + 0.08f))))
        }
    }
    val clouds = remember(s, wx) {
        val (n, big) = when (wx) { SkyWx.Cloudy -> 5 to 1f; SkyWx.Overcast -> 9 to 1.2f; SkyWx.Snow -> 9 to 1.2f; SkyWx.Storm -> 11 to 1.3f; else -> 0 to 1f }
        (0 until n).map { i ->
            val rx = s.w * (if (s.wide) 0.06f else 0.12f) * (0.8f + 0.9f * unit(s.seed + 331, i)) * big
            Puff(unit(s.seed + 332, i) * (s.w + 2 * rx), s.h * (0.05f + 0.34f * unit(s.seed + 333, i)), rx, 0.4f + 0.9f * unit(s.seed + 334, i), i)
        }
    }
    val fogBanks = remember(s, wx) {
        if (wx != SkyWx.Fog) emptyList() else (0 until 6).map { i ->
            val rx = s.w * (if (s.wide) 0.22f else 0.45f) * (0.8f + 0.6f * unit(s.seed + 341, i))
            Puff(unit(s.seed + 342, i) * (s.w + 2 * rx), s.h * (0.40f + 0.12f * i), rx, 0.5f + 0.7f * unit(s.seed + 343, i), i)
        }
    }
    val moves = stars.isNotEmpty() || clouds.isNotEmpty() || fogBanks.isNotEmpty() || wx == SkyWx.Snow || wx == SkyWx.Storm
    var nanos by remember { mutableLongStateOf(0L) }
    LaunchedEffect(running, moves) {
        if (running && moves) {
            val t0 = withFrameNanos { it }
            while (true) withFrameNanos { nanos = it - t0 }
        }
    }
    if (!moves) return
    Canvas(Modifier.fillMaxSize()) {
        val sec = nanos / 1_000_000_000f
        val w = size.width
        val h = size.height
        val px = density
        for (st in stars) {
            val tw = 0.65f + 0.35f * sin(sec * 1.6f + st.phase)
            drawCircle(Color.White.copy(alpha = (st.base * tw).coerceIn(0f, 1f)), st.r * px, Offset(st.x * w / s.w, st.y * h / s.h))
        }
        for (c in clouds) drawPuff(c, sec, w, h, s, p.cloud, p.cloudDark, if (wx == SkyWx.Cloudy) 0.55f else 0.38f)
        for (c in fogBanks) drawPuff(c, sec, w, h, s, p.fog, p.fog, 0.30f)
        when (wx) {
            SkyWx.Snow -> snow(s, sec, fall, if (light == SkyLight.Night) Color(0xFFBFCDEB) else Color.White)
            SkyWx.Storm -> rain(s, sec)
            else -> {}
        }
    }
}

private fun DrawScope.drawPuff(c: Puff, sec: Float, w: Float, h: Float, s: MountainShape, light: Color, dark: Color, alpha: Float) {
    val span = s.w + 2 * c.rx
    val cx = ((c.x + sec * c.speed * 6f * density) % span) - c.rx
    val sx = w / s.w
    val sy = h / s.h
    // soft cumulus: overlapping round puffs, each fading out at the edge, a darker belly underneath, lit on top
    val base = c.y * sy
    val unitR = c.rx * sx * 0.30f
    val n = 7
    for (k in 0 until n) {
        val t = (k + 0.5f) / n                      // 0..1 across the cloud
        val arch = 1f - (2f * t - 1f) * (2f * t - 1f)   // tall in the middle
        val r = unitR * (0.7f + 0.9f * arch) * (0.85f + 0.3f * unit(c.seed + 5, k))
        val x = (cx - c.rx + 2f * c.rx * t) * sx
        val y = base - r * (0.25f + 0.55f * arch)
        drawCircle(Brush.radialGradient(0f to dark.copy(alpha = alpha * 0.9f), 0.55f to dark.copy(alpha = alpha * 0.55f), 1f to Color.Transparent, center = Offset(x, y + r * 0.35f), radius = r * 1.05f), r * 1.05f, Offset(x, y + r * 0.35f))
    }
    for (k in 0 until n) {
        val t = (k + 0.5f) / n
        val arch = 1f - (2f * t - 1f) * (2f * t - 1f)
        val r = unitR * (0.7f + 0.9f * arch) * (0.85f + 0.3f * unit(c.seed + 5, k))
        val x = (cx - c.rx + 2f * c.rx * t) * sx
        val y = base - r * (0.25f + 0.55f * arch) - r * 0.15f
        drawCircle(Brush.radialGradient(0f to light.copy(alpha = alpha), 0.6f to light.copy(alpha = alpha * 0.7f), 1f to Color.Transparent, center = Offset(x, y), radius = r), r, Offset(x, y))
    }
}

private fun DrawScope.snow(s: MountainShape, sec: Float, fall: Int, color: Color) {
    val px = density
    val w = size.width
    val h = size.height
    val per = when (fall) { 0 -> 1800f; 2 -> 220f; else -> 430f }
    val n = ((w / px) * (h / px) / per).toInt().coerceIn(30, 600)
    val speedK = when (fall) { 0 -> 0.7f; 2 -> 1.5f; else -> 1f }
    for (i in 0 until n) {
        val z = unit(s.seed + 401, i)
        val x0 = unit(s.seed + 402, i) * w
        val y0 = unit(s.seed + 403, i) * h
        val r = (0.5f + 1.6f * z * z) * px
        val speed = (26f + 62f * z) * px * speedK
        val y = (y0 + sec * speed) % h
        val x = ((x0 + sin(sec * (0.6f + 0.5f * z) + i) * (10f + 16f * z) * px + sec * 7f * z * px) % w + w) % w
        drawCircle(color.copy(alpha = 0.30f + 0.60f * z), r, Offset(x, y))
    }
}

private fun DrawScope.rain(s: MountainShape, sec: Float) {
    val px = density
    val w = size.width
    val h = size.height
    val n = ((w / px) * (h / px) / 900f).toInt().coerceIn(30, 400)
    val color = Color(0xFFB8C6E0)
    for (i in 0 until n) {
        val x0 = unit(s.seed + 411, i) * w
        val y0 = unit(s.seed + 412, i) * h
        val len = (10f + 14f * unit(s.seed + 413, i)) * px
        val speed = 520f * px * (0.8f + 0.4f * unit(s.seed + 414, i))
        val y = (y0 + sec * speed) % (h + len) - len
        val x = (x0 - sec * speed / 3f) % w
        val xx = if (x < 0) x + w else x
        drawLine(color.copy(alpha = 0.35f), Offset(xx, y), Offset(xx - len / 3f, y + len), strokeWidth = 1.1f * px)
    }
}
