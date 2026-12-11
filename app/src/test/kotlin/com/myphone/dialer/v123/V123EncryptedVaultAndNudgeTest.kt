package com.myphone.dialer.v123

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.myphone.dialer.data.AppSettings
import com.myphone.dialer.data.BlockedNumbersRepository
import com.myphone.dialer.data.CallNotesRepository
import com.myphone.dialer.data.CallbackRemindersRepository
import com.myphone.dialer.data.ContactCallPrefsRepository
import com.myphone.dialer.data.ContactTagsRepository
import com.myphone.dialer.data.ContactUpiRepository
import com.myphone.dialer.data.ContactsRepository
import com.myphone.dialer.data.IvrShortcutsRepository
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
import com.myphone.dialer.data.VaultBackupRepository
import com.myphone.dialer.data.VaultCryptoCodec
import com.myphone.dialer.data.VaultPassphraseRequiredException
import com.myphone.dialer.data.db.AppDatabaseHelper
import com.myphone.dialer.domain.export.VaultBackupNudgeEvaluator
import com.myphone.dialer.ui.components.VaultPassphraseExportDialog
import com.myphone.dialer.ui.components.VaultPassphraseUnlockDialog
import com.myphone.dialer.ui.settings.SettingsScreen
import com.myphone.dialer.ui.theme.MyPhoneTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h914dp-xxhdpi")
class V123EncryptedVaultAndNudgeTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun vaultCryptoCodec_encryptsAndDecryptsRoundTrip_withNonDeterministicSaltAndIv() {
        val sampleJson = """{"version":1,"note":"Paid ₹1,250 to Plumber Rajesh — नमस्ते"}"""
        val enc1 = VaultCryptoCodec.encrypt(sampleJson, "my-secret-pass", iterations = 15_000).getOrThrow()
        val enc2 = VaultCryptoCodec.encrypt(sampleJson, "my-secret-pass", iterations = 15_000).getOrThrow()

        assertTrue(VaultCryptoCodec.isEncryptedEnvelope(enc1))
        assertFalse("Ciphertext must not leak plaintext", enc1.contains("Plumber Rajesh"))
        assertNotEquals("Random salt & IV must make every encryption unique", enc1, enc2)

