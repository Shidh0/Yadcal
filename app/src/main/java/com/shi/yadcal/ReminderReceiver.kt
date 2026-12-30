package com.shi.yadcal

import android.app.*
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private const val FIRE = "fire"
private const val SNOOZE = "snooze"
private const val DISMISS = "dismiss"
private const val SNOOZED = "snoozed"

private fun pending(c: Context, action: String, id: Int) = PendingIntent.getBroadcast(
    c, id, Intent(c, ReminderReceiver::class.java).setAction(action).putExtra("id", id),
    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
)

private fun setAlarm(c: Context, millis: Long, p: PendingIntent) {
    val alarms = c.getSystemService(AlarmManager::class.java)
    if (Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms())
        alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, p)
    else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, p)
}

fun schedule(c: Context, e: Event) {
    val next = e.nextReminder(LocalDateTime.now()) ?: return
    setAlarm(c, next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), pending(c, FIRE, e.id))
}

fun cancel(c: Context, id: Int) {
    val alarms = c.getSystemService(AlarmManager::class.java)
    alarms.cancel(pending(c, FIRE, id))
    alarms.cancel(pending(c, SNOOZED, id))
    c.getSystemService(NotificationManager::class.java).cancel(id)
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getIntExtra("id", 0)
        val manager = context.getSystemService(NotificationManager::class.java)
        if (intent.action == DISMISS) return manager.cancel(id)
        val event = Store.load(context).find { it.id == id } ?: return
        if (intent.action == SNOOZE) {
            manager.cancel(id)
            setAlarm(context, System.currentTimeMillis() + 600_000, pending(context, SNOOZED, id))
            return
        }
        manager.createNotificationChannel(
            NotificationChannel("reminders", "Reminders", NotificationManager.IMPORTANCE_HIGH)
        )
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val time = event.start.format(DateTimeFormatter.ofPattern("h:mm a"))
        manager.notify(id, Notification.Builder(context, "reminders")
            .setSmallIcon(R.drawable.ic_bell)
            .setContentTitle(event.title)
            .setContentText(listOf(time, event.note).filter { it.isNotBlank() }.joinToString(" · "))
            .setCategory(Notification.CATEGORY_REMINDER)
            .setContentIntent(open)
            .setAutoCancel(true)
            .addAction(Notification.Action.Builder(null, "Snooze 10 min", pending(context, SNOOZE, id)).build())
            .addAction(Notification.Action.Builder(null, "Dismiss", pending(context, DISMISS, id)).build())
            .build())
        if (intent.action == FIRE) schedule(context, event)
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Store.load(context).forEach { schedule(context, it) }
    }
}
