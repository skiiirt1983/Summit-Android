package app.summit.core

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas as GCanvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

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

// ---------------------------------------------------------------------------------------------
// Backdrop: slowly drifting cold light. Cards draw their own patch of the SAME light (see
// GlassCard), shifted by their position on screen, so it looks like it is seen through the glass.
// This replaced a live blur of the backdrop behind every card, which cost about 30 ms a frame on
// a real phone (measured: 46% janky frames with it, under 4% without).
// ---------------------------------------------------------------------------------------------

class Blob(val center: Offset, val radius: Float, val brush: Brush)

@Stable
class AuroraState {
    /** 0..1, advances in small steps (twice a second), not every frame. */
    var phase by mutableFloatStateOf(0f)
    var size by mutableStateOf(Size.Zero)

    private var keyPhase = -1f
    private var keySize = Size.Zero
    private var cache: ImageBitmap? = null

    /**
     * The glows rendered ONCE into a small transparent image (1/[SCALE] of the screen), redrawn
     * only when the phase steps or the screen size changes. Everything else just draws slices of
     * it: one textured quad per card per frame instead of seven huge gradients.
     */
    fun image(): ImageBitmap? {
        val p = phase
        val sz = size
        if (sz.width <= 0f || sz.height <= 0f) return null
        if (p != keyPhase || sz != keySize) {
            cache = render(p, sz)
            keyPhase = p
            keySize = sz
        }
        return cache
    }

    private fun render(p: Float, sz: Size): ImageBitmap {
        val sw = max(1, (sz.width / SCALE).roundToInt())
        val sh = max(1, (sz.height / SCALE).roundToInt())
        val small = Size(sw.toFloat(), sh.toFloat())
        val bmp = ImageBitmap(sw, sh)
        // build() works from the size it is given, so the small image has the same layout as the
        // full screen, just scaled down
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, GCanvas(bmp), small) {
            build(p, small).forEach { drawCircle(it.brush, it.radius, it.center) }
        }
        return bmp
    }

    companion object {
        const val SCALE = 8f
    }

    private fun build(p: Float, size: Size): List<Blob> {
        if (size.width <= 0f || size.height <= 0f) return emptyList()
        val w = size.width
        val h = size.height
        // glow sizes follow the SHORTER side, so a wide landscape screen is not flooded with light
        val s = min(w, h)
        val a = p * 2f * PI.toFloat()
        fun blob(c: Offset, r: Float, color: Color) =
            Blob(c, r, Brush.radialGradient(listOf(color, Color.Transparent), c, r))
        return listOf(
            // dark and cold: deep navy glows, so the frost on the cards is what catches the eye
            blob(Offset(w * (0.18f + 0.16f * sin(a)), h * (0.14f + 0.06f * cos(a))), s * 0.95f, Ice.Blue.copy(alpha = 0.24f)),
            blob(Offset(w * (0.85f + 0.10f * cos(a * 2)), h * (0.38f + 0.08f * sin(a))), s * 0.85f, Ice.Slate.copy(alpha = 0.55f)),
            blob(Offset(w * (0.30f + 0.20f * cos(a)), h * (0.66f + 0.07f * sin(a * 2))), s * 0.90f, Color(0xFF1E3A8A).copy(alpha = 0.30f)),
            blob(Offset(w * (0.75f + 0.12f * sin(a)), h * (0.92f + 0.04f * cos(a))), s * 0.80f, Ice.Cyan.copy(alpha = 0.10f)),
            // small bright shards of light: what the glass seems to bend as they drift past
            blob(Offset(w * (0.50f + 0.32f * sin(a * 1.5f)), h * (0.26f + 0.20f * cos(a))), s * 0.34f, Ice.Cyan.copy(alpha = 0.32f)),
            blob(Offset(w * (0.22f + 0.26f * cos(a * 2f)), h * (0.68f + 0.16f * sin(a * 1.3f))), s * 0.30f, Ice.Glow.copy(alpha = 0.24f)),
            blob(Offset(w * (0.80f + 0.14f * sin(a * 2f)), h * (0.52f + 0.18f * cos(a * 1.7f))), s * 0.28f, Ice.Pale.copy(alpha = 0.22f)),
        )
    }
}

@Composable
fun rememberAuroraState(): AuroraState {
    val st = remember { AuroraState() }
    LaunchedEffect(st) {
        while (true) {
            delay(500)
            if (Perf.step) st.phase = (st.phase + 1f / 180f) % 1f // 90 s per cycle
        }
    }
    return st
}

