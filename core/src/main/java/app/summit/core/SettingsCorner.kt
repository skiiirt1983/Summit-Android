package app.summit.core

import android.content.res.Configuration
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The settings cog: fixed at the top right of the app, it does not move when the page scrolls or slides. */
@Composable
fun BoxScope.SettingsCorner(onOpenSettings: () -> Unit, scrollPx: () -> Int = { 0 }) {
    if (Chrome.hidden) return
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    Box(
        Modifier.align(Alignment.TopEnd).windowInsetsPadding(WindowInsets.safeDrawing)
            .offset { androidx.compose.ui.unit.IntOffset(0, -scrollPx()) }
            .padding(top = if (landscape) 9.dp else 20.dp, end = 16.dp),
    ) {
        GlassButton(onOpenSettings, Modifier.size(44.dp), RoundedCornerShape(15.dp)) {
            Image(painterResource(R.drawable.ic_settings_cog), "Settings", Modifier.size(30.dp))
        }
        // A small dot when a newer version of the app is waiting on GitHub.
        if (Updater.updateReady) Box(
            Modifier.align(Alignment.TopEnd).offset(x = 3.dp, y = (-3).dp).size(12.dp)
                .background(Ice.Amber, androidx.compose.foundation.shape.CircleShape)
                .border(2.dp, Color(0xFF031018), androidx.compose.foundation.shape.CircleShape),
        )
    }
}

/** The °C/°F button. Each page places its own, so it slides with its page and scrolls away with the page content ([scrollPx]). Portrait: under the cog. Landscape: left of it. */
@Composable
fun BoxScope.UnitPill(label: String? = null, extraEnd: androidx.compose.ui.unit.Dp = 0.dp, scrollPx: () -> Int = { 0 }) {
    val ctx = LocalContext.current
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    // Landscape: once the page has scrolled far enough that the cog has moved up past the pill's row, the pill slides over
    // into the corner; scrolling back up, it slides left again just as the cog's bottom edge reaches it.
    val clearPx = with(androidx.compose.ui.platform.LocalDensity.current) { 37.dp.toPx() }
    val clear by remember { androidx.compose.runtime.derivedStateOf { scrollPx() >= clearPx } }
    val end by androidx.compose.animation.core.animateDpAsState(
        if (!landscape) 16.dp else if (clear) 16.dp else 68.dp + extraEnd,
        androidx.compose.animation.core.tween(220), label = "pillEnd",
    )
    Box(
        Modifier.align(Alignment.TopEnd).windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(top = if (landscape) 16.dp else 70.dp, end = end),
    ) {
        GlassButton({ Units.set(ctx, !Units.fahrenheit) }, Modifier.height(30.dp), RoundedCornerShape(15.dp)) {
            Text(label ?: Units.symbol, color = Ice.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 14.dp))
        }
    }
}
