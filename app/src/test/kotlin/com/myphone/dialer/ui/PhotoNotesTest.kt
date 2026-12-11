package com.myphone.dialer.ui

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Looper
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.myphone.dialer.data.PhotoNotesStore
import com.myphone.dialer.domain.export.DocumentShareHelper
import com.myphone.dialer.ui.tabs.CallNoteEditDialog
import com.myphone.dialer.ui.theme.MyPhoneTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Photos on a call note: stored per call, shrunk, shown in the note dialog, deletable. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h914dp")
class PhotoNotesTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context get() = composeRule.activity.applicationContext
    private val number = "+91 98200 11223"
    private val callAt = 1_765_000_000_000L

    private fun writeImage(file: File, width: Int, height: Int, color: Int = Color.rgb(30, 120, 200)) {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
    }

    private fun waitFor(condition: () -> Boolean) {
        composeRule.waitUntil(5_000) {
            shadowOf(Looper.getMainLooper()).idle()
            condition()
        }
    }

    @Test
    fun `photos belong to one call and come back in the order they were added`() {
        val first = PhotoNotesStore.newPhotoFile(context, number, callAt, nowMillis = 1_000L)
        writeImage(first, 40, 30)
        val second = PhotoNotesStore.newPhotoFile(context, number, callAt, nowMillis = 2_000L)
        writeImage(second, 40, 30)
        val otherCall = PhotoNotesStore.newPhotoFile(context, number, callAt + 60_000L, nowMillis = 1_500L)
        writeImage(otherCall, 40, 30)
        // An empty file (camera cancelled) is ignored.
        PhotoNotesStore.newPhotoFile(context, number, callAt, nowMillis = 3_000L).writeBytes(ByteArray(0))

        assertEquals(listOf(first.name, second.name), PhotoNotesStore.photosFor(context, "+919820011223", callAt).map { it.name })
        assertEquals("919820011223_${callAt}_1000.jpg", first.name)
        assertEquals(1, PhotoNotesStore.photosFor(context, number, callAt + 60_000L).size)
        assertEquals(mapOf("919820011223_$callAt" to 3, "919820011223_${callAt + 60_000L}" to 1), PhotoNotesStore.countsByCall(context))
    }

    @Test
    fun `two photos in the same millisecond get different files`() {
        val a = PhotoNotesStore.newPhotoFile(context, number, callAt, nowMillis = 5_000L)
        a.writeBytes(byteArrayOf(1))
        val b = PhotoNotesStore.newPhotoFile(context, number, callAt, nowMillis = 5_000L)
        assertTrue(a.name != b.name)
    }

    @Test
    fun `a picked photo is copied in and shrunk to 2048 pixels`() {
        val source = File(context.cacheDir, "big.jpg")
        writeImage(source, 4096, 3072)
        val added = PhotoNotesStore.importFrom(context, Uri.fromFile(source), number, callAt)
        assertNotNull(added)
        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeFile(added!!.path, bounds)
        assertEquals(2048, bounds.outWidth)
        assertEquals(1536, bounds.outHeight)
        assertEquals(PhotoNotesStore.DIR_NAME, added.parentFile?.name)
    }

    @Test
    fun `something that isn't an image is refused`() {
        val source = File(context.cacheDir, "not-an-image.jpg").apply { writeText("hello") }
        assertEquals(null, PhotoNotesStore.importFrom(context, Uri.fromFile(source), number, callAt))
        assertTrue(PhotoNotesStore.photosFor(context, number, callAt).isEmpty())
    }

    @Test
    fun `a cancelled camera leaves nothing behind, and only photo notes can be deleted`() {
        val empty = PhotoNotesStore.newPhotoFile(context, number, callAt).apply { writeBytes(ByteArray(0)) }
        assertFalse(PhotoNotesStore.finishCapture(empty))
        assertFalse(empty.exists())

        val elsewhere = File(context.filesDir, "keep.jpg").apply { writeBytes(byteArrayOf(1)) }
        assertFalse(PhotoNotesStore.delete(elsewhere))
        assertTrue(elsewhere.exists())
    }

    private fun showDialog() {
        composeRule.setContent {
            MyPhoneTheme(dynamicColor = false) {
                CallNoteEditDialog(
                    initialNote = "Whiteboard from the site visit",
                    onDismiss = {},
                    onSave = {},
                    photoNumber = number,
                    photoCallTimestampMillis = callAt,
                )
            }
        }
    }

    @Test
    fun `the note dialog shows the call's photos and opens one full screen`() {
        val photo = PhotoNotesStore.newPhotoFile(context, number, callAt, nowMillis = 1_000L)
        writeImage(photo, 300, 200)
        showDialog()
        waitFor { composeRule.onAllNodes(androidx.compose.ui.test.hasTestTag("call_photo_${photo.nameWithoutExtension}")).fetchSemanticsNodes().isNotEmpty() }
        composeRule.onNodeWithText("Photos (1)").assertIsDisplayed()
        composeRule.onNodeWithTag("call_photo_${photo.nameWithoutExtension}").performScrollTo().performClick()
        composeRule.onNodeWithTag("call_photo_viewer").assertIsDisplayed()

        composeRule.onNodeWithTag("call_photo_delete").performClick()
        waitFor { composeRule.onAllNodes(androidx.compose.ui.test.hasText("Photos")).fetchSemanticsNodes().isNotEmpty() }
        assertFalse(photo.exists())
    }

    @Test
    fun `Camera asks the camera app to save straight into MyPhone's private folder`() {
        DocumentShareHelper.evictFileProviderCache("${context.packageName}.fileprovider")
        showDialog()
        composeRule.onNodeWithTag("call_photo_take").performScrollTo().performClick()
        val started = shadowOf(composeRule.activity).nextStartedActivityForResult?.intent
        assertEquals(MediaStore.ACTION_IMAGE_CAPTURE, started?.action)
        @Suppress("DEPRECATION")
        val output = started?.getParcelableExtra<Uri>(MediaStore.EXTRA_OUTPUT)
        assertEquals("${context.packageName}.fileprovider", output?.authority)
        assertTrue(output!!.path!!.startsWith("/photo_notes/919820011223_${callAt}_"))
    }

    @Test
    fun noteDialogWithPhotosScreenshot() {
        listOf(Color.rgb(30, 120, 200), Color.rgb(220, 150, 40), Color.rgb(60, 160, 90)).forEachIndexed { i, c ->
            writeImage(PhotoNotesStore.newPhotoFile(context, number, callAt, nowMillis = 1_000L + i), 300, 200, c)
        }
        showDialog()
        waitFor { composeRule.onAllNodes(androidx.compose.ui.test.hasText("Photos (3)")).fetchSemanticsNodes().isNotEmpty() }
        composeRule.waitForIdle()
        val baseDir = if (File("app/src/test").exists()) File("app/src/test/screenshots") else File("src/test/screenshots")
        composeRule.onNode(isDialog()).captureRoboImage(
            File(baseDir, "call_note_with_photos.png").path,
            roborazziOptions = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.01f)),
        )
    }
}
