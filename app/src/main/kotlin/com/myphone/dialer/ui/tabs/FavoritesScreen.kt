package com.myphone.dialer.ui.tabs

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.myphone.dialer.data.PhoneContact
import com.myphone.dialer.data.StayInTouchCadence
import com.myphone.dialer.data.StayInTouchStatus
import com.myphone.dialer.data.UpcomingMeetingDialIn
import com.myphone.dialer.ui.components.ContactAvatar
import com.myphone.dialer.ui.components.PhoneDisplayFormatter
import com.myphone.dialer.ui.theme.SectionOverlineStyle
import com.myphone.dialer.ui.theme.TabularLabelStyle
import com.myphone.dialer.ui.theme.myPhoneCardBorder
import com.myphone.dialer.ui.theme.withTabularNumerals

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FavoritesScreen(
    contacts: List<PhoneContact>,
    frequentContacts: List<PhoneContact>,
    onCallNumber: (String) -> Unit,
    onToggleFavorite: (PhoneContact) -> Unit,
    onOpenContactDetail: (PhoneContact) -> Unit,
    modifier: Modifier = Modifier,
    stayInTouchStatuses: Map<Long, StayInTouchStatus> = emptyMap(),
    onSelectStayInTouchCadence: ((PhoneContact, StayInTouchCadence) -> Unit)? = null,
    upcomingMeetingDialIn: UpcomingMeetingDialIn? = null,
    onJoinMeetingDialIn: ((UpcomingMeetingDialIn) -> Unit)? = null,
    onDismissMeetingDialIn: (() -> Unit)? = null,
) {
    val favorites = remember(contacts) { contacts.filter { it.isFavorite } }
    var showAddFavoriteDialog by remember { mutableStateOf(false) }
    var cadenceEditingContact by remember { mutableStateOf<PhoneContact?>(null) }

    if (favorites.isEmpty() && frequentContacts.isEmpty() && upcomingMeetingDialIn == null) {
        Box(
            modifier = modifier.fillMaxSize().padding(32.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    modifier = Modifier
                        .size(84.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.StarOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(40.dp),
                    )
                }
                Spacer(Modifier.height(18.dp))
                Text(
                    text = "Call your favorite contacts with just one tap",
                    style = MaterialTheme.typography.headlineSmall,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Star contacts or add them here for quick speed dial.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(20.dp))
                FilledTonalButton(
                    onClick = { showAddFavoriteDialog = true },
                    shape = RoundedCornerShape(18.dp),
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Add a favorite", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    } else {
        LazyColumn(
            modifier = modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (upcomingMeetingDialIn != null) {
                item {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                        border = myPhoneCardBorder(MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("favorites_meeting_dialin_card"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Event,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = upcomingMeetingDialIn.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = upcomingMeetingDialIn.bridge.dialableString,
                                    style = TabularLabelStyle,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            TextButton(
                                onClick = {
                                    if (onJoinMeetingDialIn != null) {
                                        onJoinMeetingDialIn(upcomingMeetingDialIn)
                                    } else {
                                        onCallNumber(upcomingMeetingDialIn.bridge.dialableString)
                                    }
                                },
                            ) {
                                Text("Join")
                            }
                            if (onDismissMeetingDialIn != null) {
                                IconButton(onClick = onDismissMeetingDialIn, modifier = Modifier.size(32.dp)) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Dismiss", modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }
            }
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Favorites",
                        style = SectionOverlineStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(onClick = { showAddFavoriteDialog = true }) {
                        Text("Add")
                    }
                }
            }

            if (favorites.isNotEmpty()) {
                val rows = favorites.chunked(3)
                items(rows) { rowContacts ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        for (contact in rowContacts) {
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(20.dp))
                                    .combinedClickable(
                                        onClick = {
                                            if (contact.primaryNumber.isNotEmpty()) {
                                                onCallNumber(contact.primaryNumber)
                                            }
                                        },
                                        onLongClick = { onOpenContactDetail(contact) },
                                    ),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                border = myPhoneCardBorder(),
                                shape = RoundedCornerShape(20.dp),
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    ContactAvatar(
                                        displayName = contact.displayName,
                                        number = contact.primaryNumber,
                                        size = 56.dp,
                                    )
                                    Spacer(Modifier.height(8.dp))
                                    Text(
                                        text = contact.displayName,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center,
                                    )
                                    Text(
                                        text = contact.phones.firstOrNull()?.label ?: "Mobile",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                    )
                                    val sitStatus = stayInTouchStatuses[contact.id]
                                    if (sitStatus?.isOverdue == true) {
                                        Spacer(Modifier.height(4.dp))
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = MaterialTheme.colorScheme.errorContainer,
                                            modifier = Modifier.testTag("favorite_overdue_badge_${contact.id}"),
                                        ) {
                                            val label = sitStatus.daysSinceLastCall?.let { "${it}d ago" } ?: "Overdue"
                                            Text(
                                                text = label,
                                                style = TabularLabelStyle,
                                                color = MaterialTheme.colorScheme.onErrorContainer,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                            )
                                        }
                                    }
                                    if (onSelectStayInTouchCadence != null) {
                                        Spacer(Modifier.height(4.dp))
                                        IconButton(
                                            onClick = { cadenceEditingContact = contact },
                                            colors = IconButtonDefaults.iconButtonColors(
                                                containerColor = if (sitStatus != null && sitStatus.cadence != StayInTouchCadence.OFF) {
                                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                                                } else {
                                                    MaterialTheme.colorScheme.surfaceContainerHigh
                                                },
                                            ),
                                            modifier = Modifier
                                                .size(28.dp)
                                                .testTag("favorite_cadence_button_${contact.id}"),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Schedule,
                                                contentDescription = "Stay in touch cadence",
                                                tint = if (sitStatus != null && sitStatus.cadence != StayInTouchCadence.OFF) {
                                                    MaterialTheme.colorScheme.primary
                                                } else {
                                                    MaterialTheme.colorScheme.onSurfaceVariant
                                                },
                                                modifier = Modifier.size(16.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        repeat(3 - rowContacts.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }

            if (frequentContacts.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Frequents",
                        style = SectionOverlineStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                items(frequentContacts, key = { it.id }) { contact ->
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = myPhoneCardBorder(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .clickable { onOpenContactDetail(contact) },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ContactAvatar(
                                displayName = contact.displayName,
                                number = contact.primaryNumber,
                            )
                            Spacer(Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = contact.displayName,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = PhoneDisplayFormatter.formatNumberForDisplay(contact.primaryNumber),
                                    style = MaterialTheme.typography.bodySmall.withTabularNumerals(),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            FilledTonalIconButton(
                                onClick = { onCallNumber(contact.primaryNumber) },
                                modifier = Modifier.size(38.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Call,
                                    contentDescription = "Call ${contact.displayName}",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(19.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddFavoriteDialog) {
        val nonFavorites = contacts.filter { !it.isFavorite }
        AlertDialog(
            onDismissRequest = { showAddFavoriteDialog = false },
            shape = MaterialTheme.shapes.large,
            title = { Text("Add to favorites") },
            text = {
                if (nonFavorites.isEmpty()) {
                    Text("No additional contacts available. Create a contact in the Contacts tab first.")
                } else {
                    LazyColumn(modifier = Modifier.height(320.dp)) {
                        items(nonFavorites, key = { it.id }) { contact ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onToggleFavorite(contact)
                                        showAddFavoriteDialog = false
                                    }
                                    .padding(vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                ContactAvatar(
                                    displayName = contact.displayName,
                                    number = contact.primaryNumber,
                                    size = 38.dp,
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(contact.displayName, style = MaterialTheme.typography.bodyLarge)
                                    Text(
                                        contact.primaryNumber,
                                        style = MaterialTheme.typography.bodySmall.withTabularNumerals(),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Rounded.Star,
                                    contentDescription = "Favorite",
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAddFavoriteDialog = false }) {
                    Text("Close")
                }
            },
        )
    }

    cadenceEditingContact?.let { target ->
        if (onSelectStayInTouchCadence != null) {
            val currentCadence = stayInTouchStatuses[target.id]?.cadence ?: StayInTouchCadence.OFF
            AlertDialog(
                onDismissRequest = { cadenceEditingContact = null },
                shape = MaterialTheme.shapes.large,
                title = { Text("Stay in touch • ${target.displayName}") },
                text = {
                    Column(modifier = Modifier.testTag("favorite_cadence_dialog")) {
                        listOf(
                            StayInTouchCadence.OFF to "favorite_cadence_option_off",
                            StayInTouchCadence.EVERY_7_DAYS to "favorite_cadence_option_7",
                            StayInTouchCadence.EVERY_14_DAYS to "favorite_cadence_option_14",
                            StayInTouchCadence.EVERY_30_DAYS to "favorite_cadence_option_30",
                        ).forEach { (cadence, tag) ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag(tag)
                                    .clickable {
                                        onSelectStayInTouchCadence(target, cadence)
                                        cadenceEditingContact = null
                                    }
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(
                                    selected = currentCadence == cadence,
                                    onClick = {
                                        onSelectStayInTouchCadence(target, cadence)
                                        cadenceEditingContact = null
                                    },
                                )
                                Text(cadence.label, style = MaterialTheme.typography.bodyLarge)
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { cadenceEditingContact = null }) { Text("Close") }
                },
            )
        }
    }
}
