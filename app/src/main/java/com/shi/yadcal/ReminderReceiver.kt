package com.shi.yadcal

import android.app.*
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private const val FIRE = "fire"
private const val SNOOZE = "snooze"
private const val DISMISS = "dismiss"
private const val SNOOZED = "snoozed"
private const val COUNTDOWN = "countdown"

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

private fun LocalDateTime.millis() = atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

private fun scheduleReminder(c: Context, e: Event) {
    val next = e.nextReminder(LocalDateTime.now()) ?: return
    setAlarm(c, next.millis(), pending(c, FIRE, e.id))
}

private fun scheduleCountdown(c: Context, e: Event) {
    val next = e.nextCountdown(LocalDateTime.now()) ?: return
    setAlarm(c, next.millis(), pending(c, COUNTDOWN, e.id))
}

fun schedule(c: Context, e: Event) {
    scheduleReminder(c, e)
    scheduleCountdown(c, e)
}

private fun openApp(c: Context) = PendingIntent.getActivity(
    c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
)

private fun showCountdown(c: Context, e: Event) {
    val today = LocalDate.now()
    val days = e.daysLeft(today) ?: return
    val date = e.nextDate(today) ?: return
    val manager = c.getSystemService(NotificationManager::class.java)
    manager.createNotificationChannel(
        NotificationChannel("countdown", "Countdowns", NotificationManager.IMPORTANCE_DEFAULT)
    )
    // Tagged so that it never replaces the event's own reminder
    manager.notify(COUNTDOWN, e.id, Notification.Builder(c, "countdown")
        .setSmallIcon(R.drawable.ic_bell)
        .setContentTitle(daysLeftText(days, e.title))
        .setContentText(date.format(DateTimeFormatter.ofPattern("EEE, d MMM")))
        .setContentIntent(openApp(c))
        .setAutoCancel(true)
        .build())
}

fun cancel(c: Context, id: Int) {
    val alarms = c.getSystemService(AlarmManager::class.java)
    alarms.cancel(pending(c, FIRE, id))
    alarms.cancel(pending(c, SNOOZED, id))
    alarms.cancel(pending(c, COUNTDOWN, id))
    val manager = c.getSystemService(NotificationManager::class.java)
    manager.cancel(id)
    manager.cancel(COUNTDOWN, id)
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getIntExtra("id", 0)
        val manager = context.getSystemService(NotificationManager::class.java)
        if (intent.action == DISMISS) return manager.cancel(id)
        val event = Store.load(context).find { it.id == id } ?: return
        if (intent.action == COUNTDOWN) {
            showCountdown(context, event)
            scheduleCountdown(context, event)
            return
        }
        if (intent.action == SNOOZE) {
            manager.cancel(id)
            setAlarm(context, System.currentTimeMillis() + 600_000, pending(context, SNOOZED, id))
            return
        }
        manager.createNotificationChannel(
            NotificationChannel("reminders", "Reminders", NotificationManager.IMPORTANCE_HIGH)
        )
        // A reminder sent a day or more early needs the date too
        val date = if (event.lead >= 1440) event.nextDate(LocalDate.now().plusDays(event.lead / 1440L)) else null
        val time = listOfNotNull(
            date?.format(DateTimeFormatter.ofPattern("EEE, d MMM")),
            event.start.format(DateTimeFormatter.ofPattern("h:mm a"))
        ).joinToString(" · ")
        manager.notify(id, Notification.Builder(context, "reminders")
            .setSmallIcon(R.drawable.ic_bell)
            .setContentTitle(event.title)
            .setContentText(listOf(time, event.note).filter { it.isNotBlank() }.joinToString(" · "))
            .setCategory(Notification.CATEGORY_REMINDER)
            .setContentIntent(openApp(context))
            .setAutoCancel(true)
            .addAction(Notification.Action.Builder(null, "Snooze 10 min", pending(context, SNOOZE, id)).build())
            .addAction(Notification.Action.Builder(null, "Dismiss", pending(context, DISMISS, id)).build())
            .build())
        if (intent.action == FIRE) scheduleReminder(context, event)
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Store.load(context).forEach { schedule(context, it) }
    }
}