/** Full-screen backdrop: OLED black plus the drifting glows. */
@Composable
fun AuroraBackground(aurora: AuroraState, modifier: Modifier = Modifier) {
    Canvas(
        modifier.fillMaxSize().onSizeChanged { aurora.size = Size(it.width.toFloat(), it.height.toFloat()) },
    ) {
        drawRect(Color.Black)
        aurora.image()?.let {
            drawImage(it, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()), filterQuality = FilterQuality.Low)
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Frost
// ---------------------------------------------------------------------------------------------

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

private class Seg(val x1: Float, val y1: Float, val x2: Float, val y2: Float, val a: Float, val wd: Float)

/** A small tile of random speckle, drawn repeated over the glass as frost grain. */
private val FrostGrain by lazy {
    val n = 128
    val rnd = Random(7)
    val px = IntArray(n * n) {
        val v = rnd.nextInt(256)
        android.graphics.Color.argb(rnd.nextInt(256), v, v, v)
    }
    android.graphics.Bitmap.createBitmap(px, n, n, android.graphics.Bitmap.Config.ARGB_8888).asImageBitmap()
}

/**
 * Everything painted on the face of a card, built ONCE per card size (paths, gradients and frost
 * lines are cached) and only replayed on each frame: no allocation while scrolling.
 * Also gives the card depth: a chamfered glass edge (bright top-left, cool bottom-right), a
 * shaded lower edge, and a hot specular line along the top.
 */
private fun Modifier.iceSurface(frost: FrostPattern): Modifier = drawWithCache {
    val w = size.width
    val h = size.height
    val r = Dim.cardRadius.toPx()
    val bs = 6.dp.toPx()

    val grain = ShaderBrush(ImageShader(FrostGrain, TileMode.Repeated, TileMode.Repeated))
    val frostedEdge = Brush.radialGradient(
        listOf(Color.Transparent, Color.Transparent, Ice.Glow.copy(alpha = 0.22f)),
        center = Offset(w / 2, h / 2), radius = maxOf(w, h) * 0.72f,
    )
    val wide = Path().apply {
        moveTo(w * 0.15f, 0f); lineTo(w * 0.40f, 0f); lineTo(0f, h * 0.60f); lineTo(0f, h * 0.34f); close()
    }
    val wideBrush = Brush.linearGradient(
        listOf(Color.White.copy(alpha = 0.16f), Color.White.copy(alpha = 0.02f)), Offset(w * 0.3f, 0f), Offset(0f, h * 0.5f),
    )
    val thin = Path().apply {
        moveTo(w * 0.50f, 0f); lineTo(w * 0.58f, 0f); lineTo(0f, h * 0.92f); lineTo(0f, h * 0.80f); close()
    }
    val lowerShade = Brush.verticalGradient(
        listOf(Color.Transparent, Color.Black.copy(alpha = 0.34f)), startY = h * 0.60f, endY = h,
    )
    val bevel = Brush.linearGradient(
        listOf(Color.White.copy(alpha = 0.75f), Color.White.copy(alpha = 0.08f), Ice.Cyan.copy(alpha = 0.06f), Ice.Cyan.copy(alpha = 0.40f)),
        Offset.Zero, Offset(w, h),
    )
    val topLine = Brush.horizontalGradient(
        listOf(Color.Transparent, Color.White.copy(alpha = 0.95f), Color.Transparent), startX = r * 0.8f, endX = w - r * 0.8f,
    )

    val segs = ArrayList<Seg>()
    val base = min(w, h)
    frost.clusters.forEach { cl ->
        val ox = if (cl.right) w else 0f
        val oy = if (cl.bottom) h else 0f
        val sx = if (cl.right) -1f else 1f
        val sy = if (cl.bottom) -1f else 1f
        cl.cracks.forEach { c ->
            val rad = c.angle * PI.toFloat() / 180f
            val len = base * c.len
            val dx = cos(rad) * sx
            val dy = sin(rad) * sy
            segs += Seg(ox, oy, ox + dx * len, oy + dy * len, c.alpha, 1.4f)
            c.branches.forEach { b ->
                val px = ox + dx * len * b.at
                val py = oy + dy * len * b.at
                val br = (c.angle + b.turn) * PI.toFloat() / 180f
                segs += Seg(px, py, px + cos(br) * sx * len * b.len, py + sin(br) * sy * len * b.len, c.alpha * 0.7f, 1f)
            }
        }
    }
    val ice = Color(0xFFE0F2FE)

    onDrawBehind {
        if (!Perf.ice) return@onDrawBehind
        drawRect(grain, alpha = 0.09f)
        drawRect(frostedEdge)
        drawPath(wide, wideBrush)
        drawPath(thin, Color.White.copy(alpha = 0.05f))
        segs.forEach { drawLine(ice.copy(alpha = it.a), Offset(it.x1, it.y1), Offset(it.x2, it.y2), it.wd) }
        drawRect(lowerShade)
        // glass thickness: a chamfered edge that catches light top-left and glows cold bottom-right
        drawRoundRect(bevel, Offset(bs / 2, bs / 2), Size(w - bs, h - bs), CornerRadius(r - bs / 2), style = Stroke(bs))
        drawRoundRect(
            Color.White.copy(alpha = 0.16f), Offset(bs, bs), Size(w - 2 * bs, h - 2 * bs), CornerRadius(r - bs), style = Stroke(1.2f),
        )
        drawLine(topLine, Offset(r * 0.8f, 2f), Offset(w - r * 0.8f, 2f), 3f)
    }
}

// ---------------------------------------------------------------------------------------------
// The card
// ---------------------------------------------------------------------------------------------

/**
 * A frosted-ice card with depth: soft cold shadow, chamfered glass edge, grain, cracks, and the
 * backdrop's light drawn through it. [index] staggers the entrance.
 */
@Composable
fun GlassCard(
    aurora: AuroraState,
    modifier: Modifier = Modifier,
    title: String? = null,
    index: Int = 0,
    inset: androidx.compose.ui.unit.Dp = Dim.cardPad,
    content: @Composable BoxScope.() -> Unit,
) {
    val shape = RoundedCornerShape(Dim.cardRadius)
    // Saved per card, so they survive recomposition and rotation: each card keeps its own
    // cracks and plays its entrance only once.
    val seed = rememberSaveable { System.nanoTime() }
    val frost = remember(seed) { FrostPattern.random(Random(seed)) }
    var entered by rememberSaveable { mutableStateOf(false) }
    val enter = remember { Animatable(if (entered) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!entered) {
            delay(index * 55L)
            enter.animateTo(1f, tween(520, easing = FastOutSlowInEasing))
            entered = true
        }
    }
    // Plain array, not state: moving it must not redraw the card on every scroll frame. The glow
    // patch refreshes whenever the backdrop steps (twice a second) or the layout changes.
    val pos = remember { floatArrayOf(0f, 0f) }
    Box(
        modifier
            .graphicsLayer {
                alpha = enter.value
                translationY = (1f - enter.value) * 36f
                scaleX = 0.96f + 0.04f * enter.value
                scaleY = 0.96f + 0.04f * enter.value
            }
            // soft cold glow under and around the card lifts it off the page
            .shadow(if (Perf.shadow) 14.dp else 0.dp, shape, clip = false, ambientColor = Ice.Cyan.copy(alpha = 0.6f), spotColor = Color.Black)
            .clip(shape)
            .onGloballyPositioned { val o = it.positionInRoot(); pos[0] = o.x; pos[1] = o.y }
            // the backdrop's light as seen through the glass: same glows, shifted by where the
            // card sits on screen, over a deep navy base
            .drawBehind {
                if (!Perf.face) return@drawBehind
                drawRect(Ice.Navy)
                aurora.image()?.let { img ->
                    val k = AuroraState.SCALE
                    drawImage(
                        img,
                        srcOffset = IntOffset((pos[0] / k).roundToInt(), (pos[1] / k).roundToInt()),
                        srcSize = IntSize(ceil(size.width / k).toInt(), ceil(size.height / k).toInt()),
                        dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
                        filterQuality = FilterQuality.Low,
                    )
                }
            }
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFFE0F2FE).copy(alpha = 0.16f), Color(0xFF7DD3FC).copy(alpha = 0.03f)),
                ),
            )
            // specular sheen: light catching the top-left corner of the ice
            .background(
                Brush.radialGradient(
                    listOf(Color.White.copy(alpha = 0.20f), Color.Transparent),
                    center = Offset.Zero,
                    radius = 460f,
                ),
            )
            .border(
                1.5.dp,
                Brush.linearGradient(
                    listOf(Color.White.copy(alpha = 1f), Ice.Pale.copy(alpha = 0.14f), Ice.Pale.copy(alpha = 0.60f)),
                ),
                shape,
            )
    ) {
        // The ice surface is static, so it gets its own offscreen layer: the GPU draws it once into
        // a texture and just composites that on every frame (measured as the biggest frame cost
        // when it was repainted each time).
        Box(
            Modifier.matchParentSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .iceSurface(frost),
        )
        // Title on its own row, content in the space that is left: nothing can sit on the title.
        Column(Modifier.fillMaxSize().padding(inset)) {
            if (title != null) {
                val compact = LocalCompact.current
                // shrinks a little rather than being cut off
                androidx.compose.foundation.text.BasicText(
                    title.uppercase(),
                    style = androidx.compose.ui.text.TextStyle(
                        color = Ice.Pale, fontWeight = FontWeight.SemiBold,
                        letterSpacing = if (compact) 1.sp else 1.6.sp,
                    ),
                    maxLines = 1,
                    softWrap = false,
                    autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(
                        minFontSize = 7.sp, maxFontSize = if (compact) 10.sp else 11.sp, stepSize = 0.5.sp),
                )
                Spacer(Modifier.height(Dim.titleGap))
            }
            Box(Modifier.weight(1f).fillMaxWidth()) { content() }
        }
    }
}
