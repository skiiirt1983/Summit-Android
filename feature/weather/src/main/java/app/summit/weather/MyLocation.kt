package app.summit.weather

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

const val LOCATION_PERMISSION = Manifest.permission.ACCESS_COARSE_LOCATION

fun hasLocationPermission(ctx: Context) =
    ctx.checkSelfPermission(LOCATION_PERMISSION) == PackageManager.PERMISSION_GRANTED

/**
 * The phone's approximate position as a Place, or null when it can't be had (no permission,
 * location switched off, no fix in 8 s). Uses the platform LocationManager only: no Google
 * services needed. The name comes from the platform Geocoder when the phone has one.
 */
@SuppressLint("MissingPermission")
suspend fun myLocation(ctx: Context): Place? = withContext(Dispatchers.IO) {
    if (!hasLocationPermission(ctx)) return@withContext null
    val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    val enabled = lm.getProviders(true)
    var best: Location? = enabled.mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
        .maxByOrNull { it.time }
    if (best == null && Build.VERSION.SDK_INT >= 30 && LocationManager.NETWORK_PROVIDER in enabled) {
        best = withTimeoutOrNull(8_000) {
            suspendCancellableCoroutine { cont ->
                val cancel = CancellationSignal()
                cont.invokeOnCancellation { cancel.cancel() }
                lm.getCurrentLocation(LocationManager.NETWORK_PROVIDER, cancel, ctx.mainExecutor) { cont.resume(it) }
            }
        }
    }
    val loc = best ?: return@withContext null
    Place(placeName(ctx, loc), loc.latitude, loc.longitude)
}

@Suppress("DEPRECATION")
private fun placeName(ctx: Context, loc: Location): String = try {
    if (Geocoder.isPresent()) {
        val a = Geocoder(ctx).getFromLocation(loc.latitude, loc.longitude, 1)?.firstOrNull()
        val n = a?.locality ?: a?.subAdminArea ?: a?.adminArea ?: "My location"
        // The phone's geocoder reports the regional district here; Paul wants it called what it is.
        if (n.contains("Kootenay Boundary", ignoreCase = true)) "Big White Ski Resort" else n
    } else "My location"
} catch (e: Exception) {
    "My location"
}
