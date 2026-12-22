package io.github.aaronburt.passing

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat

const val EXTRA_BRAND = "brand"
private const val CHANNEL = "near"
private const val QUIET_MS = 2 * 60 * 60 * 1000L

/** One notification per chain, and not again for a couple of hours. */
@SuppressLint("MissingPermission")
fun notifyNear(context: Context, brands: Set<String>) {
    val manager = NotificationManagerCompat.from(context)
    if (!manager.areNotificationsEnabled()) return
    manager.createNotificationChannel(
        NotificationChannel(CHANNEL, "Near a shop", NotificationManager.IMPORTANCE_HIGH),
    )
    val prefs = context.getSharedPreferences("notified", Context.MODE_PRIVATE)
    val now = System.currentTimeMillis()
    ListStore.load(context)
        .filter { it.brand in brands && it.toGet.isNotEmpty() }
        .filter { now - prefs.getLong(it.brand, 0) > QUIET_MS }
        .forEach { list ->
            val open = PendingIntent.getActivity(
                context,
                list.brand.hashCode(),
                Intent(context, MainActivity::class.java).putExtra(EXTRA_BRAND, list.brand),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val text = list.toGet.joinToString { it.text }
            manager.notify(
                list.brand.hashCode(),
                NotificationCompat.Builder(context, CHANNEL)
                    .setSmallIcon(R.drawable.ic_bag)
                    .setContentTitle("You're near ${list.name}")
                    .setContentText(text)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                    .setContentIntent(open)
                    .setAutoCancel(true)
                    .build(),
            )
            prefs.edit().putLong(list.brand, now).apply()
        }
}
