package com.myphone.dialer.ui.tabs

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.AddToHomeScreen
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.automirrored.rounded.Message
import androidx.compose.material.icons.automirrored.rounded.NoteAdd
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SimCard
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.myphone.dialer.data.CallNote
import com.myphone.dialer.data.ContactPhone
import com.myphone.dialer.data.ContactSortOrder
import com.myphone.dialer.data.ContactTagsRepository
import com.myphone.dialer.data.ContactsSyncStatus
import com.myphone.dialer.data.IvrShortcut
import com.myphone.dialer.data.LocalContactsMigrationResult
import com.myphone.dialer.data.PaymentLedgerEntry
import com.myphone.dialer.data.PaymentLedgerRepository
import com.myphone.dialer.data.PhoneContact
import com.myphone.dialer.data.ReminderDestination
import com.myphone.dialer.data.VoiceCallNote
import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer
import com.myphone.dialer.domain.calllog.CallLogEntry
import com.myphone.dialer.domain.contacts.ContactRelationshipTimeline
import com.myphone.dialer.domain.export.CallDossierFormatter
import com.myphone.dialer.domain.export.DocumentShareHelper
import com.myphone.dialer.domain.qr.QrCodeGenerator
import com.myphone.dialer.domain.spam.SpamAssessment
import com.myphone.dialer.domain.spam.SpamCategory
import com.myphone.dialer.domain.spam.SpamVerdict
import com.myphone.dialer.domain.spam.TraiDndReporter
import com.myphone.dialer.domain.telecom.CountryTimeZoneResolver
import com.myphone.dialer.domain.telecom.GeminiPromptHelper
import com.myphone.dialer.domain.telecom.GoogleLensHelper
import com.myphone.dialer.domain.telecom.ParsedBusinessCard
import com.myphone.dialer.domain.telecom.PaymentLaunchHelper
import com.myphone.dialer.domain.telecom.PreCallContextChannel
import com.myphone.dialer.domain.telecom.PreCallContextHelper
import com.myphone.dialer.domain.telecom.SmartCopyFormatter
import com.myphone.dialer.domain.telecom.VideoCallIntegrationHelper
import com.myphone.dialer.domain.telecom.VideoCallTarget
import com.myphone.dialer.domain.telecom.WhatsAppIntegrationHelper
import com.myphone.dialer.domain.telecom.WorkspaceActionsHelper
import com.myphone.dialer.system.AppShortcutsPublisher
import com.myphone.dialer.system.runCatchingLogged
import com.myphone.dialer.telecom.SimAccountOption
import com.myphone.dialer.ui.components.CallbackReminderDialog
import com.myphone.dialer.ui.components.ContactAvatar
import com.myphone.dialer.ui.components.ContactRelationshipTimelineSection
import com.myphone.dialer.ui.components.ContactsSyncDialog
import com.myphone.dialer.ui.components.EmptyStatePlaceholder
import com.myphone.dialer.ui.components.NoBorder
import com.myphone.dialer.ui.components.PhoneDisplayFormatter
import com.myphone.dialer.ui.components.PreCallContextDialog
import com.myphone.dialer.ui.components.RefinedFilterChip
import com.myphone.dialer.ui.components.SectionOverlineHeader
import com.myphone.dialer.ui.components.SegmentedListGap
import com.myphone.dialer.ui.components.StatusPillBadge
import com.myphone.dialer.ui.components.TonalSurfaceCard
import com.myphone.dialer.ui.components.UpiAppPickerDialog
import com.myphone.dialer.ui.components.VideoCallChooserDialog
import com.myphone.dialer.ui.components.rememberVideoCallUiLauncher
import com.myphone.dialer.ui.components.segmentedListShape
import com.myphone.dialer.ui.components.tactilePress
import com.myphone.dialer.ui.theme.NumberLabelStyle
import com.myphone.dialer.ui.theme.SectionOverlineStyle
import com.myphone.dialer.ui.theme.myPhoneSubtleBorder
import com.myphone.dialer.ui.theme.spamBadgeColors
import com.myphone.dialer.ui.theme.withPhoneNumerals
import java.time.ZoneId
import java.util.Locale
import kotlinx.coroutines.launch

