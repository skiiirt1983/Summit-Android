package app.summit.home

import android.graphics.Color as AColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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
        setContent { WeatherHome() }
    }
}
