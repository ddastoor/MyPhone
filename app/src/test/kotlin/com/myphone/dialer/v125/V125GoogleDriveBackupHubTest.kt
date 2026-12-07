package com.myphone.dialer.v125

import android.content.Context
import android.content.pm.ApplicationInfo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.myphone.dialer.data.BlockedNumbersRepository
import com.myphone.dialer.data.CallNotesRepository
import com.myphone.dialer.data.CallbackRemindersRepository
import com.myphone.dialer.data.ContactCallPrefsRepository
import com.myphone.dialer.data.ContactTagsRepository
import com.myphone.dialer.data.ContactUpiRepository
import com.myphone.dialer.data.ContactsRepository
import com.myphone.dialer.data.FlashOnRingMode
import com.myphone.dialer.data.IvrShortcutsRepository
import com.myphone.dialer.data.MyPhoneVaultPayload
import com.myphone.dialer.data.PaymentLedgerRepository
import com.myphone.dialer.data.PreferredSimRepository
import com.myphone.dialer.data.QuickSnippetsRepository
import com.myphone.dialer.data.SettingsRepository
import com.myphone.dialer.data.SpamReputationRepository
import com.myphone.dialer.data.SpeedDialRepository
import com.myphone.dialer.data.StarredCallsRepository
import com.myphone.dialer.data.StayInTouchRepository
import com.myphone.dialer.data.TalkingPointsRepository
import com.myphone.dialer.data.ThemeMode
import com.myphone.dialer.data.VaultAppSettingsDto
import com.myphone.dialer.data.VaultBackupRepository
import com.myphone.dialer.data.VaultBlockRuleDto
import com.myphone.dialer.data.VaultPreferredSimDto
import com.myphone.dialer.data.VipUrgentRingMode
import com.myphone.dialer.data.db.AppDatabaseHelper
import com.myphone.dialer.domain.export.VaultBackupCategory
import com.myphone.dialer.domain.export.VaultBackupNudgeStatus
import com.myphone.dialer.domain.export.VaultBackupPreview
import com.myphone.dialer.domain.export.VaultDeviceCapabilities
import com.myphone.dialer.domain.export.VaultInventorySnapshot
import com.myphone.dialer.ui.components.GoogleDriveBackupHubDialog
import com.myphone.dialer.ui.components.VaultRestorePreviewDialog
import com.myphone.dialer.ui.theme.MyPhoneTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h914dp-xxhdpi")
class V125GoogleDriveBackupHubTest {

    @get:Rule
    val composeRule = createComposeRule()

    private data class RepoBundle(
        val db: AppDatabaseHelper,
        val settings: SettingsRepository,
        val blocked: BlockedNumbersRepository,
        val notes: CallNotesRepository,
        val tags: ContactTagsRepository,
        val ledger: PaymentLedgerRepository,
        val sims: PreferredSimRepository,
        val vault: VaultBackupRepository,
    )

    private fun createBundle(context: Context, suffix: String): RepoBundle {
        val db = AppDatabaseHelper(context, "v125_${suffix}_${System.nanoTime()}.db")
        val settings = SettingsRepository(context)
        val blocked = BlockedNumbersRepository(context, db, settings)
        val notes = CallNotesRepository(db)
        val tags = ContactTagsRepository(db)
        val ledger = PaymentLedgerRepository(db)
        val sims = PreferredSimRepository(db)
        val vault = VaultBackupRepository(
            settingsRepository = settings,
            blockedNumbersRepository = blocked,
            ivrShortcutsRepository = IvrShortcutsRepository(db),
            callNotesRepository = notes,
            speedDialRepository = SpeedDialRepository(db),
            preferredSimRepository = sims,
            spamReputationRepository = SpamReputationRepository(db, settings),
            stayInTouchRepository = StayInTouchRepository(db),
            callbackRemindersRepository = CallbackRemindersRepository(db),
            contactsRepository = ContactsRepository(context, db),
            contactUpiRepository = ContactUpiRepository(db),
            contactTagsRepository = tags,
            starredCallsRepository = StarredCallsRepository(db),
            paymentLedgerRepository = ledger,
            quickSnippetsRepository = QuickSnippetsRepository(db),
            talkingPointsRepository = TalkingPointsRepository(db),
            contactCallPrefsRepository = ContactCallPrefsRepository(db),
            dbHelper = db,
        )
        return RepoBundle(db, settings, blocked, notes, tags, ledger, sims, vault)
    }

