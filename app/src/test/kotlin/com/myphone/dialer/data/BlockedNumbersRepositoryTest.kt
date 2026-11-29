package com.myphone.dialer.data

import android.content.Context
import android.net.Uri
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.test.core.app.ApplicationProvider
import com.myphone.dialer.data.db.AppDatabaseHelper
import com.myphone.dialer.domain.blocking.BlockDecision
import com.myphone.dialer.domain.blocking.BlockReason
import com.myphone.dialer.domain.blocking.RuleKind
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BlockedNumbersRepositoryTest {

    private lateinit var context: Context
    private lateinit var dbHelper: AppDatabaseHelper
    private lateinit var dsFile: File
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var settingsRepo: SettingsRepository
    private lateinit var blockedRepo: BlockedNumbersRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        dbHelper = AppDatabaseHelper(context, dbName = "test_myphone_${System.nanoTime()}.db")
        dsFile = File(context.filesDir, "test_settings_${System.nanoTime()}.preferences_pb")
        dataStore = PreferenceDataStoreFactory.create { dsFile }
        settingsRepo = SettingsRepository(context, dataStore)
        blockedRepo = BlockedNumbersRepository(context, dbHelper, settingsRepo)
    }

    @After
    fun tearDown() {
        dbHelper.close()
        dsFile.delete()
    }

    @Test
    fun `addRule validates, deduplicates, toggles, updates, and deletes rules`() {
        val add1 = blockedRepo.addRule("+1 (800) *", "Toll free")
        assertTrue(add1 is AddRuleResult.Success)
        val created = (add1 as AddRuleResult.Success).rule
        assertEquals("+1800*", created.normalizedPattern)
        assertEquals(RuleKind.WILDCARD, created.kind)

        // Duplicate normalized pattern should be rejected
        val dup = blockedRepo.addRule("+1800***", "Duplicate")
        assertTrue(dup is AddRuleResult.Duplicate)

        // Invalid pattern should return ValidationError
        val bad = blockedRepo.addRule("[0-9]+")
        assertTrue(bad is AddRuleResult.ValidationError)

        // Toggle off -> number is no longer blocked
        blockedRepo.setRuleEnabled(created.id, false)
        assertEquals(
            BlockDecision.Allowed,
            blockedRepo.evaluateIncomingNumber("+18005551234", defaultCountryIso = "US"),
        )

        // Toggle back on -> blocked
        blockedRepo.setRuleEnabled(created.id, true)
        val blockedDecision = blockedRepo.evaluateIncomingNumber("+18005551234", defaultCountryIso = "US")
        assertTrue(blockedDecision is BlockDecision.Blocked)

        // Update rule pattern
        val updated = blockedRepo.updateRule(created.id, "555????", "Local spam", true)
        assertTrue(updated is AddRuleResult.Success)
        assertEquals("555????", (updated as AddRuleResult.Success).rule.normalizedPattern)

        // Delete rule
        blockedRepo.deleteRule(created.id)
        assertTrue(blockedRepo.getRulesSnapshot().isEmpty())
    }

    @Test
    fun `recordBlockedCall increments rule match count and stores audit log`() {
        val rule = (blockedRepo.addRule("1800*", "Spam") as AddRuleResult.Success).rule
        val decision = blockedRepo.evaluateIncomingNumber("18005559999", defaultCountryIso = "US")
        assertTrue(decision is BlockDecision.Blocked)

        val now = System.currentTimeMillis()
        blockedRepo.recordBlockedCall("18005559999", decision as BlockDecision.Blocked, timestampMillis = now - 1_000L)

        val updatedRule = blockedRepo.getRulesSnapshot().first()
        assertEquals(1, updatedRule.matchCount)

        val logs = blockedRepo.getBlockedLogsSnapshot()
        assertEquals(1, logs.size)
        assertEquals("18005559999", logs.first().rawNumber)
        assertEquals("1800*", logs.first().matchedPattern)
        assertEquals(BlockReason.WILDCARD_PATTERN, logs.first().reason)
        assertTrue(blockedRepo.wasRecentlyBlocked("18005559999", windowMillis = 4_000L))

        blockedRepo.clearBlockedLogs()
        assertTrue(blockedRepo.getBlockedLogsSnapshot().isEmpty())
    }

    @Test
    fun `json export and import round-trips rules and skips duplicates`() {
        blockedRepo.addRule("+1800*", "Toll free")
        blockedRepo.addRule("*9999", "Suffix 9999")
        val exported = blockedRepo.exportRulesJson()

        // Clear all rules then re-import
        blockedRepo.getRulesSnapshot().forEach { blockedRepo.deleteRule(it.id) }
        assertTrue(blockedRepo.getRulesSnapshot().isEmpty())

        val res1 = blockedRepo.importRulesJson(exported)
        assertEquals(2, res1.imported)
        assertEquals(0, res1.skippedDuplicates)
        assertEquals(0, res1.invalid)

        val res2 = blockedRepo.importRulesJson(exported)
        assertEquals(0, res2.imported)
        assertEquals(2, res2.skippedDuplicates)
    }

    @Test
    fun `file export and import round-trips exact, wildcard, labels, and disabled states`() {
        blockedRepo.addRule("+1800*", "Toll free", enabled = true)
        blockedRepo.addRule("555????", "Local prefix", enabled = false)
        blockedRepo.addRule("+14155550101", "Exact spammer", enabled = true)

        val exportFile = File(context.cacheDir, "rules_roundtrip_${System.nanoTime()}.json")
        try {
            val exportRes = blockedRepo.exportRulesToFile(exportFile)
            assertTrue(exportRes.isSuccess)
            assertEquals(3, exportRes.getOrThrow())
            assertTrue(exportFile.exists() && exportFile.length() > 0L)

            val content = exportFile.readText()
            assertTrue(content.contains("\"+1800*\""))
            assertTrue(content.contains("\"555????\""))
            assertTrue(content.contains("\"enabled\": false"))

            // Wipe existing rules then import from file
            blockedRepo.getRulesSnapshot().forEach { blockedRepo.deleteRule(it.id) }
            assertTrue(blockedRepo.getRulesSnapshot().isEmpty())

            val importRes = blockedRepo.importRulesFromFile(exportFile)
            assertTrue(importRes.isSuccess)
            val counts = importRes.getOrThrow()
            assertEquals(3, counts.imported)
            assertEquals(0, counts.skippedDuplicates)
            assertEquals(0, counts.invalid)

            val restored = blockedRepo.getRulesSnapshot().associateBy { it.normalizedPattern }
            assertEquals(3, restored.size)
            assertEquals("Toll free", restored["+1800*"]?.label)
            assertEquals(RuleKind.WILDCARD, restored["+1800*"]?.kind)
            assertTrue(restored["+1800*"]?.enabled == true)
            assertEquals("Local prefix", restored["555????"]?.label)
            assertFalse(restored["555????"]?.enabled ?: true)
            assertEquals(RuleKind.EXACT, restored["+14155550101"]?.kind)

            // Re-importing the same file skips duplicates
            val secondImport = blockedRepo.importRulesFromFile(exportFile).getOrThrow()
            assertEquals(0, secondImport.imported)
            assertEquals(3, secondImport.skippedDuplicates)
            assertEquals(0, secondImport.invalid)
        } finally {
            exportFile.delete()
        }
    }

    @Test
    fun `exportRulesToUri and importRulesFromUri work with file URIs and content resolver streams`() {
        blockedRepo.addRule("1800*", "Telemarketers")
        val tempFile = File(context.cacheDir, "uri_roundtrip_${System.nanoTime()}.json")
        try {
            val fileUri = Uri.fromFile(tempFile)
            assertEquals(1, blockedRepo.exportRulesToUri(context.contentResolver, fileUri).getOrThrow())

            blockedRepo.getRulesSnapshot().forEach { blockedRepo.deleteRule(it.id) }
            val importedFromFileUri = blockedRepo.importRulesFromUri(context.contentResolver, fileUri).getOrThrow()
            assertEquals(1, importedFromFileUri.imported)

            // Also verify SAF-style content:// stream via Robolectric ShadowContentResolver
            val contentUri = Uri.parse("content://com.myphone.test/documents/rules_${System.nanoTime()}.json")
            val outStream = ByteArrayOutputStream()
            val shadowResolver = Shadows.shadowOf(context.contentResolver)
            shadowResolver.registerOutputStream(contentUri, outStream)

            assertEquals(1, blockedRepo.exportRulesToUri(context.contentResolver, contentUri).getOrThrow())
            val exportedBytes = outStream.toByteArray()
            assertTrue(exportedBytes.isNotEmpty())

            blockedRepo.getRulesSnapshot().forEach { blockedRepo.deleteRule(it.id) }
            shadowResolver.registerInputStream(contentUri, ByteArrayInputStream(exportedBytes))
            val importedFromContentUri = blockedRepo.importRulesFromUri(context.contentResolver, contentUri).getOrThrow()
            assertEquals(1, importedFromContentUri.imported)
            assertEquals("1800*", blockedRepo.getRulesSnapshot().first().normalizedPattern)
        } finally {
            tempFile.delete()
        }
    }

    @Test
    fun `exporting to an existing larger file truncates previous contents cleanly`() {
        blockedRepo.addRule("999*", "Short list")
        val targetFile = File(context.cacheDir, "truncate_${System.nanoTime()}.json")
        try {
            // Pre-fill with 4 KB of garbage so we verify overwrite truncates rather than leaving trailing bytes
            targetFile.writeText("X".repeat(4096))
            val fileUri = Uri.fromFile(targetFile)

            assertEquals(1, blockedRepo.exportRulesToUri(context.contentResolver, fileUri).getOrThrow())

            blockedRepo.getRulesSnapshot().forEach { blockedRepo.deleteRule(it.id) }
            val reimport = blockedRepo.importRulesFromUri(context.contentResolver, fileUri)
            assertTrue(reimport.isSuccess)
            assertEquals(1, reimport.getOrThrow().imported)
        } finally {
            targetFile.delete()
        }
    }

    @Test
    fun `file import handles UTF-8 BOM, empty files, corrupt non-JSON, oversized streams, and mixed invalid patterns`() {
        blockedRepo.addRule("+1800*", "Existing")

        // 1. UTF-8 BOM-prefixed JSON succeeds
        val bomJson = "\uFEFF{\"version\":1,\"rules\":[{\"rawPattern\":\"555????\",\"label\":\"BOM rule\",\"enabled\":true}]}"
        val bomFile = File(context.cacheDir, "bom_${System.nanoTime()}.json")
        val emptyFile = File(context.cacheDir, "empty_${System.nanoTime()}.json")
        val corruptFile = File(context.cacheDir, "corrupt_${System.nanoTime()}.json")
        val mixedFile = File(context.cacheDir, "mixed_${System.nanoTime()}.json")
        val missingFile = File(context.cacheDir, "does_not_exist_${System.nanoTime()}.json")
        try {
            bomFile.writeText(bomJson, Charsets.UTF_8)
            val bomResult = blockedRepo.importRulesFromFile(bomFile)
            assertTrue(bomResult.isSuccess)
            assertEquals(1, bomResult.getOrThrow().imported)

            // 2. Empty and whitespace-only files fail cleanly without altering existing rules
            emptyFile.writeText("   \n\t  ")
            assertTrue(blockedRepo.importRulesFromFile(emptyFile).isFailure)

            // 3. Corrupt non-JSON fails cleanly
            corruptFile.writeText("not json at all {{{")
            assertTrue(blockedRepo.importRulesFromFile(corruptFile).isFailure)

            // 4. Missing file fails cleanly
            assertTrue(blockedRepo.importRulesFromFile(missingFile).isFailure)

            // 5. Oversized stream (> 5 MB) is rejected cleanly
            val oversized = ByteArrayInputStream(ByteArray(BlockedNumbersRepository.MAX_IMPORT_BYTES + 1024))
            assertTrue(blockedRepo.importRulesFromStream(oversized).isFailure)

            // 6. Existing rules remain intact
            assertEquals(2, blockedRepo.getRulesSnapshot().size)

            // 7. Mixed valid + duplicate + invalid pattern reports exact per-entry counts
            mixedFile.writeText(
                """
                {
                  "version": 1,
                  "rules": [
                    {"rawPattern": "+1800*", "label": "Dup", "enabled": true},
                    {"rawPattern": "*4242", "label": "New", "enabled": true},
                    {"rawPattern": "[0-9]+", "label": "Bad regex", "enabled": true}
                  ]
                }
                """.trimIndent()
            )
            val mixedResult = blockedRepo.importRulesFromFile(mixedFile)
            assertTrue(mixedResult.isSuccess)
            assertEquals(BlockedNumbersRepository.ImportResult(imported = 1, skippedDuplicates = 1, invalid = 1), mixedResult.getOrThrow())
        } finally {
            bomFile.delete()
            emptyFile.delete()
            corruptFile.delete()
            mixedFile.delete()
        }
    }

    @Test
    fun `settings repository persists unknown blocking and contact bypass flags`() = runTest {
        settingsRepo.setBlockUnknownPrivate(true)
        settingsRepo.setAllowContactsBypassPatterns(false)

        val snapshot = settingsRepo.readSnapshotBlocking()
        assertTrue(snapshot.blockUnknownPrivate)
        assertFalse(snapshot.allowContactsBypassPatterns)

        val decision = blockedRepo.evaluateIncomingNumber(rawNumber = "", presentation = android.telecom.TelecomManager.PRESENTATION_RESTRICTED)
        assertTrue(decision is BlockDecision.Blocked)
    }
}
