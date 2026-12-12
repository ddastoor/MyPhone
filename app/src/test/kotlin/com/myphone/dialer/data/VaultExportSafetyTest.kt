package com.myphone.dialer.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.myphone.dialer.data.db.AppDatabaseHelper
import com.myphone.dialer.domain.export.VaultBackupCategory
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A part of the data that can't be read when backing up is recorded as unreadable, not saved as
 * empty: restoring that backup with "Replace selected" must leave that part alone on the phone.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VaultExportSafetyTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val names = listOf("vault_safety_a_${System.nanoTime()}.db", "vault_safety_b_${System.nanoTime()}.db")
    private val dbA = AppDatabaseHelper(context, dbName = names[0])
    private val dbB = AppDatabaseHelper(context, dbName = names[1])

    @After
    fun tearDown() {
        dbA.close()
        dbB.close()
        names.forEach { context.deleteDatabase(it) }
    }

    private fun vault(db: AppDatabaseHelper, settings: SettingsRepository, spam: SpamReputationRepository, blocked: BlockedNumbersRepository) =
        VaultBackupRepository(
            settingsRepository = settings,
            blockedNumbersRepository = blocked,
            ivrShortcutsRepository = IvrShortcutsRepository(db),
            callNotesRepository = CallNotesRepository(db),
            speedDialRepository = SpeedDialRepository(db),
            preferredSimRepository = PreferredSimRepository(db),
            spamReputationRepository = spam,
            stayInTouchRepository = StayInTouchRepository(db),
            callbackRemindersRepository = CallbackRemindersRepository(db),
            contactsRepository = ContactsRepository(context, db),
            dbHelper = db,
        )

    @Test
    fun unreadablePart_isMarked_andReplaceKeepsItOnThePhone() {
        val settings = SettingsRepository(context)
        // Phone A: one block rule; its spam table can't be read (corruption, a failed upgrade...).
        val blockedA = BlockedNumbersRepository(context, dbA, settings)
        blockedA.addRule("+14155550100", label = "From backup")
        val vaultA = vault(dbA, settings, SpamReputationRepository(dbA, settings), blockedA)
        dbA.writableDatabase.execSQL("DROP TABLE ${AppDatabaseHelper.TABLE_SPAM_REPUTATION}")

        val exported = vaultA.exportVaultJson(selectedCategories = setOf(VaultBackupCategory.BLOCKING_AND_SPAM))
        val root = Json.parseToJsonElement(exported).jsonObject
        assertEquals(listOf(VaultBackupCategory.BLOCKING_AND_SPAM.name), root["includedCategories"]!!.jsonArray.map { it.jsonPrimitive.content })
        assertEquals(listOf("spamReputations"), root["unreadableSections"]!!.jsonArray.map { it.jsonPrimitive.content })

        // Phone B has its own spam report and block rule; restore A's backup with "Replace selected".
        val spamB = SpamReputationRepository(dbB, settings)
        spamB.reportSpam("+919876500011", defaultCountryIso = "IN")
        val blockedB = BlockedNumbersRepository(context, dbB, settings)
        blockedB.addRule("+14155550199", label = "Only on B")
        val vaultB = vault(dbB, settings, spamB, blockedB)
        val preview = vaultB.inspectVaultJson(exported).getOrThrow()
        vaultB.applyVaultPreview(preview, setOf(VaultBackupCategory.BLOCKING_AND_SPAM), replaceExisting = true).getOrThrow()

        assertEquals("B's spam reports are kept", 1, spamB.getAllRecordsSnapshot().size)
        val rules = blockedB.getRulesSnapshot().map { it.label }
        assertTrue("the readable part was replaced", "From backup" in rules && "Only on B" !in rules)
    }

    @Test
    fun backupWithEverythingReadable_marksNothing() {
        val settings = SettingsRepository(context)
        val vaultA = vault(dbA, settings, SpamReputationRepository(dbA, settings), BlockedNumbersRepository(context, dbA, settings))
        val root = Json.parseToJsonElement(vaultA.exportVaultJson()).jsonObject
        assertEquals(0, root["unreadableSections"]!!.jsonArray.size)
        assertEquals(VaultBackupCategory.entries.size, root["includedCategories"]!!.jsonArray.size)
    }
}
