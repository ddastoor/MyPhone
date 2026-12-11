package com.myphone.dialer.ui.components

import android.content.Context
import android.content.Intent
import android.provider.CalendarContract
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.myphone.dialer.data.CallbackReminderRecurrence
import com.myphone.dialer.data.ReminderDestination
import com.myphone.dialer.domain.calendar.CalendarCallbackSuggestion
import com.myphone.dialer.domain.telecom.WorkspaceActionsHelper
import com.myphone.dialer.ui.theme.withPhoneNumerals
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import com.myphone.dialer.system.runCatchingLogged

enum class CallbackPreset {
    FIFTEEN_MIN,
    ONE_HOUR,
    TONIGHT,
    TOMORROW_930,
    TOMORROW_1400,
    NEXT_BIZ_DAY,
    CUSTOM,
}

object CallbackPresetCalculator {

    fun computeTonightMillis(
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): Long {
        val nowZoned = Instant.ofEpochMilli(nowMillis).atZone(zoneId)
        val tonightToday = nowZoned.toLocalDate().atTime(LocalTime.of(20, 0)).atZone(zoneId)
        val target = if (!tonightToday.toInstant().toEpochMilli().let { it > nowMillis }) {
            tonightToday.plusDays(1)
        } else {
            tonightToday
        }
        return target.toInstant().toEpochMilli()
    }

    fun computeTomorrowAtMillis(
        hour: Int,
        minute: Int,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): Long {
        val nowZoned = Instant.ofEpochMilli(nowMillis).atZone(zoneId)
        val tomorrowTarget = nowZoned.toLocalDate()
            .plusDays(1)
            .atTime(LocalTime.of(hour.coerceIn(0, 23), minute.coerceIn(0, 59)))
            .atZone(zoneId)
        return tomorrowTarget.toInstant().toEpochMilli()
    }

    fun computeNextBusinessDayNineThirtyMillis(
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): Long {
        val nowZoned = Instant.ofEpochMilli(nowMillis).atZone(zoneId)
        var targetDate = nowZoned.toLocalDate()
        val nineThirty = LocalTime.of(9, 30)
        // If today is already past 9:00 AM or is a weekend, advance to the next weekday
        if (targetDate.dayOfWeek == DayOfWeek.SATURDAY ||
            targetDate.dayOfWeek == DayOfWeek.SUNDAY ||
            !nowZoned.toLocalTime().isBefore(LocalTime.of(9, 0))
        ) {
            targetDate = targetDate.plusDays(1)
        }
        while (targetDate.dayOfWeek == DayOfWeek.SATURDAY || targetDate.dayOfWeek == DayOfWeek.SUNDAY) {
            targetDate = targetDate.plusDays(1)
        }
        return targetDate.atTime(nineThirty).atZone(zoneId).toInstant().toEpochMilli()
    }

    fun buildCalendarInsertIntent(
        phoneNumber: String,
        displayName: String,
        noteText: String,
        remindAtMillis: Long,
        recurrence: CallbackReminderRecurrence = CallbackReminderRecurrence.NONE,
    ): Intent {
        val who = displayName.trim().ifEmpty { phoneNumber.trim() }
        val desc = buildString {
            append("Call back $phoneNumber")
            if (noteText.isNotBlank()) {
                append("\nNote: ${noteText.trim()}")
            }
        }
        return Intent(Intent.ACTION_INSERT).apply {
            data = CalendarContract.Events.CONTENT_URI
            putExtra(CalendarContract.Events.TITLE, "Call back $who")
            putExtra(CalendarContract.Events.DESCRIPTION, desc)
            putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, remindAtMillis)
            putExtra(CalendarContract.EXTRA_EVENT_END_TIME, remindAtMillis + 15L * 60_000L)
            recurrence.rrule?.let { rrule ->
                putExtra(CalendarContract.Events.RRULE, rrule)
            }
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
    }