    @Test
    fun selectiveCategoryExportAndInspectPreview_includesOnlySelectedCategories() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val src = createBundle(context, "src")
        val dst = createBundle(context, "dst")
        try {
            src.blocked.addRule("+91140*", "Telemarketer")
            src.tags.addTag("+919820011111", ContactTagsRepository.VIP_TAG, "IN")
            src.notes.saveInCallNote(sessionKey = "s1", rawNumber = "+919820011111", noteText = "Call back about invoice", callTimestampMillis = 1_000L)
            src.ledger.addPayment("+919820011111", "Plumber", "450", "Pipe fix", "GPay", "₹", "IN")

            val inventory = src.vault.readLocalInventory()
            assertEquals(1, inventory.countFor(VaultBackupCategory.BLOCKING_AND_SPAM))
            assertEquals(1, inventory.countFor(VaultBackupCategory.CONTACTS_AND_ORGANIZATION))
            assertEquals(1, inventory.countFor(VaultBackupCategory.CALL_MEMORY_AND_REMINDERS))
            assertEquals(1, inventory.countFor(VaultBackupCategory.PRODUCTIVITY_AND_PAYMENTS))

            val selected = setOf(
                VaultBackupCategory.BLOCKING_AND_SPAM,
                VaultBackupCategory.CONTACTS_AND_ORGANIZATION,
            )
            val encrypted = src.vault.exportEncryptedVaultJson(
                passphrase = "drive-vault-2026",
                selectedCategories = selected,
            ).getOrThrow()

            // Inspect preview on destination without mutating dst
            val preview = dst.vault.inspectVaultJson(encrypted, passphrase = "drive-vault-2026").getOrThrow()
            assertTrue(preview.wasEncrypted)
            assertEquals(selected, preview.availableCategories)
            assertEquals(1, preview.countsByCategory[VaultBackupCategory.BLOCKING_AND_SPAM])
            assertEquals(1, preview.countsByCategory[VaultBackupCategory.CONTACTS_AND_ORGANIZATION])
            assertEquals(0, preview.countsByCategory[VaultBackupCategory.CALL_MEMORY_AND_REMINDERS])
            assertEquals(0, preview.countsByCategory[VaultBackupCategory.PRODUCTIVITY_AND_PAYMENTS])
            assertEquals(0, dst.blocked.getRulesSnapshot().size)

            val summary = dst.vault.applyVaultPreview(preview, selectedCategories = selected, replaceExisting = false).getOrThrow()
            assertEquals(1, summary.blockRulesRestored)
            assertEquals(1, summary.contactTagsRestored)
            assertEquals(0, summary.callNotesRestored)
            assertEquals(0, summary.paymentLedgerRestored)
            assertFalse(summary.settingsRestored)
            assertEquals(1, dst.blocked.getRulesSnapshot().size)
            assertEquals(0, dst.notes.getNotesSnapshot().size)
            assertEquals(0, dst.ledger.readAll().size)
        } finally {
            src.db.close()
            dst.db.close()
        }
    }

    @Test
    fun applyPreview_mergePreservesExistingWhileReplaceClearsOnlySelectedCategory() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val src = createBundle(context, "merge_src")
        val dst = createBundle(context, "merge_dst")
        try {
            src.blocked.addRule("+91140*", "Backup Rule")
            val json = src.vault.exportVaultJson(selectedCategories = setOf(VaultBackupCategory.BLOCKING_AND_SPAM))
            val preview = dst.vault.inspectVaultJson(json).getOrThrow()

            // Pre-existing data in destination: 1 block rule + 1 call note
            dst.blocked.addRule("+911600*", "Existing Local Rule")
            dst.notes.saveInCallNote(sessionKey = "s2", rawNumber = "+919820022222", noteText = "Keep my note", callTimestampMillis = 2_000L)

            // 1. Merge mode keeps Existing Local Rule + adds Backup Rule
            dst.vault.applyVaultPreview(
                preview = preview,
                selectedCategories = setOf(VaultBackupCategory.BLOCKING_AND_SPAM),
                replaceExisting = false,
            ).getOrThrow()
            assertEquals(2, dst.blocked.getRulesSnapshot().size)
            assertEquals(1, dst.notes.getNotesSnapshot().size)

            // 2. Replace mode on BLOCKING_AND_SPAM clears old rules and restores only Backup Rule, keeping Call Notes untouched!
            dst.vault.applyVaultPreview(
                preview = preview,
                selectedCategories = setOf(VaultBackupCategory.BLOCKING_AND_SPAM),
                replaceExisting = true,
            ).getOrThrow()
            val rulesAfterReplace = dst.blocked.getRulesSnapshot()
            assertEquals(1, rulesAfterReplace.size)
            assertEquals("+91140*", rulesAfterReplace.single().rawPattern)
            assertEquals(1, dst.notes.getNotesSnapshot().size)
            assertEquals("Keep my note", dst.notes.getNotesSnapshot().single().noteText)
        } finally {
            src.db.close()
            dst.db.close()
        }
    }

    @Test
    fun restoreGracefullyAdaptsCrossDeviceCapabilities_withoutLockoutOrCrash() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dst = createBundle(context, "cap_dst")
        try {
            val payload = MyPhoneVaultPayload(
                version = VaultBackupRepository.CURRENT_VAULT_VERSION,
                exportedAtMillis = 1_800_000_000_000L,
                settings = VaultAppSettingsDto(
                    biometricLockPaymentLedger = true,
                    biometricLockVoiceMemos = true,
                    biometricLockCallInsights = true,
                    biometricLockVaultBackup = true,
                    flashOnRingMode = FlashOnRingMode.ALL_CALLS.name,
                    vipUrgentRingMode = VipUrgentRingMode.SECOND_CALL_WITHIN_2M.name,
                    workSimQuietManualEnabled = true,
                ),
                blockRules = listOf(VaultBlockRuleDto(rawPattern = "+1800*", label = "Toll free")),
                preferredSims = listOf(
                    VaultPreferredSimDto(
                        phoneKey = "+919820011223",
                        phoneNumber = "+919820011223",
                        accountId = "old-phone-sim-2",
                        componentName = "com.android.phone/.Telephony",
                        simLabel = "Airtel",
                    ),
                ),
            )
            val constrainedDevice = VaultDeviceCapabilities(
                hasDeviceLockOrBiometric = false,
                hasCameraFlash = false,
                hasDualSim = false,
                hasVipSupport = false,
            )
            val preview = VaultBackupPreview(
                version = payload.version,
                exportedAtMillis = payload.exportedAtMillis,
                wasEncrypted = true,
                payload = payload,
                countsByCategory = mapOf(
                    VaultBackupCategory.BLOCKING_AND_SPAM to 1,
                    VaultBackupCategory.CONTACTS_AND_ORGANIZATION to 1,
                    VaultBackupCategory.APP_SETTINGS to 1,
                ),
                availableCategories = setOf(
                    VaultBackupCategory.BLOCKING_AND_SPAM,
                    VaultBackupCategory.CONTACTS_AND_ORGANIZATION,
                    VaultBackupCategory.APP_SETTINGS,
                ),
                totalRecords = 2,
            )

            val summary = dst.vault.applyVaultPreview(
                preview = preview,
                selectedCategories = preview.availableCategories,
                replaceExisting = false,
                deviceCapabilities = constrainedDevice,
            ).getOrThrow()

            assertTrue(summary.settingsRestored)
            assertEquals(1, summary.blockRulesRestored)
            assertEquals(1, summary.preferredSimsRestored)
            assertTrue(summary.skippedCategories.isEmpty())
            assertTrue(summary.capabilityNotes.any { it.contains("PIN/biometric", ignoreCase = true) })
            assertTrue(summary.capabilityNotes.any { it.contains("camera flash", ignoreCase = true) })
            assertTrue(summary.capabilityNotes.any { it.contains("VIP", ignoreCase = true) })
            assertTrue(summary.capabilityNotes.any { it.contains("Single-SIM", ignoreCase = true) })

            val restoredSettings = runBlocking { dst.settings.readSnapshotBlocking() }
            assertFalse(restoredSettings.biometricLockPaymentLedger)
            assertFalse(restoredSettings.biometricLockVaultBackup)
            assertEquals(FlashOnRingMode.OFF, restoredSettings.flashOnRingMode)
            assertEquals(VipUrgentRingMode.OFF, restoredSettings.vipUrgentRingMode)
        } finally {
            dst.db.close()
        }
    }

    @Test
    fun readLocalInventoryAndExport_handleMissingOptionalCapabilitiesGracefully() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = AppDatabaseHelper(context, "v125_minimal_${System.nanoTime()}.db")
        val settings = SettingsRepository(context)
        try {
            // Simulate a phone/build without optional repositories (VIP tags, UPI, ledger, snippets, talking points, call prefs)
            val minimalVault = VaultBackupRepository(
                settingsRepository = settings,
                blockedNumbersRepository = BlockedNumbersRepository(context, db, settings),
                ivrShortcutsRepository = IvrShortcutsRepository(db),
                callNotesRepository = CallNotesRepository(db),
                speedDialRepository = SpeedDialRepository(db),
                preferredSimRepository = PreferredSimRepository(db),
                spamReputationRepository = SpamReputationRepository(db, settings),
                stayInTouchRepository = StayInTouchRepository(db),
                callbackRemindersRepository = CallbackRemindersRepository(db),
                contactsRepository = ContactsRepository(context, db),
                contactUpiRepository = null,
                contactTagsRepository = null,
                starredCallsRepository = null,
                paymentLedgerRepository = null,
                quickSnippetsRepository = null,
                talkingPointsRepository = null,
                contactCallPrefsRepository = null,
                dbHelper = db,
            )

            val inv = minimalVault.readLocalInventory()
            assertEquals(0, inv.totalDataItems)
            assertTrue(inv.unavailableCategories.isEmpty())

            val exported = minimalVault.exportVaultJson()
            val preview = minimalVault.inspectVaultJson(exported).getOrThrow()
            val importSummary = minimalVault.applyVaultPreview(preview).getOrThrow()
            assertTrue(importSummary.skippedCategories.isEmpty())
        } finally {
            db.close()
        }
    }

    @Test
    fun googleDriveBackupHubDialog_validatesPassphraseTogglesCategoriesAndTriggersCallbacks() {
        var driveCategories: Set<VaultBackupCategory>? = null
        var drivePassphrase: String? = "unset"
        var restoreClicked = false

        val inv = VaultInventorySnapshot(
            countsByCategory = mapOf(
                VaultBackupCategory.BLOCKING_AND_SPAM to 4,
                VaultBackupCategory.CONTACTS_AND_ORGANIZATION to 3,
                VaultBackupCategory.CALL_MEMORY_AND_REMINDERS to 2,
                VaultBackupCategory.PRODUCTIVITY_AND_PAYMENTS to 1,
                VaultBackupCategory.APP_SETTINGS to 1,
            ),
        )

        composeRule.setContent {
            MyPhoneTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                GoogleDriveBackupHubDialog(
                    inventory = inv,
                    backupStatus = VaultBackupNudgeStatus(
                        shouldNudge = false,
                        daysSinceLastBackup = 3,
                        statusLabel = "Last backup: 3 days ago",
                    ),
                    onBackUpToGoogleDrive = { cats, pass ->
                        driveCategories = cats
                        drivePassphrase = pass
                    },
                    onSaveViaSaf = { _, _ -> },
                    onRestoreFromDriveOrFiles = { restoreClicked = true },
                    onDismiss = {},
                )
            }
        }

        composeRule.onNodeWithTag("google_drive_backup_hub_dialog").assertIsDisplayed()
        composeRule.onNodeWithText("4 items").assertIsDisplayed()
        // Encrypted by default -> backup button disabled until matching passphrase entered
        composeRule.onNodeWithTag("drive_hub_backup_to_drive_button").performScrollTo().assertIsNotEnabled()

        // Uncheck Productivity & Payments
        composeRule.onNodeWithTag("backup_category_checkbox_PRODUCTIVITY_AND_PAYMENTS").performScrollTo().performClick()

        // Enter matching passphrase -> enables button and invokes Drive callback with 4 categories
        composeRule.onNodeWithTag("drive_hub_passphrase_input").performScrollTo().performTextInput("MyVault2026")
        composeRule.onNodeWithTag("drive_hub_confirm_input").performScrollTo().performTextInput("MyVault2026")
        composeRule.onNodeWithTag("drive_hub_backup_to_drive_button").performScrollTo().assertIsEnabled().performClick()

        assertEquals("MyVault2026", drivePassphrase)
        assertFalse(VaultBackupCategory.PRODUCTIVITY_AND_PAYMENTS in driveCategories.orEmpty())
        assertTrue(VaultBackupCategory.BLOCKING_AND_SPAM in driveCategories.orEmpty())

        // Restore button works cleanly
        composeRule.onNodeWithTag("drive_hub_restore_button").performScrollTo().performClick()
        assertTrue(restoreClicked)
    }

    @Test
    fun vaultRestorePreviewDialog_showsCapabilityHintsAndSwitchesMergeVsReplace() {
        var confirmedCategories: Set<VaultBackupCategory>? = null
        var confirmedReplace: Boolean? = null

        val preview = VaultBackupPreview(
            version = VaultBackupRepository.CURRENT_VAULT_VERSION,
            exportedAtMillis = 1_800_000_000_000L,
            wasEncrypted = true,
            payload = MyPhoneVaultPayload(
                version = VaultBackupRepository.CURRENT_VAULT_VERSION,
                exportedAtMillis = 1_800_000_000_000L,
            ),
            countsByCategory = mapOf(
                VaultBackupCategory.BLOCKING_AND_SPAM to 7,
                VaultBackupCategory.CONTACTS_AND_ORGANIZATION to 2,
                VaultBackupCategory.CALL_MEMORY_AND_REMINDERS to 0,
                VaultBackupCategory.PRODUCTIVITY_AND_PAYMENTS to 0,
                VaultBackupCategory.APP_SETTINGS to 1,
            ),
            availableCategories = setOf(
                VaultBackupCategory.BLOCKING_AND_SPAM,
                VaultBackupCategory.CONTACTS_AND_ORGANIZATION,
                VaultBackupCategory.APP_SETTINGS,
            ),
            totalRecords = 9,
            capabilityHints = listOf("Single-SIM device detected — preferred SIM mappings will fall back safely."),
        )

        composeRule.setContent {
            MyPhoneTheme(themeMode = ThemeMode.DARK, dynamicColor = false) {
                VaultRestorePreviewDialog(
                    preview = preview,
                    onConfirmRestore = { cats, replace ->
                        confirmedCategories = cats
                        confirmedReplace = replace
                    },
                    onDismiss = {},
                )
            }
        }

        composeRule.onNodeWithTag("vault_restore_preview_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("restore_preview_capability_notes").assertIsDisplayed()
        composeRule.onNodeWithText("7 items").assertIsDisplayed()
        composeRule.onNodeWithTag("restore_mode_replace_chip").performScrollTo().performClick()
        composeRule.onNodeWithTag("restore_preview_confirm_button").assertIsEnabled().performClick()

        assertEquals(true, confirmedReplace)
        assertTrue(VaultBackupCategory.BLOCKING_AND_SPAM in confirmedCategories.orEmpty())
        assertTrue(VaultBackupCategory.APP_SETTINGS in confirmedCategories.orEmpty())
    }

    @Test
    fun androidManifest_configuresAutoBackupWithZeroInternetPermission() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appInfo = context.applicationInfo
        assertTrue(
            "allowBackup flag must be enabled for Android OS Google Drive Auto Backup",
            (appInfo.flags and ApplicationInfo.FLAG_ALLOW_BACKUP) != 0,
        )
        val pkgInfo = context.packageManager.getPackageInfo(
            context.packageName,
            android.content.pm.PackageManager.GET_PERMISSIONS,
        )
        val permissions = pkgInfo.requestedPermissions?.toList().orEmpty()
        assertFalse(
            "MyPhone must remain 100% offline with zero INTERNET permission",
            permissions.contains(android.Manifest.permission.INTERNET),
        )
    }
}
