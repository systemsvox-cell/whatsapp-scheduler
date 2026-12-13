package com.whatscheduler.app

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build

object AlarmScheduler {

    fun schedule(context: Context, appt: Appointment) {
        if (!appt.enabled) {
            cancel(context, appt.id)
            return
        }
        val triggerAt = appt.dateTimeMillis - (appt.leadMinutes.toLong() * 60_000L)
        val now = System.currentTimeMillis()
        val actualTrigger = when {
            triggerAt > now -> triggerAt
            appt.dateTimeMillis > now -> now + 5_000L // appointment soon but lead time passed: fire in 5s
            appt.repeatWeekly -> {
                // move to next week until in future
                var next = appt.dateTimeMillis
                var nextTrigger = triggerAt
                while (nextTrigger <= now) {
                    next += 7L * 24 * 60 * 60 * 1000
                    nextTrigger = next - (appt.leadMinutes.toLong() * 60_000L)
                }
                // persist updated time
                val updated = appt.copy(dateTimeMillis = next)
                AppointmentStore.update(context, updated)
                nextTrigger
            }
            else -> return // past one-off
        }

        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pi = pendingIntent(context, appt.id)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !am.canScheduleExactAlarms()) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, actualTrigger, pi)
            } else {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, actualTrigger, pi)
            }
        } catch (_: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, actualTrigger, pi)
        }
    }

    fun cancel(context: Context, apptId: String) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        am.cancel(pendingIntent(context, apptId))
    }

    fun rescheduleAll(context: Context) {
        val list = AppointmentStore.loadAll(context)
        for (appt in list) {
            if (appt.enabled) schedule(context, appt) else cancel(context, appt.id)
        }
    }

    private fun pendingIntent(context: Context, apptId: String): PendingIntent {
        val intent = Intent(context, AlarmReceiver::class.java).apply {
            action = "com.whatscheduler.app.ALARM"
            putExtra("appt_id", apptId)
        }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getBroadcast(context, apptId.hashCode(), intent, flags)
    }
}
