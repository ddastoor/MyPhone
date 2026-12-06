package com.myphone.dialer.ui.components

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties

data class CallCalendarActionRequest(
    val callerLabel: String,
    val phoneNumber: String,
    val email: String = "",
    val directionLabel: String = "Call",
    val callStartMillis: Long,
    val durationSeconds: Long,
    val simLabel: String? = null,
    val latestNote: String = "",
)

/**
 * Lightweight 2-option Google Calendar action dialog for a call entry or follow-up card:
 * 1) Schedule a future follow-up meeting pre-filled with attendee email and call notes.
 * 2) Log the completed call as a Calendar time-block with exact start/end duration and notes.
 */
@Composable
fun CallCalendarActionDialog(
    request: CallCalendarActionRequest,
    onDismiss: () -> Unit,
    onScheduleFollowUp: () -> Unit,
    onLogCallTimeBlock: () -> Unit,
) {
    val followUpInteraction = remember { MutableInteractionSource() }
    val logCallInteraction = remember { MutableInteractionSource() }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.large,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        title = { Text("Google Calendar") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("call_calendar_action_dialog"),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                TonalSurfaceCard(
                    shape = RoundedCornerShape(14.dp),
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .fillMaxWidth()
                        .tactilePress(followUpInteraction, pressedScale = 0.98f)
                        .clip(RoundedCornerShape(14.dp))
                        .testTag("calendar_action_schedule_followup")
                        .clickable(
                            interactionSource = followUpInteraction,
                            indication = LocalIndication.current,
                        ) {
                            onDismiss()
                            onScheduleFollowUp()
                        },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Event,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Schedule Follow-Up",
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                text = "Pre-fill a follow-up meeting with ${request.callerLabel} & call notes",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                TonalSurfaceCard(
                    shape = RoundedCornerShape(14.dp),
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .fillMaxWidth()
                        .tactilePress(logCallInteraction, pressedScale = 0.98f)
                        .clip(RoundedCornerShape(14.dp))
                        .testTag("calendar_action_log_call")
                        .clickable(
                            interactionSource = logCallInteraction,
                            indication = LocalIndication.current,
                        ) {
                            onDismiss()
                            onLogCallTimeBlock()
                        },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.History,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Log Call Time-Block",
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                text = "Record this call's exact time, duration, & notes in Calendar",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}
