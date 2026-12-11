package com.myphone.dialer.ui.blocking

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.myphone.dialer.data.AddRuleResult
import com.myphone.dialer.data.AddTempAllowlistResult
import com.myphone.dialer.data.AppSettings
import com.myphone.dialer.data.BlockedCallLog
import com.myphone.dialer.data.BlockedNumbersRepository
import com.myphone.dialer.data.TempAllowlistDuration
import com.myphone.dialer.data.TempAllowlistEntry
import com.myphone.dialer.domain.blocking.BlockDecision
import com.myphone.dialer.domain.blocking.BlockReason
import com.myphone.dialer.domain.blocking.BlockRule
import com.myphone.dialer.domain.blocking.BlockingScheduleMode
import com.myphone.dialer.domain.blocking.PatternValidationResult
import com.myphone.dialer.domain.blocking.RuleKind
import com.myphone.dialer.domain.blocking.WildcardPhoneMatcher
import com.myphone.dialer.domain.spam.SpamAssessment
import com.myphone.dialer.domain.spam.SpamProtectionMode
import com.myphone.dialer.domain.spam.SpamVerdict
import com.myphone.dialer.ui.components.EmptyStatePlaceholder
import com.myphone.dialer.ui.components.PhoneDisplayFormatter
import com.myphone.dialer.ui.components.RefinedFilterChip
import com.myphone.dialer.ui.components.SectionOverlineHeader
import com.myphone.dialer.ui.components.StatusPillBadge
import com.myphone.dialer.ui.components.TempAllowlistDialog
import com.myphone.dialer.ui.components.TonalSurfaceCard
import com.myphone.dialer.ui.theme.CallAnswerGreen
import com.myphone.dialer.ui.theme.TabularLabelStyle
import com.myphone.dialer.ui.theme.callBlockedColor
import com.myphone.dialer.ui.theme.withTabularNumerals
import kotlinx.coroutines.launch
import com.myphone.dialer.system.runCatchingLogged

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BlockedNumbersScreen(
    rules: List<BlockRule>,
    blockedLogs: List<BlockedCallLog>,
    settings: AppSettings,
    isDefaultDialer: Boolean,
    isCallScreeningHeld: Boolean,
    prefillPattern: String?,
    onConsumePrefillPattern: () -> Unit,
    onRequestDefaultDialer: () -> Unit,
    onRequestCallScreeningRole: () -> Unit,
    onToggleBlockUnknown: (Boolean) -> Unit,
    onToggleAllowContactsBypass: (Boolean) -> Unit,
    onAddRule: (pattern: String, label: String) -> AddRuleResult,
    onUpdateRule: (id: Long, pattern: String, label: String, enabled: Boolean) -> AddRuleResult,
    onToggleRule: (id: Long, enabled: Boolean) -> Unit,
    onDeleteRule: (id: Long) -> Unit,
    onClearBlockedHistory: () -> Unit,
    onEvaluateTestNumber: (number: String, isSavedContact: Boolean) -> BlockDecision,
    onExportRulesToUri: suspend (Uri) -> Result<Int>,
    onImportRulesFromUri: suspend (Uri) -> Result<BlockedNumbersRepository.ImportResult>,
    onBack: () -> Unit,
    onToggleRepeatCallerBreakthrough: (Boolean) -> Unit = {},
    onSelectBlockingScheduleMode: (BlockingScheduleMode) -> Unit = {},
    onSetCustomScheduleWindow: (Int, Int) -> Unit = { _, _ -> },
    onSelectSpamProtectionMode: (SpamProtectionMode) -> Unit = {},
    onToggleStrictTelemarketerScreening: (Boolean) -> Unit = {},
    onToggleHideBlockedAndSpamInAll: (Boolean) -> Unit = {},
    onEvaluateTestSpam: ((number: String, isSavedContact: Boolean) -> SpamAssessment)? = null,
    onAddRuleWithExpiry: ((pattern: String, label: String, expiresAtMillis: Long?) -> AddRuleResult)? = null,
    onUpdateRuleWithExpiry: ((id: Long, pattern: String, label: String, enabled: Boolean, expiresAtMillis: Long?) -> AddRuleResult)? = null,
    onToggleStrictFocusShield: ((Boolean) -> Unit)? = null,
    onToggleDeliveryPass: ((Boolean) -> Unit)? = null,
    tempAllowlistEntries: List<TempAllowlistEntry> = emptyList(),
    onAddTempAllowlistPass: ((rawPattern: String, label: String, duration: TempAllowlistDuration, breakThroughSilent: Boolean) -> AddTempAllowlistResult)? = null,
    onDeleteTempAllowlistPass: ((Long) -> Unit)? = null,
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var editingRule by remember { mutableStateOf<BlockRule?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }
    var showTempAllowlistDialog by remember { mutableStateOf(false) }
    var showCustomScheduleDialog by remember { mutableStateOf(false) }
    var dialogInitialPattern by remember { mutableStateOf("") }
    var testInput by remember { mutableStateOf("") }
    var testAsSavedContact by remember { mutableStateOf(false) }

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val exportFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            onExportRulesToUri(uri).fold(
                onSuccess = { count ->
                    snackbarHostState.showSnackbar("Exported $count rules to file")
                },
                onFailure = { error ->
                    snackbarHostState.showSnackbar("Export failed: ${error.message ?: "Unable to write file"}")
                },
            )
        }
    }

    val importFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            onImportRulesFromUri(uri).fold(
                onSuccess = { res ->
                    snackbarHostState.showSnackbar(
                        "Imported ${res.imported} rules (${res.skippedDuplicates} duplicates, ${res.invalid} invalid)"
                    )
                },
                onFailure = { error ->
                    snackbarHostState.showSnackbar("Import failed: ${error.message ?: "Invalid rules file"}")
                },
            )
        }
    }

    LaunchedEffect(prefillPattern) {
        if (!prefillPattern.isNullOrBlank()) {
            dialogInitialPattern = prefillPattern
            editingRule = null
            showAddDialog = true
            onConsumePrefillPattern()
        }
    }

    val testDecision = remember(testInput, testAsSavedContact, rules, settings, tempAllowlistEntries) {
        if (testInput.isBlank()) null
        else onEvaluateTestNumber(testInput, testAsSavedContact)
    }
    val testSpamAssessment = remember(testInput, testAsSavedContact, settings, onEvaluateTestSpam) {
        if (testInput.isBlank() || onEvaluateTestSpam == null) null
        else onEvaluateTestSpam(testInput, testAsSavedContact)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Blocked numbers") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = {
                        runCatchingLogged {
                            exportFileLauncher.launch(BlockedNumbersRepository.DEFAULT_EXPORT_FILENAME)
                        }.onFailure {
                            scope.launch {
                                snackbarHostState.showSnackbar("No file manager app available on this device")
                            }
                        }
                    }) {
                        Icon(Icons.Rounded.Upload, contentDescription = "Export rules to file")
                    }
                    IconButton(onClick = {
                        runCatchingLogged {
                            importFileLauncher.launch(
                                arrayOf(
                                    "application/json",
                                    "text/plain",
                                    "application/octet-stream",
                                    "*/*",
                                )
                            )
                        }.onFailure {
                            scope.launch {
                                snackbarHostState.showSnackbar("No file manager app available on this device")
                            }
                        }
                    }) {
                        Icon(Icons.Rounded.Download, contentDescription = "Import rules from file")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            if (selectedTab == 0) {
                FloatingActionButton(
                    onClick = {
                        dialogInitialPattern = ""
                        editingRule = null
                        showAddDialog = true
                    },
                    modifier = Modifier.navigationBarsPadding(),
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = "Add blocking rule")
                }
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            SecondaryTabRow(selectedTabIndex = selectedTab) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text("Rules (${rules.size})") },
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("Blocked calls (${blockedLogs.size})") },
                )
            }

            if (selectedTab == 0) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(bottom = 76.dp),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // Role readiness chips
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            AssistChip(
                                onClick = { if (!isDefaultDialer) onRequestDefaultDialer() },
                                label = {
                                    Text(if (isDefaultDialer) "Default Phone App active" else "Set as Default Phone App")
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = if (isDefaultDialer) Icons.Rounded.CheckCircle else Icons.Rounded.Shield,
                                        contentDescription = null,
                                        tint = if (isDefaultDialer) CallAnswerGreen else MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                },
                            )
                            AssistChip(
                                onClick = { if (!isCallScreeningHeld) onRequestCallScreeningRole() },
                                label = {
                                    Text(
                                        if (isCallScreeningHeld) "Call Screening active" else "Enable Caller ID & Spam role"
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = if (isCallScreeningHeld) Icons.Rounded.CheckCircle else Icons.Rounded.Info,
                                        contentDescription = null,
                                        tint = if (isCallScreeningHeld) CallAnswerGreen else MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                },
                            )
                            val shieldActive = settings.isStrictFocusShieldActive()
                            FilterChip(
                                selected = shieldActive,
                                onClick = { onToggleStrictFocusShield?.invoke(!shieldActive) },
                                label = {
                                    Text(if (shieldActive) "Strict Focus ON" else "Strict Focus")
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.Shield,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                },
                                modifier = Modifier.testTag("blocked_focus_shield_chip"),
                            )
                            val deliveryPassActive = settings.isDeliveryPassActive()
                            FilterChip(
                                selected = deliveryPassActive,
                                onClick = { onToggleDeliveryPass?.invoke(!deliveryPassActive) },
                                label = {
                                    Text(
                                        if (deliveryPassActive) {
                                            "Delivery Pass (${settings.deliveryPassRemainingMinutes()}m)"
                                        } else {
                                            "Delivery Pass"
                                        }
                                    )
                                },
                                modifier = Modifier.testTag("blocked_delivery_pass_chip"),
                            )
                        }
                    }

                    // Feature #5: Targeted "Expecting a Call" Temporary VIP Pass Allowlist
                    if (onAddTempAllowlistPass != null) {
                        item {
                            TonalSurfaceCard(
                                shape = RoundedCornerShape(18.dp),
                                modifier = Modifier.testTag("temp_allowlist_section"),
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "Expecting a Call (VIP Pass)",
                                                style = MaterialTheme.typography.titleSmall,
                                            )
                                            Text(
                                                text = "Let a specific number or prefix (022-6123*) break through Focus Shield, Block Unknown & Silent",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        Spacer(Modifier.width(8.dp))
                                        TextButton(
                                            onClick = { showTempAllowlistDialog = true },
                                            modifier = Modifier.testTag("temp_allowlist_add_button"),
                                        ) {
                                            Text("+ Add Pass")
                                        }
                                    }
                                    if (tempAllowlistEntries.isNotEmpty()) {
                                        HorizontalDivider()
                                        tempAllowlistEntries.forEachIndexed { idx, entry ->
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .testTag("temp_allowlist_entry_$idx"),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = if (entry.label.isNotBlank()) {
                                                            "${entry.label} (${entry.rawPattern})"
                                                        } else {
                                                            entry.rawPattern
                                                        },
                                                        style = MaterialTheme.typography.bodyMedium.withTabularNumerals(),
                                                    )
                                                    val silentNote = if (entry.breakThroughSilent) " • Rings on Silent" else ""
                                                    Text(
                                                        text = "${entry.remainingLabel()}$silentNote",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.primary,
                                                    )
                                                }
                                                IconButton(
                                                    onClick = { onDeleteTempAllowlistPass?.invoke(entry.id) },
                                                    modifier = Modifier.testTag("temp_allowlist_delete_$idx"),
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.DeleteOutline,
                                                        contentDescription = "Remove VIP pass",
                                                        tint = MaterialTheme.colorScheme.error,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Google Phone style Unknown & Contact bypass toggles
                    item {
                        TonalSurfaceCard(
                            shape = RoundedCornerShape(18.dp),
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onToggleBlockUnknown(!settings.blockUnknownPrivate) },
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Unknown", style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            "Block calls from unidentified or private numbers",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Switch(
                                        checked = settings.blockUnknownPrivate,
                                        onCheckedChange = onToggleBlockUnknown,
                                    )
                                }

                                HorizontalDivider(
                                    modifier = Modifier.padding(vertical = 6.dp),
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
                                )

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            onToggleAllowContactsBypass(!settings.allowContactsBypassPatterns)
                                        },
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            "Allow saved contacts past wildcards",
                                            style = MaterialTheme.typography.titleSmall,
                                        )
                                        Text(
                                            "Saved contacts bypass * and ? rules (exact number blocks still apply)",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Switch(
                                        checked = settings.allowContactsBypassPatterns,
                                        onCheckedChange = onToggleAllowContactsBypass,
                                    )
                                }

                                HorizontalDivider(
                                    modifier = Modifier.padding(vertical = 6.dp),
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
                                )

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("blocked_repeat_caller_row")
                                        .clickable {
                                            onToggleRepeatCallerBreakthrough(!settings.allowRepeatCallerBreakthrough)
                                        },
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            "Repeat-caller breakthrough",
                                            style = MaterialTheme.typography.titleSmall,
                                        )
                                        Text(
                                            "Allow 2nd call within 3 min (exact blocks stay blocked)",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Switch(
                                        checked = settings.allowRepeatCallerBreakthrough,
                                        onCheckedChange = onToggleRepeatCallerBreakthrough,
                                        modifier = Modifier.testTag("blocked_repeat_caller_switch"),
                                    )
                                }
                            }
                        }
                    }

                    // Compact Blocking Schedule Mode card
                    item {
                        TonalSurfaceCard(
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("blocked_schedule_card"),
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "Blocking schedule: ${settings.blockingScheduleMode.displayName}",
                                        style = MaterialTheme.typography.titleSmall,
                                    )
                                    if (settings.blockingScheduleMode == BlockingScheduleMode.CUSTOM) {
                                        TextButton(
                                            onClick = { showCustomScheduleDialog = true },
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                            modifier = Modifier.testTag("blocked_schedule_custom_edit_button"),
                                        ) {
                                            Text(
                                                text = "${formatMinuteOfDay(settings.customScheduleStartMinute)}–${
                                                    formatMinuteOfDay(settings.customScheduleEndMinute)
                                                }",
                                                style = TabularLabelStyle,
                                            )
                                        }
                                    }
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    BlockingScheduleMode.entries.forEach { mode ->
                                        val chipTag = when (mode) {
                                            BlockingScheduleMode.STRICTLY_ALL -> "blocked_schedule_chip_strictly_all"
                                            BlockingScheduleMode.NIGHT_HOURS -> "blocked_schedule_chip_night_hours"
                                            BlockingScheduleMode.WORK_HOURS -> "blocked_schedule_chip_work_hours"
                                            BlockingScheduleMode.CUSTOM -> "blocked_schedule_chip_custom"
                                        }
                                        RefinedFilterChip(
                                            selected = settings.blockingScheduleMode == mode,
                                            onClick = {
                                                onSelectBlockingScheduleMode(mode)
                                                if (mode == BlockingScheduleMode.CUSTOM) {
                                                    showCustomScheduleDialog = true
                                                }
                                            },
                                            label = mode.displayName,
                                            modifier = Modifier.testTag(chipTag),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    item {
                        SectionOverlineHeader(title = "Blocked numbers & patterns")
                    }

                    if (rules.isEmpty()) {
                        item {
                            TonalSurfaceCard(
                                shape = RoundedCornerShape(18.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    Text("No blocking rules yet", style = MaterialTheme.typography.titleMedium)
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        "Tap + to block an exact number or a * / ? wildcard pattern.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    } else {
                        items(rules, key = { it.id }) { rule ->
                            TonalSurfaceCard(
                                shape = RoundedCornerShape(18.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                text = rule.rawPattern,
                                                style = MaterialTheme.typography.titleMedium.withTabularNumerals().copy(
                                                    fontFamily = FontFamily.Monospace,
                                                ),
                                            )
                                            Spacer(Modifier.width(8.dp))
                                            StatusPillBadge(
                                                text = if (rule.kind == RuleKind.WILDCARD) "WILDCARD" else "EXACT",
                                                containerColor = if (rule.kind == RuleKind.WILDCARD) {
                                                    MaterialTheme.colorScheme.primaryContainer
                                                } else {
                                                    MaterialTheme.colorScheme.surfaceContainerHigh
                                                },
                                                contentColor = if (rule.kind == RuleKind.WILDCARD) {
                                                    MaterialTheme.colorScheme.onPrimaryContainer
                                                } else {
                                                    MaterialTheme.colorScheme.onSurfaceVariant
                                                },
                                                textStyle = MaterialTheme.typography.labelSmall,
                                            )
                                        }
                                        val meta = buildString {
                                            if (rule.label.isNotBlank()) {
                                                append(rule.label)
                                                append(" • ")
                                            }
                                            append("Blocked ${rule.matchCount}×")
                                        }
                                        Text(
                                            text = meta,
                                            style = TabularLabelStyle,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        if (rule.expiresAtMillis != null) {
                                            Spacer(Modifier.height(4.dp))
                                            StatusPillBadge(
                                                text = "Expires ${PhoneDisplayFormatter.formatDateTime(rule.expiresAtMillis)}",
                                                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                                contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                                                modifier = Modifier.testTag("block_rule_expiry_badge_${rule.id}"),
                                            )
                                        }
                                    }
                                    Switch(
                                        checked = rule.enabled,
                                        onCheckedChange = { onToggleRule(rule.id, it) },
                                    )
                                    IconButton(onClick = {
                                        editingRule = rule
                                        dialogInitialPattern = rule.rawPattern
                                        showAddDialog = true
                                    }) {
                                        Icon(Icons.Rounded.Edit, contentDescription = "Edit rule")
                                    }
                                    IconButton(onClick = { onDeleteRule(rule.id) }) {
                                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete rule")
                                    }
                                }
                            }
                        }
                    }

                    // Wildcard Tester & Offline Spam Protection cards
                    item {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            // Wildcard Syntax + Interactive "Test a Number" card
                            TonalSurfaceCard(
                                shape = RoundedCornerShape(18.dp),
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = "Wildcard pattern blocking (* and ?)",
                                        style = MaterialTheme.typography.titleMedium,
                                    )
                                    Text(
                                        text = "• * matches zero or more digits (e.g., +1800*, *9999)\n• ? matches any single digit (e.g., 555????, +9198????????)",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    OutlinedTextField(
                                        value = testInput,
                                        onValueChange = { testInput = it },
                                        label = { Text("Test a phone number") },
                                        placeholder = { Text("e.g. +1 800 555 0199") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.clickable { testAsSavedContact = !testAsSavedContact },
                                    ) {
                                        Checkbox(
                                            checked = testAsSavedContact,
                                            onCheckedChange = { testAsSavedContact = it },
                                        )
                                        Text(
                                            text = "Simulate caller is in Contacts",
                                            style = MaterialTheme.typography.bodySmall,
                                        )
                                    }
                                    if (testDecision != null) {
                                        val isBlocked = testDecision is BlockDecision.Blocked
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = if (isBlocked) {
                                                MaterialTheme.colorScheme.errorContainer
                                            } else {
                                                MaterialTheme.colorScheme.secondaryContainer
                                            },
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(12.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Icon(
                                                    imageVector = if (isBlocked) Icons.Rounded.Block else Icons.Rounded.CheckCircle,
                                                    contentDescription = null,
                                                    tint = if (isBlocked) {
                                                        MaterialTheme.colorScheme.onErrorContainer
                                                    } else {
                                                        MaterialTheme.colorScheme.onSecondaryContainer
                                                    },
                                                )
                                                Spacer(Modifier.width(10.dp))
                                                Text(
                                                    text = when (testDecision) {
                                                        BlockDecision.Allowed -> "ALLOWED — this call would ring normally"
                                                        is BlockDecision.Blocked -> {
                                                            val ruleInfo = testDecision.matchedRule?.rawPattern?.let { " ($it)" } ?: ""
                                                            "BLOCKED — ${testDecision.reason.name.lowercase().replace('_', ' ')}$ruleInfo"
                                                        }
                                                    },
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.Medium,
                                                )
                                            }
                                        }
                                    }
                                    if (testSpamAssessment?.isSpam == true) {
                                        val highRisk = testSpamAssessment.verdict == SpamVerdict.HIGH_CONFIDENCE_SPAM ||
                                            testSpamAssessment.verdict == SpamVerdict.USER_REPORTED_SPAM
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = if (highRisk) {
                                                MaterialTheme.colorScheme.errorContainer
                                            } else {
                                                MaterialTheme.colorScheme.tertiaryContainer
                                            },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("blocked_test_spam_banner"),
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(12.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.WarningAmber,
                                                    contentDescription = null,
                                                    tint = if (highRisk) {
                                                        MaterialTheme.colorScheme.onErrorContainer
                                                    } else {
                                                        MaterialTheme.colorScheme.onTertiaryContainer
                                                    },
                                                )
                                                Spacer(Modifier.width(10.dp))
                                                Column {
                                                    Text(
                                                        text = "SPAM: ${testSpamAssessment.verdict.name.lowercase().replace('_', ' ')}",
                                                        style = MaterialTheme.typography.labelLarge,
                                                        fontWeight = FontWeight.SemiBold,
                                                    )
                                                    testSpamAssessment.primaryReason?.let { reason ->
                                                        Text(
                                                            text = reason,
                                                            style = MaterialTheme.typography.bodySmall,
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            // Offline Spam Protection & Recents Visibility card
                            TonalSurfaceCard(
                                shape = RoundedCornerShape(18.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("blocked_spam_protection_card"),
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = "Spam protection: ${settings.spamProtectionMode.displayName}",
                                        style = MaterialTheme.typography.titleSmall,
                                    )
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        SpamProtectionMode.entries.forEach { mode ->
                                            val chipTag = when (mode) {
                                                SpamProtectionMode.WARN_ONLY -> "blocked_spam_mode_chip_warn_only"
                                                SpamProtectionMode.SILENCE_SPAM_RINGER -> "blocked_spam_mode_chip_silence_spam_ringer"
                                                SpamProtectionMode.AUTO_REJECT_SPAM -> "blocked_spam_mode_chip_auto_reject_spam"
                                            }
                                            RefinedFilterChip(
                                                selected = settings.spamProtectionMode == mode,
                                                onClick = { onSelectSpamProtectionMode(mode) },
                                                label = mode.displayName,
                                                modifier = Modifier.testTag(chipTag),
                                            )
                                        }
                                    }
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                onToggleStrictTelemarketerScreening(!settings.strictTelemarketerScreening)
                                            },
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                "Strict 140/1600 telemarketer screening",
                                                style = MaterialTheme.typography.bodyMedium,
                                            )
                                            Text(
                                                "Elevate TRAI 140* / 1600* headers to high-confidence spam",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        Switch(
                                            checked = settings.strictTelemarketerScreening,
                                            onCheckedChange = onToggleStrictTelemarketerScreening,
                                            modifier = Modifier.testTag("blocked_strict_telemarketer_switch"),
                                        )
                                    }
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                onToggleHideBlockedAndSpamInAll(!settings.hideBlockedAndSpamInAllRecents)
                                            },
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                "Hide blocked & spam calls in All",
                                                style = MaterialTheme.typography.bodyMedium,
                                            )
                                            Text(
                                                "Keep Recents All tab clean while Spam & Blocked tabs stay intact",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        Switch(
                                            checked = settings.hideBlockedAndSpamInAllRecents,
                                            onCheckedChange = onToggleHideBlockedAndSpamInAll,
                                            modifier = Modifier.testTag("blocked_hide_blocked_spam_all_switch"),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                // Blocked Call History tab
                Column(modifier = Modifier.fillMaxSize()) {
                    if (blockedLogs.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            TextButton(onClick = onClearBlockedHistory) {
                                Text("Clear blocked history")
                            }
                        }
                    }
                    if (blockedLogs.isEmpty()) {
                        EmptyStatePlaceholder(
                            icon = Icons.Rounded.Block,
                            title = "No blocked calls recorded",
                            subtitle = "Calls blocked by your exact, wildcard, or unknown-caller rules appear here.",
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(blockedLogs, key = { it.id }) { log ->
                                TonalSurfaceCard(
                                    shape = RoundedCornerShape(18.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Block,
                                            contentDescription = null,
                                            tint = callBlockedColor(),
                                        )
                                        Spacer(Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = log.rawNumber,
                                                style = MaterialTheme.typography.titleMedium.withTabularNumerals(),
                                            )
                                            val reasonStr = when (log.reason) {
                                                BlockReason.WILDCARD_PATTERN ->
                                                    "Matched pattern ${log.matchedPattern.orEmpty()}"
                                                BlockReason.EXACT_RULE -> "Exact blocked number"
                                                BlockReason.UNKNOWN_OR_PRIVATE -> "Unknown / private caller"
                                                BlockReason.SUSPECTED_SPAM -> "Suspected spam"
                                            }
                                            Text(
                                                text = "$reasonStr • ${PhoneDisplayFormatter.formatDateTime(log.timestampMillis)}",
                                                style = TabularLabelStyle,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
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
    }

    if (showAddDialog) {
        AddOrEditBlockRuleDialog(
            existingRule = editingRule,
            initialPattern = dialogInitialPattern,
            onDismiss = {
                showAddDialog = false
                editingRule = null
            },
            onSave = { pattern, label, expiresAtMillis ->
                val result = if (editingRule != null) {
                    if (onUpdateRuleWithExpiry != null) {
                        onUpdateRuleWithExpiry(editingRule!!.id, pattern, label, editingRule!!.enabled, expiresAtMillis)
                    } else {
                        onUpdateRule(editingRule!!.id, pattern, label, editingRule!!.enabled)
                    }
                } else {
                    if (onAddRuleWithExpiry != null) {
                        onAddRuleWithExpiry(pattern, label, expiresAtMillis)
                    } else {
                        onAddRule(pattern, label)
                    }
                }
                when (result) {
                    is AddRuleResult.Success -> {
                        showAddDialog = false
                        editingRule = null
                        if (result.warningMessage != null) {
                            scope.launch { snackbarHostState.showSnackbar(result.warningMessage) }
                        }
                        null
                    }
                    is AddRuleResult.Duplicate -> "Rule already exists (${result.existingRule.rawPattern})"
                    is AddRuleResult.ValidationError -> result.message
                }
            },
        )
    }

    if (showCustomScheduleDialog) {
        var startMinute by remember(settings.customScheduleStartMinute) {
            mutableIntStateOf(settings.customScheduleStartMinute)
        }
        var endMinute by remember(settings.customScheduleEndMinute) {
            mutableIntStateOf(settings.customScheduleEndMinute)
        }
        AlertDialog(
            onDismissRequest = { showCustomScheduleDialog = false },
            shape = MaterialTheme.shapes.large,
            title = { Text("Custom blocking window") },
            text = {
                Column(
                    modifier = Modifier.testTag("schedule_custom_window_dialog"),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Start time", style = MaterialTheme.typography.bodyLarge)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(
                                onClick = { startMinute = (startMinute - 60 + 1440) % 1440 },
                                modifier = Modifier.testTag("schedule_custom_start_minus"),
                            ) { Text("-1h") }
                            Text(
                                text = formatMinuteOfDay(startMinute),
                                style = MaterialTheme.typography.titleMedium.withTabularNumerals(),
                                modifier = Modifier.testTag("schedule_custom_start_text"),
                            )
                            TextButton(
                                onClick = { startMinute = (startMinute + 60) % 1440 },
                                modifier = Modifier.testTag("schedule_custom_start_plus"),
                            ) { Text("+1h") }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("End time", style = MaterialTheme.typography.bodyLarge)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(
                                onClick = { endMinute = (endMinute - 60 + 1440) % 1440 },
                                modifier = Modifier.testTag("schedule_custom_end_minus"),
                            ) { Text("-1h") }
                            Text(
                                text = formatMinuteOfDay(endMinute),
                                style = MaterialTheme.typography.titleMedium.withTabularNumerals(),
                                modifier = Modifier.testTag("schedule_custom_end_text"),
                            )
                            TextButton(
                                onClick = { endMinute = (endMinute + 60) % 1440 },
                                modifier = Modifier.testTag("schedule_custom_end_plus"),
                            ) { Text("+1h") }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onSetCustomScheduleWindow(startMinute, endMinute)
                        showCustomScheduleDialog = false
                    },
                    modifier = Modifier.testTag("schedule_custom_save_button"),
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCustomScheduleDialog = false }) {
                    Text("Cancel")
                }
            },
        )
    }

    if (showTempAllowlistDialog && onAddTempAllowlistPass != null) {
        TempAllowlistDialog(
            onDismiss = { showTempAllowlistDialog = false },
            onConfirm = { rawPattern, label, duration, breakThroughSilent ->
                when (val result = onAddTempAllowlistPass(rawPattern, label, duration, breakThroughSilent)) {
                    is AddTempAllowlistResult.Success -> {
                        showTempAllowlistDialog = false
                        scope.launch {
                            snackbarHostState.showSnackbar("VIP Pass active for ${result.entry.rawPattern} (${duration.displayName})")
                        }
                    }
                    is AddTempAllowlistResult.ValidationError -> {
                        scope.launch {
                            snackbarHostState.showSnackbar(result.message)
                        }
                    }
                }
            },
        )
    }
}

private fun formatMinuteOfDay(minuteOfDay: Int): String {
    val norm = ((minuteOfDay % 1440) + 1440) % 1440
    val h = norm / 60
    val m = norm % 60
    return String.format(java.util.Locale.US, "%02d:%02d", h, m)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddOrEditBlockRuleDialog(
    existingRule: BlockRule?,
    initialPattern: String,
    onDismiss: () -> Unit,
    onSave: (pattern: String, label: String, expiresAtMillis: Long?) -> String?,
) {
    var pattern by remember(existingRule, initialPattern) { mutableStateOf(existingRule?.rawPattern ?: initialPattern) }
    var label by remember(existingRule, initialPattern) { mutableStateOf(existingRule?.label ?: "") }
    var selectedTtlHours by remember(existingRule) {
        mutableStateOf<Int?>(
            existingRule?.expiresAtMillis?.let { exp ->
                val remainingHours = ((exp - System.currentTimeMillis()) / 3_600_000L).coerceAtLeast(1L)
                when {
                    remainingHours <= 2 -> 1
                    remainingHours <= 36 -> 24
                    else -> 168
                }
            }
        )
    }
    var submitError by remember { mutableStateOf<String?>(null) }

    val validation = remember(pattern) {
        if (pattern.isBlank()) null else WildcardPhoneMatcher.validateAndNormalizePattern(pattern)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.large,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        title = { Text(if (existingRule == null) "Block a number or pattern" else "Edit blocking rule") },
        text = {
            Column(
                modifier = Modifier
                    .imePadding()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = pattern,
                    onValueChange = {
                        pattern = it
                        submitError = null
                    },
                    label = { Text("Number or * / ? pattern") },
                    placeholder = { Text("e.g. 1800* or 555????") },
                    singleLine = true,
                    isError = submitError != null || validation is PatternValidationResult.Invalid,
                    modifier = Modifier.fillMaxWidth(),
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf("+1800*", "1800*", "*9999", "555????").forEach { preset ->
                        AssistChip(
                            onClick = {
                                pattern = preset
                                submitError = null
                            },
                            label = { Text(preset, fontFamily = FontFamily.Monospace) },
                        )
                    }
                }

                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text("Label (optional, e.g. Telemarketers)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                Text(
                    text = "Rule duration",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf(
                        null to ("Permanent" to "block_rule_ttl_permanent"),
                        1 to ("1 hour" to "block_rule_ttl_1h"),
                        24 to ("24 hours" to "block_rule_ttl_24h"),
                        168 to ("7 days" to "block_rule_ttl_7d"),
                    ).forEach { (hours, meta) ->
                        FilterChip(
                            selected = selectedTtlHours == hours,
                            onClick = { selectedTtlHours = hours },
                            label = { Text(meta.first) },
                            modifier = Modifier.testTag(meta.second),
                        )
                    }
                }

                val errorText = submitError ?: (validation as? PatternValidationResult.Invalid)?.errorMessage
                if (errorText != null) {
                    Text(
                        text = errorText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                } else if (validation is PatternValidationResult.Valid && validation.warningMessage != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = validation.warningMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                } else if (validation is PatternValidationResult.Valid && validation.kind == RuleKind.WILDCARD) {
                    Text(
                        text = "Compiled wildcard: ${WildcardPhoneMatcher.toAnchoredRegexString(validation.normalizedPattern)}",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val expiresAt = selectedTtlHours?.let { hours ->
                        System.currentTimeMillis() + hours * 3_600_000L
                    }
                    val err = onSave(pattern, label, expiresAt)
                    if (err != null) submitError = err
                },
                enabled = validation is PatternValidationResult.Valid,
            ) {
                Text("Block")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}
