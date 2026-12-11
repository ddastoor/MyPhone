package com.myphone.dialer.ui.incall

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.myphone.dialer.system.runCatchingLogged
import com.myphone.dialer.ui.theme.CallEndRed
import com.myphone.dialer.ui.theme.GoogleSurfaceContainerLowLight
import com.myphone.dialer.ui.theme.InCallBannerContainer
import com.myphone.dialer.ui.theme.InCallOnBackground
import com.myphone.dialer.ui.theme.InCallStatusAccent
import com.myphone.dialer.ui.theme.myPhoneCardBorder
import com.myphone.dialer.ui.theme.withPhoneNumerals
import com.myphone.dialer.ui.theme.withTabularNumerals
import kotlinx.coroutines.delay

/** Battery level the "battery dying" offer appears at (and below), when not charging. */
const val LOW_BATTERY_CALL_PERCENT = 5

const val LOW_BATTERY_TEXT_MESSAGE = "My phone's battery is about to die. I'll call you back soon."

/** The minutes offered by "Hang up in…". */
val HANG_UP_TIMER_PRESETS = listOf(5, 10, 15, 30)

/** mm:ss (or h:mm:ss) left until [targetMillis], ticking once a second. */
@Composable
private fun rememberCountdownMillis(targetMillis: Long, nowProvider: () -> Long): Long {
    var now by remember { mutableLongStateOf(nowProvider()) }
    LaunchedEffect(targetMillis) {
        while (true) {
            now = nowProvider()
            delay(1_000L - (now % 1_000L))
        }
    }
    return (targetMillis - now).coerceAtLeast(0L)
}

@Composable
private fun rememberElapsedMillis(sinceMillis: Long, nowProvider: () -> Long): Long {
    var now by remember { mutableLongStateOf(nowProvider()) }
    LaunchedEffect(sinceMillis) {
        while (true) {
            now = nowProvider()
            delay(1_000L - (now % 1_000L))
        }
    }
    return (now - sinceMillis).coerceAtLeast(0L)
}

internal fun formatClock(millis: Long): String {
    val totalSeconds = (millis + 999L) / 1_000L
    val hours = totalSeconds / 3_600L
    val minutes = (totalSeconds % 3_600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%d:%02d".format(minutes, seconds)
    }
}

/** A one-line notice on the call screen with up to two text actions. */
@Composable
internal fun InCallNoticeBanner(
    icon: ImageVector,
    text: String,
    modifier: Modifier = Modifier,
    urgent: Boolean = false,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    actionTag: String? = null,
    secondaryLabel: String? = null,
    onSecondary: (() -> Unit)? = null,
    secondaryTag: String? = null,
) {
    val accent = if (urgent) CallEndRed else InCallStatusAccent
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (urgent) Color(0xFFFCE8E6) else InCallBannerContainer,
        border = myPhoneCardBorder(accent.copy(alpha = 0.22f)),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                text = text,
                color = InCallOnBackground,
                style = MaterialTheme.typography.bodyMedium.withTabularNumerals(),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = 8.dp),
            )
            if (secondaryLabel != null && onSecondary != null) {
                TextButton(
                    onClick = onSecondary,
                    modifier = Modifier
                        .heightIn(min = 40.dp)
                        .then(if (secondaryTag != null) Modifier.testTag(secondaryTag) else Modifier),
                ) {
                    Text(secondaryLabel, color = InCallOnBackground, maxLines = 1)
                }
            }
            if (actionLabel != null && onAction != null) {
                TextButton(
                    onClick = onAction,
                    modifier = Modifier
                        .heightIn(min = 40.dp)
                        .then(if (actionTag != null) Modifier.testTag(actionTag) else Modifier),
                ) {
                    Text(actionLabel, color = accent, fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
            }
        }
    }
}

/** "Hanging up in 4:32 · Cancel", turning urgent ("Keep talking") in the last 30 seconds. */
@Composable
internal fun HangUpTimerBanner(
    endAtMillis: Long,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    nowProvider: () -> Long = { System.currentTimeMillis() },
) {
    val remaining = rememberCountdownMillis(endAtMillis, nowProvider)
    val urgent = remaining <= 30_000L
    InCallNoticeBanner(
        icon = Icons.Rounded.CallEnd,
        text = "Hanging up in ${formatClock(remaining)}",
        urgent = urgent,
        actionLabel = if (urgent) "Keep talking" else "Cancel",
        onAction = onCancel,
        actionTag = "incall_hangup_timer_cancel",
        modifier = modifier.testTag("incall_hangup_timer_banner"),
    )
}

