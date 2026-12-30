package com.shi.yadcal

import android.content.Context
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit

enum class Repeat(val label: String) { NONE("Once"), DAILY("Daily"), WEEKLY("Weekly"), MONTHLY("Monthly"), YEARLY("Yearly") }

val leads = listOf(
    -1 to "No reminder", 0 to "At start", 10 to "10 min before", 60 to "1 hour before", 1440 to "1 day before",
    2880 to "2 days before", 10080 to "1 week before", 14400 to "10 days before"
)

// How many days ahead the "x days left" countdown can start
val countdownChoices = listOf(0, 1, 3, 5, 7, 10, 15, 30)
val countdownTime: LocalTime = LocalTime.of(9, 0)

fun daysLeftText(days: Long, title: String) = when (days) {
    0L -> "Today: $title"
    1L -> "1 day left to $title"
    else -> "$days days left to $title"
}

data class Event(
    val id: Int, val title: String, val start: LocalDateTime,
    val repeat: Repeat, val lead: Int, val note: String,
    val countdown: Int = 0, val notifyDaily: Boolean = true, val color: Int = 0
) {
    // Counted from the first date, so a monthly event on the 31st does not drift
    fun occurrence(n: Long): LocalDateTime = when (repeat) {
        Repeat.NONE -> start
        Repeat.DAILY -> start.plusDays(n)
        Repeat.WEEKLY -> start.plusWeeks(n)
        Repeat.MONTHLY -> start.plusMonths(n)
        Repeat.YEARLY -> start.plusYears(n)
    }

    private fun occurrences() = generateSequence(0L) { it + 1 }
        .take(if (repeat == Repeat.NONE) 1 else 40000).map { occurrence(it) }

    fun isOn(day: LocalDate) =
        occurrences().takeWhile { it.toLocalDate() <= day }.any { it.toLocalDate() == day }

    fun nextReminder(after: LocalDateTime): LocalDateTime? =
        if (lead < 0) null
        else occurrences().map { it.minusMinutes(lead.toLong()) }.firstOrNull { it > after }

    fun nextDate(from: LocalDate): LocalDate? =
        occurrences().map { it.toLocalDate() }.firstOrNull { it >= from }

    // Days to show in the countdown, or null when the event is not inside its window.
    // A daily event would always read "Today", so it has no countdown.
    fun daysLeft(today: LocalDate): Long? {
        if (countdown <= 0 || repeat == Repeat.DAILY) return null
        val days = ChronoUnit.DAYS.between(today, nextDate(today) ?: return null)
        return days.takeIf { it <= countdown }
    }

    // The next 9:00 AM that falls inside the countdown window and before the event
    fun nextCountdown(after: LocalDateTime): LocalDateTime? {
        if (countdown <= 0 || !notifyDaily || repeat == Repeat.DAILY) return null
        var day = after.toLocalDate()
        if (day.atTime(countdownTime) <= after) day = day.plusDays(1)
        val next = occurrences().firstOrNull { it > day.atTime(countdownTime) } ?: return null
        return maxOf(day, next.toLocalDate().minusDays(countdown.toLong())).atTime(countdownTime)
    }
}

object Store {
    private fun file(c: Context) = AtomicFile(File(c.filesDir, "events.json"))

    fun load(c: Context): List<Event> {
        if (!file(c).baseFile.exists()) return emptyList()
        val a = JSONArray(String(file(c).readFully()))
        return (0 until a.length()).map { a.getJSONObject(it) }.map {
            Event(
                it.getInt("id"), it.getString("title"), LocalDateTime.parse(it.getString("start")),
                Repeat.valueOf(it.getString("repeat")), it.getInt("lead"), it.getString("note"),
                // Absent in files saved by 0.2
                it.optInt("countdown", 0), it.optBoolean("notifyDaily", true), it.optInt("color", 0)
            )
        }
    }

    fun save(c: Context, events: List<Event>) {
        val a = JSONArray()
        events.forEach {
            a.put(JSONObject().put("id", it.id).put("title", it.title).put("start", it.start.toString())
                .put("repeat", it.repeat.name).put("lead", it.lead).put("note", it.note)
                .put("countdown", it.countdown).put("notifyDaily", it.notifyDaily).put("color", it.color))
        }
        val f = file(c)
        val out = f.startWrite()
        out.write(a.toString().toByteArray())
        f.finishWrite(out)
    }
}
