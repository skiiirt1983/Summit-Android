package app.summit.core

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** The "Frosted Glacier" palette from the original Home Screen brief. */
object Ice {
    val White = Color(0xFFF8FAFC)
    val Glow = Color(0xFFE0F2FE)
    val Pale = Color(0xFFBAE6FD)
    val Cyan = Color(0xFF38BDF8)
    val Blue = Color(0xFF0284C7)
    val Slate = Color(0xFF1E3A5F)
    val Navy = Color(0xFF0A192F)
    val Amber = Color(0xFFF97316)
    val Gold = Color(0xFFFEF08A)
}

/**
 * Slowly drifting glowing light behind everything. Black base (OLED), moving colour fields
 * that the glass cards blur, so the frost has something real to refract.
 * This is the haze SOURCE: cards must be siblings of it, never children.
 */
@Composable
fun AuroraBackground(hazeState: HazeState, modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition(label = "aurora")
    val p by t.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(45_000, easing = LinearEasing)),
        label = "aurora-phase",
    )
    Canvas(modifier.fillMaxSize().hazeSource(hazeState)) {
        drawRect(Color.Black)
        val w = size.width
        val h = size.height
        val a = p * 2f * PI.toFloat()
        fun blob(c: Offset, r: Float, color: Color) =
            drawCircle(Brush.radialGradient(listOf(color, Color.Transparent), c, r), r, c)
        blob(Offset(w * (0.18f + 0.16f * sin(a)), h * (0.14f + 0.06f * cos(a))), w * 0.95f, Ice.Cyan.copy(alpha = 0.42f))
        blob(Offset(w * (0.85f + 0.10f * cos(a * 2)), h * (0.38f + 0.08f * sin(a))), w * 0.85f, Ice.Blue.copy(alpha = 0.45f))
        blob(Offset(w * (0.30f + 0.20f * cos(a)), h * (0.66f + 0.07f * sin(a * 2))), w * 0.90f, Color(0xFF4F46E5).copy(alpha = 0.34f))
        blob(Offset(w * (0.75f + 0.12f * sin(a)), h * (0.92f + 0.04f * cos(a))), w * 0.80f, Color(0xFF14B8A6).copy(alpha = 0.30f))
    }
}

private val GlassStyle = HazeStyle(
    backgroundColor = Ice.Navy,
    tint = HazeTint(Color(0xFF7DD3FC).copy(alpha = 0.10f)),
    blurRadius = 26.dp,
    noiseFactor = 0.05f,
)

/**
 * A frosted-ice card: blurs what is behind it, with a lit rim, a top sheen and a soft entrance.
 * [index] staggers the entrance.
 */
@Composable
fun GlassCard(
    hazeState: HazeState,
    modifier: Modifier = Modifier,
    title: String? = null,
    index: Int = 0,
    content: @Composable BoxScope.() -> Unit,
) {
    val shape = RoundedCornerShape(26.dp)
    val enter = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(index * 55L)
        enter.animateTo(1f, tween(520, easing = FastOutSlowInEasing))
    }
    Box(
        modifier
            .graphicsLayer {
                alpha = enter.value
                translationY = (1f - enter.value) * 36f
                scaleX = 0.96f + 0.04f * enter.value
                scaleY = 0.96f + 0.04f * enter.value
            }
            .clip(shape)
            .hazeEffect(hazeState, GlassStyle)
            .background(
                Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = 0.13f), Color.White.copy(alpha = 0.03f)),
                ),
            )
            .border(
                1.2.dp,
                Brush.linearGradient(
                    listOf(Ice.Glow.copy(alpha = 0.80f), Ice.Pale.copy(alpha = 0.10f), Ice.Pale.copy(alpha = 0.32f)),
                ),
                shape,
            )
            .padding(16.dp),
    ) {
        content()
        if (title != null) {
            Text(
                title.uppercase(),
                color = Ice.Pale,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.6.sp,
                modifier = Modifier.align(Alignment.TopStart),
            )
        }
    }
}