    fun launchCalendarReminder(
        context: Context,
        phoneNumber: String,
        displayName: String,
        noteText: String,
        remindAtMillis: Long,
        recurrence: CallbackReminderRecurrence = CallbackReminderRecurrence.NONE,
    ): Boolean {
        val intent = buildCalendarInsertIntent(
            phoneNumber = phoneNumber,
            displayName = displayName,
            noteText = noteText,
            remindAtMillis = remindAtMillis,
            recurrence = recurrence,
        )
        return runCatchingLogged {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalComposeUiApi::class)
@Composable
fun CallbackReminderDialog(
    phoneNumber: String,
    displayName: String = "",
    initialNote: String = "",
    nowProvider: () -> Long = { System.currentTimeMillis() },
    onDismiss: () -> Unit,
    onConfirm: (noteText: String, remindAtMillis: Long) -> Unit,
    onLaunchClockAlarm: ((hour: Int, minute: Int, message: String) -> Unit)? = null,
    calendarSuggestions: List<CalendarCallbackSuggestion> = emptyList(),
    onAddTalkingPoint: ((String) -> Unit)? = null,
    defaultDestination: ReminderDestination = ReminderDestination.IN_APP,
    onLaunchCalendarReminder: ((phoneNumber: String, displayName: String, noteText: String, remindAtMillis: Long) -> Boolean)? = null,
    onConfirmWithRecurrence: ((noteText: String, remindAtMillis: Long, recurrence: CallbackReminderRecurrence) -> Unit)? = null,
    onLaunchCalendarReminderWithRecurrence: ((phoneNumber: String, displayName: String, noteText: String, remindAtMillis: Long, recurrence: CallbackReminderRecurrence) -> Boolean)? = null,
) {
    val context = LocalContext.current
    // Keyed on the number only: a refresh that updates the note must not wipe what the user is typing.
    var noteText by remember(phoneNumber) { mutableStateOf(initialNote) }
    var talkingPointText by remember(phoneNumber) { mutableStateOf("") }
    var selectedPreset by remember { mutableStateOf(CallbackPreset.FIFTEEN_MIN) }
    var selectedCalendarSuggestion by remember { mutableStateOf<CalendarCallbackSuggestion?>(null) }
    var customMinutesText by remember { mutableStateOf("30") }
    var alsoSetClockAlarm by remember { mutableStateOf(false) }
    var selectedDestination by remember(phoneNumber, defaultDestination) { mutableStateOf(defaultDestination) }
    var selectedRecurrence by remember(phoneNumber) { mutableStateOf(CallbackReminderRecurrence.NONE) }

    fun computeTargetMillis(): Long {
        selectedCalendarSuggestion?.let { return it.remindAtMillis }
        val now = nowProvider()
        return when (selectedPreset) {
            CallbackPreset.FIFTEEN_MIN -> now + 15L * 60_000L
            CallbackPreset.ONE_HOUR -> now + 60L * 60_000L
            CallbackPreset.TONIGHT -> CallbackPresetCalculator.computeTonightMillis(now)
            CallbackPreset.TOMORROW_930 -> CallbackPresetCalculator.computeTomorrowAtMillis(9, 30, now)
            CallbackPreset.TOMORROW_1400 -> CallbackPresetCalculator.computeTomorrowAtMillis(14, 0, now)
            CallbackPreset.NEXT_BIZ_DAY -> CallbackPresetCalculator.computeNextBusinessDayNineThirtyMillis(now)
            CallbackPreset.CUSTOM -> {
                val mins = customMinutesText.trim().toLongOrNull()?.coerceIn(1L, 10_080L) ?: 30L
                now + mins * 60_000L
            }
        }
    }

    val isCustomValid = selectedCalendarSuggestion != null ||
        selectedPreset != CallbackPreset.CUSTOM ||
        (customMinutesText.trim().toLongOrNull()?.let { it in 1L..10_080L } == true)

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.large,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .semantics { testTagsAsResourceId = true }
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        title = { Text("Remind me to call back") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .testTag("callback_reminder_dialog"),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = if (displayName.isNotBlank()) {
                        "$displayName (${PhoneDisplayFormatter.formatNumberForDisplay(phoneNumber)})"
                    } else {
                        PhoneDisplayFormatter.formatNumberForDisplay(phoneNumber)
                    },
                    style = MaterialTheme.typography.bodyMedium.withPhoneNumerals(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    RefinedFilterChip(
                        selected = selectedCalendarSuggestion == null && selectedPreset == CallbackPreset.FIFTEEN_MIN,
                        onClick = {
                            selectedCalendarSuggestion = null
                            selectedPreset = CallbackPreset.FIFTEEN_MIN
                        },
                        label = "15 min",
                        modifier = Modifier.testTag("callback_preset_15m"),
                    )
                    RefinedFilterChip(
                        selected = selectedCalendarSuggestion == null && selectedPreset == CallbackPreset.ONE_HOUR,
                        onClick = {
                            selectedCalendarSuggestion = null
                            selectedPreset = CallbackPreset.ONE_HOUR
                        },
                        label = "1 hour",
                        modifier = Modifier.testTag("callback_preset_1h"),
                    )
                    RefinedFilterChip(
                        selected = selectedCalendarSuggestion == null && selectedPreset == CallbackPreset.TONIGHT,
                        onClick = {
                            selectedCalendarSuggestion = null
                            selectedPreset = CallbackPreset.TONIGHT
                        },
                        label = "Tonight 8 PM",
                        modifier = Modifier.testTag("callback_preset_tonight"),
                    )
                    RefinedFilterChip(
                        selected = selectedCalendarSuggestion == null && selectedPreset == CallbackPreset.TOMORROW_930,
                        onClick = {
                            selectedCalendarSuggestion = null
                            selectedPreset = CallbackPreset.TOMORROW_930
                        },
                        label = "Tmrw 9:30 AM",
                        modifier = Modifier.testTag("callback_preset_tomorrow_930"),
                    )
                    RefinedFilterChip(
                        selected = selectedCalendarSuggestion == null && selectedPreset == CallbackPreset.TOMORROW_1400,
                        onClick = {
                            selectedCalendarSuggestion = null
                            selectedPreset = CallbackPreset.TOMORROW_1400
                        },
                        label = "Tmrw 2 PM",
                        modifier = Modifier.testTag("callback_preset_tomorrow_1400"),
                    )
                    RefinedFilterChip(
                        selected = selectedCalendarSuggestion == null && selectedPreset == CallbackPreset.NEXT_BIZ_DAY,
                        onClick = {
                            selectedCalendarSuggestion = null
                            selectedPreset = CallbackPreset.NEXT_BIZ_DAY
                        },
                        label = "Next Biz Day",
                        modifier = Modifier.testTag("callback_preset_next_biz_day"),
                    )
                    RefinedFilterChip(
                        selected = selectedCalendarSuggestion == null && selectedPreset == CallbackPreset.CUSTOM,
                        onClick = {
                            selectedCalendarSuggestion = null
                            selectedPreset = CallbackPreset.CUSTOM
                        },
                        label = "Custom",
                        modifier = Modifier.testTag("callback_preset_custom"),
                    )
                    calendarSuggestions.forEach { suggestion ->
                        RefinedFilterChip(
                            selected = selectedCalendarSuggestion?.id == suggestion.id,
                            onClick = { selectedCalendarSuggestion = suggestion },
                            label = suggestion.label,
                            modifier = Modifier.testTag("callback_preset_cal_${suggestion.id}"),
                        )
                    }
                }

                if (selectedCalendarSuggestion == null && selectedPreset == CallbackPreset.CUSTOM) {
                    OutlinedTextField(
                        value = customMinutesText,
                        onValueChange = { ch -> customMinutesText = ch.filter { it.isDigit() }.take(5) },
                        label = { Text("Minutes from now") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("callback_custom_minutes_input"),
                    )
                }

                OutlinedTextField(
                    value = noteText,
                    onValueChange = { noteText = it },
                    label = { Text("Reminder note (optional)") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("callback_reminder_note_input"),
                )

                if (onAddTalkingPoint != null) {
                    OutlinedTextField(
                        value = talkingPointText,
                        onValueChange = { talkingPointText = it },
                        label = { Text("Don't forget to ask (talking point, optional)") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("callback_talking_point_input"),
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Repeat",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        CallbackReminderRecurrence.entries.forEach { rec ->
                            RefinedFilterChip(
                                selected = selectedRecurrence == rec,
                                onClick = { selectedRecurrence = rec },
                                label = rec.displayName,
                                modifier = Modifier.testTag("callback_repeat_${rec.name.lowercase()}"),
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Save reminder in",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        RefinedFilterChip(
                            selected = selectedDestination == ReminderDestination.IN_APP,
                            onClick = { selectedDestination = ReminderDestination.IN_APP },
                            label = "In-app reminder",
                            modifier = Modifier.testTag("callback_destination_in_app"),
                        )
                        RefinedFilterChip(
                            selected = selectedDestination == ReminderDestination.DEFAULT_CALENDAR,
                            onClick = { selectedDestination = ReminderDestination.DEFAULT_CALENDAR },
                            label = "Default Calendar",
                            modifier = Modifier.testTag("callback_add_calendar_button"),
                        )
                    }
                }

                if (selectedDestination == ReminderDestination.IN_APP) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { alsoSetClockAlarm = !alsoSetClockAlarm },
                    ) {
                        Text(
                            text = "Also set audible Clock alarm",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        Switch(
                            checked = alsoSetClockAlarm,
                            onCheckedChange = { alsoSetClockAlarm = it },
                            modifier = Modifier.testTag("callback_reminder_clock_alarm_switch"),
                        )
                    }
                } else {
                    Text(
                        text = "Opens your default Calendar app with time, phone number, and notes pre-filled instead of saving an in-app reminder.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("callback_calendar_destination_hint"),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val targetMillis = computeTargetMillis()
                    val cleanNote = noteText.trim()
                    if (talkingPointText.isNotBlank()) {
                        onAddTalkingPoint?.invoke(talkingPointText.trim())
                    }
                    if (selectedDestination == ReminderDestination.DEFAULT_CALENDAR) {
                        val launched = when {
                            onLaunchCalendarReminderWithRecurrence != null ->
                                onLaunchCalendarReminderWithRecurrence(
                                    phoneNumber,
                                    displayName,
                                    cleanNote,
                                    targetMillis,
                                    selectedRecurrence,
                                )
                            onLaunchCalendarReminder != null ->
                                onLaunchCalendarReminder(
                                    phoneNumber,
                                    displayName,
                                    cleanNote,
                                    targetMillis,
                                )
                            else ->
                                CallbackPresetCalculator.launchCalendarReminder(
                                    context = context,
                                    phoneNumber = phoneNumber,
                                    displayName = displayName,
                                    noteText = cleanNote,
                                    remindAtMillis = targetMillis,
                                    recurrence = selectedRecurrence,
                                )
                        }
                        if (launched) {
                            onDismiss()
                        } else {
                            if (onConfirmWithRecurrence != null) {
                                onConfirmWithRecurrence(cleanNote, targetMillis, selectedRecurrence)
                            } else {
                                onConfirm(cleanNote, targetMillis)
                            }
                            Toast.makeText(
                                context,
                                "No Calendar app found — saved as in-app reminder",
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                    } else {
                        if (onConfirmWithRecurrence != null) {
                            onConfirmWithRecurrence(cleanNote, targetMillis, selectedRecurrence)
                        } else {
                            onConfirm(cleanNote, targetMillis)
                        }
                        // The Clock app only takes an hour and minute and rings at its next occurrence,
                        // so an alarm is only correct when the reminder is within the next 24 hours
                        // ("Tomorrow 2 PM" chosen at 10 AM would otherwise ring today at 2 PM).
                        val untilTarget = targetMillis - nowProvider()
                        val clockAlarmFits = untilTarget in 1L..CLOCK_ALARM_MAX_LEAD_MILLIS
                        if (alsoSetClockAlarm && !clockAlarmFits) {
                            Toast.makeText(
                                context,
                                "Clock alarms only cover the next 24 hours, so none was set. MyPhone will still remind you.",
                                Toast.LENGTH_LONG,
                            ).show()
                        }
                        if (alsoSetClockAlarm && clockAlarmFits) {
                            val zoned = Instant.ofEpochMilli(targetMillis).atZone(ZoneId.systemDefault())
                            val who = displayName.trim().ifEmpty { phoneNumber.trim() }
                            val alarmMessage = if (cleanNote.isNotEmpty()) {
                                "Call back $who: $cleanNote"
                            } else {
                                "Call back $who"
                            }
                            if (onLaunchClockAlarm != null) {
                                onLaunchClockAlarm(zoned.hour, zoned.minute, alarmMessage)
                            } else {
                                WorkspaceActionsHelper.launchClockAlarm(
                                    context = context,
                                    hour = zoned.hour,
                                    minute = zoned.minute,
                                    message = alarmMessage,
                                )
                            }
                        }
                    }
                },
                enabled = phoneNumber.isNotBlank() && isCustomValid,
                modifier = Modifier.testTag("callback_reminder_save_button"),
            ) {
                Text(
                    if (selectedDestination == ReminderDestination.DEFAULT_CALENDAR) {
                        "Add to Calendar"
                    } else {
                        "Set reminder"
                    },
                )
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onDismiss) {
                    Text("Cancel")
                }
            }
        },
    )
}

private const val CLOCK_ALARM_MAX_LEAD_MILLIS = 24L * 60L * 60L * 1000L