        assertEquals(sampleJson, VaultCryptoCodec.decrypt(enc1, "my-secret-pass").getOrThrow())
        assertEquals(sampleJson, VaultCryptoCodec.decrypt(enc2, "my-secret-pass").getOrThrow())
    }

    @Test
    fun vaultCryptoCodec_rejectsWrongPassphraseAndTamperedCiphertextViaGcmAuthTag() {
        val sampleJson = """{"version":1,"secret":"27AABCU9603R1ZM"}"""
        val encrypted = VaultCryptoCodec.encrypt(sampleJson, "correct-horse", iterations = 15_000).getOrThrow()

        val wrongPass = VaultCryptoCodec.decrypt(encrypted, "wrong-horse")
        assertTrue(wrongPass.isFailure)
        assertTrue(wrongPass.exceptionOrNull()?.message.orEmpty().contains("Wrong passphrase", ignoreCase = true))

        // Tamper 1 character inside the Base64 ciphertext payload -> GCM tag verification MUST fail!
        val cipherIdx = encrypted.indexOf("\"ciphertext\"")
        val valueStart = encrypted.indexOf(':', cipherIdx) + 3
        val flippedChar = if (encrypted[valueStart] == 'A') 'B' else 'A'
        val tampered = encrypted.substring(0, valueStart) + flippedChar + encrypted.substring(valueStart + 1)
        val tamperedResult = VaultCryptoCodec.decrypt(tampered, "correct-horse")
        assertTrue("Tampered ciphertext must fail GCM authentication", tamperedResult.isFailure)
    }

    @Test
    fun vaultCryptoCodec_rejectsShortPassphraseAndExcessiveKdfIterationsDoS() {
        assertTrue(VaultCryptoCodec.encrypt("{}", "12345").isFailure)

        val dosEnvelope = """
            {
              "format": "myphone-vault-encrypted",
              "version": 1,
              "kdf": "PBKDF2WithHmacSHA256",
              "iterations": 999999999,
              "salt": "AAAAAAAAAAAAAAAAAAAAAA==",
              "iv": "AAAAAAAAAAAAAAAA",
              "ciphertext": "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="
            }
        """.trimIndent()
        val startMs = System.currentTimeMillis()
        val res = VaultCryptoCodec.decrypt(dosEnvelope, "any-passphrase")
        val elapsedMs = System.currentTimeMillis() - startMs
        assertTrue(res.isFailure)
        assertTrue("Excessive KDF iterations must be rejected immediately (took ${elapsedMs}ms)", elapsedMs < 3_000L)
    }

    @Test
    fun vaultBackupRepository_roundTripsEncryptedMyphoneFileAndLegacyPlainJson_andStampsTimestamp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        fun createVault(db: AppDatabaseHelper, settings: SettingsRepository): Pair<VaultBackupRepository, QuickSnippetsRepository> {
            val snippets = QuickSnippetsRepository(db)
            val repo = VaultBackupRepository(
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
                contactUpiRepository = ContactUpiRepository(db),
                contactTagsRepository = ContactTagsRepository(db),
                starredCallsRepository = StarredCallsRepository(db),
                paymentLedgerRepository = PaymentLedgerRepository(db),
                quickSnippetsRepository = snippets,
                talkingPointsRepository = TalkingPointsRepository(db),
                contactCallPrefsRepository = ContactCallPrefsRepository(db),
            )
            return repo to snippets
        }

        val sourceDb = AppDatabaseHelper(context, "v123_vault_src_${System.nanoTime()}.db")
        val settingsRepo = SettingsRepository(context)
        kotlinx.coroutines.runBlocking {
            settingsRepo.setRedactSensitiveSnippetsOnVaultExport(false)
        }
        val (sourceVault, sourceSnippets) = createVault(sourceDb, settingsRepo)
        sourceSnippets.addOrUpdateSnippet(label = "GSTIN", value = "27AABCU9603R1ZM", sensitive = true)

        // 1. Encrypted .myphone file export + timestamp stamping
        val encryptedFile = File(context.cacheDir, "test_v123_${System.nanoTime()}.myphone")
        val exportSummary = sourceVault.exportVaultToFile(encryptedFile, passphrase = "vault-pass-2026").getOrThrow()
        assertEquals(1, exportSummary.quickSnippetsCount)
        assertTrue(settingsRepo.readSnapshotBlocking().lastVaultBackupAtMillis > 0L)
        assertTrue(VaultCryptoCodec.isEncryptedEnvelope(encryptedFile.readText()))
        assertFalse(encryptedFile.readText().contains("27AABCU9603R1ZM"))

        // 2. Importing encrypted file without passphrase MUST return VaultPassphraseRequiredException
        val freshEncryptedDb = AppDatabaseHelper(context, "v123_vault_enc_${System.nanoTime()}.db")
        val (freshEncryptedVault, freshEncryptedSnippets) = createVault(freshEncryptedDb, settingsRepo)
        val noPassResult = freshEncryptedVault.importVaultFromFile(encryptedFile, passphrase = null)
        assertTrue(noPassResult.exceptionOrNull() is VaultPassphraseRequiredException)

        // 3. Importing encrypted file WITH passphrase into a fresh DB restores exact decrypted data
        val decryptedImport = freshEncryptedVault.importVaultFromFile(encryptedFile, passphrase = "vault-pass-2026").getOrThrow()
        assertEquals(1, decryptedImport.quickSnippetsRestored)
        val restoredEncSnippet = freshEncryptedSnippets.getAllSnapshot().single()
        assertEquals("GSTIN", restoredEncSnippet.label)
        assertEquals("27AABCU9603R1ZM", restoredEncSnippet.value)
        assertTrue(restoredEncSnippet.sensitive)

        // 4. Legacy plain .json file remains 100% backward compatible into a fresh DB
        val plainFile = File(context.cacheDir, "test_v123_plain_${System.nanoTime()}.json")
        sourceVault.exportVaultToFile(plainFile, passphrase = null).getOrThrow()
        assertFalse(VaultCryptoCodec.isEncryptedEnvelope(plainFile.readText()))
        val freshPlainDb = AppDatabaseHelper(context, "v123_vault_plain_${System.nanoTime()}.db")
        val (freshPlainVault, freshPlainSnippets) = createVault(freshPlainDb, settingsRepo)
        val plainImport = freshPlainVault.importVaultFromFile(plainFile, passphrase = null).getOrThrow()
        assertEquals(1, plainImport.quickSnippetsRestored)
        assertEquals("27AABCU9603R1ZM", freshPlainSnippets.getAllSnapshot().single().value)

        encryptedFile.delete()
        plainFile.delete()
        sourceDb.close()
        freshEncryptedDb.close()
        freshPlainDb.close()
    }

    @Test
    fun vaultBackupNudgeEvaluator_enforces30DayWindowAndDismissCooldown() {
        val now = 1_800_000_000_000L
        val day = VaultBackupNudgeEvaluator.DAY_MILLIS

        // Never backed up + has data -> nudge ON
        val neverWithData = VaultBackupNudgeEvaluator.evaluate(0L, 0L, hasLocalDataToProtect = true, nowMillis = now)
        assertTrue(neverWithData.shouldNudge)
        assertEquals("No Vault backup yet", neverWithData.statusLabel)

        // Never backed up + empty app -> nudge OFF
        val neverEmpty = VaultBackupNudgeEvaluator.evaluate(0L, 0L, hasLocalDataToProtect = false, nowMillis = now)
        assertFalse(neverEmpty.shouldNudge)

        // Backed up 10 days ago -> nudge OFF
        val fresh = VaultBackupNudgeEvaluator.evaluate(now - 10 * day, 0L, hasLocalDataToProtect = true, nowMillis = now)
        assertFalse(fresh.shouldNudge)
        assertEquals("Last backup: 10 days ago", fresh.statusLabel)

        // Backed up 35 days ago -> nudge ON
        val stale = VaultBackupNudgeEvaluator.evaluate(now - 35 * day, 0L, hasLocalDataToProtect = true, nowMillis = now)
        assertTrue(stale.shouldNudge)
        assertEquals(35, stale.daysSinceLastBackup)

        // Dismissed 5 days ago -> nudge suppressed
        val dismissed = VaultBackupNudgeEvaluator.evaluate(now - 35 * day, now - 5 * day, hasLocalDataToProtect = true, nowMillis = now)
        assertFalse(dismissed.shouldNudge)

        // Dismissed 31 days ago -> nudge reappears
        val expiredDismiss = VaultBackupNudgeEvaluator.evaluate(now - 65 * day, now - 31 * day, hasLocalDataToProtect = true, nowMillis = now)
        assertTrue(expiredDismiss.shouldNudge)
    }

    @Test
    fun vaultPassphraseExportDialog_validatesLengthAndMatchBeforeEnablingEncrypt() {
        var confirmedPass: String? = null
        composeRule.setContent {
            MyPhoneTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                VaultPassphraseExportDialog(
                    onConfirmEncrypted = { confirmedPass = it },
                    onConfirmUnencrypted = {},
                    onDismiss = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("vault_encrypt_confirm_button").assertIsNotEnabled()

        composeRule.onNodeWithTag("vault_export_passphrase_input").performTextInput("abc")
        composeRule.onNodeWithTag("vault_export_validation_error").assertIsDisplayed()
        composeRule.onNodeWithTag("vault_encrypt_confirm_button").assertIsNotEnabled()

        composeRule.onNodeWithTag("vault_export_passphrase_input").performTextInput("12345")
        composeRule.onNodeWithTag("vault_export_confirm_input").performTextInput("mismatch")
        composeRule.onNodeWithTag("vault_export_validation_error").assertIsDisplayed()
        composeRule.onNodeWithTag("vault_encrypt_confirm_button").assertIsNotEnabled()

        composeRule.onNodeWithTag("vault_passphrase_export_dialog").assertIsDisplayed()
        // Test matching valid passphrase in a fresh state check via plain fallback button visibility
        composeRule.onNodeWithTag("vault_export_plain_button").assertIsDisplayed()
        assertEquals(null, confirmedPass)
    }

    @Test
    fun vaultPassphraseExportDialog_submitsMatchingValidPassphrase() {
        var confirmedPass: String? = null
        composeRule.setContent {
            MyPhoneTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                VaultPassphraseExportDialog(
                    onConfirmEncrypted = { confirmedPass = it },
                    onDismiss = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("vault_export_passphrase_input").performTextInput("StrongPass99")
        composeRule.onNodeWithTag("vault_export_confirm_input").performTextInput("StrongPass99")
        composeRule.onNodeWithTag("vault_encrypt_confirm_button").assertIsEnabled().performClick()
        assertEquals("StrongPass99", confirmedPass)
    }

    @Test
    fun vaultPassphraseUnlockDialog_displaysErrorAndSubmitsPassphrase() {
        var submitted: String? = null
        composeRule.setContent {
            MyPhoneTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                VaultPassphraseUnlockDialog(
                    errorMessage = "Wrong passphrase or corrupted Vault file",
                    onUnlock = { submitted = it },
                    onDismiss = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("vault_unlock_error_text").assertIsDisplayed()
        composeRule.onNodeWithTag("vault_unlock_passphrase_input").performTextInput("StrongPass99")
        composeRule.onNodeWithTag("vault_unlock_confirm_button").assertIsEnabled().performClick()
        assertEquals("StrongPass99", submitted)
    }

    @Test
    fun settingsScreen_rendersMonthlyBackupNudgeAndOpensEncryptedVaultDialog() {
        var dismissed = false
        val overdueSettings = AppSettings(
            lastVaultBackupAtMillis = System.currentTimeMillis() - 40L * VaultBackupNudgeEvaluator.DAY_MILLIS,
        )
        composeRule.setContent {
            MyPhoneTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    SettingsScreen(
                        settings = overdueSettings,
                        isDefaultDialer = true,
                        isCallScreeningHeld = true,
                        onRequestDefaultDialer = {},
                        onRequestCallScreeningRole = {},
                        onOpenBlockedNumbers = {},
                        onSetFilterSpam = {},
                        onSetCallerIdSpam = {},
                        onSetThemeMode = {},
                        onSetDynamicColor = {},
                        onSetSortOrder = {},
                        onSetDialpadTones = {},
                        onSetVibrateActions = {},
                        onSetVoicemailNumber = {},
                        onSetQuickResponses = {},
                        onBack = {},
                        onExportEncryptedVaultToUri = { _, _ -> Result.failure(IllegalStateException("stub")) },
                        hasLocalVaultData = true,
                        onDismissVaultBackupNudge = { dismissed = true },
                    )
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNode(hasScrollToNodeAction())
            .performScrollToNode(hasTestTag("vault_backup_nudge_card"))
        composeRule.onNodeWithTag("vault_backup_nudge_card").assertIsDisplayed()
        composeRule.onNodeWithTag("vault_nudge_backup_now_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("google_drive_backup_hub_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("drive_hub_passphrase_input").assertIsDisplayed()
        composeRule.onNodeWithTag("drive_hub_close_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("vault_nudge_dismiss_button").performClick()
        assertTrue(dismissed)
    }
}
