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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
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
import kotlin.math.min
import kotlin.random.Random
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
        // glow sizes follow the SHORTER side, so a wide landscape screen is not flooded with light
        val s = min(w, h)
        val a = p * 2f * PI.toFloat()
        fun blob(c: Offset, r: Float, color: Color) =
            drawCircle(Brush.radialGradient(listOf(color, Color.Transparent), c, r), r, c)
        // dark and cold: deep navy glows only, so the frost on the cards is what catches the eye
        blob(Offset(w * (0.18f + 0.16f * sin(a)), h * (0.14f + 0.06f * cos(a))), s * 0.95f, Ice.Blue.copy(alpha = 0.24f))
        blob(Offset(w * (0.85f + 0.10f * cos(a * 2)), h * (0.38f + 0.08f * sin(a))), s * 0.85f, Ice.Slate.copy(alpha = 0.55f))
        blob(Offset(w * (0.30f + 0.20f * cos(a)), h * (0.66f + 0.07f * sin(a * 2))), s * 0.90f, Color(0xFF1E3A8A).copy(alpha = 0.30f))
        blob(Offset(w * (0.75f + 0.12f * sin(a)), h * (0.92f + 0.04f * cos(a))), s * 0.80f, Ice.Cyan.copy(alpha = 0.10f))
        // small bright shards of light: what the glass bends as they drift behind the cards
        blob(Offset(w * (0.50f + 0.32f * sin(a * 1.5f)), h * (0.26f + 0.20f * cos(a))), s * 0.34f, Ice.Cyan.copy(alpha = 0.32f))
        blob(Offset(w * (0.22f + 0.26f * cos(a * 2f)), h * (0.68f + 0.16f * sin(a * 1.3f))), s * 0.30f, Ice.Glow.copy(alpha = 0.24f))
        blob(Offset(w * (0.80f + 0.14f * sin(a * 2f)), h * (0.52f + 0.18f * cos(a * 1.7f))), s * 0.28f, Ice.Pale.copy(alpha = 0.22f))
    }
}

private val GlassStyle = HazeStyle(
    backgroundColor = Ice.Navy,
    tint = HazeTint(Color(0xFF7DD3FC).copy(alpha = 0.10f)),
    blurRadius = 24.dp,
    noiseFactor = 0.18f, // frost grain
)

private class Branch(val at: Float, val turn: Float, val len: Float)
private class Crack(val angle: Float, val len: Float, val alpha: Float, val branches: List<Branch>)
private class Cluster(val right: Boolean, val bottom: Boolean, val cracks: List<Crack>)

