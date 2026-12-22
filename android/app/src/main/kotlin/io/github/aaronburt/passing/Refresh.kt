package io.github.aaronburt.passing

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.location.Location
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import java.io.File
import java.io.IOException

/** The nearest shop of each chain, and how far it is in metres. */
class Refreshed(val nearest: Map<String, Shop>, lat: Double, lon: Double, val complete: Boolean) {
    val distances = nearest.mapValues { (_, shop) -> metresBetween(lat, lon, shop.lat, shop.lon) }
}

private val lock = Any()

/** Loads the shops around a position and points the geofences at the ones on a list. */
fun refresh(context: Context, lat: Double, lon: Double): Refreshed = synchronized(lock) {
    val wanted = ListStore.load(context).map { it.brand }.toSet()
    // Settings shows how far each of your own shops is, with a list or without.
    val yours = MyShopStore.load(context).map { it.toShop() }
    if (wanted.isEmpty()) {
        if (context.hasBackgroundLocation()) Geofences.clear(context)
        return@synchronized Refreshed(nearestByBrand(yours, lat, lon), lat, lon, true)
    }
    val mine = yours.filter { it.brand in wanted }
    // Your own shops need no download.
    val data = if (wanted.all { it.startsWith(MY_SHOP) }) {
        Shops(emptyList(), true)
    } else {
        try {
            ShopData(File(context.filesDir, "shops")).around(lat, lon)
        } catch (e: IOException) {
            if (mine.isEmpty()) throw e
            // Still say how far your own shops are, and leave the working geofences alone.
            return@synchronized Refreshed(nearestByBrand(yours, lat, lon), lat, lon, false)
        }
    }
    val shops = data.shops.filter { it.brand in wanted } + mine
    // Android refuses geofences without "Allow all the time".
    if (context.hasBackgroundLocation()) {
        Geofences.replace(context, lat, lon, planFences(shops, lat, lon))
    }
    Refreshed(nearestByBrand(shops + yours, lat, lon), lat, lon, data.complete)
}

/** The same job in the background: after you've moved, or the phone restarted. */
class RefreshWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        // Nothing can be watched without it; opening the app sets things up again.
        if (!applicationContext.hasBackgroundLocation()) return Result.success()
        val given = inputData.getDouble("lat", Double.NaN) to inputData.getDouble("lon", Double.NaN)
        val (lat, lon) = if (runAttemptCount == 0 && !given.first.isNaN()) {
            given
        } else {
            val now = currentLocation(applicationContext) ?: return Result.retry()
            now.latitude to now.longitude
        }
        return try {
            if (refresh(applicationContext, lat, lon).complete) Result.success() else Result.retry()
        } catch (e: Exception) {
            Result.retry()
        }
    }

    companion object {
        fun enqueue(context: Context, at: Location? = null) {
            val request = OneTimeWorkRequestBuilder<RefreshWorker>()
            if (at != null) request.setInputData(workDataOf("lat" to at.latitude, "lon" to at.longitude))
            WorkManager.getInstance(context)
                .enqueueUniqueWork("refresh", ExistingWorkPolicy.REPLACE, request.build())
        }
    }
}

/** Android forgets geofences on restart. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            RefreshWorker.enqueue(context)
        }
    }
}
