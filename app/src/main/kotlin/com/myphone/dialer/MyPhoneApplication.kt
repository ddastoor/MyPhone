package com.myphone.dialer

import android.app.Application
import com.myphone.dialer.data.BlockedNumbersRepository
import com.myphone.dialer.data.CallLogRepository
import com.myphone.dialer.data.ContactsRepository
import com.myphone.dialer.data.SettingsRepository
import com.myphone.dialer.data.VoicemailRepository
import com.myphone.dialer.data.db.AppDatabaseHelper
import com.myphone.dialer.telecom.CallNotificationManager

class AppContainer(application: Application) {
    val databaseHelper = AppDatabaseHelper(application)
    val settingsRepository = SettingsRepository(application)
    val blockedNumbersRepository = BlockedNumbersRepository(
        context = application,
        dbHelper = databaseHelper,
        settingsRepository = settingsRepository,
    )
    val contactsRepository = ContactsRepository(
        context = application,
        dbHelper = databaseHelper,
    )
    val callLogRepository = CallLogRepository(
        context = application,
        dbHelper = databaseHelper,
        contactsRepository = contactsRepository,
        blockedNumbersRepository = blockedNumbersRepository,
    )
    val voicemailRepository = VoicemailRepository(
        context = application,
        dbHelper = databaseHelper,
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
    }
}
