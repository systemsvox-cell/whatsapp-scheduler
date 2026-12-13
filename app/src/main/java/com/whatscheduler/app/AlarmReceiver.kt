package com.whatscheduler.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val apptId = intent.getStringExtra("appt_id") ?: return
        val appt = AppointmentStore.getById(context, apptId) ?: return

        createChannel(context)

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("appt_id", apptId)
        }
        val pi = PendingIntent.getActivity(
            context, apptId.hashCode() + 1, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val timeStr = java.text.SimpleDateFormat("EEE dd/MM HH:mm", java.util.Locale.getDefault())
            .format(java.util.Date(appt.dateTimeMillis))
        val body = buildString {
            append("الموعد: $timeStr")
            if (appt.contact.isNotBlank()) append("\nالرقم/الاسم: ${appt.contact}")
            append("\nالتنبيه قبل: ${appt.leadMinutes} دقيقة")
            if (appt.notes.isNotBlank()) append("\n${appt.notes}")
        }

        val sound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("⏰ تذكير: ${appt.title.ifBlank { "موعد واتساب" }}")
            .setContentText("الموعد: $timeStr (بعد ${appt.leadMinutes} دقيقة)")
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)
            .setSound(sound)
            .setVibrate(longArrayOf(0, 800, 400, 800))
            .setContentIntent(pi)
            .build()

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(apptId.hashCode(), notification)

        // Reschedule weekly or disable one-off
        if (appt.repeatWeekly) {
            val next = appt.copy(dateTimeMillis = appt.dateTimeMillis + 7L * 24 * 60 * 60 * 1000)
            AppointmentStore.update(context, next)
            AlarmScheduler.schedule(context, next)
        } else {
            val updated = appt.copy(enabled = false)
            AppointmentStore.update(context, updated)
        }
    }

    companion object {
        const val CHANNEL_ID = "appointments_alarm"

        fun createChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                val ch = NotificationChannel(
                    CHANNEL_ID,
                    "تنبيهات المواعيد",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "تنبيهات قبل المواعيد المستخرجة من واتساب"
                    enableVibration(true)
                }
                nm.createNotificationChannel(ch)
            }
        }
    }
}
