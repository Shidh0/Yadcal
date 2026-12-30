package com.shi.yadcal

import android.content.Intent
import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter

fun format(pattern: String): DateTimeFormatter = DateTimeFormatter.ofPattern(pattern)

@Composable
fun CalendarScreen(
    events: List<Event>, today: LocalDate, day: LocalDate,
    pick: (LocalDate) -> Unit, edit: (Event) -> Unit
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    // The drag handler outlives recompositions, so it must read the latest day
    val currentDay by rememberUpdatedState(day)
    val currentPick by rememberUpdatedState(pick)

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                day.format(format("MMMM yyyy")), Modifier.weight(1f),
                style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold
            )
            TextButton({ pick(day.minusMonths(1)) }) { Text("‹", style = MaterialTheme.typography.headlineSmall) }
            TextButton({ pick(day.plusMonths(1)) }) { Text("›", style = MaterialTheme.typography.headlineSmall) }
            if (day != today) TextButton({ pick(today) }) { Text("Today") }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            var drag by remember { mutableFloatStateOf(0f) }
            Column(Modifier.pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { drag = 0f },
                    onDragEnd = {
                        if (drag > 100) currentPick(currentDay.minusMonths(1))
                        if (drag < -100) currentPick(currentDay.plusMonths(1))
                    }
                ) { _, amount -> drag += amount }
            }) {
                Row(Modifier.padding(vertical = 8.dp)) {
                    "SMTWTFS".forEach {
                        Box(Modifier.weight(1f), Alignment.Center) {
                            Text(it.toString(), style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                        }
                    }
                }
                AnimatedContent(
                    targetState = YearMonth.from(day),
                    transitionSpec = {
                        val side = if (targetState > initialState) 1 else -1
                        slideInHorizontally { it * side } togetherWith slideOutHorizontally { -it * side }
                    },
                    label = "month"
                ) { month -> MonthGrid(month, events, today, day, pick) }
            }

            Text(
                day.format(format("EEEE, d MMMM")), Modifier.padding(top = 12.dp),
                style = MaterialTheme.typography.titleMedium
            )
            val onDay = events.filter { it.isOn(day) }.sortedBy { it.start.toLocalTime() }
            if (onDay.isEmpty()) Text("No events", Modifier.padding(vertical = 8.dp), color = colors.onSurfaceVariant)
            onDay.forEach { e ->
                val details = listOfNotNull(
                    e.start.format(format("h:mm a")),
                    e.repeat.takeIf { it != Repeat.NONE }?.label,
                    e.note.takeIf { it.isNotBlank() }
                ).joinToString(" · ")
                EventCard(e, e.title, details) { edit(e) }
            }

            // Always counted from the real today, whichever date is selected
            val coming = events.mapNotNull { e -> e.daysLeft(today)?.let { e to it } }.sortedBy { it.second }
            if (coming.isNotEmpty()) {
                Text("Countdown", Modifier.padding(top = 16.dp), style = MaterialTheme.typography.titleMedium)
                coming.forEach { (e, days) ->
                    val date = e.nextDate(today)!!
                    EventCard(e, daysLeftText(days, e.title), date.format(format("EEE, d MMM"))) { pick(date) }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            TextButton({ context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }) {
                Text("Battery settings")
            }
            ExtendedFloatingActionButton({ edit(newEvent(events, day)) }) { Text("+ Event") }
        }
    }
}

@Composable
private fun MonthGrid(
    month: YearMonth, events: List<Event>, today: LocalDate, day: LocalDate, pick: (LocalDate) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val blanks = month.atDay(1).dayOfWeek.value % 7
    Column {
        // Always six rows, so the list below does not jump between months
        (0 until 6).forEach { week ->
            Row {
                (0 until 7).forEach { col ->
                    val n = week * 7 + col - blanks + 1
                    Box(Modifier.weight(1f).height(46.dp), Alignment.Center) {
                        if (n in 1..month.lengthOfMonth()) {
                            val date = month.atDay(n)
                            val selected = date == day
                            val isToday = date == today
                            val text = if (selected) colors.onPrimary else if (isToday) colors.primary else colors.onSurface
                            Column(
                                Modifier.size(44.dp).clip(CircleShape)
                                    .background(if (selected) colors.primary else colors.surface)
                                    .border(1.5.dp, if (isToday) colors.primary else colors.surface.copy(alpha = 0f), CircleShape)
                                    .clickable { pick(date) },
                                Arrangement.Center, Alignment.CenterHorizontally
                            ) {
                                Text("$n", color = text, fontWeight = if (isToday) FontWeight.Bold else null)
                                Row(Modifier.height(5.dp), Arrangement.spacedBy(2.dp)) {
                                    events.filter { it.isOn(date) }.take(3).forEach {
                                        Box(Modifier.size(5.dp).background(if (selected) colors.onPrimary else colorOf(it), CircleShape))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EventCard(e: Event, title: String, details: String, click: () -> Unit) {
    Card(click, Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Row(Modifier.height(IntrinsicSize.Min)) {
            Box(Modifier.width(6.dp).fillMaxHeight().background(colorOf(e)))
            Column(Modifier.padding(12.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(details, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
