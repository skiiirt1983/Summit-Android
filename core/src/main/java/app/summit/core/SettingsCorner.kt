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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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

/**
 * The settings cog and the C/F button, top right, level with the page's title. Every page places its own copy in the same
 * spot, so they slide with the page. Portrait: cog with the button under it. Landscape: the button to its left.
 */
@Composable
fun BoxScope.SettingsCorner(onOpenSettings: () -> Unit) {
    val ctx = LocalContext.current
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val cog: @Composable () -> Unit = {
        Box(
            Modifier.size(40.dp).clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onOpenSettings() },
            contentAlignment = Alignment.Center,
        ) { Image(painterResource(R.drawable.ic_settings_cog), "Settings", Modifier.size(32.dp)) }
    }
    val unit: @Composable () -> Unit = {
        Box(
            Modifier.height(28.dp).background(Color(0x66061426), RoundedCornerShape(14.dp))
                .border(1.dp, Ice.Pale.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { Units.set(ctx, !Units.fahrenheit) }
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center,
        ) { Text(Units.symbol, color = Ice.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
    }
    Box(
        Modifier.align(Alignment.TopEnd).windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(top = if (landscape) 9.dp else 20.dp, end = 16.dp),
    ) {
        if (landscape) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) { unit(); cog() }
        else Column(horizontalAlignment = Alignment.CenterHorizontally) { cog(); unit() }
    }
}