package app.summit.mountain

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import kotlin.math.exp
import kotlin.random.Random

private fun isSnow(code: Int) = code in 71..77 || code == 85 || code == 86
private fun isRain(code: Int) = code in 51..67 || code in 80..82 || code >= 95

/**
 * The painted mountain: sky by the weather and time of day, three ridges whose shape is seeded
 * by the resort's name (so each resort is recognisably its own), snow on the tops, flakes when
 * it is snowing. Static: it is drawn once, not animated, so it costs nothing while scrolling.
 */
@Composable
fun MountainArt(name: String, code: Int, isDay: Boolean, modifier: Modifier = Modifier) {
    Canvas(modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val sky = when {
            !isDay -> listOf(Color(0xFF040A1C), Color(0xFF17294F))
            isSnow(code) -> listOf(Color(0xFF55667A), Color(0xFFBCC8D4))
            code >= 3 || isRain(code) -> listOf(Color(0xFF47596E), Color(0xFFA3B4C5))
            else -> listOf(Color(0xFF1B6BB5), Color(0xFFA9D9FF))
        }
        drawRect(Brush.verticalGradient(sky))

        val rnd = Random(name.hashCode())
        if (!isDay) repeat(40) {
            drawCircle(Color.White.copy(alpha = 0.3f + rnd.nextFloat() * 0.6f), 1.2f + rnd.nextFloat() * 1.8f,
                Offset(rnd.nextFloat() * w, rnd.nextFloat() * h * 0.5f))
        }

        // far, middle, near ridge: base line, height, where the main peak stands, colour
        ridge(rnd, w, h, 0.62f, 0.30f, 0.30f, Color(0xFF3F6488))
        ridge(rnd, w, h, 0.74f, 0.42f, 0.70f, Color(0xFF244563))
        ridge(rnd, w, h, 0.90f, 0.58f, 0.52f, Color(0xFF0F2036))

        // a little forest edge along the bottom
        val trees = Path().apply {
            moveTo(0f, h)
            var x = 0f
            while (x < w) {
                val th = h * (0.06f + rnd.nextFloat() * 0.05f)
                lineTo(x, h - th * 0.3f)
                lineTo(x + w * 0.012f, h - th)
                lineTo(x + w * 0.024f, h - th * 0.3f)
                x += w * 0.024f
            }
            lineTo(w, h)
            close()
        }
        drawPath(trees, Color(0xFF07111F))

        if (isSnow(code)) repeat(70) {
            drawCircle(Color.White.copy(alpha = 0.5f + rnd.nextFloat() * 0.5f), 1.5f + rnd.nextFloat() * 2.5f,
                Offset(rnd.nextFloat() * w, rnd.nextFloat() * h))
        }
    }
}

/** One ridge: a bell-shaped main peak at [peakAt] plus seeded jaggedness, snow-capped at the top. */
private fun DrawScope.ridge(rnd: Random, w: Float, h: Float, baseFrac: Float, heightFrac: Float, peakAt: Float, color: Color) {
    val n = 28
    val base = h * baseFrac
    val amp = h * heightFrac
    var topY = base
    val pts = (0..n).map { i ->
        val fx = i / n.toFloat()
        val bell = exp(-((fx - peakAt) * (fx - peakAt)) / 0.045f)
        val y = base - amp * (0.18f * rnd.nextFloat() + 0.82f * bell) + h * 0.02f * (rnd.nextFloat() - 0.5f)
        if (y < topY) topY = y
        Offset(fx * w, y)
    }
    val path = Path().apply {
        moveTo(0f, h)
        pts.forEach { lineTo(it.x, it.y) }
        lineTo(w, h)
        close()
    }
    drawPath(path, color)
    // snow: white at the very top fading out over the upper third of the ridge
    drawPath(
        path,
        Brush.verticalGradient(
            0f to Color.White.copy(alpha = 0.92f),
            0.55f to Color.White.copy(alpha = 0.0f),
            startY = topY,
            endY = topY + (base - topY) * 0.75f + 1f,
        ),
    )
}
