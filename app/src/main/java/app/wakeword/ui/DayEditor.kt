package app.wakeword.ui

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.wakeword.schedule.DayMode
import app.wakeword.schedule.DaySchedule
import app.wakeword.schedule.MINUTES_PER_DAY
import app.wakeword.schedule.Window
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale

/** Which time is being picked: window [index] (or a new one) and its start or end. */
private data class Picking(val index: Int, val start: Boolean)

private val DEFAULT_WINDOW = Window(9 * 60, 18 * 60)

private fun format(minute: Int) = "%02d:%02d".format(minute / 60, minute % 60)

@Composable
fun DayEditor(day: DayOfWeek, schedule: DaySchedule, onChange: (DaySchedule) -> Unit, onCopyToAll: () -> Unit) {
    var picking by remember { mutableStateOf<Picking?>(null) }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(day.getDisplayName(TextStyle.FULL, Locale.UK), style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val labels = mapOf(DayMode.ALWAYS to "All day", DayMode.WINDOWS to "Hours", DayMode.NEVER to "Off")
                for ((mode, label) in labels) {
                    FilterChip(
                        selected = schedule.mode == mode,
                        onClick = {
                            val windows = schedule.windows.ifEmpty { listOf(DEFAULT_WINDOW) }
                            onChange(DaySchedule(mode, if (mode == DayMode.WINDOWS) windows else schedule.windows))
                        },
                        label = { Text(label) },
                    )
                }
            }
            if (schedule.mode == DayMode.WINDOWS) {
                schedule.windows.forEachIndexed { index, window ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(onClick = { picking = Picking(index, true) }) { Text(format(window.start)) }
                        Text("  to  ")
                        OutlinedButton(onClick = { picking = Picking(index, false) }) { Text(format(window.end)) }
                        if (window.overnight && window.end != 0) Text(" +1 day")
                        TextButton(onClick = {
                            onChange(schedule.copy(windows = schedule.windows.filterIndexed { i, _ -> i != index }))
                        }) { Text("Remove") }
                    }
                }
                Row {
                    TextButton(onClick = {
                        onChange(schedule.copy(windows = schedule.windows + DEFAULT_WINDOW))
                    }) { Text("Add window") }
                    TextButton(onClick = onCopyToAll) { Text("Copy to all days") }
                }
            }
        }
    }

    picking?.let { target ->
        val window = schedule.windows.getOrNull(target.index) ?: return@let
        val initial = if (target.start) window.start else window.end
        TimeDialog(initial, onDismiss = { picking = null }) { minute ->
            picking = null
            var start = if (target.start) minute else window.start
            var end = if (target.start) window.end else minute
            // An empty window is not allowed, so push the other side an hour along.
            if (start == end) {
                if (target.start) end = (start + 60) % MINUTES_PER_DAY
                else start = (end + MINUTES_PER_DAY - 60) % MINUTES_PER_DAY
            }
            onChange(
                schedule.copy(
                    windows = schedule.windows.mapIndexed { i, w -> if (i == target.index) Window(start, end) else w },
                ),
            )
        }
    }
}

@Composable
private fun TimeDialog(initial: Int, onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    val state = rememberTimePickerState(
        initialHour = initial / 60,
        initialMinute = initial % 60,
        is24Hour = DateFormat.is24HourFormat(LocalContext.current),
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = { onPick(state.hour * 60 + state.minute) }) { Text("OK") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        text = { TimePicker(state) },
    )
}
