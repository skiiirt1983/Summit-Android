package app.summit.weather

import android.content.Context
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.hypot

/**
 * The one place the whole app agrees on. The Weather page shows it, the Mountain page picks
 * its ski area from it, so it only has to be set once.
 */
object SharedPlace {
    /** The current place (never null once [init] has run). */
    var place by mutableStateOf(DefaultPlace)
        private set

    /** True while the place follows the phone's location. */
    var following by mutableStateOf(false)
        private set

    /** Set when the phone's location was wanted but could not be had; shown as a tappable warning. */
    var problem by mutableStateOf<String?>(null)

    /** True while the phone is being asked for its position (can take several seconds). */
    var locating by mutableStateOf(false)

    private var ready = false

    fun init(ctx: Context) {
        if (ready) return
        ready = true
        place = PlaceStore.load(ctx)
        following = PlaceStore.followsPhone(ctx)
    }

    /** Turn GPS following off: go back to the place the user set by hand (or keep this one if there is none). */
    fun stopFollowing(ctx: Context) {
        set(ctx, PlaceStore.loadManual(ctx) ?: place, gps = false)
    }

    fun set(ctx: Context, p: Place, gps: Boolean) {
        PlaceStore.save(ctx, p, gps)
        place = p
        following = gps
        problem = null // a place chosen by hand (or found) settles any location warning
    }
}

fun distanceKm(aLat: Double, aLon: Double, bLat: Double, bLon: Double): Double =
    111.0 * hypot(aLat - bLat, (aLon - bLon) * cos(Math.toRadians(aLat)))

/** Asks for the phone's position when the user wants it. Handles the permission question too. */
class LocationController(val request: () -> Unit)

/**
 * Owns "use my location": the permission question, the first-launch ask, following the phone at
 * every start, and the warning text when it cannot be done. Call once, high in the tree.
 */
@Composable
fun rememberLocationController(): LocationController {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    SharedPlace.init(ctx)

    fun lookup(userAsked: Boolean) {
        scope.launch {
            SharedPlace.locating = true
            val p = try { myLocation(ctx) } finally { SharedPlace.locating = false }
            if (p != null) {
                SharedPlace.set(ctx, p, gps = true)
                if (userAsked) Toast.makeText(ctx, "Using your location: ${p.name}", Toast.LENGTH_SHORT).show()
            } else {
                if (userAsked || SharedPlace.following) {
                    SharedPlace.problem = "Can't find your location. Is location switched on?"
                }
                if (userAsked) Toast.makeText(ctx, "Couldn't get your location. Is location switched on?", Toast.LENGTH_LONG).show()
            }
        }
    }

    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) lookup(userAsked = true)
        else SharedPlace.problem = "Location permission is off for Summit."
    }
    val request: () -> Unit = {
        if (hasLocationPermission(ctx)) lookup(userAsked = true) else ask.launch(LOCATION_PERMISSION)
    }

    LaunchedEffect(Unit) {
        if (PlaceStore.followsPhone(ctx)) {
            if (hasLocationPermission(ctx)) lookup(userAsked = false)
            else SharedPlace.problem = "Location permission is off for Summit."
        } else if (!PlaceStore.askedForLocation(ctx)) {
            PlaceStore.markAskedForLocation(ctx)
            ask.launch(LOCATION_PERMISSION)
        }
    }
    return remember { LocationController(request) }
}
