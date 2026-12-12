package com.myphone.dialer.ui.tabs

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.rounded.Cake
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.myphone.dialer.data.PhoneContact
import com.myphone.dialer.data.UpcomingMeetingDialIn
import com.myphone.dialer.domain.contacts.ContactOccasionEvaluator
import com.myphone.dialer.domain.contacts.UpcomingContactOccasion
import com.myphone.dialer.ui.components.ContactAvatar
import com.myphone.dialer.ui.components.EmptyStatePlaceholder
import com.myphone.dialer.ui.components.NoBorder
import com.myphone.dialer.ui.components.OccasionNudgeBanner
import com.myphone.dialer.ui.components.PhoneDisplayFormatter
import com.myphone.dialer.ui.components.SectionOverlineHeader
import com.myphone.dialer.ui.components.SegmentedListGap
import com.myphone.dialer.ui.components.SegmentedListOuterRadius
import com.myphone.dialer.ui.components.StatusPillBadge
import com.myphone.dialer.ui.components.TonalSurfaceCard
import com.myphone.dialer.ui.components.segmentedListShape
import com.myphone.dialer.ui.components.tactilePress
import com.myphone.dialer.ui.theme.NumberLabelStyle
import com.myphone.dialer.ui.theme.myPhoneSubtleBorder
import com.myphone.dialer.ui.theme.withPhoneNumerals
import java.time.LocalDate

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FavoritesScreen(
    contacts: List<PhoneContact>,
    frequentContacts: List<PhoneContact>,
    onCallNumber: (String) -> Unit,
    onToggleFavorite: (PhoneContact) -> Unit,
    onOpenContactDetail: (PhoneContact) -> Unit,
    modifier: Modifier = Modifier,
    /** Calls the contact: its default number, or asks which number when it has several. */
    onCallContact: (PhoneContact) -> Unit = { if (it.primaryNumber.isNotEmpty()) onCallNumber(it.primaryNumber) },
    upcomingMeetingDialIn: UpcomingMeetingDialIn? = null,
    onJoinMeetingDialIn: ((UpcomingMeetingDialIn) -> Unit)? = null,
    onDismissMeetingDialIn: (() -> Unit)? = null,
    occasionToday: LocalDate = LocalDate.now(),
    defaultCountryIso: String = "US",
    dismissedOccasionKeys: Set<String> = emptySet(),
    onDismissOccasion: ((String) -> Unit)? = null,
    onSendOccasionWish: ((PhoneContact, String) -> Unit)? = null,
    /** "Usually around now": people you tend to call at this time, from your call history. */
    callSuggestions: List<com.myphone.dialer.domain.calllog.CallSuggestion> = emptyList(),
) {
    val favorites = remember(contacts) { contacts.filter { it.isFavorite } }
    // 3 tiles across on a phone, more on wide screens (landscape, tablets, foldables).
    val screenWidthDp = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp
    val gridColumns = ((screenWidthDp - 32) / 112).coerceIn(3, 6)
    val upcomingOccasions = remember(contacts, occasionToday, dismissedOccasionKeys) {
        ContactOccasionEvaluator.findUpcomingOccasions(
            contacts = contacts,
            today = occasionToday,
            maxDaysAhead = 1,
            dismissedKeys = dismissedOccasionKeys,
        )
    }
    var showAddFavoriteDialog by remember { mutableStateOf(false) }

    if (favorites.isEmpty() && frequentContacts.isEmpty() && upcomingMeetingDialIn == null && upcomingOccasions.isEmpty()) {
        EmptyStatePlaceholder(
            icon = Icons.Rounded.StarOutline,
            title = "Call your favorite contacts with just one tap",
            subtitle = "Star contacts or add them here for quick speed dial.",
            actionLabel = "Add a favorite",
            actionIcon = Icons.Rounded.Add,
            onAction = { showAddFavoriteDialog = true },
            modifier = modifier,
        )
    } else {
        LazyColumn(
            modifier = modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (upcomingOccasions.isNotEmpty()) {
                item {
                    OccasionNudgeBanner(
                        occasions = upcomingOccasions,
                        defaultCountryIso = defaultCountryIso,
                        onCallNumber = onCallNumber,
                        onDismissOccasion = onDismissOccasion,
                        onSendWish = onSendOccasionWish,
                        onCallContact = onCallContact,
                    )
                }
            }
            if (upcomingMeetingDialIn != null) {
                item {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                        border = myPhoneSubtleBorder(MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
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
                                    style = NumberLabelStyle,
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
            if (callSuggestions.isNotEmpty()) {
                item(key = "usually_around_now") {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        SectionOverlineHeader(
                            title = "Usually around now",
                            modifier = Modifier.padding(start = 12.dp),
                        )
                        com.myphone.dialer.ui.components.UsuallyAroundNowRow(
                            suggestions = callSuggestions,
                            defaultCountryIso = defaultCountryIso,
                            onCall = onCallNumber,
                        )
                    }
                }
            }
            item {
                SectionOverlineHeader(
                    title = "Favorites",
                    actionLabel = "Add",
                    onAction = { showAddFavoriteDialog = true },
                    modifier = Modifier.padding(start = 12.dp),
                )
            }

            if (favorites.isNotEmpty()) {
                val rows = favorites.chunked(gridColumns)
                items(rows, key = { row -> "favorites_row_" + row.first().id }) { rowContacts ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        for (contact in rowContacts) {
                            FavoriteTile(
                                contact = contact,
                                occasionLabel = remember(contact, occasionToday) {
                                    ContactOccasionEvaluator.evaluateContact(contact, occasionToday)?.label
                                },
                                onCall = { onCallContact(contact) },
                                onOpenDetails = { onOpenContactDetail(contact) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        repeat(gridColumns - rowContacts.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            } else {
                item(key = "favorites_empty_hint") {
                    Surface(
                        shape = RoundedCornerShape(SegmentedListOuterRadius),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("favorites_empty_hint"),
                    ) {
                        Text(
                            text = "Star the people you call most, or tap Add, to reach them in one tap.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                        )
                    }
                }
            }

            if (frequentContacts.isNotEmpty()) {
                item {
                    SectionOverlineHeader(
                        title = "Frequents",
                        modifier = Modifier.padding(start = 12.dp, top = 4.dp),
                    )
                }
                // One grouped block: the rows share rounded ends with small gaps between them.
                item(key = "frequents_group") {
                    Column(verticalArrangement = Arrangement.spacedBy(SegmentedListGap)) {
                        frequentContacts.forEachIndexed { index, contact ->
                            val freqInteraction = remember(contact.id) { MutableInteractionSource() }
                            val rowShape = segmentedListShape(index, frequentContacts.size)
                            TonalSurfaceCard(
                                shape = rowShape,
                                border = NoBorder,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .tactilePress(freqInteraction)
                                    .clip(rowShape)
                                    .clickable(
                                        interactionSource = freqInteraction,
                                        indication = LocalIndication.current,
                                    ) { onOpenContactDetail(contact) },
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
                                            style = MaterialTheme.typography.bodySmall.withPhoneNumerals(),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        val freqOccasion = ContactOccasionEvaluator.evaluateContact(contact, occasionToday)
                                        if (freqOccasion != null) {
                                            Spacer(Modifier.height(3.dp))
                                            StatusPillBadge(
                                                text = freqOccasion.label,
                                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                                modifier = Modifier.testTag("favorite_occasion_badge_${contact.id}"),
                                            )
                                        }
                                    }
                                    FilledTonalIconButton(
                                        onClick = { onCallContact(contact) },
                                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                                            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                                            contentColor = MaterialTheme.colorScheme.primary,
                                        ),
                                        modifier = Modifier.size(40.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Call,
                                            contentDescription = "Call ${contact.displayName}",
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                }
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
                                        style = MaterialTheme.typography.bodySmall.withPhoneNumerals(),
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
}

/**
 * A favorite: a large avatar with the name under it, no card around it (like the stock Phone app).
 * Tap calls; long-press opens the contact.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FavoriteTile(
    contact: PhoneContact,
    occasionLabel: String?,
    onCall: () -> Unit,
    onOpenDetails: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    Column(
        modifier = modifier
            .tactilePress(interaction)
            .clip(RoundedCornerShape(20.dp))
            .combinedClickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                onClickLabel = "Call ${contact.displayName}",
                onLongClickLabel = "Open ${contact.displayName}",
                onClick = onCall,
                onLongClick = onOpenDetails,
            )
            .padding(horizontal = 4.dp, vertical = 10.dp)
            .testTag("favorite_tile_${contact.id}"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box {
            ContactAvatar(
                displayName = contact.displayName,
                number = contact.primaryNumber,
                size = 64.dp,
            )
            // Birthday / anniversary: a small cake on the avatar (the banner above has the details).
            if (occasionLabel != null) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    border = androidx.compose.foundation.BorderStroke(2.dp, MaterialTheme.colorScheme.surface),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(24.dp)
                        .semantics { contentDescription = occasionLabel }
                        .testTag("favorite_occasion_badge_${contact.id}"),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Cake,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(13.dp),
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = contact.displayName,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            text = contact.phones.firstOrNull()?.label ?: "Mobile",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
