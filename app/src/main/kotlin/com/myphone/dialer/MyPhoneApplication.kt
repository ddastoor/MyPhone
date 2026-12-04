package com.myphone.dialer

import android.app.Application
import com.myphone.dialer.data.BlockedNumbersRepository
import com.myphone.dialer.data.CallLogRepository
import com.myphone.dialer.data.CallNotesRepository
import com.myphone.dialer.data.CallbackRemindersRepository
import com.myphone.dialer.data.CalendarRepository
import com.myphone.dialer.data.ContactsRepository
import com.myphone.dialer.data.IvrShortcutsRepository
import com.myphone.dialer.data.PreferredSimRepository
import com.myphone.dialer.data.SettingsRepository
import com.myphone.dialer.data.SpamReputationRepository
import com.myphone.dialer.data.SpeedDialRepository
import com.myphone.dialer.data.StayInTouchRepository
import com.myphone.dialer.data.VaultBackupRepository
import com.myphone.dialer.data.VoicemailRepository
import com.myphone.dialer.data.db.AppDatabaseHelper
import com.myphone.dialer.system.AppShortcutsPublisher
import com.myphone.dialer.telecom.CallNotificationManager

class AppContainer(application: Application) {
    val databaseHelper = AppDatabaseHelper(application)
    val settingsRepository = SettingsRepository(application)
    val calendarRepository = CalendarRepository(application)
    val spamReputationRepository = SpamReputationRepository(
        dbHelper = databaseHelper,
        settingsRepository = settingsRepository,
    )
    val blockedNumbersRepository = BlockedNumbersRepository(
        context = application,
        dbHelper = databaseHelper,
        settingsRepository = settingsRepository,
        spamReputationRepository = spamReputationRepository,
    )
    val contactsRepository = ContactsRepository(
        context = application,
        dbHelper = databaseHelper,
    )
    val ivrShortcutsRepository = IvrShortcutsRepository(databaseHelper)
    val callNotesRepository = CallNotesRepository(databaseHelper)
    val speedDialRepository = SpeedDialRepository(databaseHelper)
    val preferredSimRepository = PreferredSimRepository(databaseHelper)
    val callLogRepository = CallLogRepository(
        context = application,
        dbHelper = databaseHelper,
        contactsRepository = contactsRepository,
        blockedNumbersRepository = blockedNumbersRepository,
        callNotesRepository = callNotesRepository,
        spamReputationRepository = spamReputationRepository,
        settingsRepository = settingsRepository,
    )
    val voicemailRepository = VoicemailRepository(
        context = application,
        dbHelper = databaseHelper,
        contactsRepository = contactsRepository,
    )
    val callbackRemindersRepository = CallbackRemindersRepository(databaseHelper)
    val stayInTouchRepository = StayInTouchRepository(databaseHelper)
    val vaultBackupRepository = VaultBackupRepository(
        settingsRepository = settingsRepository,
        blockedNumbersRepository = blockedNumbersRepository,
        ivrShortcutsRepository = ivrShortcutsRepository,
        callNotesRepository = callNotesRepository,
        speedDialRepository = speedDialRepository,
        preferredSimRepository = preferredSimRepository,
        spamReputationRepository = spamReputationRepository,
        stayInTouchRepository = stayInTouchRepository,
        callbackRemindersRepository = callbackRemindersRepository,
        contactsRepository = contactsRepository,
    )
}

class MyPhoneApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        CallNotificationManager.ensureChannels(this)
        AppShortcutsPublisher.publish(this)
    }
}
