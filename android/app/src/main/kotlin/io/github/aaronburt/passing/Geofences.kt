package io.github.aaronburt.passing

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingEvent
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.tasks.Tasks
import java.util.concurrent.TimeUnit

// The only file that uses Google Play Services. Replace it to drop them.

private const val MOVED = "moved"

object Geofences {
    private fun intent(context: Context) = PendingIntent.getBroadcast(
        context,
        0,
        Intent(context, GeofenceReceiver::class.java),
        // Play Services fills in the event, so this one has to be mutable.
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
    )

    fun clear(context: Context) {
        Tasks.await(
            LocationServices.getGeofencingClient(context).removeGeofences(intent(context)),
            20, TimeUnit.SECONDS,
        )
    }

    /** Swaps every geofence for a new set. Blocks, so keep it off the main thread. */
    @SuppressLint("MissingPermission")
    fun replace(context: Context, lat: Double, lon: Double, plan: FencePlan) {
        clear(context)
        val shops = plan.shops.map {
            fence("${it.brand}|${it.id}", it.lat, it.lon, NEAR_METRES, Geofence.GEOFENCE_TRANSITION_ENTER)
        }
        val moved = fence(MOVED, lat, lon, plan.moveRadius, Geofence.GEOFENCE_TRANSITION_EXIT)
        val request = GeofencingRequest.Builder()
            .setInitialTrigger(GeofencingRequest.INITIAL_TRIGGER_ENTER)
            .addGeofences(shops + moved)
            .build()
        Tasks.await(
            LocationServices.getGeofencingClient(context).addGeofences(request, intent(context)),
            20, TimeUnit.SECONDS,
        )
    }

    private fun fence(id: String, lat: Double, lon: Double, radius: Float, transition: Int) =
        Geofence.Builder()
            .setRequestId(id)
            .setCircularRegion(lat, lon, radius)
            .setTransitionTypes(transition)
            .setExpirationDuration(Geofence.NEVER_EXPIRE)
            .setNotificationResponsiveness(30_000)
            .build()
}

class GeofenceReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val event = GeofencingEvent.fromIntent(intent) ?: return
        if (event.hasError()) return // location is off; opening the app sets fences again
        val ids = event.triggeringGeofences.orEmpty().map { it.requestId }
        when (event.geofenceTransition) {
            Geofence.GEOFENCE_TRANSITION_ENTER ->
                notifyNear(context, ids.map { it.substringBefore('|') }.toSet())
            Geofence.GEOFENCE_TRANSITION_EXIT ->
                if (MOVED in ids) RefreshWorker.enqueue(context, event.triggeringLocation)
        }
    }
}
