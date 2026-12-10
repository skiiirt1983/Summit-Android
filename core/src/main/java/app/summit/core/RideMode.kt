package app.summit.core

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate

/**
 * How the rider gets around: "ski", "board" (snowboard) or "sled" (snowmobile). Asked once at the first start, changeable
 * in Settings or with the sled icon on the Mountain page. Snowmobile mode shows every place with weather facts only and
 * the heights Summit / Staging / Base, which the rider can set.
 */
object RideMode {
    var mode by mutableStateOf<String?>(null); private set
    var loaded by mutableStateOf(false); private set
    val chosen get() = mode != null
    val sled get() = mode == "sled"

    fun init(ctx: Context) {
        if (loaded) return
        mode = ctx.getSharedPreferences("summit_ride", Context.MODE_PRIVATE).getString("mode", null)
        loaded = true
    }

    fun set(ctx: Context, m: String) {
        mode = m
        ctx.getSharedPreferences("summit_ride", Context.MODE_PRIVATE).edit().putString("mode", m).apply()
    }
}

/** Simple line icons for the three ways of riding: "sled", "ski", "board". */
@androidx.compose.runtime.Composable
fun RideIcon(kind: String, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val u = size.minDimension / 100f
        val w = 5.5f * u
        val st = Stroke(w, cap = StrokeCap.Round, join = StrokeJoin.Round)
        fun p(x: Float, y: Float) = Offset(x * u, y * u)
        when (kind) {
            "sled" -> {
                // track, body, windshield, handlebar and front ski
                drawRoundRect(color, p(34f, 66f), Size(44f * u, 14f * u), CornerRadius(7f * u), style = st)
                val body = Path().apply {
                    moveTo(14f * u, 62f * u); lineTo(30f * u, 44f * u); lineTo(62f * u, 40f * u); lineTo(84f * u, 52f * u); lineTo(84f * u, 64f * u)
                }
                drawPath(body, color, style = st)
                val shield = Path().apply { moveTo(34f * u, 44f * u); lineTo(30f * u, 26f * u); lineTo(42f * u, 24f * u) }
                drawPath(shield, color, style = st)
                drawLine(color, p(46f, 40f), p(46f, 30f), w, StrokeCap.Round)
                drawLine(color, p(40f, 30f), p(54f, 30f), w, StrokeCap.Round)
                val ski = Path().apply { moveTo(6f * u, 70f * u); quadraticTo(4f * u, 80f * u, 16f * u, 80f * u); lineTo(34f * u, 80f * u) }
                drawPath(ski, color, style = st)
            }
            "ski" -> {
                rotate(28f, p(50f, 50f)) {
                    for (x in listOf(38f, 62f)) {
                        val s = Path().apply { moveTo(x * u, 96f * u); lineTo(x * u, 14f * u); quadraticTo(x * u, 4f * u, (x + 6f) * u, 4f * u) }
                        drawPath(s, color, style = st)
                    }
                }
            }
            else -> {
                rotate(28f, p(50f, 50f)) {
                    drawRoundRect(color, p(38f, 6f), Size(24f * u, 88f * u), CornerRadius(12f * u), style = st)
                    drawLine(color, p(38f, 34f), p(62f, 34f), w * 0.8f, StrokeCap.Round)
                    drawLine(color, p(38f, 66f), p(62f, 66f), w * 0.8f, StrokeCap.Round)
                }
            }
        }
    }
}
