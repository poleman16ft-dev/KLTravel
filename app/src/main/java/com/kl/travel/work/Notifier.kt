package com.kl.travel.work

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.kl.travel.MainActivity
import com.kl.travel.R

object Notifier {
    const val CH_FLIGHT = "flights"
    const val CH_LEAVE = "leave"
    const val CH_DOCS = "docs"
    const val CH_SHARED = "shared"
    const val EXTRA_ITEM = "itemId"
    const val EXTRA_TRIP = "tripId"
    const val EXTRA_SCREEN = "screen"
    const val CH_GROUP = "group"

    fun createChannels(ctx: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH_FLIGHT, "Flight updates", NotificationManager.IMPORTANCE_HIGH)
            .apply { description = "Delays, cancellations, gate and terminal changes" })
        nm.createNotificationChannel(NotificationChannel(CH_LEAVE, "Leave-by alerts", NotificationManager.IMPORTANCE_HIGH)
            .apply { description = "When to leave for your next event, based on live traffic" })
        nm.createNotificationChannel(NotificationChannel(CH_DOCS, "Document expiry", NotificationManager.IMPORTANCE_DEFAULT)
            .apply { description = "Passport and visa expiry warnings" })
        nm.createNotificationChannel(NotificationChannel(CH_SHARED, "Shared trip updates", NotificationManager.IMPORTANCE_DEFAULT)
            .apply { description = "When a trip someone shared with you changes" })
        nm.createNotificationChannel(NotificationChannel(CH_GROUP, "Group", NotificationManager.IMPORTANCE_HIGH)
            .apply { description = "Someone in your group wants your location, or their phone is almost dead" })
    }

    fun post(ctx: Context, id: Int, channel: String, title: String, text: String, itemId: String?, tripId: Long? = null, screen: String? = null) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val open = Intent(ctx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            itemId?.let { putExtra(EXTRA_ITEM, it) }
            tripId?.let { putExtra(EXTRA_TRIP, it) }
            screen?.let { putExtra(EXTRA_SCREEN, it) }
        }
        val pi = PendingIntent.getActivity(ctx, id, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(ctx, channel)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(title).setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true).setContentIntent(pi).build()
        try { NotificationManagerCompat.from(ctx).notify(id, n) } catch (_: SecurityException) {}
    }
}
