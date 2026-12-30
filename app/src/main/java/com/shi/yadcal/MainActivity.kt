package com.shi.yadcal

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import java.time.LocalDate

val eventColors = listOf(
    Color(0xFF5C6BC0), Color(0xFFEF5350), Color(0xFFFF9800),
    Color(0xFF43A047), Color(0xFF00ACC1), Color(0xFFAB47BC)
)

fun colorOf(e: Event) = eventColors.getOrElse(e.color) { eventColors[0] }

// Android 12+ follows the wallpaper colours; older phones get an indigo palette
@Composable
private fun YadTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val context = LocalContext.current
    val colors = when {
        Build.VERSION.SDK_INT >= 31 ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> darkColorScheme(
            primary = Color(0xFFBAC3FF), onPrimary = Color(0xFF15267B),
            primaryContainer = Color(0xFF303F9F), onPrimaryContainer = Color(0xFFDEE0FF)
        )
        else -> lightColorScheme(
            primary = Color(0xFF3949AB), onPrimary = Color.White,
            primaryContainer = Color(0xFFDEE0FF), onPrimaryContainer = Color(0xFF00105C)
        )
    }
    MaterialTheme(colorScheme = colors, content = content)
}

class MainActivity : ComponentActivity() {
    private var events by mutableStateOf(listOf<Event>())
    private var today by mutableStateOf(LocalDate.now())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 0)
        events = Store.load(this)
        events.forEach { schedule(this, it) }
        setContent {
            YadTheme {
                Surface(Modifier.fillMaxSize()) {
                    var day by rememberSaveable { mutableStateOf(LocalDate.now()) }
                    var editing by remember { mutableStateOf<Event?>(null) }
                    Box(Modifier.safeDrawingPadding()) {
                        val e = editing
                        if (e == null) CalendarScreen(events, today, day, { day = it }, { editing = it })
                        else Editor(
                            e, events.any { it.id == e.id }, today,
                            save = { saved ->
                                // Id 0 marks a duplicate that still needs its own id
                                val new = if (saved.id != 0) saved
                                else saved.copy(id = (events.maxOfOrNull { it.id } ?: 0) + 1)
                                commit(new.id, new)
                                day = new.start.toLocalDate()
                                editing = null
                            },
                            delete = { commit(e.id, null); editing = null },
                            close = { editing = null }
                        )
                    }
                }
            }
        }
    }

    // The app may have been left open past midnight
    override fun onResume() {
        super.onResume()
        today = LocalDate.now()
    }

    private fun commit(id: Int, event: Event?) {
        cancel(this, id)
        events = events.filter { it.id != id } + listOfNotNull(event)
        Store.save(this, events)
        event?.let { schedule(this, it) }
    }
}