/** "Rahul on hold · 2:14 · Switch" (the full name is already on screen). */
@Composable
internal fun HoldReminderBanner(
    who: String,
    heldSinceMillis: Long,
    actionLabel: String,
    onAction: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    nowProvider: () -> Long = { System.currentTimeMillis() },
) {
    val held = rememberElapsedMillis(heldSinceMillis, nowProvider)
    InCallNoticeBanner(
        icon = Icons.Rounded.PauseCircle,
        // The non-breaking spaces keep the ticking time with its words if the line wraps.
        text = "$who on hold\u00A0·\u00A0${formatClock(held)}",
        actionLabel = actionLabel,
        onAction = onAction,
        actionTag = "incall_hold_reminder_action",
        secondaryLabel = "Dismiss",
        onSecondary = onDismiss,
        secondaryTag = "incall_hold_reminder_dismiss",
        modifier = modifier.testTag("incall_hold_reminder_banner"),
    )
}

/** "Battery 4%. Text Priya you'll call back?" (the person sends it with a tap). */
@Composable
internal fun LowBatteryCallBanner(
    who: String,
    batteryPercent: Int,
    onSendText: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    InCallNoticeBanner(
        icon = Icons.Rounded.BatteryAlert,
        text = "Battery $batteryPercent%. Text $who you'll call back?",
        urgent = true,
        actionLabel = "Send text",
        onAction = onSendText,
        actionTag = "incall_low_battery_send",
        secondaryLabel = "Dismiss",
        onSecondary = onDismiss,
        secondaryTag = "incall_low_battery_dismiss",
        modifier = modifier.testTag("incall_low_battery_banner"),
    )
}

/** Battery level (0-100) and whether it is charging, kept current while on screen. */
data class BatteryStatus(val percent: Int, val isCharging: Boolean)

@Composable
internal fun rememberBatteryStatus(): BatteryStatus? {
    val context = LocalContext.current
    var status by remember { mutableStateOf<BatteryStatus?>(null) }
    DisposableEffect(context) {
        fun read(intent: Intent?): BatteryStatus? {
            intent ?: return null
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
            if (level < 0 || scale <= 0) return null
            val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
            val state = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            val charging = plugged || state == BatteryManager.BATTERY_STATUS_CHARGING ||
                state == BatteryManager.BATTERY_STATUS_FULL
            return BatteryStatus(percent = level * 100 / scale, isCharging = charging)
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                status = read(intent)
            }
        }
        val sticky = runCatchingLogged {
            androidx.core.content.ContextCompat.registerReceiver(
                context,
                receiver,
                IntentFilter(Intent.ACTION_BATTERY_CHANGED),
                androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED,
            )
        }.getOrNull()
        status = read(sticky)
        onDispose { runCatchingLogged { context.unregisterReceiver(receiver) } }
    }
    return status
}

/** "Hang up in…": ends the call by itself after the chosen minutes. */
@Composable
internal fun HangUpTimerDialog(
    isScheduled: Boolean,
    onPick: (minutes: Int) -> Unit,
    onCancelTimer: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color.White,
        titleContentColor = InCallOnBackground,
        textContentColor = InCallOnBackground,
        title = { Text("Hang up in…", color = InCallOnBackground) },
        text = {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .testTag("incall_hangup_timer_dialog"),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    "The call ends by itself. Your phone buzzes 30 seconds before.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = InCallOnBackground,
                )
                HANG_UP_TIMER_PRESETS.forEach { minutes ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = GoogleSurfaceContainerLowLight,
                        onClick = { onPick(minutes) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("incall_hangup_timer_${minutes}m"),
                    ) {
                        Text(
                            text = "$minutes min",
                            color = InCallOnBackground,
                            style = MaterialTheme.typography.bodyLarge.withPhoneNumerals(),
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(14.dp),
                        )
                    }
                }
            }
        },
        confirmButton = {
            if (isScheduled) {
                TextButton(
                    onClick = onCancelTimer,
                    modifier = Modifier.testTag("incall_hangup_timer_stop"),
                ) {
                    Text("Stop timer", color = CallEndRed)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = InCallStatusAccent)
            }
        },
    )
}
