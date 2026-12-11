package com.myphone.dialer.ui.components

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.myphone.dialer.domain.calllog.BestTimeToReach
import com.myphone.dialer.ui.theme.withPhoneNumerals
import java.time.Instant
import java.time.ZoneId

/**
 * After a call nobody picked up: "Priya usually picks up weekday evenings (5–9 pm)", with a
 * reminder for the next time that window opens (none while it is open: just call again).
 */
@Composable
fun BestTimeFollowUpRow(
    who: String,
    window: BestTimeToReach.Window,
    onRemind: (remindAtMillis: Long, label: String) -> Unit,
    modifier: Modifier = Modifier,
    nowMillis: Long = System.currentTimeMillis(),
    zone: ZoneId = ZoneId.systemDefault(),
) {
    val context = LocalContext.current
    val isOpenNow = window.contains(Instant.ofEpochMilli(nowMillis).atZone(zone))
    val remindAt = window.nextStartMillis(nowMillis, zone)
    val remindLabel = DateUtils.formatDateTime(
        context,
        remindAt,
        if (DateUtils.isToday(remindAt)) {
            DateUtils.FORMAT_SHOW_TIME
        } else {
            DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_ABBREV_WEEKDAY
        },
    )
    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("followup_best_time"),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Rounded.Schedule,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = if (isOpenNow) {
                    "No answer. $who usually picks up ${window.description}, so try again soon."
                } else {
                    "No answer. $who usually picks up ${window.description}."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (!isOpenNow) {
            FilledTonalButton(
                onClick = { onRemind(remindAt, remindLabel) },
                modifier = Modifier
                    .heightIn(min = 40.dp)
                    .testTag("followup_best_time_remind"),
            ) {
                Icon(Icons.Rounded.Alarm, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    "Remind me $remindLabel",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * "Usually around now": people you tend to call at this time of day, one tap to call. Shown on the
 * Favorites tab (the empty dialpad has its own row).
 */
@Composable
fun UsuallyAroundNowRow(
    suggestions: List<com.myphone.dialer.domain.calllog.CallSuggestion>,
    defaultCountryIso: String,
    onCall: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (suggestions.isEmpty()) return
    androidx.compose.foundation.lazy.LazyRow(
        modifier = modifier
            .fillMaxWidth()
            .testTag("favorites_suggested_now"),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items(suggestions.size, key = { suggestions[it].number }) { index ->
            val suggestion = suggestions[index]
            val label = suggestion.displayName
                ?: PhoneDisplayFormatter.formatNumberForDisplay(suggestion.number, defaultCountryIso)
            androidx.compose.material3.AssistChip(
                onClick = { onCall(suggestion.number) },
                label = {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge.withPhoneNumerals(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 160.dp),
                    )
                },
                leadingIcon = {
                    Icon(Icons.Rounded.Call, contentDescription = null, modifier = Modifier.size(16.dp))
                },
                shape = RoundedCornerShape(20.dp),
                colors = androidx.compose.material3.AssistChipDefaults.assistChipColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    labelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    leadingIconContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                ),
                border = null,
                modifier = Modifier
                    .heightIn(min = 40.dp)
                    .semantics { contentDescription = "Call $label" }
                    .testTag("favorites_suggested_${suggestion.number}"),
            )
        }
    }
}
