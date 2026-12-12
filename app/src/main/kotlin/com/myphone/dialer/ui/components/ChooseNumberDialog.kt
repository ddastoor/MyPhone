package com.myphone.dialer.ui.components

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.myphone.dialer.data.ContactPhone
import com.myphone.dialer.data.PhoneContact
import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer
import com.myphone.dialer.ui.theme.withPhoneNumerals

/** What calling a contact (rather than one of its numbers) does. */
sealed interface ContactCallTarget {
    /** One number, or the contact's default number: call it straight away. */
    data class Direct(val number: String) : ContactCallTarget

    /** Several numbers and no default: ask which one. */
    data class Choose(val phones: List<ContactPhone>) : ContactCallTarget

    data object NoNumber : ContactCallTarget
}

/** The contact's distinct callable numbers, in the contact's order. */
fun callablePhones(contact: PhoneContact): List<ContactPhone> =
    contact.phones
        .filter { it.number.isNotBlank() }
        .distinctBy { PhoneNumberNormalizer.sanitizeIncomingHandle(it.number) }

/**
 * Like Google's Phone app: a contact with several numbers asks which to call, unless one of them is
 * the contact's default (Android's "super primary" number, set here or in the Contacts app).
 */
fun contactCallTarget(contact: PhoneContact): ContactCallTarget {
    val phones = callablePhones(contact)
    return when {
        phones.size > 1 -> phones.firstOrNull { it.isDefault }?.let { ContactCallTarget.Direct(it.number) }
            ?: ContactCallTarget.Choose(phones)
        phones.size == 1 -> ContactCallTarget.Direct(phones.first().number)
        contact.primaryNumber.isNotBlank() -> ContactCallTarget.Direct(contact.primaryNumber)
        else -> ContactCallTarget.NoNumber
    }
}

/**
 * "Choose number" for a contact with several numbers. Tapping a number calls it; with "Remember
 * this choice" ticked it also becomes the contact's default, so later calls go straight to it.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun ChooseNumberDialog(
    contact: PhoneContact,
    onCall: (phone: ContactPhone, remember: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val phones = callablePhones(contact)
    var remember by rememberSaveable(contact.id) { mutableStateOf(true) }
    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .semantics { testTagsAsResourceId = true }
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .testTag("choose_number_dialog"),
        title = {
            Column {
                Text("Choose number")
                Text(
                    text = contact.displayName,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                phones.forEachIndexed { index, phone ->
                    val formatted = PhoneDisplayFormatter.formatNumberForDisplay(phone.number)
                    TonalSurfaceCard(
                        shape = RoundedCornerShape(16.dp),
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable(onClickLabel = "Call ${phone.label} $formatted") { onCall(phone, remember) }
                            .testTag("choose_number_option_$index"),
                    ) {
                        Row(
                            modifier = Modifier
                                .heightIn(min = 56.dp)
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Call,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = formatted,
                                    style = MaterialTheme.typography.titleMedium.withPhoneNumerals(),
                                )
                                Text(
                                    text = phone.label,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .toggleable(value = remember, role = Role.Checkbox, onValueChange = { remember = it })
                        .heightIn(min = 48.dp)
                        .testTag("choose_number_remember"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = remember, onCheckedChange = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Remember this choice", style = MaterialTheme.typography.bodyLarge)
                }
                Text(
                    text = "To change or clear it later, open the contact and long-press a number.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.testTag("choose_number_cancel")) { Text("Cancel") }
        },
    )
}
