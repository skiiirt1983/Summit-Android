package app.summit.home

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.summit.core.GlassButton
import app.summit.core.Ice
import app.summit.core.RideIcon
import app.summit.core.RideMode

/** First start: a dark frosted screen with three big choices. The pick is saved and can be changed in Settings. */
@Composable
fun RideChooser() {
    val ctx = LocalContext.current
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    Box(Modifier.fillMaxSize().background(Color(0xF2030A14)).windowInsetsPadding(WindowInsets.safeDrawing), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(22.dp)) {
            Text("How do you ride?", color = Ice.White, fontSize = 30.sp, fontWeight = FontWeight.Bold)
            Text("You can change this later in Settings.", color = Ice.Pale, fontSize = 15.sp)
            val tiles: @Composable () -> Unit = {
                RideTile("sled", "Snowmobile") { RideMode.set(ctx, "sled") }
                RideTile("ski", "Ski") { RideMode.set(ctx, "ski") }
                RideTile("board", "Snowboard") { RideMode.set(ctx, "board") }
            }
            if (landscape) Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) { tiles() }
            else Column(verticalArrangement = Arrangement.spacedBy(16.dp)) { tiles() }
        }
    }
}

@Composable
private fun RideTile(kind: String, label: String, onClick: () -> Unit) {
    GlassButton(onClick, Modifier.size(width = 230.dp, height = if (LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE) 190.dp else 170.dp), RoundedCornerShape(28.dp)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (kind == "sled") androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(app.summit.core.R.drawable.ic_snowmobile), label, Modifier.size(104.dp))
            else RideIcon(kind, Ice.Cyan, Modifier.size(96.dp))
            Text(label, color = Ice.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}
