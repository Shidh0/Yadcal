package com.shi.yadcal

import android.content.Context
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime

enum class Repeat(val label: String) { NONE("Once"), DAILY("Daily"), WEEKLY("Weekly"), MONTHLY("Monthly"), YEARLY("Yearly") }

val leads = listOf(-1 to "No reminder", 0 to "At start", 10 to "10 min before", 60 to "1 hour before", 1440 to "1 day before")

data class Event(
    val id: Int, val title: String, val start: LocalDateTime,
    val repeat: Repeat, val lead: Int, val note: String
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
}

object Store {
    private fun file(c: Context) = AtomicFile(File(c.filesDir, "events.json"))

    fun load(c: Context): List<Event> {
        if (!file(c).baseFile.exists()) return emptyList()
        val a = JSONArray(String(file(c).readFully()))
        return (0 until a.length()).map { a.getJSONObject(it) }.map {
            Event(
                it.getInt("id"), it.getString("title"), LocalDateTime.parse(it.getString("start")),
                Repeat.valueOf(it.getString("repeat")), it.getInt("lead"), it.getString("note")
            )
        }
    }

    fun save(c: Context, events: List<Event>) {
        val a = JSONArray()
        events.forEach {
            a.put(JSONObject().put("id", it.id).put("title", it.title).put("start", it.start.toString())
                .put("repeat", it.repeat.name).put("lead", it.lead).put("note", it.note))
        }
        val f = file(c)
        val out = f.startWrite()
        out.write(a.toString().toByteArray())
        f.finishWrite(out)
    }
}
