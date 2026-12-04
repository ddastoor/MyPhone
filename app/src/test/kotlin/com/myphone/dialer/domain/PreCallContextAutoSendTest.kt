package com.myphone.dialer.domain

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.net.Uri
import android.os.Build
import android.telecom.TelecomManager
import android.telephony.SmsManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.myphone.dialer.domain.telecom.PreCallContextChannel
import com.myphone.dialer.domain.telecom.PreCallContextHelper
import com.myphone.dialer.telecom.CallNotificationActionReceiver
import com.myphone.dialer.telecom.CallNotificationManager
import com.myphone.dialer.ui.components.PreCallContextDialog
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PreCallContextAutoSendTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun registerWhatsAppHandler(
        context: Context,
        intent: Intent,
        pkg: String = "com.whatsapp",
    ) {
        val resolveInfo = ResolveInfo().apply {
            activityInfo = ActivityInfo().apply {
                packageName = pkg
                name = "$pkg.Conversation"
                enabled = true
                exported = true
            }
        }
        shadowOf(context.packageManager).addResolveInfoForIntent(intent, resolveInfo)
    }

    @Test
    fun `AndroidManifest declares SEND_SMS while keeping zero INTERNET or QUERY_ALL_PACKAGES`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pm = context.packageManager
        val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(
                context.packageName,
                PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()),
            )
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
        }
        val requested = pkgInfo.requestedPermissions?.toSet().orEmpty()
        assertTrue("Manifest must declare SEND_SMS", Manifest.permission.SEND_SMS in requested)
        assertFalse("Manifest must never declare INTERNET", Manifest.permission.INTERNET in requested)
        assertFalse(
            "Manifest must never declare QUERY_ALL_PACKAGES",
            "android.permission.QUERY_ALL_PACKAGES" in requested,
        )
    }

    @Test
    fun `Call with Context SMS sends single and multipart SMS directly via SmsManager and places call without opening SMS composer`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).grantPermissions(Manifest.permission.SEND_SMS)
        @Suppress("DEPRECATION")
        val smsManager = app.getSystemService(SmsManager::class.java) ?: SmsManager.getDefault()

        val launchedActivities = mutableListOf<Intent>()
        val placedCalls = mutableListOf<String>()
        val feedbacks = mutableListOf<String>()
        val wrapper = object : ContextWrapper(app) {
            override fun startActivity(intent: Intent) {
                launchedActivities += intent
            }
        }

        try {
            shadowOf(smsManager).clearLastSentTextMessageParams()
            shadowOf(smsManager).clearLastSentMultipartTextMessageParams()

            // Single-part SMS
            val ok = PreCallContextHelper.dispatchAndCall(
                context = wrapper,
                rawNumber = "09876543210",
                contextText = "Urgent - please pick up",
                channel = PreCallContextChannel.SMS,
                defaultCountryIso = "IN",
                onPlaceCall = { placedCalls += it },
                onFeedback = { feedbacks += it },
            )
            assertTrue(ok)
            assertTrue("Direct SMS must NOT open an SMS composer activity", launchedActivities.isEmpty())
            assertEquals(listOf("09876543210"), placedCalls)
            assertEquals(listOf(PreCallContextHelper.MSG_SMS_SENT_CALLING), feedbacks)

            val sentParams = shadowOf(smsManager).lastSentTextMessageParams
            assertNotNull("Expected SmsManager.sendTextMessage to be called", sentParams)
            assertEquals("+919876543210", sentParams.destinationAddress)
            assertEquals("Calling now: Urgent - please pick up", sentParams.text)

            // Multipart (>160 chars) SMS
            shadowOf(smsManager).clearLastSentTextMessageParams()
            shadowOf(smsManager).clearLastSentMultipartTextMessageParams()
            placedCalls.clear()
            feedbacks.clear()
            val longNote = "Urgent document signature needed at the gate ".repeat(5).trim()
            assertTrue(longNote.length > 160)

            assertTrue(
                PreCallContextHelper.dispatchAndCall(
                    context = wrapper,
                    rawNumber = "09876543210",
                    contextText = longNote,
                    channel = PreCallContextChannel.SMS,
                    defaultCountryIso = "IN",
                    onPlaceCall = { placedCalls += it },
                    onFeedback = { feedbacks += it },
                )
            )
            assertTrue(launchedActivities.isEmpty())
            assertEquals(listOf("09876543210"), placedCalls)
            val multipartParams = shadowOf(smsManager).lastSentMultipartTextMessageParams
            assertNotNull("Expected SmsManager.sendMultipartTextMessage for long context", multipartParams)
            assertEquals("+919876543210", multipartParams.destinationAddress)
            assertTrue(multipartParams.parts.size > 1)
            assertNull(shadowOf(smsManager).lastSentTextMessageParams)
        } finally {
            shadowOf(app).denyPermissions(Manifest.permission.SEND_SMS)
            shadowOf(smsManager).clearLastSentTextMessageParams()
            shadowOf(smsManager).clearLastSentMultipartTextMessageParams()
        }
    }

    @Test
    fun `Call with Context WhatsApp opens pre-filled chat without hijacking with immediate call and posts 1-tap Call Now banner`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).grantPermissions(Manifest.permission.CALL_PHONE)
        val nm = app.getSystemService(NotificationManager::class.java)
        val telecomManager = app.getSystemService(TelecomManager::class.java)

        val expectedMsg = "Calling now: Quick 2-min question"
        val waUri = Uri.parse(
            "whatsapp://send?phone=919876543210&text=${Uri.encode(expectedMsg)}",
        )
        registerWhatsAppHandler(app, Intent(Intent.ACTION_VIEW, waUri).setPackage("com.whatsapp"))

        val launched = mutableListOf<Intent>()
        val placedCalls = mutableListOf<String>()
        val feedbacks = mutableListOf<String>()
        val wrapper = object : ContextWrapper(app) {
            override fun startActivity(intent: Intent) {
                launched += intent
            }
        }

        try {
            nm.cancelAll()
            val ok = PreCallContextHelper.dispatchAndCall(
                context = wrapper,
                rawNumber = "09876543210",
                contextText = "Quick 2-min question",
                channel = PreCallContextChannel.WHATSAPP,
                defaultCountryIso = "IN",
                onPlaceCall = { placedCalls += it },
                onFeedback = { feedbacks += it },
                displayName = "Priya",
            )
            assertTrue(ok)
            assertTrue(
                "Must NOT immediately call onPlaceCall while user is tapping Send in WhatsApp",
                placedCalls.isEmpty(),
            )
            assertEquals(1, launched.size)
            assertEquals("com.whatsapp", launched.single().`package`)
            assertEquals(expectedMsg, launched.single().data?.getQueryParameter("text"))
            assertEquals(PreCallContextHelper.MSG_WHATSAPP_CALL_NOW_HINT, feedbacks.last())

            // Verify Ready-to-call banner with Call Now + Cancel actions
            val notifs = shadowOf(nm).allNotifications
            assertEquals(1, notifs.size)
            val notif = notifs.single()
            assertEquals("Ready to call Priya", notif.extras.getString("android.title"))
            val text = notif.extras.getString("android.text").orEmpty()
            assertTrue(text.contains(expectedMsg))
            assertEquals(listOf("Call Now", "Cancel"), notif.actions.map { it.title.toString() })

            // Tapping Call Now places the call and clears the banner
            val callNowPending = notif.actions[0].actionIntent
            val actionIntent = shadowOf(callNowPending).savedIntent
            val beforeCalls = shadowOf(telecomManager).allOutgoingCalls.size
            CallNotificationActionReceiver().onReceive(app, actionIntent)

            assertEquals(beforeCalls + 1, shadowOf(telecomManager).allOutgoingCalls.size)
            assertTrue(shadowOf(nm).allNotifications.isEmpty())
        } finally {
            nm.cancelAll()
            shadowOf(app).denyPermissions(Manifest.permission.CALL_PHONE)
        }
    }

    @Test
    fun `PreCallContextDialog updates channel helper copy and action button labels dynamically without emojis`() {
        var submitted: Triple<PreCallContextChannel, String, String>? = null

        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                PreCallContextDialog(
                    rawNumber = "+919876543210",
                    displayName = "Priya",
                    defaultCountryIso = "IN",
                    onDismiss = {},
                    onSendAndCall = { ch, msg, num ->
                        submitted = Triple(ch, msg, num)
                    },
                )
            }
        }

        // Default SMS mode
        composeRule.onNodeWithTag("pre_call_context_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("pre_call_channel_helper_text").assertTextContains(
            "Sends SMS automatically in the background",
            substring = true,
        )
        composeRule.onNodeWithTag("pre_call_send_and_dial_button").assertTextContains("Send SMS & Call")

        // Switch to WhatsApp mode
        composeRule.onNodeWithTag("pre_call_channel_whatsapp").performClick()
        composeRule.onNodeWithTag("pre_call_channel_helper_text").assertTextContains(
            "Opens WhatsApp pre-filled",
            substring = true,
        )
        composeRule.onNodeWithTag("pre_call_send_and_dial_button").assertTextContains("Open WhatsApp & Call")
        composeRule.onNodeWithText("Open WhatsApp & Call").performClick()

        assertEquals(PreCallContextChannel.WHATSAPP, submitted?.first)
        assertEquals("+919876543210", submitted?.third)
    }
}
