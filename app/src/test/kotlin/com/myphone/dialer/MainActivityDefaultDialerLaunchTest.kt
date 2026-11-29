package com.myphone.dialer

import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h914dp-xxhdpi")
class MainActivityDefaultDialerLaunchTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    @Test
    fun `launches default phone app chooser on startup when not holding ROLE_DIALER`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val roleManager = context.getSystemService(RoleManager::class.java)
        shadowOf(roleManager).addAvailableRole(RoleManager.ROLE_DIALER)

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            shadowOf(Looper.getMainLooper()).idle()
            composeRule.waitForIdle()

            scenario.onActivity { activity ->
                val started = shadowOf(activity).nextStartedActivityForResult
                assertNotNull("Expected default phone app chooser intent on launch", started)
                val expectedAction = roleManager.createRequestRoleIntent(RoleManager.ROLE_DIALER).action
                assertEquals(expectedAction, started!!.intent.action)
            }
        }
    }

    @Test
    fun `does not launch default phone app chooser when ROLE_DIALER is already held`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val roleManager = context.getSystemService(RoleManager::class.java)
        shadowOf(roleManager).addAvailableRole(RoleManager.ROLE_DIALER)
        shadowOf(roleManager).addHeldRole(RoleManager.ROLE_DIALER)

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            shadowOf(Looper.getMainLooper()).idle()
            composeRule.waitForIdle()

            scenario.onActivity { activity ->
                val started = shadowOf(activity).nextStartedActivityForResult
                // Any started activity for result here could only be runtime permissions, never ROLE_DIALER
                if (started != null) {
                    val roleIntentAction = roleManager.createRequestRoleIntent(RoleManager.ROLE_DIALER).action
                    assertTrueOrDiffers(started.intent.action, roleIntentAction)
                } else {
                    assertNull(started)
                }
            }
        }
    }

    @Test
    fun `ACTION_DIAL tel intent opens dialpad prefilled with phone number`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val roleManager = context.getSystemService(RoleManager::class.java)
        shadowOf(roleManager).addAvailableRole(RoleManager.ROLE_DIALER)
        shadowOf(roleManager).addHeldRole(RoleManager.ROLE_DIALER)

        val dialIntent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_DIAL
            data = Uri.parse("tel:+18005550199")
        }

        ActivityScenario.launch<MainActivity>(dialIntent).use {
            shadowOf(Looper.getMainLooper()).idle()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("+1 (800) 555-0199").assertIsDisplayed()
        }
    }

    private fun assertTrueOrDiffers(actualAction: String?, roleAction: String?) {
        if (actualAction == roleAction && roleAction != null) {
            throw AssertionError("Did not expect ROLE_DIALER chooser when role is already held, got $actualAction")
        }
    }
}