@Composable
fun ContactsScreen(
    contacts: List<PhoneContact>,
    sortOrder: ContactSortOrder,
    onCreateContact: () -> Unit,
    onOpenContactDetail: (PhoneContact) -> Unit,
    onCallNumber: (String) -> Unit,
    modifier: Modifier = Modifier,
    /** Calls the contact: its default number, or asks which number when it has several. */
    onCallContact: (PhoneContact) -> Unit = { onCallNumber(it.primaryNumber) },
    contactTagsByPhoneKey: Map<String, Set<String>> = emptyMap(),
    availableTags: List<String> = ContactTagsRepository.PREDEFINED_TAGS,
    selectedTagFilter: String? = null,
    onSelectTagFilter: ((String?) -> Unit)? = null,
    defaultCountryIso: String = "US",
    contactsSyncStatus: ContactsSyncStatus? = null,
    selectedSyncAccountName: String = "",
    selectedSyncAccountType: String = "",
    onSetContactsSyncEnabled: ((Boolean) -> Unit)? = null,
    onSetContactsSyncAccount: ((String, String) -> Unit)? = null,
    onSyncContactsNow: (() -> Unit)? = null,
    onMigrateLocalContacts: (() -> LocalContactsMigrationResult)? = null,
    onRequestContactsPermission: (() -> Unit)? = null,
) {
    var showContactsSyncDialog by remember { mutableStateOf(false) }
    val filteredContacts = remember(contacts, selectedTagFilter, contactTagsByPhoneKey, defaultCountryIso) {
        val activeTag = selectedTagFilter?.trim()?.takeIf { it.isNotEmpty() }
        if (activeTag == null) {
            contacts
        } else {
            contacts.filter { contact ->
                contact.phones.any { phone ->
                    val key = PhoneNumberNormalizer.normalizeLookupKey(phone.number, defaultCountryIso)
                    contactTagsByPhoneKey[key]?.any { it.equals(activeTag, ignoreCase = true) } == true
                }
            }
        }
    }

    val sorted = remember(filteredContacts, sortOrder) {
        filteredContacts.sortedBy { contact ->
            val name = contact.displayName.trim()
            if (sortOrder == ContactSortOrder.LAST_NAME) {
                name.substringAfterLast(' ', name).lowercase(Locale.ROOT)
            } else {
                name.lowercase(Locale.ROOT)
            }
        }
    }

    val grouped = remember(sorted, sortOrder) {
        sorted.groupBy { contact ->
            val keyName = if (sortOrder == ContactSortOrder.LAST_NAME) {
                contact.displayName.trim().substringAfterLast(' ', contact.displayName)
            } else {
                contact.displayName.trim()
            }
            val first = keyName.firstOrNull()?.uppercaseChar() ?: '#'
            if (first in 'A'..'Z') first.toString() else "#"
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 96.dp),
    ) {
        item {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .clickable(onClick = onCreateContact),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.50f),
                border = myPhoneSubtleBorder(MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)),
                shape = RoundedCornerShape(20.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PersonAdd,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                    Spacer(Modifier.width(14.dp))
                    Text(
                        text = "Create new contact",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }

        if (contactsSyncStatus != null && onSetContactsSyncEnabled != null) {
            item {
                val syncOn = contactsSyncStatus.enabled
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { showContactsSyncDialog = true }
                        .testTag("contacts_sync_status_bar"),
                    color = if (syncOn) {
                        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.42f)
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.50f)
                    },
                    border = myPhoneSubtleBorder(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f)),
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = if (syncOn) Icons.Rounded.CloudDone else Icons.Rounded.CloudOff,
                            contentDescription = null,
                            tint = if (syncOn) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = if (syncOn) {
                                "Synced · ${contactsSyncStatus.activeAccountLabel}"
                            } else {
                                "Local contacts only · Sync off"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (syncOn) "Manage" else "Turn on",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }

        if (onSelectTagFilter != null) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .testTag("contacts_tag_filter_row"),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    RefinedFilterChip(
                        selected = selectedTagFilter == null,
                        onClick = { onSelectTagFilter(null) },
                        label = "All",
                        modifier = Modifier.testTag("contacts_tag_filter_All"),
                    )
                    availableTags.forEach { tag ->
                        RefinedFilterChip(
                            selected = selectedTagFilter?.equals(tag, ignoreCase = true) == true,
                            onClick = {
                                onSelectTagFilter(
                                    if (selectedTagFilter?.equals(tag, ignoreCase = true) == true) null else tag
                                )
                            },
                            label = tag,
                            modifier = Modifier.testTag("contacts_tag_filter_$tag"),
                        )
                    }
                }
            }
        }

        if (sorted.isEmpty()) {
            item {
                EmptyStatePlaceholder(
                    icon = Icons.Rounded.PersonAdd,
                    title = "No contacts yet",
                    subtitle = "Tap \"Create new contact\" above to save numbers, notes, and IVR shortcuts.",
                    modifier = Modifier.fillParentMaxHeight(0.75f),
                )
            }
        } else {
            grouped.forEach { (letter, groupContacts) ->
                item(key = "header_$letter") {
                    Text(
                        text = letter,
                        style = SectionOverlineStyle,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateItem()
                            .padding(start = 28.dp, end = 20.dp, top = 16.dp, bottom = 8.dp),
                    )
                }
                itemsIndexed(groupContacts, key = { _, it -> it.id }) { index, contact ->
                    val rowInteraction = remember { MutableInteractionSource() }
                    val rowShape = segmentedListShape(index, groupContacts.size)
                    TonalSurfaceCard(
                        shape = rowShape,
                        border = NoBorder,
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateItem()
                            .padding(horizontal = 16.dp, vertical = SegmentedListGap / 2)
                            .tactilePress(rowInteraction, pressedScale = 0.985f)
                            .clip(rowShape)
                            .clickable(
                                interactionSource = rowInteraction,
                                indication = LocalIndication.current,
                            ) { onOpenContactDetail(contact) },
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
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
                                if (contact.expiresAtMillis != null) {
                                    Spacer(Modifier.height(3.dp))
                                    StatusPillBadge(
                                        text = "Temporary • Expires ${PhoneDisplayFormatter.formatDateTime(contact.expiresAtMillis)}",
                                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                                        modifier = Modifier.testTag("contact_expiry_badge_${contact.id}"),
                                    )
                                }
                            }
                            if (contact.isFavorite) {
                                Icon(
                                    imageVector = Icons.Rounded.Star,
                                    contentDescription = "Favorite",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(4.dp))
                            }
                            androidx.compose.material3.FilledTonalIconButton(
                                onClick = { onCallContact(contact) },
                                colors = androidx.compose.material3.IconButtonDefaults.filledTonalIconButtonColors(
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

    if (showContactsSyncDialog && contactsSyncStatus != null && onSetContactsSyncEnabled != null) {
        ContactsSyncDialog(
            syncStatus = contactsSyncStatus,
            selectedAccountName = selectedSyncAccountName,
            selectedAccountType = selectedSyncAccountType,
            onToggleSync = onSetContactsSyncEnabled,
            onSelectAccount = { name, type -> onSetContactsSyncAccount?.invoke(name, type) },
            onSyncNow = { onSyncContactsNow?.invoke() },
            onMigrateLocalContacts = {
                onMigrateLocalContacts?.invoke() ?: LocalContactsMigrationResult(0, 0, 0)
            },
            onDismiss = { showContactsSyncDialog = false },
            onRequestContactsPermission = onRequestContactsPermission,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, ExperimentalComposeUiApi::class)
@Composable
fun ContactDetailSheet(
    contact: PhoneContact,
    recentCalls: List<CallLogEntry>,
    isBlocked: Boolean,
    onDismiss: () -> Unit,
    onToggleFavorite: () -> Unit,
    onCallNumber: (String) -> Unit,
    onMessageNumber: (String) -> Unit,
    onEdit: () -> Unit,
    onBlockOrUnblock: () -> Unit,
    onDelete: () -> Unit,
    /** Makes a number the contact's default (calling the contact stops asking which number). */
    onSetDefaultNumber: ((ContactPhone) -> Unit)? = null,
    onClearDefaultNumber: (() -> Unit)? = null,
    ivrShortcuts: List<IvrShortcut> = emptyList(),
    onSaveIvrShortcut: (phoneNumber: String, label: String, dtmfSequence: String, existingId: Long?) -> Unit = { _, _, _, _ -> },
    onDeleteIvrShortcut: (Long) -> Unit = {},
    onSaveCallNote: ((CallLogEntry, String) -> Unit)? = null,
    onDeleteCallNote: ((CallLogEntry) -> Unit)? = null,
    availableSimOptions: List<SimAccountOption> = emptyList(),
    preferredSimLabel: String? = null,
    onSelectPreferredSim: ((SimAccountOption?) -> Unit)? = null,
    spamAssessment: SpamAssessment? = null,
    onReportSpam: ((number: String, category: SpamCategory, alsoBlock: Boolean) -> Unit)? = null,
    onMarkNotSpam: ((number: String) -> Unit)? = null,
    onScheduleReminder: ((phoneNumber: String, displayName: String, noteText: String, remindAtMillis: Long) -> Unit)? = null,
    onScheduleReminderWithRecurrence: ((phoneNumber: String, displayName: String, noteText: String, remindAtMillis: Long, recurrence: com.myphone.dialer.data.CallbackReminderRecurrence) -> Unit)? = null,
    contactCallNotes: List<CallNote> = emptyList(),
    onMeetVideoCall: ((PhoneContact) -> Unit)? = null,
    onAddGoogleTask: ((PhoneContact) -> Unit)? = null,
    onSaveGoogleKeep: ((PhoneContact) -> Unit)? = null,
    onExportDossierDocs: ((PhoneContact, String) -> Unit)? = null,
    onSaveDossierMarkdownToUri: (suspend (Uri, String) -> Result<Unit>)? = null,
    onNavigateAddress: ((String) -> Unit)? = null,
    onFollowUpEmail: ((PhoneContact, String) -> Unit)? = null,
    onPayNumber: ((String) -> Unit)? = null,
    defaultCountryIso: String = "US",
    nowMillisProvider: () -> Long = { System.currentTimeMillis() },
    userZoneId: ZoneId = ZoneId.systemDefault(),
    upcomingMeetingTitle: String? = null,
    onWhatsAppCall: ((PhoneContact) -> Unit)? = null,
    onShareVCard: ((PhoneContact) -> Unit)? = null,
    onGeminiDraftFollowUp: ((PhoneContact) -> Unit)? = null,
    onGeminiPrepCall: ((PhoneContact) -> Unit)? = null,
    onSetMorningAlarm: ((hour: Int, minute: Int, label: String) -> Unit)? = null,
    contactUpiId: String = "",
    onSaveContactUpiId: ((String) -> Unit)? = null,
    onCallWithContext: ((PhoneContact, PreCallContextChannel, String) -> Unit)? = null,
    contactTags: Set<String> = emptySet(),
    availableTags: List<String> = ContactTagsRepository.PREDEFINED_TAGS,
    onToggleTag: ((String) -> Unit)? = null,
    onAddCustomTag: ((String) -> Unit)? = null,
    voiceNotes: List<VoiceCallNote> = emptyList(),
    playingVoiceNoteId: Long? = null,
    isRecordingVoiceNote: Boolean = false,
    recordingVoiceSeconds: Int = 0,
    onStartStopVoiceNote: (() -> Unit)? = null,
    onTogglePlayVoiceNote: ((VoiceCallNote) -> Unit)? = null,
    onShareVoiceNote: ((VoiceCallNote) -> Unit)? = null,
    onSaveVoiceNoteToDrive: ((VoiceCallNote) -> Unit)? = null,
    onDeleteVoiceNote: ((VoiceCallNote) -> Unit)? = null,
    onSendMapPin: ((PhoneContact, String) -> Unit)? = null,
    onSendMyInfo: ((PhoneContact) -> Unit)? = null,
    contactPayments: List<PaymentLedgerEntry> = emptyList(),
    onOpenContactPayments: ((PhoneContact) -> Unit)? = null,
    talkingPointsCount: Int = 0,
    onOpenTalkingPoints: ((PhoneContact) -> Unit)? = null,
    onOpenCallPrefs: ((PhoneContact) -> Unit)? = null,
    calendarSuggestions: List<com.myphone.dialer.domain.calendar.CalendarCallbackSuggestion> = emptyList(),
    onAddTalkingPoint: ((String) -> Unit)? = null,
    relationshipTimeline: ContactRelationshipTimeline? = null,
    defaultReminderDestination: ReminderDestination = ReminderDestination.IN_APP,
    onPolitePing: ((PhoneContact) -> Unit)? = null,
    onSmartCopy: ((PhoneContact) -> Unit)? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showQrDialog by remember { mutableStateOf(false) }
    var showSimDialog by remember { mutableStateOf(false) }
    var showIvrDialog by remember { mutableStateOf(false) }
    var editingIvr by remember { mutableStateOf<IvrShortcut?>(null) }
    var editingCallNoteEntry by remember { mutableStateOf<CallLogEntry?>(null) }
    var showReportSpamDialog by remember { mutableStateOf(false) }
    var showReminderDialog by remember { mutableStateOf(false) }
    var showExportDocsDialog by remember { mutableStateOf(false) }
    var showEditUpiDialog by remember { mutableStateOf(false) }
    var showPreCallContextDialog by remember { mutableStateOf(false) }
    var showAddCustomTagDialog by remember { mutableStateOf(false) }
    var videoCallTargets by remember { mutableStateOf<List<VideoCallTarget>?>(null) }
    var pendingUpiPicker by remember { mutableStateOf<PaymentLaunchHelper.UpiPickerRequest?>(null) }
    var numberMenuIndex by remember(contact.id) { mutableStateOf<Int?>(null) }
    val hasSeveralNumbers = remember(contact.phones) {
        com.myphone.dialer.ui.components.callablePhones(contact).size > 1
    }

    val latestNoteText = remember(recentCalls, contactCallNotes) {
        recentCalls.firstOrNull { !it.note.isNullOrBlank() }?.note
            ?: contactCallNotes.firstOrNull { it.noteText.isNotBlank() }?.noteText
            ?: ""
    }

    // Keyed on the minute, not the millisecond: worked out once per minute, not on every redraw.
    val nowMinute = nowMillisProvider() / 60_000L
    val tzGuard = remember(contact.primaryNumber, defaultCountryIso, userZoneId, nowMinute) {
        CountryTimeZoneResolver.evaluateForNumber(
            rawNumber = contact.primaryNumber,
            defaultCountryIso = defaultCountryIso,
            nowMillis = nowMillisProvider(),
            userZoneId = userZoneId,
        )
    }

    val dossierMarkdown = remember(contact, recentCalls, contactCallNotes) {
        CallDossierFormatter.formatMarkdown(contact, recentCalls, contactCallNotes)
    }

    val saveDossierLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/markdown"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            if (onSaveDossierMarkdownToUri != null) {
                onSaveDossierMarkdownToUri(uri, dossierMarkdown)
            } else {
                DocumentShareHelper.writeTextToUri(context.contentResolver, uri, dossierMarkdown)
            }
            showExportDocsDialog = false
        }
    }

    val videoCallLauncher = rememberVideoCallUiLauncher()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .semantics { testTagsAsResourceId = true }
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ContactAvatar(
                    displayName = contact.displayName,
                    number = contact.primaryNumber,
                    size = 64.dp,
                )
                Spacer(Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = contact.displayName,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (contact.email.isNotBlank()) {
                        Text(
                            text = contact.email,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (contact.expiresAtMillis != null) {
                        Spacer(Modifier.height(4.dp))
                        StatusPillBadge(
                            text = "Temporary • Expires ${PhoneDisplayFormatter.formatDateTime(contact.expiresAtMillis)}",
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.testTag("contact_detail_expiry_badge"),
                        )
                    }
                    if (spamAssessment?.isSpam == true) {
                        Spacer(Modifier.height(4.dp))
                        val highRisk = spamAssessment.verdict == SpamVerdict.HIGH_CONFIDENCE_SPAM ||
                            spamAssessment.verdict == SpamVerdict.USER_REPORTED_SPAM
                        val (spamBg, spamFg) = spamBadgeColors(highRisk)
                        StatusPillBadge(
                            text = spamAssessment.primaryReason?.takeIf { it.isNotBlank() }
                                ?: "Reported spam (${spamAssessment.category.displayName})",
                            containerColor = spamBg,
                            contentColor = spamFg,
                            modifier = Modifier.testTag("contact_spam_badge"),
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilledTonalIconButton(
                        onClick = { showQrDialog = true },
                        modifier = Modifier
                            .size(38.dp)
                            .testTag("contact_share_qr_button"),
                    ) {
                        Icon(Icons.Rounded.QrCode2, contentDescription = "Share QR", modifier = Modifier.size(19.dp))
                    }
                    FilledTonalIconButton(
                        onClick = onToggleFavorite,
                        modifier = Modifier.size(38.dp),
                    ) {
                        Icon(
                            imageVector = if (contact.isFavorite) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                            contentDescription = "Favorite",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                    FilledTonalIconButton(
                        onClick = onEdit,
                        modifier = Modifier
                            .size(38.dp)
                            .testTag("contact_detail_edit_button"),
                    ) {
                        Icon(Icons.Rounded.Edit, contentDescription = "Edit contact", modifier = Modifier.size(19.dp))
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
            Spacer(Modifier.height(12.dp))

            TonalSurfaceCard(
                shape = RoundedCornerShape(18.dp),
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                    contact.phones.forEachIndexed { index, phone ->
                        if (index > 0) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
                        }
                        val isDefaultNumber = hasSeveralNumbers && phone.isDefault
                        Box {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    // Tap calls this number; long-press: set or clear the default, copy.
                                    .combinedClickable(
                                        onClickLabel = "Call",
                                        onLongClickLabel = "Number options",
                                        onClick = { onCallNumber(phone.number) },
                                        onLongClick = { numberMenuIndex = index },
                                    )
                                    .padding(vertical = 6.dp)
                                    .testTag("contact_number_row_$index"),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = PhoneDisplayFormatter.formatNumberForDisplay(phone.number),
                                        style = MaterialTheme.typography.titleMedium.withPhoneNumerals(),
                                    )
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = phone.label,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        if (isDefaultNumber) {
                                            Spacer(Modifier.width(8.dp))
                                            StatusPillBadge(
                                                text = "Default",
                                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier.testTag("contact_number_default_badge_$index"),
                                            )
                                        }
                                    }
                                }
                                IconButton(onClick = { onMessageNumber(phone.number) }) {
                                    Icon(Icons.AutoMirrored.Rounded.Message, contentDescription = "Message")
                                }
                                IconButton(onClick = { onCallNumber(phone.number) }) {
                                    Icon(
                                        Icons.Rounded.Call,
                                        contentDescription = "Call",
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                            DropdownMenu(
                                expanded = numberMenuIndex == index,
                                onDismissRequest = { numberMenuIndex = null },
                            ) {
                                if (hasSeveralNumbers && !phone.isDefault && onSetDefaultNumber != null) {
                                    DropdownMenuItem(
                                        text = { Text("Set as default") },
                                        onClick = {
                                            numberMenuIndex = null
                                            onSetDefaultNumber(phone)
                                        },
                                        modifier = Modifier.testTag("contact_number_set_default_$index"),
                                    )
                                }
                                if (isDefaultNumber && onClearDefaultNumber != null) {
                                    DropdownMenuItem(
                                        text = { Text("Clear default") },
                                        onClick = {
                                            numberMenuIndex = null
                                            onClearDefaultNumber()
                                        },
                                        modifier = Modifier.testTag("contact_number_clear_default_$index"),
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text("Copy number") },
                                    onClick = {
                                        numberMenuIndex = null
                                        if (SmartCopyFormatter.copyToClipboard(context, "Phone number", phone.number)) {
                                            Toast.makeText(context, "Number copied", Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    modifier = Modifier.testTag("contact_number_copy_$index"),
                                )
                            }
                        }
                    }
                }
            }

            // Several numbers: say which one calls to this contact use, with a one-tap way to clear it.
            if (hasSeveralNumbers && onSetDefaultNumber != null) {
                val defaultPhone = contact.defaultPhone
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, top = 4.dp)
                        .testTag("contact_default_number_hint"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (defaultPhone != null) {
                            "Calls to this contact use the ${defaultPhone.label.lowercase()} number."
                        } else {
                            "Calls to this contact ask which number. Long-press a number to make it the default."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    if (defaultPhone != null && onClearDefaultNumber != null) {
                        TextButton(
                            onClick = onClearDefaultNumber,
                            modifier = Modifier.testTag("contact_clear_default_number"),
                        ) {
                            Text("Clear default")
                        }
                    }
                }
            }

            if (!contact.postalAddress.isNullOrBlank()) {
                Spacer(Modifier.height(10.dp))
                TonalSurfaceCard(
                    shape = RoundedCornerShape(18.dp),
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .clickable {
                            val addr = contact.postalAddress
                            if (onNavigateAddress != null) {
                                onNavigateAddress(addr)
                            } else {
                                WorkspaceActionsHelper.launchMapsNavigation(context, addr)
                            }
                        }
                        .testTag("contact_action_navigate_maps"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.LocationOn,
                            contentDescription = "Navigate",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Address & Navigate", style = MaterialTheme.typography.labelLarge)
                            Text(
                                text = contact.postalAddress,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            if (tzGuard != null && tzGuard.isForeignZone && tzGuard.isOffHours) {
                Spacer(Modifier.height(10.dp))
                TonalSurfaceCard(
                    shape = RoundedCornerShape(18.dp),
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.72f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("contact_timezone_guard_card"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Schedule,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${tzGuard.countryLabel} local time: ${tzGuard.destinationLocalTimeLabel} (off-hours)",
                                style = MaterialTheme.typography.labelLarge.withPhoneNumerals(),
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                            )
                            Text(
                                text = "9:00 AM there = ${tzGuard.nextNineAmLocalTimeLabel} here",
                                style = MaterialTheme.typography.bodySmall.withPhoneNumerals(),
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                            )
                        }
                        TextButton(
                            onClick = {
                                val alarmLabel = "Call ${contact.displayName} (${tzGuard.countryLabel})"
                                if (onSetMorningAlarm != null) {
                                    onSetMorningAlarm(tzGuard.nextNineAmLocalHour, tzGuard.nextNineAmLocalMinute, alarmLabel)
                                } else {
                                    WorkspaceActionsHelper.launchClockAlarm(
                                        context = context,
                                        hour = tzGuard.nextNineAmLocalHour,
                                        minute = tzGuard.nextNineAmLocalMinute,
                                        message = alarmLabel,
                                    )
                                }
                            },
                            modifier = Modifier.testTag("timezone_set_morning_alarm_button"),
                        ) {
                            Text("Set 9 AM Alarm")
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (contact.primaryNumber.isNotBlank()) {
                    AssistChip(
                        onClick = {
                            if (onWhatsAppCall != null) {
                                onWhatsAppCall(contact)
                            } else {
                                WhatsAppIntegrationHelper.launchWhatsAppCall(
                                    context = context,
                                    rawNumber = contact.primaryNumber,
                                    contactId = if (contact.isLocalOnly) null else contact.id,
                                    defaultCountryIso = defaultCountryIso,
                                    contactName = contact.displayName,
                                )
                            }
                        },
                        label = { Text("WhatsApp Call") },
                        leadingIcon = {
                            Icon(Icons.AutoMirrored.Rounded.Chat, contentDescription = null, modifier = Modifier.size(18.dp))
                        },
                        modifier = Modifier.testTag("contact_action_whatsapp_call"),
                    )
                    if (onPolitePing != null && contact.primaryNumber.isNotBlank()) {
                        AssistChip(
                            onClick = { onPolitePing(contact) },
                            label = { Text("Free to talk?") },
                            leadingIcon = {
                                Icon(Icons.AutoMirrored.Rounded.Message, contentDescription = null, modifier = Modifier.size(18.dp))
                            },
                            modifier = Modifier.testTag("contact_polite_ping_button"),
                        )
                    }
                    if (onSmartCopy != null && contact.primaryNumber.isNotBlank()) {
                        AssistChip(
                            onClick = { onSmartCopy(contact) },
                            label = { Text("Smart Copy") },
                            leadingIcon = {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                            },
                            modifier = Modifier.testTag("contact_smart_copy_button"),
                        )
                    }
                    AssistChip(
                        onClick = {
                            if (onMeetVideoCall != null) {
                                onMeetVideoCall(contact)
                            } else {
                                videoCallLauncher.launchOrChoose(
                                    rawNumber = contact.primaryNumber,
                                    contactId = if (contact.isLocalOnly) null else contact.id,
                                    defaultCountryIso = defaultCountryIso,
                                    contactName = contact.displayName,
                                    onChooseTargets = { targets -> videoCallTargets = targets },
                                )
                            }
                        },
                        label = { Text("Meet Video") },
                        leadingIcon = {
                            Icon(Icons.Rounded.Videocam, contentDescription = null, modifier = Modifier.size(18.dp))
                        },
                        modifier = Modifier.testTag("contact_action_meet_video"),
                    )
                    AssistChip(
                        onClick = {
                            if (onAddGoogleTask != null) {
                                onAddGoogleTask(contact)
                            } else {
                                WorkspaceActionsHelper.launchGoogleTasks(
                                    context = context,
                                    title = "Follow up with ${contact.displayName}",
                                    notes = latestNoteText,
                                )
                            }
                        },
                        label = { Text("Add to Tasks") },
                        leadingIcon = {
                            Icon(Icons.Rounded.TaskAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        },
                        modifier = Modifier.testTag("contact_action_google_tasks"),
                    )
                    AssistChip(
                        onClick = {
                            if (onSaveGoogleKeep != null) {
                                onSaveGoogleKeep(contact)
                            } else {
                                WorkspaceActionsHelper.launchGoogleKeep(
                                    context = context,
                                    subject = "Call note: ${contact.displayName}",
                                    body = latestNoteText.ifBlank { "Follow up with ${contact.displayName} (${contact.primaryNumber})" },
                                )
                            }
                        },
                        label = { Text("Save to Keep") },
                        leadingIcon = {
                            Icon(Icons.AutoMirrored.Rounded.NoteAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                        },
                        modifier = Modifier.testTag("contact_action_google_keep"),
                    )
                    AssistChip(
                        onClick = {
                            if (onPayNumber != null) {
                                onPayNumber(contact.primaryNumber)
                            } else {
                                pendingUpiPicker = PaymentLaunchHelper.preparePayNumber(
                                    context = context,
                                    rawNumber = contact.primaryNumber,
                                    defaultCountryIso = defaultCountryIso,
                                    payeeName = contact.displayName.takeIf { it.isNotBlank() },
                                )
                            }
                        },
                        label = { Text("Pay Number") },
                        leadingIcon = {
                            Icon(Icons.Rounded.Payments, contentDescription = null, modifier = Modifier.size(18.dp))
                        },
                        modifier = Modifier.testTag("action_pay_number"),
                    )
                    AssistChip(
                        onClick = { showPreCallContextDialog = true },
                        label = { Text("Call with Context") },
                        leadingIcon = {
                            Icon(Icons.Rounded.Call, contentDescription = null, modifier = Modifier.size(18.dp))
                        },
                        modifier = Modifier.testTag("contact_action_call_with_context"),
                    )
                }
                if (contact.email.isNotBlank()) {
                    AssistChip(
                        onClick = {
                            if (onFollowUpEmail != null) {
                                onFollowUpEmail(contact, latestNoteText)
                            } else {
                                WorkspaceActionsHelper.launchFollowUpEmail(
                                    context = context,
                                    email = contact.email,
                                    callerLabel = contact.displayName,
                                    latestNote = latestNoteText,
                                )
                            }
                        },
                        label = { Text("Follow-Up Email") },
                        leadingIcon = {
                            Icon(Icons.Rounded.Email, contentDescription = null, modifier = Modifier.size(18.dp))
                        },
                        modifier = Modifier.testTag("contact_action_followup_email"),
                    )
                }
                val contactPostalAddr = contact.postalAddress?.trim().orEmpty()
                if (contactPostalAddr.isNotEmpty()) {
                    AssistChip(
                        onClick = {
                            val pinText = WorkspaceActionsHelper.buildMapsPinShareText(
                                displayName = contact.displayName,
                                postalAddress = contactPostalAddr,
                            )
                            if (pinText.isNotBlank()) {
                                if (onSendMapPin != null) {
                                    onSendMapPin(contact, pinText)
                                } else {
                                    val sendIntent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(android.content.Intent.EXTRA_TEXT, pinText)
                                        addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                    }
                                    runCatchingLogged {
                                        context.startActivity(
                                            android.content.Intent.createChooser(sendIntent, "Send Map Pin")
                                                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                        )
                                    }
                                }
                            }
                        },
                        label = { Text("Send Map Pin") },
                        leadingIcon = {
                            Icon(Icons.Rounded.LocationOn, contentDescription = null, modifier = Modifier.size(18.dp))
                        },
                        modifier = Modifier.testTag("contact_action_send_map_pin"),
                    )
                }
                if (!contact.isLocalOnly && contact.id > 0L) {
                    AssistChip(
                        onClick = {
                            WorkspaceActionsHelper.launchOpenInGoogleContacts(context, contact.id)
                        },
                        label = { Text("Open in Google Contacts") },
                        leadingIcon = {
                            Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                        },
                        modifier = Modifier.testTag("contact_action_open_google_contacts"),
                    )
                }
                if (contact.primaryNumber.isNotBlank()) {
                    AssistChip(
                        onClick = {
                            AppShortcutsPublisher.pinContactToHomeScreen(
                                context = context,
                                contactId = contact.id,
                                displayName = contact.displayName,
                                phoneNumber = contact.primaryNumber,
                            )
                        },
                        label = { Text("Pin to Home") },
                        leadingIcon = {
                            Icon(Icons.AutoMirrored.Rounded.AddToHomeScreen, contentDescription = null, modifier = Modifier.size(18.dp))
                        },
                        modifier = Modifier.testTag("contact_action_pin_home"),
                    )
                }
                AssistChip(
                    onClick = { showExportDocsDialog = true },
                    label = { Text("Export Brief to Docs") },
                    leadingIcon = {
                        Icon(Icons.Rounded.Description, contentDescription = null, modifier = Modifier.size(18.dp))
                    },
                    modifier = Modifier.testTag("contact_action_export_docs"),
                )
                AssistChip(
                    onClick = {
                        if (onShareVCard != null) {
                            onShareVCard(contact)
                        } else {
                            DocumentShareHelper.launchShareVCard(context, contact)
                        }
                    },
                    label = { Text("Share Contact (.vcf)") },
                    leadingIcon = {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    },
                    modifier = Modifier.testTag("contact_action_share_vcard"),
                )
                AssistChip(
                    onClick = {
                        if (onGeminiDraftFollowUp != null) {
                            onGeminiDraftFollowUp(contact)
                        } else {
                            val notesList = buildList {
                                if (contact.notes.isNotBlank()) add(contact.notes)
                                contactCallNotes.map { it.noteText.trim() }.filter { it.isNotEmpty() }.forEach { add(it) }
                                recentCalls.mapNotNull { it.note?.trim() }.filter { it.isNotEmpty() }.forEach { add(it) }
                            }.distinct()
                            val prompt = GeminiPromptHelper.buildFollowUpDraftPrompt(
                                contactName = contact.displayName,
                                phoneNumber = contact.primaryNumber,
                                callNotes = notesList,
                                dossierSummary = dossierMarkdown.take(800),
                            )
                            GeminiPromptHelper.launchGeminiPrompt(context, prompt)
                        }
                    },
                    label = { Text("Draft with Gemini") },
                    leadingIcon = {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                    },
                    modifier = Modifier.testTag("contact_action_gemini_summary"),
                )
                AssistChip(
                    onClick = {
                        if (onGeminiPrepCall != null) {
                            onGeminiPrepCall(contact)
                        } else {
                            val pinned = buildList {
                                if (contact.notes.isNotBlank()) add(contact.notes)
                                contactCallNotes.map { it.noteText.trim() }.filter { it.isNotEmpty() }.forEach { add(it) }
                            }.distinct()
                            val lastCall = recentCalls.firstOrNull()?.let {
                                "${it.type.name.lowercase().replaceFirstChar { ch -> ch.uppercase() }} (${PhoneDisplayFormatter.formatDuration(it.durationSeconds)})"
                            }
                            val prompt = GeminiPromptHelper.buildPreCallPrepPrompt(
                                contactName = contact.displayName,
                                phoneNumber = contact.primaryNumber,
                                pinnedNotes = pinned,
                                lastCallSummary = lastCall,
                                upcomingMeetingTitle = upcomingMeetingTitle,
                            )
                            GeminiPromptHelper.launchGeminiPrompt(context, prompt)
                        }
                    },
                    label = { Text("Prep in Gemini") },
                    leadingIcon = {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                    },
                    modifier = Modifier.testTag("contact_action_gemini_prep"),
                )
            }

            if (contact.primaryNumber.isNotBlank() && (onSaveContactUpiId != null || contactUpiId.isNotBlank())) {
                Spacer(Modifier.height(10.dp))
                TonalSurfaceCard(
                    shape = RoundedCornerShape(18.dp),
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .clickable(enabled = onSaveContactUpiId != null) { showEditUpiDialog = true }
                        .testTag("contact_detail_upi_id_row"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Payments,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("UPI ID", style = MaterialTheme.typography.labelLarge)
                            Text(
                                text = contactUpiId.ifBlank { "Tap to save explicit UPI VPA (e.g. name@bank)" },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (onSaveContactUpiId != null) {
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = "Edit UPI ID",
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }

            if (contact.primaryNumber.isNotBlank() && onToggleTag != null) {
                Spacer(Modifier.height(10.dp))
                TonalSurfaceCard(
                    shape = RoundedCornerShape(18.dp),
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("contact_tags_section"),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Tags & VIP priority",
                                style = SectionOverlineStyle,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (onAddCustomTag != null) {
                                TextButton(
                                    onClick = { showAddCustomTagDialog = true },
                                    modifier = Modifier.testTag("contact_add_custom_tag_button"),
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Add tag")
                                }
                            }
                        }
                        val mergedTags = remember(availableTags, contactTags) {
                            (availableTags + contactTags.toList()).distinct()
                        }
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            mergedTags.forEach { tag ->
                                val isSelected = contactTags.any { it.equals(tag, ignoreCase = true) }
                                RefinedFilterChip(
                                    selected = isSelected,
                                    onClick = { onToggleTag(tag) },
                                    label = tag,
                                    modifier = Modifier.testTag("contact_tag_chip_$tag"),
                                )
                            }
                        }
                    }
                }
            }

            if (onSelectPreferredSim != null) {
                Spacer(Modifier.height(10.dp))
                TonalSurfaceCard(
                    shape = RoundedCornerShape(18.dp),
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .clickable { showSimDialog = true }
                        .testTag("contact_preferred_sim_row"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SimCard,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Preferred SIM", style = MaterialTheme.typography.labelLarge)
                            Text(
                                text = preferredSimLabel ?: "Ask / System default",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("contact_ivr_section"),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "IVR shortcuts",
                        style = SectionOverlineStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(
                        onClick = {
                            editingIvr = null
                            showIvrDialog = true
                        },
                        enabled = contact.primaryNumber.isNotBlank(),
                        modifier = Modifier.testTag("contact_add_ivr_button"),
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Add IVR")
                    }
                }
                ivrShortcuts.forEach { shortcut ->
                    TonalSurfaceCard(
                        shape = RoundedCornerShape(18.dp),
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("contact_ivr_item_${shortcut.id}"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(shortcut.label, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    shortcut.dtmfSequence,
                                    style = MaterialTheme.typography.bodySmall.withPhoneNumerals(),
                                    fontFamily = FontFamily.Monospace,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            IconButton(
                                onClick = {
                                    editingIvr = shortcut
                                    showIvrDialog = true
                                },
                                modifier = Modifier.testTag("contact_edit_ivr_${shortcut.id}"),
                            ) {
                                Icon(Icons.Rounded.Edit, contentDescription = "Edit IVR shortcut", modifier = Modifier.size(18.dp))
                            }
                            IconButton(
                                onClick = { onDeleteIvrShortcut(shortcut.id) },
                                modifier = Modifier.testTag("contact_delete_ivr_${shortcut.id}"),
                            ) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete IVR shortcut", modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }

            if (contact.primaryNumber.isNotBlank() &&
                (onStartStopVoiceNote != null || voiceNotes.isNotEmpty())
            ) {
                Spacer(Modifier.height(12.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("contact_voice_notes_section"),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Voice memos",
                            style = SectionOverlineStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (onStartStopVoiceNote != null) {
                            TextButton(
                                onClick = onStartStopVoiceNote,
                                modifier = Modifier.testTag("contact_record_voice_note_button"),
                            ) {
                                Icon(
                                    imageVector = if (isRecordingVoiceNote) Icons.Rounded.Stop else Icons.Rounded.Mic,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    if (isRecordingVoiceNote) {
                                        "Stop (${recordingVoiceSeconds}s / 60s)"
                                    } else {
                                        "Record memo"
                                    }
                                )
                            }
                        }
                    }
                    voiceNotes.forEach { note ->
                        val isPlaying = playingVoiceNoteId == note.id
                        TonalSurfaceCard(
                            shape = RoundedCornerShape(16.dp),
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                IconButton(
                                    onClick = { onTogglePlayVoiceNote?.invoke(note) },
                                    modifier = Modifier.testTag("voice_note_play_${note.id}"),
                                ) {
                                    Icon(
                                        imageVector = if (isPlaying) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                                        contentDescription = if (isPlaying) "Stop" else "Play",
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Voice memo (${note.durationSeconds}s)",
                                        style = MaterialTheme.typography.titleSmall.withPhoneNumerals(),
                                    )
                                    Text(
                                        text = PhoneDisplayFormatter.formatDateTime(note.createdAtMillis),
                                        style = NumberLabelStyle,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                if (onSaveVoiceNoteToDrive != null) {
                                    IconButton(
                                        onClick = { onSaveVoiceNoteToDrive(note) },
                                        modifier = Modifier.testTag("voice_note_drive_${note.id}"),
                                    ) {
                                        Icon(
                                            Icons.Rounded.CloudUpload,
                                            contentDescription = "Save to Google Drive",
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                                if (onShareVoiceNote != null) {
                                    IconButton(
                                        onClick = { onShareVoiceNote(note) },
                                        modifier = Modifier.testTag("voice_note_share_${note.id}"),
                                    ) {
                                        Icon(
                                            Icons.Rounded.Share,
                                            contentDescription = "Share voice memo",
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                                if (onDeleteVoiceNote != null) {
                                    IconButton(
                                        onClick = { onDeleteVoiceNote(note) },
                                        modifier = Modifier.testTag("voice_note_delete_${note.id}"),
                                    ) {
                                        Icon(
                                            Icons.Rounded.DeleteOutline,
                                            contentDescription = "Delete voice memo",
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (onSendMyInfo != null || onOpenContactPayments != null || contactPayments.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                SectionOverlineHeader(title = "Quick Share & Vendor Payments")
                Spacer(Modifier.height(6.dp))
                TonalSurfaceCard(
                    shape = RoundedCornerShape(18.dp),
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("contact_payments_and_mycard_section"),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (onSendMyInfo != null) {
                                OutlinedButton(
                                    onClick = { onSendMyInfo(contact) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("contact_send_my_info_button"),
                                ) {
                                    Text("Send My Info", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            if (onOpenContactPayments != null) {
                                OutlinedButton(
                                    onClick = { onOpenContactPayments(contact) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("contact_payment_ledger_button"),
                                ) {
                                    Text(
                                        if (contactPayments.isEmpty()) "Log Payment"
                                        else "Payments (${PaymentLedgerRepository.formatTotal(contactPayments)})",
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                        if (onOpenTalkingPoints != null || onOpenCallPrefs != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                if (onOpenTalkingPoints != null) {
                                    OutlinedButton(
                                        onClick = { onOpenTalkingPoints(contact) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("contact_talking_points_button"),
                                    ) {
                                        Text(
                                            if (talkingPointsCount > 0) "Talking points ($talkingPointsCount)" else "Talking points",
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                if (onOpenCallPrefs != null) {
                                    OutlinedButton(
                                        onClick = { onOpenCallPrefs(contact) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("contact_call_prefs_button"),
                                    ) {
                                        Text(
                                            "Call alerts & mute",
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                        contactPayments.take(3).forEach { pay ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("contact_payment_row_${pay.id}"),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "${pay.formattedAmount()}${if (pay.note.isNotBlank()) " • ${pay.note}" else ""}",
                                    style = MaterialTheme.typography.bodyMedium.withPhoneNumerals(),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = PhoneDisplayFormatter.formatDateTime(pay.paidAtMillis),
                                    style = NumberLabelStyle,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            if (relationshipTimeline != null) {
                Spacer(Modifier.height(12.dp))
                ContactRelationshipTimelineSection(
                    timeline = relationshipTimeline,
                    playingVoiceNoteId = playingVoiceNoteId,
                    onTogglePlayVoiceNote = onTogglePlayVoiceNote,
                )
            }

            if (recentCalls.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                SectionOverlineHeader(title = "Recent history")
                Spacer(Modifier.height(6.dp))
                TonalSurfaceCard(
                    shape = RoundedCornerShape(18.dp),
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        val bestTimeToReach = remember(recentCalls) {
                            com.myphone.dialer.domain.calllog.BestTimeToReach.analyzeCalls(recentCalls)
                        }
                        if (bestTimeToReach != null) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 2.dp)
                                    .testTag("contact_best_time_to_reach"),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Schedule,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "Usually picks up ${bestTimeToReach.description}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                        recentCalls.take(5).forEach { call ->
                            Column(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "${call.type.name.lowercase().replaceFirstChar { it.uppercase() }} • ${
                                            PhoneDisplayFormatter.formatDateTime(call.timestampMillis)
                                        }",
                                        style = NumberLabelStyle,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (onSaveCallNote != null) {
                                        IconButton(
                                            onClick = { editingCallNoteEntry = call },
                                            modifier = Modifier
                                                .size(28.dp)
                                                .testTag("contact_edit_call_note_${call.id}"),
                                        ) {
                                            Icon(
                                                Icons.Rounded.Edit,
                                                contentDescription = "Edit call note",
                                                modifier = Modifier.size(15.dp),
                                            )
                                        }
                                    }
                                }
                                if (!call.note.isNullOrBlank()) {
                                    Spacer(Modifier.height(3.dp))
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Text(
                                            text = call.note,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier
                                                .padding(horizontal = 10.dp, vertical = 6.dp)
                                                .testTag("contact_call_note_${call.id}"),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedButton(
                    onClick = onBlockOrUnblock,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.Block, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (isBlocked) "Unblock" else "Block")
                }
                var confirmDelete by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
                OutlinedButton(
                    // Deleting a synced contact is permanent and propagates to its account: confirm first.
                    onClick = { confirmDelete = true },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("contact_detail_delete_button"),
                ) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Delete")
                }
                if (confirmDelete) {
                    AlertDialog(
                        onDismissRequest = { confirmDelete = false },
                        modifier = Modifier.testTag("contact_delete_confirm_dialog"),
                        title = { Text("Delete ${contact.displayName.ifBlank { "this contact" }}?") },
                        text = {
                            Text(
                                if (contact.isLocalOnly) {
                                    "This removes the contact from MyPhone."
                                } else {
                                    "This removes the contact from your phone and from the account it syncs with."
                                },
                            )
                        },
                        confirmButton = {
                            TextButton(
                                onClick = {
                                    confirmDelete = false
                                    onDelete()
                                },
                                modifier = Modifier.testTag("contact_delete_confirm_button"),
                            ) { Text("Delete") }
                        },
                        dismissButton = {
                            TextButton(onClick = { confirmDelete = false }) { Text("Cancel") }
                        },
                    )
                }
            }
            if (contact.primaryNumber.isNotBlank() && (onReportSpam != null || onMarkNotSpam != null)) {
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (spamAssessment?.isSpam == true && onMarkNotSpam != null) {
                        OutlinedButton(
                            onClick = { onMarkNotSpam(contact.primaryNumber) },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("contact_not_spam_button"),
                        ) {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Not spam")
                        }
                    } else if (onReportSpam != null) {
                        OutlinedButton(
                            onClick = { showReportSpamDialog = true },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("contact_report_spam_button"),
                        ) {
                            Icon(Icons.Rounded.WarningAmber, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Report spam")
                        }
                    }
                    if (onScheduleReminder != null) {
                        OutlinedButton(
                            onClick = { showReminderDialog = true },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("contact_remind_button"),
                        ) {
                            Icon(Icons.Rounded.NotificationsActive, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Remind")
                        }
                    }
                }
            } else if (contact.primaryNumber.isNotBlank() && onScheduleReminder != null) {
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { showReminderDialog = true },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("contact_remind_button"),
                ) {
                    Icon(Icons.Rounded.NotificationsActive, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Remind to call back")
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }

    if (showQrDialog) {
        val qrMatrix = remember(contact) {
            val fullVCard = QrCodeGenerator.buildVCard30(
                displayName = contact.displayName,
                phones = contact.phones.map { it.number to it.label },
                email = contact.email,
                notes = contact.notes,
            )
            runCatchingLogged { QrCodeGenerator.encode(fullVCard) }.getOrElse {
                val compactVCard = QrCodeGenerator.buildVCard30(
                    displayName = contact.displayName.take(80),
                    phones = contact.phones.take(3).map { it.number.take(32) to it.label.take(16) },
                    email = contact.email.take(80),
                    notes = "",
                )
                runCatchingLogged { QrCodeGenerator.encode(compactVCard) }.getOrNull()
            }
        }
        AlertDialog(
            onDismissRequest = { showQrDialog = false },
            shape = MaterialTheme.shapes.large,
            title = { Text("Share ${contact.displayName}") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("contact_qr_dialog"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (qrMatrix != null) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = Color.White,
                            modifier = Modifier.padding(4.dp),
                        ) {
                            Canvas(
                                modifier = Modifier
                                    .size(220.dp)
                                    .padding(12.dp)
                                    .testTag("contact_qr_canvas"),
                            ) {
                                drawRect(Color.White)
                                val modulePx = size.width / qrMatrix.size.toFloat()
                                for (y in 0 until qrMatrix.size) {
                                    for (x in 0 until qrMatrix.size) {
                                        if (qrMatrix.get(x, y)) {
                                            drawRect(
                                                color = Color.Black,
                                                topLeft = Offset(x * modulePx, y * modulePx),
                                                size = Size(modulePx + 0.5f, modulePx + 0.5f),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        Text(
                            text = "Scan to import contact offline (vCard 3.0)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Text(
                            text = "Contact details are too long to fit in a QR code. Use Share Contact (.vcf) instead.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showQrDialog = false }) {
                    Text("Close")
                }
            },
        )
    }

    if (showSimDialog && onSelectPreferredSim != null) {
        AlertDialog(
            onDismissRequest = { showSimDialog = false },
            shape = MaterialTheme.shapes.large,
            title = { Text("Preferred SIM") },
            text = {
                Column(modifier = Modifier.testTag("contact_preferred_sim_dialog")) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("contact_preferred_sim_option_default")
                            .clickable {
                                onSelectPreferredSim(null)
                                showSimDialog = false
                            }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = preferredSimLabel == null,
                            onClick = {
                                onSelectPreferredSim(null)
                                showSimDialog = false
                            },
                        )
                        Text("Ask / System default")
                    }
                    availableSimOptions.forEach { option ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("contact_preferred_sim_option_${option.index}")
                                .clickable {
                                    onSelectPreferredSim(option)
                                    showSimDialog = false
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = preferredSimLabel == option.label,
                                onClick = {
                                    onSelectPreferredSim(option)
                                    showSimDialog = false
                                },
                            )
                            Column {
                                Text(option.label, style = MaterialTheme.typography.bodyLarge)
                                if (option.description.isNotBlank()) {
                                    Text(
                                        option.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSimDialog = false }) { Text("Close") }
            },
        )
    }

    if (showIvrDialog) {
        var ivrLabel by remember(editingIvr) { mutableStateOf(editingIvr?.label.orEmpty()) }
        var ivrSequence by remember(editingIvr) { mutableStateOf(editingIvr?.dtmfSequence.orEmpty()) }
        val targetPhone = editingIvr?.phoneNumber ?: contact.primaryNumber
        AlertDialog(
            onDismissRequest = { showIvrDialog = false },
            shape = MaterialTheme.shapes.large,
            properties = DialogProperties(usePlatformDefaultWidth = false),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            title = { Text(if (editingIvr == null) "Add IVR shortcut" else "Edit IVR shortcut") },
            text = {
                Column(
                    modifier = Modifier.testTag("ivr_shortcut_dialog"),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = ivrLabel,
                        onValueChange = { ivrLabel = it },
                        label = { Text("Label (e.g. Speak to Agent)") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("ivr_shortcut_label_input"),
                    )
                    OutlinedTextField(
                        value = ivrSequence,
                        onValueChange = { ivrSequence = it },
                        label = { Text("DTMF sequence (e.g. ,1,,0#)") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("ivr_shortcut_sequence_input"),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onSaveIvrShortcut(targetPhone, ivrLabel, ivrSequence, editingIvr?.id)
                        showIvrDialog = false
                    },
                    enabled = ivrLabel.isNotBlank() && ivrSequence.any { it in '0'..'9' || it == '*' || it == '#' },
                    modifier = Modifier.testTag("ivr_shortcut_save_button"),
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showIvrDialog = false }) {
                    Text("Cancel")
                }
            },
        )
    }

    editingCallNoteEntry?.let { entry ->
        if (onSaveCallNote != null) {
            CallNoteEditDialog(
                initialNote = entry.note.orEmpty(),
                photoNumber = entry.number,
                photoCallTimestampMillis = entry.timestampMillis,
                onDismiss = { editingCallNoteEntry = null },
                onSave = { text ->
                    onSaveCallNote(entry, text)
                    editingCallNoteEntry = null
                },
                onDelete = if (!entry.note.isNullOrBlank() && onDeleteCallNote != null) {
                    {
                        onDeleteCallNote(entry)
                        editingCallNoteEntry = null
                    }
                } else {
                    null
                },
            )
        }
    }

    if (showReportSpamDialog && onReportSpam != null && contact.primaryNumber.isNotBlank()) {
        val latestTimestamp = recentCalls.firstOrNull()?.timestampMillis
        ReportSpamCategoryDialog(
            number = contact.primaryNumber,
            onDismiss = { showReportSpamDialog = false },
            onConfirm = { category, alsoBlock ->
                onReportSpam(contact.primaryNumber, category, alsoBlock)
                showReportSpamDialog = false
            },
            defaultCountryIso = defaultCountryIso,
            callTimestampMillis = latestTimestamp,
            onSendTraiDnd = { smsBody, _ ->
                TraiDndReporter.sendTraiReport(context, smsBody)
            },
        )
    }

    if (showReminderDialog && (onScheduleReminder != null || onScheduleReminderWithRecurrence != null) && contact.primaryNumber.isNotBlank()) {
        val latestNote = recentCalls.firstOrNull { !it.note.isNullOrBlank() }?.note.orEmpty()
        CallbackReminderDialog(
            phoneNumber = contact.primaryNumber,
            displayName = contact.displayName,
            initialNote = latestNote,
            onDismiss = { showReminderDialog = false },
            onConfirm = { noteText, remindAtMillis ->
                onScheduleReminder?.invoke(contact.primaryNumber, contact.displayName, noteText, remindAtMillis)
                showReminderDialog = false
            },
            onConfirmWithRecurrence = onScheduleReminderWithRecurrence?.let { handler ->
                { noteText, remindAtMillis, recurrence ->
                    handler(contact.primaryNumber, contact.displayName, noteText, remindAtMillis, recurrence)
                    showReminderDialog = false
                }
            },
            calendarSuggestions = calendarSuggestions,
            onAddTalkingPoint = onAddTalkingPoint,
            defaultDestination = defaultReminderDestination,
        )
    }

    if (showExportDocsDialog) {
        AlertDialog(
            onDismissRequest = { showExportDocsDialog = false },
            shape = MaterialTheme.shapes.large,
            properties = DialogProperties(usePlatformDefaultWidth = false),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            title = { Text("Export Brief to Docs") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("contact_export_docs_dialog"),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "Compiled contact details, ${recentCalls.size} calls, and ${contactCallNotes.size} call notes.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(
                        onClick = {
                            if (onExportDossierDocs != null) {
                                onExportDossierDocs(contact, dossierMarkdown)
                            } else {
                                DocumentShareHelper.launchOpenInDocs(
                                    context = context,
                                    fileName = CallDossierFormatter.suggestedMarkdownFileName(contact),
                                    content = dossierMarkdown,
                                    title = "Contact Call Dossier: ${contact.displayName}",
                                )
                            }
                            showExportDocsDialog = false
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("contact_export_open_docs"),
                    ) {
                        Icon(Icons.Rounded.Description, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Open in Google Docs")
                    }
                    OutlinedButton(
                        onClick = {
                            runCatchingLogged {
                                saveDossierLauncher.launch(CallDossierFormatter.suggestedMarkdownFileName(contact))
                            }
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("contact_export_save_md"),
                    ) {
                        Icon(Icons.Rounded.SaveAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Save Markdown (.md)")
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showExportDocsDialog = false }) {
                    Text("Close")
                }
            },
        )
    }

    if (showEditUpiDialog && onSaveContactUpiId != null) {
        var editedUpi by remember(contactUpiId) { mutableStateOf(contactUpiId) }
        AlertDialog(
            onDismissRequest = { showEditUpiDialog = false },
            shape = MaterialTheme.shapes.large,
            properties = DialogProperties(usePlatformDefaultWidth = false),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            title = { Text("Save Contact UPI ID") },
            text = {
                OutlinedTextField(
                    value = editedUpi,
                    onValueChange = { editedUpi = it },
                    label = { Text("UPI VPA (e.g. name@bank)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onSaveContactUpiId(editedUpi.trim())
                        showEditUpiDialog = false
                    },
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditUpiDialog = false }) {
                    Text("Cancel")
                }
            },
        )
    }

    if (showPreCallContextDialog && contact.primaryNumber.isNotBlank()) {
        PreCallContextDialog(
            rawNumber = contact.primaryNumber,
            displayName = contact.displayName,
            defaultCountryIso = defaultCountryIso,
            onDismiss = { showPreCallContextDialog = false },
            onSendAndCall = { channel, formattedMessage, rawNum ->
                showPreCallContextDialog = false
                if (onCallWithContext != null) {
                    onCallWithContext(contact, channel, formattedMessage)
                } else {
                    PreCallContextHelper.dispatchAndCall(
                        context = context,
                        rawNumber = rawNum,
                        contextText = formattedMessage,
                        channel = channel,
                        defaultCountryIso = defaultCountryIso,
                        onPlaceCall = onCallNumber,
                    )
                }
            },
        )
    }

    if (showAddCustomTagDialog && onAddCustomTag != null) {
        var customTag by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddCustomTagDialog = false },
            shape = MaterialTheme.shapes.large,
            title = { Text("Add custom tag") },
            text = {
                OutlinedTextField(
                    value = customTag,
                    onValueChange = { customTag = it },
                    label = { Text("Tag name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onAddCustomTag(customTag.trim())
                        showAddCustomTagDialog = false
                    },
                    enabled = customTag.isNotBlank(),
                ) {
                    Text("Add")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddCustomTagDialog = false }) {
                    Text("Cancel")
                }
            },
        )
    }

    videoCallTargets?.let { targets ->
        VideoCallChooserDialog(
            rawNumber = contact.primaryNumber,
            targets = targets,
            defaultCountryIso = defaultCountryIso,
            onDismiss = { videoCallTargets = null },
            onSelectTarget = { target ->
                videoCallTargets = null
                videoCallLauncher.launchTarget(target)
            },
        )
    }

    pendingUpiPicker?.let { request ->
        UpiAppPickerDialog(
            request = request,
            onDismiss = { pendingUpiPicker = null },
            onSelectApp = { target ->
                pendingUpiPicker = null
                PaymentLaunchHelper.launchUpiAppNormally(
                    context = context,
                    target = target,
                    copiedText = request.copiedText,
                )
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalComposeUiApi::class)
@Composable
fun CreateEditContactDialog(
    initialNumber: String = "",
    existingContact: PhoneContact? = null,
    onDismiss: () -> Unit,
    onSave: (name: String, phone: String, label: String, isFavorite: Boolean, email: String) -> Unit,
    onSaveWithExpiry: ((name: String, phone: String, label: String, isFavorite: Boolean, email: String, expiresAtMillis: Long?) -> Unit)? = null,
    onScanWithLens: (() -> Unit)? = null,
    initialUpiId: String = "",
    onSaveWithUpi: ((name: String, phone: String, label: String, isFavorite: Boolean, email: String, upiId: String, expiresAtMillis: Long?) -> Unit)? = null,
    scannedCard: ParsedBusinessCard? = null,
    onSaveWithOccasions: ((name: String, phone: String, label: String, isFavorite: Boolean, email: String, upiId: String, expiresAtMillis: Long?, birthday: String?, anniversary: String?) -> Unit)? = null,
    onSaveFull: ((name: String, phone: String, label: String, isFavorite: Boolean, email: String, upiId: String, expiresAtMillis: Long?, birthday: String?, anniversary: String?, postalAddress: String, notes: String) -> Unit)? = null,
) {
    val context = LocalContext.current
    var name by rememberSaveable(existingContact, initialNumber) { mutableStateOf(existingContact?.displayName ?: "") }
    var phone by rememberSaveable(existingContact, initialNumber) { mutableStateOf(existingContact?.primaryNumber ?: initialNumber) }
    var label by rememberSaveable(existingContact, initialNumber) { mutableStateOf(existingContact?.phones?.firstOrNull()?.label ?: "Mobile") }
    var isFavorite by rememberSaveable(existingContact, initialNumber) { mutableStateOf(existingContact?.isFavorite ?: false) }
    var email by rememberSaveable(existingContact, initialNumber) { mutableStateOf(existingContact?.email ?: "") }
    var upiId by rememberSaveable(initialUpiId) { mutableStateOf(initialUpiId) }
    var postalAddress by rememberSaveable(existingContact) { mutableStateOf(existingContact?.postalAddress ?: "") }
    var notes by rememberSaveable(existingContact) { mutableStateOf(existingContact?.notes ?: "") }
    var birthday by rememberSaveable(existingContact) { mutableStateOf(existingContact?.birthday ?: "") }
    var anniversary by rememberSaveable(existingContact) { mutableStateOf(existingContact?.anniversary ?: "") }

    LaunchedEffect(scannedCard) {
        if (scannedCard != null) {
            if (scannedCard.displayName.isNotBlank()) name = scannedCard.displayName
            if (scannedCard.primaryPhone.isNotBlank()) phone = scannedCard.primaryPhone
            if (scannedCard.email.isNotBlank()) email = scannedCard.email
            if (scannedCard.upiId.isNotBlank()) upiId = scannedCard.upiId
            if (scannedCard.postalAddress.isNotBlank()) postalAddress = scannedCard.postalAddress
            if (scannedCard.notes.isNotBlank()) notes = scannedCard.notes
        }
    }
    var selectedTtlHours by remember(existingContact) {
        mutableStateOf<Int?>(
            existingContact?.expiresAtMillis?.let { exp ->
                val remainingHours = ((exp - System.currentTimeMillis()) / 3_600_000L).coerceAtLeast(1L)
                when {
                    remainingHours <= 36 -> 24
                    remainingHours <= 96 -> 72
                    else -> 168
                }
            }
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.large,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .semantics { testTagsAsResourceId = true }
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        title = { Text(if (existingContact == null) "Create contact" else "Edit contact") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it },
                    label = { Text("Phone number") },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.withPhoneNumerals(),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text("Label (Mobile, Work, Home)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = { Text("Email (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = upiId,
                    onValueChange = { upiId = it },
                    label = { Text("UPI ID (optional, e.g. name@bank)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("contact_dialog_upi_id_field"),
                )
                OutlinedTextField(
                    value = postalAddress,
                    onValueChange = { postalAddress = it },
                    label = { Text("Address (optional)") },
                    minLines = 1,
                    maxLines = 2,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("contact_edit_address_input"),
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes (optional)") },
                    minLines = 1,
                    maxLines = 3,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("contact_edit_notes_input"),
                )
                OutlinedTextField(
                    value = birthday,
                    onValueChange = { birthday = it },
                    label = { Text("Birthday (YYYY-MM-DD or --MM-DD)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("contact_edit_birthday_input"),
                )
                OutlinedTextField(
                    value = anniversary,
                    onValueChange = { anniversary = it },
                    label = { Text("Anniversary (YYYY-MM-DD or --MM-DD)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("contact_edit_anniversary_input"),
                )
                Text(
                    text = "Keep contact",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    listOf(
                        null to ("Permanent" to "contact_ttl_permanent"),
                        24 to ("24 hours" to "contact_ttl_24h"),
                        72 to ("3 days" to "contact_ttl_3d"),
                        168 to ("7 days" to "contact_ttl_7d"),
                    ).forEach { (hours, meta) ->
                        FilterChip(
                            selected = selectedTtlHours == hours,
                            onClick = { selectedTtlHours = hours },
                            label = { Text(meta.first) },
                            modifier = Modifier.testTag(meta.second),
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clickable { isFavorite = !isFavorite },
                ) {
                    Checkbox(checked = isFavorite, onCheckedChange = { isFavorite = it })
                    Text("Add to Favorites")
                }
                OutlinedButton(
                    onClick = {
                        if (onScanWithLens != null) {
                            onScanWithLens()
                        } else {
                            GoogleLensHelper.launchGoogleLens(context)
                        }
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("contact_dialog_scan_lens_button"),
                ) {
                    Icon(Icons.Rounded.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Scan with Google Lens")
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val expiresAt = selectedTtlHours?.let { hours ->
                        System.currentTimeMillis() + hours * 3_600_000L
                    }
                    if (onSaveFull != null) {
                        onSaveFull(
                            name,
                            phone,
                            label,
                            isFavorite,
                            email,
                            upiId.trim(),
                            expiresAt,
                            birthday.trim().takeIf { it.isNotEmpty() },
                            anniversary.trim().takeIf { it.isNotEmpty() },
                            postalAddress.trim(),
                            notes.trim(),
                        )
                    } else if (onSaveWithOccasions != null) {
                        onSaveWithOccasions(
                            name,
                            phone,
                            label,
                            isFavorite,
                            email,
                            upiId.trim(),
                            expiresAt,
                            birthday.trim().takeIf { it.isNotEmpty() },
                            anniversary.trim().takeIf { it.isNotEmpty() },
                        )
                    } else if (onSaveWithUpi != null) {
                        onSaveWithUpi(name, phone, label, isFavorite, email, upiId.trim(), expiresAt)
                    } else if (onSaveWithExpiry != null) {
                        onSaveWithExpiry(name, phone, label, isFavorite, email, expiresAt)
                    } else {
                        onSave(name, phone, label, isFavorite, email)
                    }
                },
                enabled = name.isNotBlank() && phone.isNotBlank(),
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}
