package com.myphone.dialer

import android.app.Application
import android.os.Build
import android.os.StrictMode
import com.myphone.dialer.data.BlockedNumbersRepository
import com.myphone.dialer.data.CallLogRepository
import com.myphone.dialer.data.CallNotesRepository
import com.myphone.dialer.data.CallbackRemindersRepository
import com.myphone.dialer.data.CalendarRepository
import com.myphone.dialer.data.ContactCallPrefsRepository
import com.myphone.dialer.data.ContactTagsRepository
import com.myphone.dialer.data.ContactUpiRepository
import com.myphone.dialer.data.ContactsRepository
import com.myphone.dialer.data.IvrShortcutsRepository
import com.myphone.dialer.data.PaymentLedgerRepository
import com.myphone.dialer.data.PreferredSimRepository
import com.myphone.dialer.data.QuickAliasesRepository
import com.myphone.dialer.data.QuickSnippetsRepository
import com.myphone.dialer.data.SettingsRepository
import com.myphone.dialer.data.SpamReputationRepository
import com.myphone.dialer.data.SpeedDialRepository
import com.myphone.dialer.data.StarredCallsRepository
import com.myphone.dialer.data.StayInTouchRepository
import com.myphone.dialer.data.TalkingPointsRepository
import com.myphone.dialer.data.TempAllowlistRepository
import com.myphone.dialer.data.UnsavedNudgeRepository
import com.myphone.dialer.data.VaultBackupRepository
import com.myphone.dialer.data.VoiceNotesRepository
import com.myphone.dialer.data.VoicemailRepository
import com.myphone.dialer.data.db.AppDatabaseHelper
import com.myphone.dialer.domain.telecom.AutoRedialController
import com.myphone.dialer.system.AppShortcutsPublisher
import com.myphone.dialer.telecom.CallNotificationManager
import com.myphone.dialer.telecom.CallbackReminderScheduler
import com.myphone.dialer.telecom.DailyDigestScheduler
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import com.myphone.dialer.telecom.QuickAliasReminderScheduler
import com.myphone.dialer.telecom.SafeExitCallScheduler
import com.myphone.dialer.system.runCatchingLogged

class AppContainer(application: Application) {
    val databaseHelper = AppDatabaseHelper(application)
    val settingsRepository = SettingsRepository(application)
    val calendarRepository = CalendarRepository(application)
    val spamReputationRepository = SpamReputationRepository(
        dbHelper = databaseHelper,
        settingsRepository = settingsRepository,
    )
    val contactUpiRepository = ContactUpiRepository(databaseHelper)
    val contactTagsRepository = ContactTagsRepository(databaseHelper)
    val quickAliasesRepository = QuickAliasesRepository(databaseHelper)
    val tempAllowlistRepository = TempAllowlistRepository(databaseHelper)
    val voiceNotesRepository = VoiceNotesRepository(
        context = application,
        dbHelper = databaseHelper,
    )
    val blockedNumbersRepository = BlockedNumbersRepository(
        context = application,
        dbHelper = databaseHelper,
        settingsRepository = settingsRepository,
        spamReputationRepository = spamReputationRepository,
        contactTagsRepository = contactTagsRepository,
        tempAllowlistRepository = tempAllowlistRepository,
        expectedCallLookup = { number -> calendarRepository.expectedCallEventFor(number) != null },
    )
    val contactsRepository = ContactsRepository(
        context = application,
        dbHelper = databaseHelper,
        settingsRepository = settingsRepository,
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
        quickAliasesRepository = quickAliasesRepository,
    )
    val voicemailRepository = VoicemailRepository(
        context = application,
        dbHelper = databaseHelper,
        contactsRepository = contactsRepository,
    )
    val callbackRemindersRepository = CallbackRemindersRepository(databaseHelper)
    val stayInTouchRepository = StayInTouchRepository(databaseHelper)
    val starredCallsRepository = StarredCallsRepository(databaseHelper)
    val paymentLedgerRepository = PaymentLedgerRepository(databaseHelper)
    val unsavedNudgeRepository = UnsavedNudgeRepository(databaseHelper)
    val quickSnippetsRepository = QuickSnippetsRepository(databaseHelper)
    val talkingPointsRepository = TalkingPointsRepository(databaseHelper)
    val contactCallPrefsRepository = ContactCallPrefsRepository(databaseHelper)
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
        contactUpiRepository = contactUpiRepository,
        contactTagsRepository = contactTagsRepository,
        starredCallsRepository = starredCallsRepository,
        paymentLedgerRepository = paymentLedgerRepository,
        quickSnippetsRepository = quickSnippetsRepository,
        talkingPointsRepository = talkingPointsRepository,
        contactCallPrefsRepository = contactCallPrefsRepository,
        dbHelper = databaseHelper,
        quickAliasesRepository = quickAliasesRepository,
        tempAllowlistRepository = tempAllowlistRepository,
    )
}

