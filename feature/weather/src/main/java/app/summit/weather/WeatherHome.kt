package app.summit.weather

import android.content.res.Configuration
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.summit.core.AuroraBackground
import app.summit.core.Dim
import app.summit.core.Ice
import app.summit.core.UnitPill
import app.summit.core.SettingsCorner
import app.summit.core.RefreshBadge
import app.summit.core.LocalCompact
import app.summit.core.rememberAuroraState
import kotlinx.coroutines.delay

/**
 * The Weather home: ten frosted cards, 2 columns in portrait, 5 in landscape.
 *
 * Deliberately NOT a lazy grid: ten cards are cheap, and keeping all of them alive means
 * nothing is built while scrolling and rotating only reflows the same cards (a lazy grid
 * built the two off-screen cards fresh on rotation and replayed their entrance).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WeatherHome(onMyLocation: () -> Unit = {}, onOpenSettings: () -> Unit = {}) {
    val ctx = LocalContext.current
    SharedPlace.init(ctx)
    val place = SharedPlace.place
    var searching by remember { mutableStateOf(false) }
    val hz = rememberAuroraState()
    var weather by remember { mutableStateOf<Weather?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var fails by remember { mutableStateOf(0) }
    var updatedAt by remember { mutableStateOf(0L) }
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

    val scroll = rememberScrollState()
    var tick by remember { mutableStateOf(0) }
    val pull = app.summit.core.rememberPullRefresh { tick++ }
    LaunchedEffect(place, tick) {
        // The place is part of the key: a saved reading for somewhere else is not shown.
        val key = "%.2f,%.2f".format(java.util.Locale.US, place.lat, place.lon)
        if (weather == null || weather?.place != place.name) {
            app.summit.core.LastReading.load(ctx, "weather", key)?.let { (bodies, at) ->
                runCatching { WeatherRepository.parse(place, bodies[0]) }.getOrNull()?.let { weather = it; updatedAt = at }
            }
        }
        // A reading younger than 10 minutes (1 minute after a pull to refresh) is not fetched again: swiping
        // between pages rebuilds this page, and that alone must never cause a request.
        val age = System.currentTimeMillis() - updatedAt
        val freshFor = if (tick > 0) 60_000L else 10 * 60_000L
        if (weather != null && updatedAt > 0 && age < freshFor) delay(15 * 60_000L - age)
        while (true) {
            try {
                val body = WeatherRepository.fetchBody(place)
                weather = WeatherRepository.parse(place, body)
                app.summit.core.LastReading.save(ctx, "weather", key, listOf(body))
                updatedAt = System.currentTimeMillis()
                error = null; fails = 0
                delay(15 * 60_000L)
            } catch (e: Exception) {
                error = e.message ?: "No connection"
                fails++
                delay(app.summit.core.WeatherGuard.retryDelay(fails))
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        AuroraBackground(hz)
        val w = weather
        if (w == null) {
            Text(
                if (app.summit.core.WeatherGuard.busy) "The weather service is busy (too many requests).\nTrying again at ${app.summit.core.WeatherGuard.retryAtText()}."
                else if (fails >= 2) "Can't reach the weather service.\n$error\nRetrying..." else "",
                color = Ice.Pale, fontSize = 16.sp,
                // End padding keeps the message clear of the cog and the C/F button.
                modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing).padding(start = 24.dp, top = 24.dp, bottom = 24.dp, end = 90.dp),
            )
        } else {
            BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                val cols = if (landscape) 5 else 2
                val openSearch = Modifier.clickable { searching = true }
                // The header is a band between the status bar (clock) and the tiles, with the
                // text centred in it vertically.
                val headerH = if (landscape) 64.dp else 104.dp
                // 1 dp of slack per card: pixel rounding of N exact widths can overflow the row and wrap
                val cardW = (maxWidth - Dim.screenPad * 2 - Dim.gap * (cols - 1)) / cols - 1.dp
                // Landscape: two rows that fill the screen under a one-line header.
                // Portrait: square cards in a scrolling column.
                val landscapeCardH = ((maxHeight - Dim.screenPad - headerH - Dim.gap) / 2).coerceAtLeast(120.dp)
                val m = Modifier.width(cardW).then(
                    if (landscape) Modifier.height(landscapeCardH) else Modifier.aspectRatio(1f),
                )
                CompositionLocalProvider(LocalCompact provides landscape) {
                    Column(
                        Modifier.fillMaxSize().nestedScroll(pull.connection).verticalScroll(scroll)
                            .padding(start = Dim.screenPad, end = Dim.screenPad, bottom = Dim.screenPad),
                    ) {
                        if (landscape) {
                            Row(Modifier.height(headerH), verticalAlignment = Alignment.CenterVertically) {
                                Text(w.place, color = Ice.White, fontSize = 26.sp, fontWeight = FontWeight.Bold, modifier = openSearch)
                                Text("   ${describe(w.code)}", color = Ice.Pale, fontSize = 16.sp)
                                if (error != null && updatedAt > 0) Text("   Last updated ${app.summit.core.LastReading.timeText(updatedAt)}", color = Ice.Amber, fontSize = 12.sp)
                            }
                        } else {
                            Column(Modifier.height(headerH), verticalArrangement = Arrangement.Center) {
                                Text(w.place, color = Ice.White, fontSize = 30.sp, fontWeight = FontWeight.Bold, modifier = openSearch)
                                Text(describe(w.code), color = Ice.Pale, fontSize = 16.sp)
                                if (error != null && updatedAt > 0) Text("Last updated ${app.summit.core.LastReading.timeText(updatedAt)}", color = Ice.Amber, fontSize = 12.sp)
                            }
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(Dim.gap),
                            verticalArrangement = Arrangement.spacedBy(Dim.gap),
                            maxItemsInEachRow = cols,
                        ) {
                            SunCard(w, hz, m, 0)
                            DateCard(hz, m, 1)
                            TemperatureCard(w, hz, m, 2)
                            FeelsLikeCard(w, hz, m, 3)
                            CloudCard(w, hz, m, 4)
                            PrecipCard(w, hz, m, 5)
                            VisibilityCard(w, hz, m, 6)
                            WindCard(w, hz, m, 7)
                            UvCard(w, hz, m, 8)
                            HumidityCard(w, hz, m, 9)
                        }
                    }
                }
            }
        }
        RefreshBadge(pull)
        SettingsCorner(onOpenSettings) { scroll.value }
        UnitPill { scroll.value }
        if (searching) {
            PlaceSearchOverlay(
                onPick = { p ->
                    SharedPlace.set(ctx, p, gps = false)
                    searching = false
                },
                onMyLocation = {
                    searching = false
                    onMyLocation()
                },
                onClose = { searching = false },
            )
        }
    }
}
