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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * A backup category that can't be read must be left out of the backup, not written as empty:
 * restoring that backup with "Replace selected" would otherwise wipe the data on the phone.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VaultExportSafetyTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val dbName = "vault_export_safety_${System.nanoTime()}.db"
    private val db = AppDatabaseHelper(context, dbName = dbName)

    @After
    fun tearDown() {
        db.close()
        context.deleteDatabase(dbName)
    }

    @Test
    fun unreadableCategory_isLeftOutOfTheBackup() {
        val settings = SettingsRepository(context)
        val spam = SpamReputationRepository(db, settings)
        val vault = VaultBackupRepository(
            settingsRepository = settings,
            blockedNumbersRepository = BlockedNumbersRepository(context, db, settings),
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
        // The spam table can't be read (corruption, a failed upgrade...).
        db.writableDatabase.execSQL("DROP TABLE ${AppDatabaseHelper.TABLE_SPAM_REPUTATION}")

        val included = Json.parseToJsonElement(vault.exportVaultJson()).jsonObject["includedCategories"]!!
            .jsonArray.map { it.jsonPrimitive.content }

        assertFalse("blocking & spam can't be backed up", VaultBackupCategory.BLOCKING_AND_SPAM.name in included)
        assertTrue("the rest still is", VaultBackupCategory.CONTACTS_AND_ORGANIZATION.name in included)
        assertTrue(VaultBackupCategory.APP_SETTINGS.name in included)
    }
}