open class MyPhoneApplication : Application() {
    lateinit var container: AppContainer
        private set

    /** Background work tied to the app process (cancelled between tests by the test application). */
    val appScope: kotlinx.coroutines.CoroutineScope =
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        enableDebugStrictMode()
        container = AppContainer(this)
        com.myphone.dialer.ui.components.PhoneDisplayFormatter.homeCountryIso =
            container.settingsRepository.resolveHomeCountryIso()
        // Settings load after start-up: re-apply the country once the user's override is known
        // (and whenever it changes), so numbers are displayed in the right national format.
        appScope.launch {
                container.settingsRepository.settingsFlow
                    .map { it.defaultCountryIsoOverride }
                    .distinctUntilChanged()
                    .collect {
                        com.myphone.dialer.ui.components.PhoneDisplayFormatter.homeCountryIso =
                            container.settingsRepository.resolveHomeCountryIso()
                    }
            }
        CallNotificationManager.ensureChannels(this)
        CallbackReminderScheduler.syncPendingReminders(this, container.callbackRemindersRepository)
        QuickAliasReminderScheduler.syncSchedule(this, container.quickAliasesRepository)
        SafeExitCallScheduler.resyncIfScheduled(this)
        AutoRedialController.restorePendingIfNeeded(this)
        appScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            runCatchingLogged {
                val settings = container.settingsRepository.readSnapshotBlocking()
                DailyDigestScheduler.syncSchedule(
                    context = this@MyPhoneApplication,
                    enabled = settings.dailyDigestEnabled,
                    hour = settings.dailyDigestHour,
                    minute = settings.dailyDigestMinute,
                )
            }
            // A force-stop (or an OEM battery cleaner) cancels every scheduled job, even persisted
            // ones: put the weekly backup back whenever MyPhone starts (any call starts it too).
            // Launcher shortcuts after settings load (Guest mode hides contacts), off the main thread.
            runCatchingLogged {
                container.contactsRepository.ensureLoaded()
                AppShortcutsPublisher.publish(this@MyPhoneApplication)
            }
            runCatchingLogged { com.myphone.dialer.system.AutoBackup.ensureScheduled(this@MyPhoneApplication) }
            // A temporary allow pass that expired while MyPhone wasn't running: its number goes back
            // on Android's block list.
            runCatchingLogged { container.blockedNumbersRepository.reconcileSystemBlockedNumbers() }
        }
    }

    private fun enableDebugStrictMode() {
        if (!BuildConfig.STRICT_MODE_LOGGING || Build.FINGERPRINT.equals("robolectric", ignoreCase = true)) {
            return
        }
        // Debug and E2E builds only: log (never crash on) main-thread disk and network access, the
        // usual causes of stutter and ANRs. The emulator suite counts these "StrictMode" lines.
        StrictMode.setThreadPolicy(
            StrictMode.ThreadPolicy.Builder()
                .detectNetwork()
                .detectDiskReads()
                .detectDiskWrites()
                .detectCustomSlowCalls()
                .penaltyLog()
                .build(),
        )
        StrictMode.setVmPolicy(
            StrictMode.VmPolicy.Builder()
                .detectLeakedSqlLiteObjects()
                .detectLeakedClosableObjects()
                .detectActivityLeaks()
                .detectLeakedRegistrationObjects()
                .detectFileUriExposure()
                .penaltyLog()
                .build(),
        )
    }
}
