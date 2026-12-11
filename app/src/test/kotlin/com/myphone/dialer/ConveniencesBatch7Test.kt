package com.myphone.dialer

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.media.AudioManager
import android.net.Uri
import android.os.Looper
import android.telephony.ServiceState
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.myphone.dialer.data.ContactPhone
import com.myphone.dialer.data.ContactPhotoWriter
import com.myphone.dialer.data.PhoneContact
import com.myphone.dialer.telecom.MusicResumer
import com.myphone.dialer.telecom.SignalCheck
import com.myphone.dialer.ui.components.ContactPhotoPickDialog
import com.myphone.dialer.ui.components.NoSignalCallDialog
import com.myphone.dialer.ui.theme.MyPhoneTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Batch 7: use as contact photo, resume music after calls, no-signal fallback. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h914dp")
class ConveniencesBatch7Test {

    @get:Rule
    val composeRule = createComposeRule()

    private val app: MyPhoneApplication get() = ApplicationProvider.getApplicationContext()
    private val shot = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.01f))
    private fun screenshotPath(name: String): String {
        val baseDir = if (File("app/src/test").exists()) File("app/src/test/screenshots") else File("src/test/screenshots")
        return File(baseDir, name).path
    }

    private fun image(width: Int, height: Int): File = File(app.cacheDir, "source_${width}x$height.jpg").apply {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(200, 120, 60)) }
        outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
    }

    // --- Use as contact photo ------------------------------------------------------------------------

    @Test
    fun `a picture is cropped to a centred square no bigger than 720`() {
        assertTrue(ContactPhotoWriter.preparePending(app, Uri.fromFile(image(2000, 1200))))
        val out = BitmapFactory.decodeFile(ContactPhotoWriter.pendingFile(app).path)
        assertEquals(720, out.width)
        assertEquals(720, out.height)

        assertTrue(ContactPhotoWriter.preparePending(app, Uri.fromFile(image(500, 300))))
        val small = BitmapFactory.decodeFile(ContactPhotoWriter.pendingFile(app).path)
        assertEquals(300, small.width)
        assertEquals(300, small.height)
    }

    @Test
    fun `Use as from the gallery hands the photo to MyPhone to pick the contact`() {
        // As Gallery hands it over: a content:// picture from another app.
        val picture = image(800, 800)
        val galleryUri = Uri.parse("content://media/external/images/media/42")
        shadowOf(app.contentResolver).registerInputStreamSupplier(galleryUri) { picture.inputStream() }
        val attach = Intent(Intent.ACTION_ATTACH_DATA).setDataAndType(galleryUri, "image/jpeg")
        val activity = Robolectric.buildActivity(SetContactPhotoActivity::class.java, attach).create().get()
        val deadline = System.currentTimeMillis() + 5_000
        var forwarded: Intent? = null
        while (forwarded == null && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            forwarded = shadowOf(activity).nextStartedActivity
            if (forwarded == null) Thread.sleep(20)
        }
        assertEquals(MainActivity.ACTION_SET_CONTACT_PHOTO, forwarded?.action)
        assertTrue(ContactPhotoWriter.pendingFile(app).exists())

        val matches = app.packageManager.queryIntentActivities(
            Intent(Intent.ACTION_ATTACH_DATA).setType("image/jpeg").setPackage(app.packageName),
            0,
        )
        assertTrue(matches.any { it.activityInfo.name == SetContactPhotoActivity::class.java.name })
    }

    @Test
    fun `without contacts access nothing is written`() {
        ContactPhotoWriter.preparePending(app, Uri.fromFile(image(800, 800)))
        assertFalse(ContactPhotoWriter.apply(app, contactId = 1L))
        assertTrue(ContactPhotoWriter.pendingFile(app).exists())
    }

    @Test
    fun `the picker searches contacts and skips phone-only ones`() {
        ContactPhotoWriter.preparePending(app, Uri.fromFile(image(800, 800)))
        val picked = mutableListOf<Long>()
        val people = listOf(
            PhoneContact(1, "Aarav Shah", listOf(ContactPhone("+919820011223"))),
            PhoneContact(2, "Diya Rao", listOf(ContactPhone("+919811144556")), nicknames = listOf("Didi")),
            PhoneContact(3, "Courier (temporary)", listOf(ContactPhone("+919800000000")), isLocalOnly = true),
        )
        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                ContactPhotoPickDialog(photo = ContactPhotoWriter.pendingFile(app), contacts = people, onPick = { picked += it.id }, onDismiss = {})
            }
        }
        composeRule.onNodeWithText("Courier (temporary)").assertDoesNotExist()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodes(androidx.compose.ui.test.hasTestTag("contact_photo_preview")).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNode(isDialog()).captureRoboImage(screenshotPath("contact_photo_pick.png"), roborazziOptions = shot)
        composeRule.onNodeWithTag("contact_photo_search").performTextInput("didi")
        composeRule.onNodeWithTag("contact_photo_pick_1").assertDoesNotExist()
        composeRule.onNodeWithTag("contact_photo_pick_2").performClick()
        assertEquals(listOf(2L), picked)
    }

    // --- Resume music after calls ------------------------------------------------------------------

    private val audio get() = shadowOf(app.getSystemService(AudioManager::class.java))

    @Test
    fun `music that was playing before the call is resumed after the last call ends`() {
        audio.setIsMusicActive(true)
        MusicResumer.onCallAdded(app, callCount = 1)
        audio.setIsMusicActive(false) // paused for the call
        MusicResumer.onCallAdded(app, callCount = 2) // a second call doesn't change what was playing
        assertTrue(MusicResumer.wasPlaying)

        MusicResumer.onAllCallsEnded(app, enabled = true)
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(MusicResumer.RESUME_DELAY_MILLIS + 100))
        assertEquals(1, MusicResumer.resumesSent)
    }

    @Test
    fun `nothing is started when nothing was playing, when it's off, or when the app already resumed`() {
        audio.setIsMusicActive(false)
        MusicResumer.onCallAdded(app, callCount = 1)
        MusicResumer.onAllCallsEnded(app, enabled = true)
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(3))
        assertEquals(0, MusicResumer.resumesSent)

        audio.setIsMusicActive(true)
        MusicResumer.onCallAdded(app, callCount = 1)
        MusicResumer.onAllCallsEnded(app, enabled = false)
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(3))
        assertEquals(0, MusicResumer.resumesSent)

        MusicResumer.onCallAdded(app, callCount = 1)
        MusicResumer.onAllCallsEnded(app, enabled = true) // music is still active: the app resumed by itself
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(3))
        assertEquals(0, MusicResumer.resumesSent)
    }

    // --- No-signal fallback -------------------------------------------------------------------------

    @Test
    fun `no signal means every SIM is without service, and unknown is not no signal`() {
        assertTrue(SignalCheck.noServiceIn(listOf(ServiceState.STATE_OUT_OF_SERVICE, ServiceState.STATE_EMERGENCY_ONLY)))
        assertFalse(SignalCheck.noServiceIn(listOf(ServiceState.STATE_OUT_OF_SERVICE, ServiceState.STATE_IN_SERVICE)))
        assertFalse(SignalCheck.noServiceIn(emptyList()))
        assertFalse(SignalCheck.hasNoMobileService(app))
    }

    @Test
    fun `the no-signal dialog offers call anyway, WhatsApp and Meet`() {
        val taps = mutableListOf<String>()
        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                NoSignalCallDialog(
                    callee = "Aarav Shah",
                    onCallAnyway = { taps += "call" },
                    onWhatsApp = { taps += "whatsapp" },
                    onMeet = { taps += "meet" },
                    onDontAskAgain = { taps += "never" },
                    onDismiss = { taps += "cancel" },
                )
            }
        }
        composeRule.onNodeWithText("No mobile signal").assertIsDisplayed()
        composeRule.onNode(isDialog()).captureRoboImage(screenshotPath("no_signal_dialog.png"), roborazziOptions = shot)
        composeRule.onNodeWithTag("no_signal_whatsapp").performClick()
        composeRule.onNodeWithTag("no_signal_call_anyway").performClick()
        composeRule.onNodeWithTag("no_signal_meet").performClick()
        composeRule.onNodeWithTag("no_signal_dont_ask").performClick()
        assertEquals(listOf("whatsapp", "call", "meet", "never"), taps)
        assertNull(SignalCheck.override)
    }
}
