package com.myphone.dialer.ui.dialpad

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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.myphone.dialer.domain.dialing.WrongNumberCheck
import com.myphone.dialer.domain.search.NumberSearchMatcher
import com.myphone.dialer.ui.theme.withPhoneNumerals

/** "Did you mean Mom?" before calling a typed number that is one digit off a contact's number. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun WrongNumberDialog(
    typedNumber: String,
    suggestion: WrongNumberCheck.Suggestion,
    onCallSuggestion: () -> Unit,
    onCallTyped: () -> Unit,
    onDismiss: () -> Unit,
) {
    val typedNational = NumberSearchMatcher.nationalDigits(typedNumber)
    val contactNational = NumberSearchMatcher.nationalDigits(suggestion.contactNumber)
    val diffPositions = typedNational.indices.filter { it < contactNational.length && typedNational[it] != contactNational[it] }
    val highlight = SpanStyle(
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
        textDecoration = TextDecoration.Underline,
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .padding(horizontal = 24.dp)
            .semantics { testTagsAsResourceId = true }
            .testTag("wrong_number_dialog"),
        title = {
            Text(
                "Did you mean ${suggestion.contactName}?",
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    "The number you typed is one digit off ${suggestion.contactName}'s number.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                NumberLine(
                    label = "You typed",
                    number = highlightDigits(typedNumber, typedNational.length, diffPositions, highlight),
                )
                NumberLine(
                    label = suggestion.contactName,
                    number = highlightDigits(suggestion.contactNumber, contactNational.length, diffPositions, highlight),
                )
                Button(
                    onClick = onCallSuggestion,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("wrong_number_call_contact"),
                ) {
                    Icon(Icons.Rounded.Call, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "Call ${suggestion.contactName}",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                OutlinedButton(
                    onClick = onCallTyped,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("wrong_number_call_typed"),
                ) {
                    Text(
                        "Call $typedNumber anyway",
                        style = MaterialTheme.typography.labelLarge.withPhoneNumerals(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("wrong_number_cancel"),
            ) {
                Text("Cancel")
            }
        },
    )
}

@Composable
private fun NumberLine(label: String, number: AnnotatedString) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            number,
            style = MaterialTheme.typography.titleMedium.withPhoneNumerals(),
            maxLines = 1,
        )
    }
}

/**
 * [raw] as written, with the digits at [nationalPositions] (indices into its national number, the
 * last [nationalLength] digits) highlighted.
 */
internal fun highlightDigits(
    raw: String,
    nationalLength: Int,
    nationalPositions: List<Int>,
    style: SpanStyle,
): AnnotatedString {
    val totalDigits = raw.count { it in '0'..'9' }
    val offset = totalDigits - nationalLength
    var digitIndex = 0
    return buildAnnotatedString {
        for (ch in raw) {
            if (ch in '0'..'9') {
                if ((digitIndex - offset) in nationalPositions) {
                    withStyle(style) { append(ch) }
                } else {
                    append(ch)
                }
                digitIndex++
            } else {
                append(ch)
            }
        }
    }
}
