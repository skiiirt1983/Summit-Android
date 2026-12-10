package app.summit.core

import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * A small frosted button plate: it reads as a button (rounded glass with a lit top edge) and
 * it presses in and brightens while a finger is on it.
 */
@Composable
fun GlassButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(14.dp),
    lit: Boolean = false,
    plate: Boolean = true,
    content: @Composable BoxScope.() -> Unit,
) {
    val src = remember { MutableInteractionSource() }
    // Driven by the press events themselves (not the "is pressed" state), so a tap quicker than a frame still dips.
    val press = remember { androidx.compose.animation.core.Animatable(1f) }
    LaunchedEffect(src) {
        src.interactions.collectLatest { i ->
            when (i) {
                is androidx.compose.foundation.interaction.PressInteraction.Press -> press.snapTo(0.82f)
                is androidx.compose.foundation.interaction.PressInteraction.Release,
                is androidx.compose.foundation.interaction.PressInteraction.Cancel -> {
                    delay(110)
                    press.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.4f, stiffness = 500f))
                }
                else -> {}
            }
        }
    }
    val pressed = press.value < 0.99f
    val scale = press.value
    val up = if (pressed) 0xCC3A6A9C else if (lit) 0xB0235A80 else 0xAA1C3550
    Box(
        modifier.graphicsLayer { scaleX = scale; scaleY = scale; alpha = if (!plate && pressed) 0.75f else 1f }
            .then(if (plate) Modifier.background(Brush.verticalGradient(listOf(Color(up), Color(0xCC061426))), shape)
                .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.55f), Ice.Pale.copy(alpha = 0.12f))), shape) else Modifier)
            .clickable(interactionSource = src, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
        content = content,
    )
}

/** A "my location" target. Lit (glowing ice blue) when the place comes from the phone's GPS, dim when it was typed in. */
@Composable
fun GpsIcon(on: Boolean, modifier: Modifier = Modifier, searching: Boolean = false) {
    val blink = androidx.compose.animation.core.rememberInfiniteTransition(label = "gps").animateFloat(
        0.25f, 1f, androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(500), androidx.compose.animation.core.RepeatMode.Reverse), label = "b",
    )
    val col = (if (on || searching) Ice.Cyan else Ice.Pale.copy(alpha = 0.45f)).let { if (searching) it.copy(alpha = blink.value) else it }
    Canvas(modifier.size(24.dp)) {
        val c = center
        val r = size.minDimension * 0.30f
        if (on || searching) drawCircle(Brush.radialGradient(listOf(col.copy(alpha = 0.55f), Color.Transparent), c, size.minDimension * 0.62f), size.minDimension * 0.62f, c)
        drawCircle(col, r, c, style = Stroke(2.dp.toPx()))
        drawCircle(col, r * 0.42f, c)
        val a = r + 1.dp.toPx()
        val b = size.minDimension * 0.5f
        val w = 2.dp.toPx()
        drawLine(col, Offset(c.x, c.y - a), Offset(c.x, c.y - b), w)
        drawLine(col, Offset(c.x, c.y + a), Offset(c.x, c.y + b), w)
        drawLine(col, Offset(c.x - a, c.y), Offset(c.x - b, c.y), w)
        drawLine(col, Offset(c.x + a, c.y), Offset(c.x + b, c.y), w)
    }
}

/**
 * Pull past the top or the bottom of a page's scroll to refresh it. Attach [connection] with nestedScroll
 * on the scrolling column; show [RefreshBadge] in the page's root box.
 */
class PullRefresh internal constructor(private val thresholdPx: Float, private val trigger: () -> Unit) {
    var pull by mutableFloatStateOf(0f); internal set
    var fromBottom by mutableStateOf(false); internal set
    var refreshing by mutableStateOf(false); internal set
    val ready get() = pull >= thresholdPx

    val connection = object : NestedScrollConnection {
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            if (source != NestedScrollSource.UserInput) return Offset.Zero
            if (consumed.y != 0f) { pull = 0f; return Offset.Zero }   // the list still moved: not at an end
            if (available.y < 0f) { pull = 0f; return Offset.Zero }   // bottom: no refresh there
            if (available.y > 0f) pull += available.y
            return Offset.Zero
        }

        override suspend fun onPreFling(available: Velocity): Velocity {
            if (ready && !refreshing) trigger()
            pull = 0f
            return Velocity.Zero
        }
    }
}

@Composable
fun rememberPullRefresh(onRefresh: () -> Unit): PullRefresh {
    val px = with(LocalDensity.current) { 110.dp.toPx() }
    val scope = rememberCoroutineScope()
    val latest by androidx.compose.runtime.rememberUpdatedState(onRefresh)
    return remember(px) {
        lateinit var s: PullRefresh
        s = PullRefresh(px) {
            s.refreshing = true
            latest()
            scope.launch { delay(1400); s.refreshing = false }
        }
        s
    }
}

@Composable
fun BoxScope.RefreshBadge(state: PullRefresh) {
    val show = state.refreshing || state.pull > 40f
    if (!show) return
    val bottom = state.fromBottom && !state.refreshing
    Text(
        if (state.refreshing) "Refreshing..." else if (state.ready) "Release to refresh" else "Pull to refresh",
        color = Ice.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.align(Alignment.Center)
            .background(Color(0xE6061426), RoundedCornerShape(16.dp))
            .border(1.dp, Ice.Cyan.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
            .padding(horizontal = 14.dp, vertical = 7.dp),
    )
}
