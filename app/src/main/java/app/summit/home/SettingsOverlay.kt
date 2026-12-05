package app.summit.home

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.summit.core.Dim
import app.summit.core.Ice
import app.summit.mountain.ResortStore
import app.summit.weather.SharedPlace

/** Where things are set: the place the whole app uses, and which ski area the Mountain page shows. */
@Composable
fun SettingsOverlay(
    onUseMyLocation: () -> Unit,
    onSearchPlace: () -> Unit,
    onChooseResort: () -> Unit,
    onFollowLocation: () -> Unit,
    onClose: () -> Unit,
) {
    BackHandler(onBack = onClose)
    val place = SharedPlace.place
    val pinned = ResortStore.pinned
    Box(
        Modifier.fillMaxSize().background(Color(0xFA030A14))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClose),
    ) {
        Column(
            Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).verticalScroll(rememberScrollState())
                .padding(horizontal = Dim.screenPad, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("Settings", color = Ice.White, fontSize = 30.sp, fontWeight = FontWeight.Bold)

            SettingsBlock("Location", place.name + if (SharedPlace.following) "  -  follows your phone" else "") {
                SettingsRow("Use my location", "Your phone's approximate position", onUseMyLocation, accent = true)
                SettingsRow("Search for a place", "Any town, city or ski area", onSearchPlace)
            }
            SettingsBlock("Ski area", if (pinned != null) "${pinned.name}  -  chosen by you" else "Nearest to your location") {
                SettingsRow("Choose a ski area", "Only for the Mountain page", onChooseResort)
                if (pinned != null) SettingsRow("Follow my location again", "Pick the nearest ski area automatically", onFollowLocation, accent = true)
            }
            SharedPlace.problem?.let {
                Text(it, color = Ice.Amber, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 6.dp))
            }
            Text(
                "Weather: Open-Meteo.com (CC BY 4.0). Ski areas: OpenSkiMap / OpenStreetMap contributors (ODbL).",
                color = Ice.Pale.copy(alpha = 0.6f), fontSize = 11.sp, modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun SettingsBlock(title: String, value: String, rows: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.padding(horizontal = 6.dp)) {
            Text(title.uppercase(), color = Ice.Cyan, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.5.sp)
            Text(value, color = Ice.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        }
        rows()
    }
}

@Composable
private fun SettingsRow(title: String, note: String, onClick: () -> Unit, accent: Boolean = false) {
    Row(
        Modifier.fillMaxWidth()
            .background(if (accent) Color(0x4438BDF8) else Color(0x33A8D8FF), RoundedCornerShape(18.dp))
            .clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Ice.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Text(note, color = Ice.Pale, fontSize = 13.sp)
        }
    }
}
