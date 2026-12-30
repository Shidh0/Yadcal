package com.shi.yadcal

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

fun newEvent(events: List<Event>, day: LocalDate): Event {
    val id = (events.maxOfOrNull { it.id } ?: 0) + 1
    // Next full hour; after 11 PM stay on the chosen day instead of wrapping to midnight
    val hour = (LocalTime.now().hour + 1).coerceAtMost(23)
    return Event(id, "", day.atTime(hour, 0), Repeat.NONE, 10, "", countdown = 10)
}

@Composable
fun Editor(
    original: Event, exists: Boolean, today: LocalDate,
    save: (Event) -> Unit, delete: () -> Unit, close: () -> Unit
) {
    val context = LocalContext.current
    var e by remember { mutableStateOf(original) }
    var custom by remember { mutableStateOf(original.countdown !in countdownChoices) }
    var customText by remember { mutableStateOf(if (custom) original.countdown.toString() else "") }
    var askDelete by remember { mutableStateOf(false) }
    var askDiscard by remember { mutableStateOf(false) }
    val back: () -> Unit = { if (e == original) close() else { askDiscard = true } }
    BackHandler(onBack = back)

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        Arrangement.spacedBy(12.dp)
    ) {
        Text(if (exists) "Edit event" else "New event", style = MaterialTheme.typography.headlineSmall)
        OutlinedTextField(
            e.title, { e = e.copy(title = it) }, Modifier.fillMaxWidth(), label = { Text("Title") },
            singleLine = true, keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({
                val d = e.start.toLocalDate()
                DatePickerDialog(context, { _, y, m, dd ->
                    e = e.copy(start = LocalDateTime.of(LocalDate.of(y, m + 1, dd), e.start.toLocalTime()))
                }, d.year, d.monthValue - 1, d.dayOfMonth).show()
            }) { Text(e.start.format(format("EEE, d MMM yyyy"))) }
            OutlinedButton({
                TimePickerDialog(context, { _, h, m ->
                    e = e.copy(start = e.start.withHour(h).withMinute(m))
                }, e.start.hour, e.start.minute, DateFormat.is24HourFormat(context)).show()
            }) { Text(e.start.format(format("h:mm a"))) }
        }

        Label("Repeat")
        Chips {
            Repeat.entries.forEach { FilterChip(e.repeat == it, { e = e.copy(repeat = it) }, { Text(it.label) }) }
        }

        Label("Reminder")
        Chips {
            leads.forEach { (min, label) -> FilterChip(e.lead == min, { e = e.copy(lead = min) }, { Text(label) }) }
        }
        val now = LocalDateTime.now()
        if (e.lead >= 0 && e.nextReminder(now) == null)
            Text("This reminder time has already passed, so it will not ring.", color = MaterialTheme.colorScheme.error)

        if (e.repeat != Repeat.DAILY) {
            Label("Days-left countdown: start this many days before")
            Chips {
                countdownChoices.forEach {
                    FilterChip(!custom && e.countdown == it, {
                        custom = false
                        e = e.copy(countdown = it)
                    }, { Text(if (it == 0) "Off" else "$it") })
                }
                FilterChip(custom, {
                    custom = true
                    customText = e.countdown.toString()
                }, { Text("Custom") })
            }
            if (custom) OutlinedTextField(
                customText, {
                    customText = it.filter(Char::isDigit).take(3)
                    e = e.copy(countdown = customText.toIntOrNull() ?: 0)
                }, label = { Text("Days before (1–999)") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
            )
            if (e.countdown > 0) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Notify me daily at 9:00 AM", Modifier.weight(1f))
                    Switch(e.notifyDaily, { e = e.copy(notifyDaily = it) })
                }
                val date = e.nextDate(today)
                if (date != null) Text(
                    daysLeftText(date.toEpochDay() - today.toEpochDay(), e.title.ifBlank { "Event" }),
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }

        Label("Colour")
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            eventColors.forEachIndexed { i, color ->
                Box(
                    Modifier.size(36.dp).clip(CircleShape).background(color).clickable { e = e.copy(color = i) },
                    Alignment.Center
                ) { if (e.color == i) Text("✓", color = androidx.compose.ui.graphics.Color.White) }
            }
        }

        OutlinedTextField(
            e.note, { e = e.copy(note = it) }, Modifier.fillMaxWidth(), label = { Text("Note") },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)
        )
        Button({ save(e.copy(title = e.title.ifBlank { "Event" })) }, Modifier.fillMaxWidth()) { Text("Save") }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            TextButton(back) { Text("Cancel") }
            if (exists) {
                // A copy gets a fresh id when it is saved
                TextButton({ save(e.copy(id = 0)) }) { Text("Duplicate") }
                TextButton({ askDelete = true }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            }
        }
    }

    if (askDelete) Confirm("Delete this event?", "Delete", delete) { askDelete = false }
    if (askDiscard) Confirm("Discard your changes?", "Discard", close) { askDiscard = false }
}

@Composable
private fun Label(text: String) = Text(text, style = MaterialTheme.typography.titleSmall)

@Composable
private fun Chips(content: @Composable RowScope.() -> Unit) =
    Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp), content = content)

@Composable
private fun Confirm(question: String, yes: String, confirm: () -> Unit, dismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(question) },
        confirmButton = { TextButton({ dismiss(); confirm() }) { Text(yes) } },
        dismissButton = { TextButton(dismiss) { Text("Keep") } }
    )
}
