package com.myphone.dialer.data

import android.content.Context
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
import org.robolectric.annotation.Config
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
