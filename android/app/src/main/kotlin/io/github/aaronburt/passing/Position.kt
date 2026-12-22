package io.github.aaronburt.passing

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.location.LocationRequest
import android.os.Build
import android.os.CancellationSignal
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import java.util.function.Consumer

fun Context.has(permission: String) = checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

fun Context.hasPreciseLocation() = has(Manifest.permission.ACCESS_FINE_LOCATION)

fun Context.hasBackgroundLocation() = has(Manifest.permission.ACCESS_BACKGROUND_LOCATION)

/**
 * Where the phone is, using plain Android. Blocks, so keep it off the main thread. [precise] asks
 * for the best fix there is, for when someone is looking. Without [orLast] an old fix won't do.
 */
@SuppressLint("MissingPermission")
fun currentLocation(context: Context, precise: Boolean = false, orLast: Boolean = true): Location? {
    if (!context.hasPreciseLocation()) return null
    val manager = context.getSystemService(LocationManager::class.java)
    val provider = when {
        Build.VERSION.SDK_INT >= 31 && manager.hasProvider(LocationManager.FUSED_PROVIDER) ->
            LocationManager.FUSED_PROVIDER
        manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
        else -> LocationManager.GPS_PROVIDER
    }
    var result: Location? = null
    val done = CountDownLatch(1)
    val cancel = CancellationSignal()
    val found = Consumer<Location?> {
        result = it
        done.countDown()
    }
    val direct = Executor { it.run() }
    if (precise && Build.VERSION.SDK_INT >= 31) {
        val request = LocationRequest.Builder(1_000).setQuality(LocationRequest.QUALITY_HIGH_ACCURACY).build()
        manager.getCurrentLocation(provider, request, cancel, direct, found)
    } else {
        manager.getCurrentLocation(provider, cancel, direct, found)
    }
    if (!done.await(if (orLast) 15 else 30, TimeUnit.SECONDS)) cancel.cancel()
    return result ?: if (orLast) manager.getLastKnownLocation(provider) else null
}
