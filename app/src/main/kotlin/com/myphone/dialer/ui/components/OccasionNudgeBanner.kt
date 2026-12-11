package com.myphone.dialer.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.myphone.dialer.ui.theme.ProportionalNumeralsFontFeature
import com.myphone.dialer.data.PhoneContact
import com.myphone.dialer.domain.contacts.ContactOccasionEvaluator
import com.myphone.dialer.domain.contacts.UpcomingContactOccasion
import com.myphone.dialer.domain.telecom.DirectChatHelper
import com.myphone.dialer.ui.theme.isAppDarkSurface
import com.myphone.dialer.ui.theme.myPhoneSubtleBorder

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
    val dark = isAppDarkSurface()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("occasion_nudge_section"),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        occasions.take(3).forEach { occasion ->
            val wishMessage = ContactOccasionEvaluator.buildWishMessage(
                displayName = occasion.contact.displayName,
                kind = occasion.match.kind,
                daysUntil = occasion.match.daysUntil,
            )
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = if (dark) {
                    MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.42f)
                } else {
                    MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.44f)
                },
                border = myPhoneSubtleBorder(MaterialTheme.colorScheme.secondary.copy(alpha = if (dark) 0.34f else 0.22f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("occasion_nudge_card_${occasion.contact.id}"),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.secondary.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Cake,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(16.dp),
                            )
                        }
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
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = ProportionalNumeralsFontFeature),
                                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (onDismissOccasion != null) {
                            IconButton(
                                onClick = { onDismissOccasion(occasion.dismissKey) },
                                modifier = Modifier
                                    .size(28.dp)
                                    .testTag("occasion_dismiss_${occasion.contact.id}"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Dismiss occasion nudge",
                                    modifier = Modifier.size(15.dp),
                                )
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FilledTonalButton(
                            onClick = { onCallNumber(occasion.contact.primaryNumber) },
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            modifier = Modifier
                                .heightIn(min = 40.dp)
                                .testTag("occasion_call_${occasion.contact.id}"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Call,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp),
                            )
                            Spacer(Modifier.width(5.dp))
                            Text("Call", style = MaterialTheme.typography.labelMedium)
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
                            shape = CircleShape,
                            border = myPhoneSubtleBorder(MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f)),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            modifier = Modifier
                                .heightIn(min = 40.dp)
                                .testTag("occasion_whatsapp_wish_${occasion.contact.id}"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Chat,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp),
                            )
                            Spacer(Modifier.width(5.dp))
                            Text("WhatsApp Wish", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }
    }
}
