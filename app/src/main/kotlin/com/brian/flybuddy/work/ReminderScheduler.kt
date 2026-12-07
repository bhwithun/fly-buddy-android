package com.brian.flybuddy.work

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.brian.flybuddy.data.AppStorage
import com.brian.flybuddy.domain.LeaveWindow
import com.brian.flybuddy.domain.leaveWindow

object ReminderScheduler {

    /** Arm, post, or drop the leave reminder for [leaveUnix]. Null cancels the alarm only. */
    suspend fun apply(context: Context, leaveUnix: Long?, nowUnix: Long = System.currentTimeMillis() / 1000L) {
        val app = context.applicationContext
        val storage = AppStorage(app)
        if (leaveUnix == null) {
            cancelAlarm(app)
            storage.clearLeaveAt()
            return
        }
        storage.saveLeaveAt(leaveUnix)
        arm(app, storage, leaveUnix, nowUnix)
    }

    /** Cancel the alarm and forget a posted leave, used when the trip is cleared. */
    suspend fun clear(context: Context) {
        val app = context.applicationContext
        cancelAlarm(app)
        AppStorage(app).clearLeavePlan()
    }

    suspend fun restore(context: Context, nowUnix: Long = System.currentTimeMillis() / 1000L) {
        val app = context.applicationContext
        val storage = AppStorage(app)
        val leaveUnix = storage.readLeaveAt() ?: return
        arm(app, storage, leaveUnix, nowUnix)
    }

    suspend fun onAlarm(context: Context) {
        val app = context.applicationContext
        val storage = AppStorage(app)
        val leaveUnix = storage.readLeaveAt() ?: return
        val nowUnix = System.currentTimeMillis() / 1000L
        when (leaveWindow(leaveUnix, nowUnix)) {
            LeaveWindow.Schedule -> setAlarm(app, leaveUnix)
            LeaveWindow.SkipStale -> cancelAlarm(app)
            LeaveWindow.PostSoon -> postOnce(app, storage, leaveUnix)
        }
    }

    private suspend fun arm(context: Context, storage: AppStorage, leaveUnix: Long, nowUnix: Long) {
        when (leaveWindow(leaveUnix, nowUnix)) {
            LeaveWindow.Schedule -> {
                if (storage.readLeaveNotified() == leaveUnix) {
                    cancelAlarm(context)
                } else {
                    setAlarm(context, leaveUnix)
                }
            }
            LeaveWindow.PostSoon -> {
                cancelAlarm(context)
                postOnce(context, storage, leaveUnix)
            }
            LeaveWindow.SkipStale -> cancelAlarm(context)
        }
    }

    private suspend fun postOnce(context: Context, storage: AppStorage, leaveUnix: Long) {
        if (storage.readLeaveNotified() == leaveUnix) return
        val ident = storage.readTrip().ident
        if (!FlightNotifier.postLeave(context, ident)) return
        storage.saveLeaveNotified(leaveUnix)
    }

    private fun setAlarm(context: Context, leaveUnix: Long) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val pending = leavePending(context)
        val triggerAtMillis = leaveUnix * 1000L
        val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { alarmManager.canScheduleExactAlarms() }.getOrDefault(false)
        } else {
            true
        }
        try {
            if (canExact) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pending)
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pending)
            }
        } catch (_: SecurityException) {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pending)
        }
    }

    private fun cancelAlarm(context: Context) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        alarmManager.cancel(leavePending(context))
    }

    private fun leavePending(context: Context): PendingIntent {
        val intent = Intent(context, LeaveAlarmReceiver::class.java)
        return PendingIntent.getBroadcast(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
