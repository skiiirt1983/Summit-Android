package app.summit.weather

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.content.res.Configuration
import androidx.compose.ui.Alignment
import app.summit.core.AuroraBackground
import app.summit.core.Dim
import app.summit.core.LocalCompact
import app.summit.core.Ice
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.coroutines.delay

/** The Weather home: ten frosted cards, 2 columns in portrait, 5 in landscape. */
@Composable
fun WeatherHome(place: Place = DefaultPlace) {
    val hz = rememberHazeState()
    var weather by remember { mutableStateOf<Weather?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

    LaunchedEffect(place) {
        while (true) {
            try {
                weather = WeatherRepository.load(place)
                error = null
                delay(15 * 60_000L)
            } catch (e: Exception) {
                error = e.message ?: "No connection"
                delay(30_000L)
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        AuroraBackground(hz)
        val w = weather
        if (w == null) {
            Text(
                error?.let { "Can't reach the weather service.\n$it\nRetrying..." } ?: "Loading weather...",
                color = Ice.Pale, fontSize = 16.sp,
                modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing).padding(24.dp),
            )
        } else {
            val cols = if (landscape) 5 else 2
            BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            // Landscape: exactly two rows that fill the screen under a one-line header (no scrolling).
            // Portrait: square cards in a scrolling column.
            val headerH = 40.dp
            androidx.compose.runtime.CompositionLocalProvider(LocalCompact provides landscape) {
            val landscapeCardH = ((maxHeight - Dim.screenPad * 2 - headerH - Dim.gap) / 2).coerceAtLeast(120.dp)
            LazyVerticalGrid(
                columns = GridCells.Fixed(cols),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(Dim.screenPad),
                horizontalArrangement = Arrangement.spacedBy(Dim.gap),
                verticalArrangement = Arrangement.spacedBy(Dim.gap),
            ) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    if (landscape) {
                        Row(Modifier.height(headerH), verticalAlignment = Alignment.CenterVertically) {
                            Text(w.place, color = Ice.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                            Text("   ${describe(w.code)}", color = Ice.Pale, fontSize = 16.sp)
                            if (error != null) Text("   Offline - last reading", color = Ice.Amber, fontSize = 12.sp)
                        }
                    } else {
                        Column(Modifier.padding(bottom = 6.dp)) {
                            Text(w.place, color = Ice.White, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                            Text(describe(w.code), color = Ice.Pale, fontSize = 16.sp)
                            if (error != null) Text("Offline - showing the last reading", color = Ice.Amber, fontSize = 12.sp)
                        }
                    }
                }
                val m = if (landscape) Modifier.height(landscapeCardH) else Modifier.aspectRatio(1f)
                // keys make Compose remember each card's saved state while it is scrolled away
                item(key = "sun") { SunCard(w, hz, m, 0) }
                item(key = "date") { DateCard(hz, m, 1) }
                item(key = "temp") { TemperatureCard(w, hz, m, 2) }
                item(key = "feels") { FeelsLikeCard(w, hz, m, 3) }
                item(key = "cloud") { CloudCard(w, hz, m, 4) }
                item(key = "precip") { PrecipCard(w, hz, m, 5) }
                item(key = "vis") { VisibilityCard(w, hz, m, 6) }
                item(key = "wind") { WindCard(w, hz, m, 7) }
                item(key = "uv") { UvCard(w, hz, m, 8) }
                item(key = "humidity") { HumidityCard(w, hz, m, 9) }
            }
            }
            }
        }
    }
}
