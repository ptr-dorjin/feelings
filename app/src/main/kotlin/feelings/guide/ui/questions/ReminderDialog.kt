package feelings.guide.ui.questions

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import feelings.guide.R
import feelings.guide.data.Reminder
import feelings.guide.data.ReminderType
import java.time.LocalTime
import java.time.format.DateTimeFormatter

const val MAX_REMINDER_INTERVAL_VALUE = 999
private val DEFAULT_DAILY_TIME: LocalTime = LocalTime.of(20, 0)

/** Daily first, as the default kind. */
private val TYPE_ORDER = listOf(ReminderType.DAILY, ReminderType.INTERVAL)

private enum class IntervalUnit(val minutes: Int) { MINUTES(1), HOURS(60) }

/**
 * Sets up a question's reminder: either every N minutes/hours, or daily at a time of day. The two
 * kinds are mutually exclusive — saving one replaces whatever reminder the question had.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReminderDialog(
    current: Reminder?,
    is24Hour: Boolean,
    onDismiss: () -> Unit,
    onSave: (Reminder) -> Unit,
    onTurnOff: () -> Unit,
) {
    var type by rememberSaveable {
        // Daily is the default for a new reminder; an existing one opens on its own kind.
        mutableStateOf(if (current is Reminder.Interval) ReminderType.INTERVAL else ReminderType.DAILY)
    }
    val currentInterval = (current as? Reminder.Interval)?.minutes
    var unit by rememberSaveable {
        mutableStateOf(
            if (currentInterval == null || currentInterval % 60 == 0) IntervalUnit.HOURS else IntervalUnit.MINUTES
        )
    }
    var intervalText by rememberSaveable {
        mutableStateOf(currentInterval?.let { (it / unit.minutes).toString() } ?: "1")
    }
    val initialTime = (current as? Reminder.Daily)?.time ?: DEFAULT_DAILY_TIME
    val timeState = rememberTimePickerState(initialTime.hour, initialTime.minute, is24Hour)

    val intervalValue = intervalText.toIntOrNull()?.takeIf { it in 1..MAX_REMINDER_INTERVAL_VALUE }
    val reminder: Reminder? = when (type) {
        ReminderType.INTERVAL -> intervalValue?.let { Reminder.Interval(it * unit.minutes) }
        ReminderType.DAILY -> Reminder.Daily(LocalTime.of(timeState.hour, timeState.minute))
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        // The platform default width can be narrower than the TimePicker dial.
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .padding(horizontal = 16.dp)
            .testTag("reminderDialog"),
        title = { Text(stringResource(R.string.title_reminder_dialog)) },
        text = {
            // Scrollable: the dial doesn't fit on short screens (e.g. landscape phones).
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    TYPE_ORDER.forEachIndexed { index, option ->
                        SegmentedButton(
                            selected = type == option,
                            onClick = { type = option },
                            shape = SegmentedButtonDefaults.itemShape(index, TYPE_ORDER.size),
                            modifier = Modifier.testTag("reminderType_${option.name}"),
                        ) {
                            Text(
                                stringResource(
                                    when (option) {
                                        ReminderType.INTERVAL -> R.string.reminder_type_interval
                                        ReminderType.DAILY -> R.string.reminder_type_daily
                                    }
                                )
                            )
                        }
                    }
                }
                when (type) {
                    ReminderType.INTERVAL -> IntervalInput(
                        text = intervalText,
                        onTextChange = { intervalText = it.filter(Char::isDigit).take(3) },
                        unit = unit,
                        onUnitChange = { unit = it },
                        isError = intervalValue == null,
                    )
                    ReminderType.DAILY -> Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = stringResource(R.string.reminder_daily_time_label),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 12.dp),
                        )
                        TimePicker(state = timeState, modifier = Modifier.testTag("reminderTimePicker"))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { reminder?.let(onSave) },
                enabled = reminder != null,
                modifier = Modifier.testTag("reminderSaveButton"),
            ) { Text(stringResource(R.string.btn_save)) }
        },
        dismissButton = {
            Row {
                if (current != null) {
                    TextButton(onClick = onTurnOff, modifier = Modifier.testTag("reminderTurnOffButton")) {
                        Text(stringResource(R.string.btn_turn_off))
                    }
                }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.btn_cancel)) }
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun IntervalInput(
    text: String,
    onTextChange: (String) -> Unit,
    unit: IntervalUnit,
    onUnitChange: (IntervalUnit) -> Unit,
    isError: Boolean,
) {
    Column(modifier = Modifier.padding(top = 20.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(
                value = text,
                onValueChange = onTextChange,
                label = { Text(stringResource(R.string.reminder_every_label)) },
                singleLine = true,
                isError = isError,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier
                    .width(96.dp)
                    .testTag("reminderIntervalField"),
            )
            SingleChoiceSegmentedButtonRow(modifier = Modifier.weight(1f)) {
                IntervalUnit.entries.forEachIndexed { index, option ->
                    SegmentedButton(
                        selected = unit == option,
                        onClick = { onUnitChange(option) },
                        shape = SegmentedButtonDefaults.itemShape(index, IntervalUnit.entries.size),
                        icon = {},
                        modifier = Modifier.testTag("reminderUnit_${option.name}"),
                    ) {
                        Text(
                            stringResource(
                                when (option) {
                                    IntervalUnit.MINUTES -> R.string.reminder_unit_minutes
                                    IntervalUnit.HOURS -> R.string.reminder_unit_hours
                                }
                            ),
                            maxLines = 1,
                        )
                    }
                }
            }
        }
        if (isError) {
            Text(
                text = stringResource(R.string.reminder_interval_invalid, MAX_REMINDER_INTERVAL_VALUE),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

/** Short, human-readable description of [reminder], e.g. "Every 2 hours" or "Daily at 20:00". */
@Composable
fun reminderSummary(reminder: Reminder, timeFormatter: DateTimeFormatter): String = when (reminder) {
    is Reminder.Interval ->
        if (reminder.minutes % 60 == 0) {
            val hours = reminder.minutes / 60
            pluralStringResource(R.plurals.reminder_summary_every_hours, hours, hours)
        } else {
            pluralStringResource(R.plurals.reminder_summary_every_minutes, reminder.minutes, reminder.minutes)
        }
    is Reminder.Daily -> stringResource(R.string.reminder_summary_daily, reminder.time.format(timeFormatter))
}