/** Random frost: one or two clusters growing in from card corners, with branching cracks. */
private class FrostPattern(val clusters: List<Cluster>) {
    companion object {
        fun random(r: Random = Random(System.nanoTime())): FrostPattern {
            fun cluster(small: Boolean): Cluster {
                val n = if (small) r.nextInt(3, 6) else r.nextInt(5, 10)
                val reach = if (small) 0.5f else 1f
                val cracks = List(n) {
                    Crack(
                        angle = r.nextFloat() * 80f + 5f,          // always grows inward
                        len = (0.14f + r.nextFloat() * 0.32f) * reach,
                        alpha = 0.08f + r.nextFloat() * 0.10f,
                        branches = List(r.nextInt(0, 3)) {
                            Branch(
                                at = 0.35f + r.nextFloat() * 0.5f,
                                turn = (if (r.nextBoolean()) 1 else -1) * (20f + r.nextFloat() * 40f),
                                len = 0.2f + r.nextFloat() * 0.3f,
                            )
                        },
                    )
                }
                return Cluster(r.nextBoolean(), r.nextBoolean(), cracks)
            }
            val list = mutableListOf(cluster(false))
            if (r.nextInt(3) == 0) list += cluster(true) // sometimes a second, smaller patch
            return FrostPattern(list)
        }
    }
}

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
    val shape = RoundedCornerShape(Dim.cardRadius)
    // Saved per list item, so they survive the card scrolling off-screen and back:
    // each card keeps its own cracks and plays its entrance only once.
    val seed = rememberSaveable { System.nanoTime() }
    val frost = remember(seed) { FrostPattern.random(Random(seed)) }
    var entered by rememberSaveable { mutableStateOf(false) }
    val enter = remember { Animatable(if (entered) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!entered) {
            kotlinx.coroutines.delay(index * 55L)
            enter.animateTo(1f, tween(520, easing = FastOutSlowInEasing))
            entered = true
        }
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
                    listOf(Color(0xFFE0F2FE).copy(alpha = 0.16f), Color(0xFF7DD3FC).copy(alpha = 0.03f)),
                ),
            )
            .drawBehind {
                val w = size.width
                val h = size.height
                // frosted edges: ice builds up toward the rim, the centre stays clearer
                drawRect(
                    Brush.radialGradient(
                        listOf(Color.Transparent, Color.Transparent, Ice.Glow.copy(alpha = 0.22f)),
                        center = Offset(w / 2, h / 2),
                        radius = maxOf(w, h) * 0.72f,
                    ),
                )
                // two glass streaks catching light across the face
                val wide = Path().apply {
                    moveTo(w * 0.15f, 0f); lineTo(w * 0.40f, 0f); lineTo(0f, h * 0.60f); lineTo(0f, h * 0.34f); close()
                }
                drawPath(wide, Brush.linearGradient(listOf(Color.White.copy(alpha = 0.16f), Color.White.copy(alpha = 0.02f)), Offset(w * 0.3f, 0f), Offset(0f, h * 0.5f)))
                val thin = Path().apply {
                    moveTo(w * 0.50f, 0f); lineTo(w * 0.58f, 0f); lineTo(0f, h * 0.92f); lineTo(0f, h * 0.80f); close()
                }
                drawPath(thin, Color.White.copy(alpha = 0.05f))
                // inner bevel: the thickness of the glass
                val inset = 5f
                drawRoundRect(
                    Color.White.copy(alpha = 0.12f), Offset(inset, inset), Size(w - 2 * inset, h - 2 * inset),
                    CornerRadius(Dim.cardRadius.toPx() - inset), style = Stroke(1.5f),
                )
            }
            // frost crystals creeping in from the top-right corner
            .drawBehind {
                val ice = Color(0xFFE0F2FE)
                val base = min(size.width, size.height)
                frost.clusters.forEach { cl ->
                    val ox = if (cl.right) size.width else 0f
                    val oy = if (cl.bottom) size.height else 0f
                    val sx = if (cl.right) -1f else 1f
                    val sy = if (cl.bottom) -1f else 1f
                    cl.cracks.forEach { c ->
                        val rad = c.angle * PI.toFloat() / 180f
                        val len = base * c.len
                        val dx = cos(rad) * sx
                        val dy = sin(rad) * sy
                        drawLine(ice.copy(alpha = c.alpha), Offset(ox, oy), Offset(ox + dx * len, oy + dy * len), 1.4f)
                        c.branches.forEach { b ->
                            val px = ox + dx * len * b.at
                            val py = oy + dy * len * b.at
                            val br = (c.angle + b.turn) * PI.toFloat() / 180f
                            drawLine(
                                ice.copy(alpha = c.alpha * 0.7f), Offset(px, py),
                                Offset(px + cos(br) * sx * len * b.len, py + sin(br) * sy * len * b.len), 1f,
                            )
                        }
                    }
                }
            }
            // specular sheen: light catching the top-left corner of the ice
            .background(
                Brush.radialGradient(
                    listOf(Color.White.copy(alpha = 0.20f), Color.Transparent),
                    center = Offset.Zero,
                    radius = 460f,
                ),
            )
            .border(
                Dim.rim,
                Brush.linearGradient(
                    listOf(Color.White.copy(alpha = 0.95f), Ice.Pale.copy(alpha = 0.14f), Ice.Pale.copy(alpha = 0.50f)),
                ),
                shape,
            )
            .padding(Dim.cardPad),
    ) {
        // Title on its own row, content in the space that is left: nothing can sit on the title.
        Column(Modifier.fillMaxSize()) {
            if (title != null) {
                val compact = LocalCompact.current
                Text(
                    title.uppercase(),
                    color = Ice.Pale,
                    fontSize = if (compact) 10.sp else 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = if (compact) 1.sp else 1.6.sp,
                    maxLines = 1,
                    softWrap = false,
                )
                Spacer(Modifier.height(Dim.titleGap))
            }
            Box(Modifier.weight(1f).fillMaxWidth()) { content() }
        }
    }
}
