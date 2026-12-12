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
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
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
import com.myphone.dialer.data.PhoneContact
import com.myphone.dialer.domain.contacts.ContactOccasionEvaluator
import com.myphone.dialer.domain.contacts.UpcomingContactOccasion
import com.myphone.dialer.domain.telecom.DirectChatHelper
import com.myphone.dialer.ui.theme.ProportionalNumeralsFontFeature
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
    /** Calls the contact: its default number, or asks which number when it has several. */
    onCallContact: (PhoneContact) -> Unit = { onCallNumber(it.primaryNumber) },
) {
    if (occasions.isEmpty()) return
    val context = LocalContext.current
    val dark = isAppDarkSurface()

    val shown = occasions.take(3)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("occasion_nudge_section"),
        verticalArrangement = Arrangement.spacedBy(SegmentedListGap),
    ) {
        shown.forEachIndexed { index, occasion ->
            val wishMessage = ContactOccasionEvaluator.buildWishMessage(
                displayName = occasion.contact.displayName,
                kind = occasion.match.kind,
                daysUntil = occasion.match.daysUntil,
            )
            Surface(
                shape = segmentedListShape(index, shown.size),
                color = if (dark) {
                    MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
                } else {
                    MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("occasion_nudge_card_${occasion.contact.id}"),
            ) {
                Row(
                    modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.secondary.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Cake,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = occasion.contact.displayName,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = occasion.match.label,
                            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = ProportionalNumeralsFontFeature),
                            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    FilledTonalIconButton(
                        onClick = { onCallContact(occasion.contact) },
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = if (dark) 0.25f else 0.9f),
                            contentColor = MaterialTheme.colorScheme.primary,
                        ),
                        modifier = Modifier
                            .size(40.dp)
                            .testTag("occasion_call_${occasion.contact.id}"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Call,
                            contentDescription = "Call ${occasion.contact.displayName}",
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                    FilledTonalIconButton(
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
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = if (dark) 0.25f else 0.9f),
                            contentColor = MaterialTheme.colorScheme.tertiary,
                        ),
                        modifier = Modifier
                            .size(40.dp)
                            .testTag("occasion_whatsapp_wish_${occasion.contact.id}"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Chat,
                            contentDescription = "Send ${occasion.contact.displayName} a WhatsApp wish",
                            modifier = Modifier.size(19.dp),
                        )
                    }
                    if (onDismissOccasion != null) {
                        IconButton(
                            onClick = { onDismissOccasion(occasion.dismissKey) },
                            modifier = Modifier
                                .size(40.dp)
                                .testTag("occasion_dismiss_${occasion.contact.id}"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Dismiss occasion nudge",
                                tint = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.7f),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
