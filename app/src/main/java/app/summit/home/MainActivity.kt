package app.summit.home

import android.graphics.Color as AColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.summit.core.Ice
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.border
import app.summit.core.Units
import app.summit.mountain.MountainHome
import android.content.res.Configuration
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.summit.mountain.ResortSearchOverlay
import app.summit.mountain.ResortStore
import app.summit.weather.PlaceSearchOverlay
import app.summit.weather.Resorts
import app.summit.weather.SharedPlace
import app.summit.weather.rememberLocationController
import app.summit.weather.WeatherHome

class MainActivity : ComponentActivity() {
    override fun onResume() {
        super.onResume()
        // Back from Android's "install unknown apps" setting: carry on with the update.
        app.summit.core.Updater.resume(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AColor.TRANSPARENT),
        )
        setContent { Summit() }
    }
}

private enum class Screen { None, Settings, PlaceSearch, ResortSearch }

/** Mountain first, Weather second: swipe sideways between them. Settings opens over both. */
@Composable
private fun Summit() {
    val ctx = LocalContext.current
    val pager = rememberPagerState(initialPage = 1) { 3 }
    Units.init(ctx)
    app.summit.core.RideMode.init(ctx)
    app.summit.core.NetGuard.initAll(ctx)
    androidx.compose.runtime.LaunchedEffect(Unit) { app.summit.core.Updater.autoCheck(ctx) }
    val location = rememberLocationController()
    val resorts = remember { Resorts.load(ctx) }
    var screen by remember { mutableStateOf(Screen.None) }
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        HorizontalPager(pager, Modifier.fillMaxSize()) { page ->
            if (page == 0) MountainHome(onMyLocation = location.request, onOpenSettings = { screen = Screen.Settings })
            else if (page == 2) app.summit.radar.RadarHome(active = pager.currentPage == 2, onOpenSettings = { screen = Screen.Settings })
            else WeatherHome(onMyLocation = location.request, onOpenSettings = { screen = Screen.Settings })
        }
        Row(
            Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.navigationBars).padding(bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            repeat(3) { i ->
                val on = pager.currentPage == i
                Box(
                    Modifier.size(if (on) 8.dp else 6.dp)
                        .background(if (on) Ice.White else Ice.Pale.copy(alpha = 0.4f), CircleShape),
                )
            }
        }
        if (app.summit.core.RideMode.loaded && !app.summit.core.RideMode.chosen) RideChooser()
        when (screen) {
            Screen.None -> {}
            Screen.Settings -> SettingsOverlay(
                onUseMyLocation = location.request,
                onSearchPlace = { screen = Screen.PlaceSearch },
                onChooseResort = { screen = Screen.ResortSearch },
                onFollowLocation = { ResortStore.followLocation(ctx) },
                onClose = { screen = Screen.None },
            )
            Screen.PlaceSearch -> PlaceSearchOverlay(
                onPick = { SharedPlace.set(ctx, it, gps = false); screen = Screen.Settings },
                onMyLocation = { location.request(); screen = Screen.Settings },
                onClose = { screen = Screen.Settings },
            )
            Screen.ResortSearch -> ResortSearchOverlay(
                resorts = resorts,
                onPick = { ResortStore.pin(ctx, it); screen = Screen.Settings },
                onClose = { screen = Screen.Settings },
            )
        }
    }
}