package com.myphone.dialer.system

import android.Manifest
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.biometrics.BiometricPrompt
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.myphone.dialer.data.ThemeMode
import com.myphone.dialer.ui.components.GuestDialerOverlayScreen
import com.myphone.dialer.ui.theme.MyPhoneTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h640dp-xxhdpi")
class BiometricPrivacyAndGuestLockTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun manifest_declaresUseBiometricPermission_andNeverDeclaresInternet() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        @Suppress("DEPRECATION")
        val pkgInfo = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_PERMISSIONS,
        )
        val permissions = pkgInfo.requestedPermissions?.toSet().orEmpty()
        assertTrue(
            "AndroidManifest.xml must declare android.permission.USE_BIOMETRIC to prevent Guest Dialer / Hub lockouts",
            Manifest.permission.USE_BIOMETRIC in permissions,
        )
        assertFalse(
            "App must remain 100% offline with zero INTERNET permission",
            Manifest.permission.INTERNET in permissions,
        )
    }

    @Test
    fun biometricPrivacyHelper_fallsBackToDeviceCredentialIntent_whenDeviceSecureAndBiometricUnavailable() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val keyguard = context.getSystemService(KeyguardManager::class.java)
        val shadowKeyguard = Shadows.shadowOf(keyguard)
        shadowKeyguard.setIsDeviceSecure(true)

        // Even when BiometricPrompt cannot be used (e.g., permission denied or OEM hardware error),
        // authenticate() must fall back to KeyguardManager's Confirm Device Credential intent rather than locking out.
        var succeededDirectly = false
        var fallbackIntent: Intent? = null
        var failureMessage: String? = null

        BiometricPrivacyHelper.authenticate(
            context = context,
            title = "Unlock MyPhone",
            subtitle = "Exit Guest Dialer Mode",
            onSuccess = { succeededDirectly = true },
            onLaunchDeviceCredentialFallback = { fallbackIntent = it },
            onFailure = { failureMessage = it },
        )

        assertFalse("Must not bypass PIN directly on a secured device", succeededDirectly)
        assertNotNull("Must launch KeyguardManager PIN/pattern fallback intent", fallbackIntent)
        assertNull("Should not report lockout error when fallback intent launches", failureMessage)
    }

    @Test
    fun biometricPrivacyHelper_classifiesUserCancelDistinctFromHardwareAndLockoutErrors() {
        assertTrue(BiometricPrivacyHelper.isUserCancelledError(BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED))
        assertTrue(BiometricPrivacyHelper.isUserCancelledError(BiometricPrompt.BIOMETRIC_ERROR_CANCELED))
        assertTrue(BiometricPrivacyHelper.isUserCancelledError(13))

        assertFalse(BiometricPrivacyHelper.isUserCancelledError(BiometricPrompt.BIOMETRIC_ERROR_HW_UNAVAILABLE))
        assertFalse(BiometricPrivacyHelper.isUserCancelledError(BiometricPrompt.BIOMETRIC_ERROR_NO_BIOMETRICS))
        assertFalse(BiometricPrivacyHelper.isUserCancelledError(BiometricPrompt.BIOMETRIC_ERROR_LOCKOUT))
        assertFalse(BiometricPrivacyHelper.isUserCancelledError(BiometricPrompt.BIOMETRIC_ERROR_LOCKOUT_PERMANENT))
    }

    @Test
    fun biometricPrivacyHelper_unsecuredDevice_reportsUnavailableAndNoFallbackIntent() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val keyguard = context.getSystemService(KeyguardManager::class.java)
        Shadows.shadowOf(keyguard).setIsDeviceSecure(false)

        assertFalse(BiometricPrivacyHelper.isDeviceSecure(context))
        assertNull(
            BiometricPrivacyHelper.createDeviceCredentialFallbackIntent(
                context = context,
                title = "Unlock",
                subtitle = "Exit Guest Dialer Mode",
            ),
        )
    }

    @Test
    fun guestDialerOverlay_compactScreen_keepsCallButtonUnclippedAndSupportsLongPressZeroPlus() {
        var dialed: String? = null
        composeRule.setContent {
            MyPhoneTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                GuestDialerOverlayScreen(
                    onPlaceCall = { dialed = it },
                    onRequestUnlock = {},
                )
            }
        }
        composeRule.waitForIdle()

        val rootBounds = composeRule.onNodeWithTag("guest_dialer_overlay").getUnclippedBoundsInRoot()
        val callBounds = composeRule.onNodeWithTag("guest_dialer_call_button")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        assertTrue(
            "Guest Dialer Call FAB bottom (${callBounds.bottom}) must stay cleanly inside root bottom (${rootBounds.bottom})",
            callBounds.bottom <= rootBounds.bottom - 4.dp,
        )

        // Long-press 0 inserts '+' for international dialing
        composeRule.onNodeWithTag("guest_dialer_key_0").performTouchInput { longClick() }
        composeRule.onNodeWithTag("guest_dialer_key_9").performClick()
        composeRule.onNodeWithTag("guest_dialer_key_1").performClick()
        composeRule.onNodeWithTag("guest_dialer_call_button").performClick()
        assertEquals("+91", dialed)
    }
}
