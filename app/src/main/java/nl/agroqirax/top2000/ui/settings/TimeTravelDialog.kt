package nl.agroqirax.top2000.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.TimeInputColors
import androidx.compose.material3.TimeInputDefaults
import androidx.compose.material3.TimePickerState
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import nl.agroqirax.top2000.R
import nl.agroqirax.top2000.core.npo.AMSTERDAM
import nl.agroqirax.top2000.ui.components.AppIcon
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * By default the field being edited gets a primary container fill, which stood out oddly in the
 * dialog: it's a lighter shade of the dialog's own background instead, with a subtle outline.
 */
@Composable
private fun timeColors(): TimeInputColors {
    val c = MaterialTheme.colorScheme
    return TimeInputDefaults.colors(
        timeTextFieldColors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = c.onSurface.copy(alpha = 0.08f).compositeOver(c.surfaceContainerHighest),
            unfocusedContainerColor = c.surfaceContainerHighest,
            focusedTextColor = c.onSurface,
            unfocusedTextColor = c.onSurface,
            focusedBorderColor = c.outline,
            unfocusedBorderColor = Color.Transparent,
            cursorColor = c.primary,
        ),
    )
}

/**
 * Moments worth trying: just before, during and at the end of the broadcast of [editionYear], the
 * newest list (the player and the New Year countdown go by that one). The last is a minute and a
 * half before midnight as it's heard.
 */
@Composable
private fun presetsFor(editionYear: Int): List<Pair<String, LocalDateTime>> = listOf(
    stringResource(R.string.time_travel_preset_before, editionYear) to LocalDateTime.of(editionYear, 12, 24, 20, 0),
    stringResource(R.string.time_travel_preset_live, editionYear) to LocalDateTime.of(editionYear, 12, 27, 13, 55),
    stringResource(R.string.time_travel_preset_new_year, editionYear + 1) to LocalDateTime.of(editionYear, 12, 31, 23, 59),
)

/**
 * Pick the moment (Amsterdam time) the app should act as if it were. It opens at the app's
 * current time, which keeps running while time travel is on; [onOff] goes back to real time.
 */
@Composable
fun TimeTravelDialog(
    editionYear: Int,
    offsetSeconds: Long,
    onSet: (LocalDateTime) -> Unit,
    onOff: () -> Unit,
    onDismiss: () -> Unit,
) {
    val on = offsetSeconds != 0L
    val presets = presetsFor(editionYear)
    val start = remember {
        if (on) {
            Instant.ofEpochSecond(System.currentTimeMillis() / 1000 + offsetSeconds).atZone(AMSTERDAM).toLocalDateTime()
        } else {
            presets.last().second
        }
    }
    var date by remember { mutableStateOf(start.toLocalDate()) }
    // A preset replaces the time input's state (it has no setter for both at once).
    var time by remember { mutableStateOf(start.hour to start.minute) }
    val timeState = remember(time) { TimePickerState(time.first, time.second, is24Hour = true) }
    var pickingDate by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { AppIcon(R.drawable.ic_bug, null) },
        title = { Text(stringResource(R.string.settings_time_travel)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(stringResource(R.string.time_travel_body), style = MaterialTheme.typography.bodyMedium)
                OutlinedButton(onClick = { pickingDate = true }, modifier = Modifier.fillMaxWidth()) {
                    AppIcon(R.drawable.ic_history, null, Modifier.size(ButtonDefaults.IconSize))
                    Text(
                        date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL)),
                        modifier = Modifier.padding(start = ButtonDefaults.IconSpacing),
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    key(timeState) { TimeInput(timeState, colors = timeColors()) }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                    presets.forEach { (label, moment) ->
                        SuggestionChip(
                            onClick = {
                                date = moment.toLocalDate()
                                time = moment.hour to moment.minute
                            },
                            label = { Text(label) },
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSet(date.atTime(timeState.hour, timeState.minute)) }) {
                Text(stringResource(R.string.time_travel_set))
            }
        },
        dismissButton = {
            Row {
                if (on) TextButton(onClick = onOff) { Text(stringResource(R.string.settings_time_travel_reset)) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
            }
        },
    )

    if (pickingDate) {
        // The date picker works in UTC midnights.
        val picker = rememberDatePickerState(initialSelectedDateMillis = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog(
            onDismissRequest = { pickingDate = false },
            confirmButton = {
                TextButton(onClick = {
                    picker.selectedDateMillis?.let { date = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() }
                    pickingDate = false
                }) { Text(stringResource(R.string.action_done)) }
            },
            dismissButton = { TextButton(onClick = { pickingDate = false }) { Text(stringResource(R.string.action_cancel)) } },
        ) {
            DatePicker(picker)
        }
    }
}
