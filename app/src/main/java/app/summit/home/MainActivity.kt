package app.summit.home

import android.graphics.Color as AColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AColor.TRANSPARENT),
        )
        app.summit.core.Perf.blur = !intent.getBooleanExtra("noblur", false)
        app.summit.core.Perf.shadow = !intent.getBooleanExtra("noshadow", false)
        app.summit.core.Perf.face = !intent.getBooleanExtra("noface", false)
        app.summit.core.Perf.ice = !intent.getBooleanExtra("noice", false)
        app.summit.core.Perf.step = !intent.getBooleanExtra("nostep", false)
        app.summit.core.Perf.animations = !intent.getBooleanExtra("noanim", false)
        setContent { Summit() }
    }
}

private enum class Screen { None, Settings, PlaceSearch, ResortSearch }

/** Mountain first, Weather second: swipe sideways between them. Settings opens over both. */
@Composable
private fun Summit() {
    val ctx = LocalContext.current
    val pager = rememberPagerState { 2 }
    val location = rememberLocationController()
    val resorts = remember { Resorts.load(ctx) }
    var screen by remember { mutableStateOf(Screen.None) }
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        HorizontalPager(pager, Modifier.fillMaxSize()) { page ->
            if (page == 0) MountainHome(onOpenSettings = { screen = Screen.Settings })
            else WeatherHome(onMyLocation = location.request)
        }
        Row(
            Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.navigationBars).padding(bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            repeat(2) { i ->
                val on = pager.currentPage == i
                Box(
                    Modifier.size(if (on) 8.dp else 6.dp)
                        .background(if (on) Ice.White else Ice.Pale.copy(alpha = 0.4f), CircleShape),
                )
            }
        }
        Text(
            "Settings",
            color = Ice.Pale, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.align(Alignment.BottomEnd).windowInsetsPadding(WindowInsets.navigationBars)
                .padding(bottom = 10.dp, end = 16.dp)
                .background(Color(0x55061426), RoundedCornerShape(14.dp))
                .clickable { screen = Screen.Settings }
                .padding(horizontal = 12.dp, vertical = 7.dp),
        )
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