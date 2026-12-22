package io.github.aaronburt.passing

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

fun Context.has(permission: String) = checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

fun Context.hasPreciseLocation() = has(Manifest.permission.ACCESS_FINE_LOCATION)

fun Context.hasBackgroundLocation() = has(Manifest.permission.ACCESS_BACKGROUND_LOCATION)

/** Where the phone is, using plain Android. Blocks, so keep it off the main thread. */
@SuppressLint("MissingPermission")
fun currentLocation(context: Context): Location? {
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
    manager.getCurrentLocation(provider, cancel, { it.run() }) {
        result = it
        done.countDown()
    }
    if (!done.await(15, TimeUnit.SECONDS)) cancel.cancel()
    return result ?: manager.getLastKnownLocation(provider)
}
