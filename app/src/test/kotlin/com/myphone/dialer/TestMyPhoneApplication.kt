package com.myphone.dialer

import com.myphone.dialer.data.SettingsRepository
import com.myphone.dialer.domain.telecom.AutoRedialController
import com.myphone.dialer.domain.telecom.PrivateDialSessionTracker
import com.myphone.dialer.system.AppLog
import com.myphone.dialer.telecom.CallManager
import com.myphone.dialer.telecom.FocusShieldReplyHelper
import com.myphone.dialer.ui.ExternalActivityLaunchTracker
import com.myphone.dialer.ui.components.PhoneDisplayFormatter
import kotlinx.coroutines.cancel
import org.robolectric.TestLifecycleApplication
import java.lang.reflect.Method

/**
 * The app as every Robolectric test sees it (set in robolectric.properties). Tests share one JVM, and
 * MyPhone keeps some process-wide state (the settings store, call state, trackers, background jobs):
 * after each test it is reset so no test can change the outcome of the next one.
 */
class TestMyPhoneApplication : MyPhoneApplication(), TestLifecycleApplication {

    init {
        // Tests assert on Recents right after an action: background reload requests run inline.
        com.myphone.dialer.system.BackgroundWork.runInline = true
    }

    override fun beforeTest(method: Method) = Unit

    override fun prepareTest(test: Any) = Unit

    override fun afterTest(method: Method) {
        runCatching { appScope.cancel() }
        runCatching { SettingsRepository.clearAllForTest(this) }
        runCatching { CallManager.resetForTest() }
        runCatching { AutoRedialController.cancel() }
        runCatching { com.myphone.dialer.domain.dialing.DoubleCallGuard.clear() }
        runCatching { com.myphone.dialer.telecom.FlashCallController.clear() }
        com.myphone.dialer.system.AutoBackup.Secrets.keyOverride = null
        com.myphone.dialer.system.ClipboardReader.clear()
        runCatching { com.myphone.dialer.telecom.CallbackReminderScheduler.clearSeenInApp() }
        runCatching { com.myphone.dialer.telecom.MusicResumer.clear() }
        com.myphone.dialer.telecom.SignalCheck.override = null
        runCatching { PrivateDialSessionTracker.clearAll() }
        runCatching { FocusShieldReplyHelper.clearRecentReplies() }
        runCatching { ExternalActivityLaunchTracker.clear() }
        runCatching { AppLog.clear() }
        PhoneDisplayFormatter.homeCountryIso = "US"
    }
}
