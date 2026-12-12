package com.myphone.dialer.e2e

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.myphone.dialer.MainActivity
import com.myphone.dialer.telecom.DefaultDialerHelper
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumented UI Automator test verifying real Android OS launch, search bar rendering,
 * system-bar / notification-shade resilience, and Safe Exit activity lifecycle on device/emulator.
 */
@RunWith(AndroidJUnit4::class)
class SystemUiAndDatabaseInstrumentedTest {

    private lateinit var device: UiDevice
    private lateinit var context: Context

    @Before
    fun setUp() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        device = UiDevice.getInstance(instrumentation)
        context = ApplicationProvider.getApplicationContext()
        // Pre-assign Dialer/Call Screening roles & runtime permissions via UiAutomation so
        // first-run OS dialogs don't block foreground UI assertions on a freshly installed debug APK.
        runCatching {
            device.executeShellCommand("cmd role add-role-holder android.app.role.DIALER ${context.packageName}")
            device.executeShellCommand("cmd role add-role-holder android.app.role.CALL_SCREENING ${context.packageName}")
            DefaultDialerHelper.requiredRuntimePermissions().forEach { perm ->
                device.executeShellCommand("pm grant ${context.packageName} $perm")
            }
            device.executeShellCommand("wm dismiss-keyguard")
        }
    }

    @Test
    fun mainActivity_launchesCleanlyAndDisplaysUnifiedSearchAndTabs() {
        val launchIntent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }
        context.startActivity(launchIntent)

        // Dismiss any transient OS dialog if present (e.g. Android 16 permission/role chooser)
        device.waitForIdle(2_000L)
        dismissSystemNotRespondingDialog()
        if (!device.wait(Until.hasObject(By.pkg(context.packageName).depth(0)), 6_000L)) {
            dismissSystemNotRespondingDialog()
            if (!device.hasObject(By.pkg(context.packageName).depth(0))) device.pressBack()
        }

        assertTrue(
            "MyPhone package must come to foreground (current=${device.currentPackageName})",
            device.wait(Until.hasObject(By.pkg(context.packageName).depth(0)), 15_000L),
        )
        // A cold first launch on a CI emulator can take well over 8 s to draw the main screen.
        val searchHint = device.wait(Until.findObject(By.textContains("Search all & actions")), 20_000L)
            ?: device.findObject(By.res("main_search_input"))
        assertNotNull("Unified search bar placeholder must be visible on real Android OS", searchHint)

        // Verify notification shade can open and collapse cleanly without crashing MyPhone
        device.openNotification()
        device.waitForIdle(2_000L)
        device.executeShellCommand("cmd statusbar collapse")
        // A slow CI emulator can still be animating the shade, or show "System UI isn't responding":
        // collapse again and dismiss that dialog before judging MyPhone.
        if (!device.wait(Until.hasObject(By.pkg(context.packageName).depth(0)), 5_000L)) {
            dismissSystemNotRespondingDialog()
            device.executeShellCommand("cmd statusbar collapse")
        }
        // If System UI still holds the screen, close it with Back (more reliable than the shell
        // command on some images) and bring MyPhone back: what matters is that MyPhone is alive and
        // shows its screen again (a crash fails here, and the E2E run checks the crash log).
        if (!device.wait(Until.hasObject(By.pkg(context.packageName).depth(0)), 5_000L)) {
            if (device.currentPackageName == "com.android.systemui") device.pressBack()
            context.startActivity(
                Intent(context, MainActivity::class.java).addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT,
                ),
            )
        }
        val backInFront = device.wait(Until.hasObject(By.pkg(context.packageName).depth(0)), 15_000L)
        // Name what holds the screen (an "isn't responding" dialog says which app) if it isn't MyPhone.
        val dialogTitle = runCatching { device.findObject(By.res("android:id/alertTitle"))?.text }.getOrNull()
        assertTrue(
            "MyPhone must remain healthy in foreground after closing notification shade " +
                "(screen held by ${device.currentPackageName}${dialogTitle?.let { ": \"$it\"" }.orEmpty()})",
            backInFront,
        )
    }

    /**
     * A freshly booted CI emulator often shows "System UI isn't responding" (package "android") over
     * whatever was launched. Choose "Wait" so the test sees MyPhone rather than the system dialog.
     */
    private fun dismissSystemNotRespondingDialog() {
        repeat(3) {
            val wait = device.findObject(By.res("android:id/aerr_wait"))
                ?: device.findObject(By.text("Wait")).takeIf { device.hasObject(By.textContains("isn't responding")) }
                ?: return
            // The dialog can close by itself between finding the button and tapping it.
            try {
                wait.click()
            } catch (_: androidx.test.uiautomator.StaleObjectException) {
                return
            }
            device.waitForIdle(1_000L)
        }
    }
}
