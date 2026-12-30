package com.shi.yadcal

import android.Manifest
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter

private fun format(pattern: String) = DateTimeFormatter.ofPattern(pattern)

class MainActivity : ComponentActivity() {
    private var events by mutableStateOf(listOf<Event>())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 0)
        events = Store.load(this)
        events.forEach { schedule(this, it) }
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(Modifier.fillMaxSize()) {
                    var day by remember { mutableStateOf(LocalDate.now()) }
                    var editing by remember { mutableStateOf<Event?>(null) }
                    Box(Modifier.safeDrawingPadding().padding(16.dp)) {
                        val e = editing
                        if (e == null) Month(day, { day = it }, { editing = it })
                        else Editor(e) { editing = null }
                    }
                }
            }
        }
    }

    private fun commit(id: Int, event: Event?) {
        cancel(this, id)
        events = events.filter { it.id != id } + listOfNotNull(event)
        Store.save(this, events)
        event?.let { schedule(this, it) }
    }

    @Composable
    private fun Month(day: LocalDate, pick: (LocalDate) -> Unit, edit: (Event) -> Unit) {
        val month = YearMonth.from(day)
        val blanks = month.atDay(1).dayOfWeek.value % 7
        Column(Modifier.fillMaxSize()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton({ pick(day.minusMonths(1)) }) { Text("‹") }
                Text(day.format(format("MMMM yyyy")), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                TextButton({ pick(day.plusMonths(1)) }) { Text("›") }
                TextButton({ pick(LocalDate.now()) }) { Text("Today") }
            }
            Row { "SMTWTFS".forEach { Box(Modifier.weight(1f), Alignment.Center) { Text(it.toString()) } } }
            (0 until blanks + month.lengthOfMonth()).chunked(7).forEach { week ->
                Row {
                    (0 until 7).forEach { col ->
                        val n = (week.getOrNull(col) ?: -1) - blanks + 1
                        Box(Modifier.weight(1f).height(44.dp), Alignment.Center) {
                            if (n > 0) {
                                val date = month.atDay(n)
                                val colors = MaterialTheme.colorScheme
                                Column(
                                    Modifier.size(42.dp)
                                        .background(if (date == day) colors.primaryContainer else colors.surface, CircleShape)
                                        .clickable { pick(date) },
                                    Arrangement.Center, Alignment.CenterHorizontally
                                ) {
                                    Text("$n", color = if (date == LocalDate.now()) colors.primary else colors.onSurface)
                                    if (events.any { it.isOn(date) }) Box(Modifier.size(4.dp).background(colors.primary, CircleShape))
                                }
                            }
                        }
                    }
                }
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                val today = events.filter { it.isOn(day) }.sortedBy { it.start.toLocalTime() }
                if (today.isEmpty()) Text("No events", Modifier.padding(8.dp))
                today.forEach {
                    Card(Modifier.fillMaxWidth().padding(top = 8.dp).clickable { edit(it) }) {
                        Text("${it.start.format(format("h:mm a"))}  ${it.title}", Modifier.padding(16.dp))
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                TextButton({ startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }) { Text("Battery settings") }
                Button({
                    val id = (events.maxOfOrNull { it.id } ?: 0) + 1
                    val start = LocalDateTime.of(day, LocalTime.now().plusHours(1).withMinute(0).withSecond(0).withNano(0))
                    edit(Event(id, "", start, Repeat.NONE, 10, ""))
                }) { Text("+ Event") }
            }
        }
    }

    @Composable
    private fun Editor(original: Event, close: () -> Unit) {
        var e by remember { mutableStateOf(original) }
        BackHandler(onBack = close)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(e.title, { e = e.copy(title = it) }, Modifier.fillMaxWidth(), label = { Text("Title") })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton({
                    val d = e.start.toLocalDate()
                    DatePickerDialog(this@MainActivity, { _, y, m, dd ->
                        e = e.copy(start = LocalDateTime.of(LocalDate.of(y, m + 1, dd), e.start.toLocalTime()))
                    }, d.year, d.monthValue - 1, d.dayOfMonth).show()
                }) { Text(e.start.format(format("d MMM yyyy"))) }
                OutlinedButton({
                    TimePickerDialog(this@MainActivity, { _, h, m ->
                        e = e.copy(start = e.start.withHour(h).withMinute(m))
                    }, e.start.hour, e.start.minute, false).show()
                }) { Text(e.start.format(format("h:mm a"))) }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                Repeat.entries.forEach { FilterChip(e.repeat == it, { e = e.copy(repeat = it) }, { Text(it.label) }) }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                leads.forEach { (min, label) -> FilterChip(e.lead == min, { e = e.copy(lead = min) }, { Text(label) }) }
            }
            OutlinedTextField(e.note, { e = e.copy(note = it) }, Modifier.fillMaxWidth(), label = { Text("Note") })
            Button({ commit(e.id, e.copy(title = e.title.ifBlank { "Event" })); close() }, Modifier.fillMaxWidth()) { Text("Save") }
            if (events.any { it.id == e.id }) TextButton({ commit(e.id, null); close() }) { Text("Delete") }
            TextButton(close) { Text("Cancel") }
        }
    }
}
