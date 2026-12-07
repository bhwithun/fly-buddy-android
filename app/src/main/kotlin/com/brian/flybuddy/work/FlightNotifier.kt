package com.brian.flybuddy.work

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import com.brian.flybuddy.MainActivity

object FlightNotifier {
    const val CHANNEL_ID = "flight"
    private const val LEAVE_ID = 7101
    private const val CHANGE_ID = 7102

    fun postLeave(context: Context, ident: String): Boolean =
        post(
            context = context,
            id = LEAVE_ID,
            title = "It's time to leave for the airport",
            body = body(ident, "Leave for the airport."),
        )

    fun postScheduleChange(context: Context, ident: String): Boolean =
        post(
            context = context,
            id = CHANGE_ID,
            title = "The flight schedule has changed",
            body = body(ident, "Check the flight before you leave."),
        )

    private fun post(context: Context, id: Int, title: String, body: String): Boolean {
        val app = context.applicationContext
        if (!canNotify(app)) return false
        val manager = app.getSystemService(NotificationManager::class.java) ?: return false
        ensureChannel(manager)
        val notification = Notification.Builder(app, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(body)
            .setAutoCancel(true)
            .setContentIntent(openApp(app))
            .build()
        manager.notify(id, notification)
        return true
    }

    private fun canNotify(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < 33) return true
        return context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
    }

    private fun ensureChannel(manager: NotificationManager) {
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Flight",
            NotificationManager.IMPORTANCE_DEFAULT,
        )
        manager.createNotificationChannel(channel)
    }

    private fun openApp(context: Context): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun body(ident: String, fallback: String): String =
        ident.trim().ifBlank { fallback }.let { posted ->
            if (posted == fallback) fallback else "$posted. $fallback"
        }
}
