package com.simplycoreapps.simplychat

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat

object Notifier {
    const val CHANNEL_ID = "giocate"
    private val VIBRATION = longArrayOf(0, 1000, 500, 1000, 500, 1000, 500, 1000, 500, 1000)

    fun ensureChannel(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL_ID) != null) return
        val ch = NotificationChannel(
            CHANNEL_ID, ctx.getString(R.string.channel_name), NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = ctx.getString(R.string.channel_desc)
            enableVibration(true)
            vibrationPattern = VIBRATION
            enableLights(true)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            setBypassDnd(true)
            setSound(
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE),
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
        }
        nm.createNotificationChannel(ch)
    }

    /** Intent che apre la WebView sul link (con ?esito=... se esito non e' null). */
    fun openIntent(ctx: Context, link: String?, esito: String?, notifId: Int): Intent =
        Intent(ctx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(Config.EXTRA_LINK, link)
            putExtra(Config.EXTRA_ESITO, esito)
            putExtra(Config.EXTRA_NOTIF_ID, notifId)
        }

    fun show(ctx: Context, title: String, text: String, link: String?) {
        ensureChannel(ctx)
        val id = (System.currentTimeMillis() % Int.MAX_VALUE).toInt()
        val piFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

        val contentPi = PendingIntent.getActivity(ctx, id * 4, openIntent(ctx, link, null, id), piFlags)
        val okPi = PendingIntent.getActivity(ctx, id * 4 + 1, openIntent(ctx, link, "giocata", id), piFlags)
        val skipPi = PendingIntent.getActivity(ctx, id * 4 + 2, openIntent(ctx, link, "saltata", id), piFlags)

        val fullIntent = Intent(ctx, AlertActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION
            putExtra(Config.EXTRA_TITLE, title)
            putExtra(Config.EXTRA_TEXT, text)
            putExtra(Config.EXTRA_LINK, link)
            putExtra(Config.EXTRA_NOTIF_ID, id)
        }
        val fullPi = PendingIntent.getActivity(ctx, id * 4 + 3, fullIntent, piFlags)

        val n = NotificationCompat.Builder(ctx, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(ctx.getColor(R.color.simply_primary))
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE))
            .setVibrate(VIBRATION)
            .setAutoCancel(true)
            .setOngoing(false)
            .setTimeoutAfter(60_000)
            .setContentIntent(contentPi)
            .setFullScreenIntent(fullPi, true)
            .addAction(0, "✅ Giocata", okPi)
            .addAction(0, "❌ Saltata", skipPi)
            .build()
        // Suona di continuo (come una chiamata) finche' non si tocca la notifica o scade (60 s).
        n.flags = n.flags or Notification.FLAG_INSISTENT

        try {
            NotificationManagerCompat.from(ctx).notify(id, n)
        } catch (_: SecurityException) {
            // permesso notifiche non concesso
        }
    }

    fun cancel(ctx: Context, id: Int) {
        if (id != 0) NotificationManagerCompat.from(ctx).cancel(id)
    }
}
