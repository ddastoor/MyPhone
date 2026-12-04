package com.myphone.dialer.ui.components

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.rounded.Cake
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.myphone.dialer.data.PhoneContact
import com.myphone.dialer.domain.contacts.ContactOccasionEvaluator
import com.myphone.dialer.domain.contacts.UpcomingContactOccasion
import com.myphone.dialer.domain.telecom.DirectChatHelper
import com.myphone.dialer.ui.theme.myPhoneSubtleBorder

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OccasionNudgeBanner(
    occasions: List<UpcomingContactOccasion>,
    defaultCountryIso: String,
    onCallNumber: (String) -> Unit,
    onDismissOccasion: ((String) -> Unit)? = null,
    onSendWish: ((PhoneContact, String) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    if (occasions.isEmpty()) return
    val context = LocalContext.current

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("occasion_nudge_section"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        occasions.take(3).forEach { occasion ->
            val wishMessage = ContactOccasionEvaluator.buildWishMessage(
                displayName = occasion.contact.displayName,
                kind = occasion.match.kind,
                daysUntil = occasion.match.daysUntil,
            )
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                border = myPhoneSubtleBorder(MaterialTheme.colorScheme.secondary.copy(alpha = 0.25f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("occasion_nudge_card_${occasion.contact.id}"),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Cake,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = occasion.contact.displayName,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${occasion.match.label} • ${PhoneDisplayFormatter.formatNumberForDisplay(occasion.contact.primaryNumber)}",
                                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (onDismissOccasion != null) {
                            IconButton(
                                onClick = { onDismissOccasion(occasion.dismissKey) },
                                modifier = Modifier
                                    .size(32.dp)
                                    .testTag("occasion_dismiss_${occasion.contact.id}"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Dismiss occasion nudge",
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        FilledTonalButton(
                            onClick = { onCallNumber(occasion.contact.primaryNumber) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.testTag("occasion_call_${occasion.contact.id}"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Call,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Call")
                        }
                        OutlinedButton(
                            onClick = {
                                if (onSendWish != null) {
                                    onSendWish(occasion.contact, wishMessage)
                                } else {
                                    DirectChatHelper.launchWhatsAppWithMessage(
                                        context = context,
                                        rawNumber = occasion.contact.primaryNumber,
                                        message = wishMessage,
                                        defaultCountryIso = defaultCountryIso,
                                    )
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.testTag("occasion_whatsapp_wish_${occasion.contact.id}"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Chat,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("WhatsApp Wish")
                        }
                    }
                }
            }
        }
    }
}
