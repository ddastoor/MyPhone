package com.myphone.dialer

import android.app.job.JobScheduler
import android.content.Intent
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.myphone.dialer.data.VaultCryptoCodec
import com.myphone.dialer.system.AutoBackup
import com.myphone.dialer.ui.components.AutoBackupDialog
import com.myphone.dialer.ui.components.autoBackupSummary
import com.myphone.dialer.ui.theme.MyPhoneTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.util.TimeZone
import javax.crypto.KeyGenerator

/** Automatic weekly backup: encrypted Vault file in a chosen folder, newest 4 kept, errors surfaced. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h914dp")
class AutoBackupTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val context get() = composeRule.activity.applicationContext
    private val tree = Uri.parse("content://com.android.externalstorage.documents/tree/primary%3ADocuments")

    /** Stand-in for the picked folder. */
    private class FakeFolder : AutoBackup.Folder {
        val files = linkedMapOf<String, ByteArrayOutputStream>()
        var failCreate = false
        override fun create(name: String): Pair<String, OutputStream> {
            check(!failCreate) { "denied" }
            val out = ByteArrayOutputStream()
            files[name] = out
            return name to out
        }
        override fun delete(id: String): Boolean = files.remove(id) != null
    }

    @Before
    fun testKey() {
        // Robolectric has no Android Keystore; the real app seals with a Keystore key.
        AutoBackup.Secrets.keyOverride = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
    }

    @Test
    fun `backups are named by date and time`() {
        assertEquals("MyPhone backup 2026-12-11 0315.myphone", AutoBackup.fileNameFor(1_796_958_900_000L))
    }

    @Test
    fun `turning on needs a real passphrase and schedules a weekly job that survives restarts`() {
        assertTrue(AutoBackup.turnOn(context, tree, "short").isFailure)
        assertFalse(AutoBackup.status(context).enabled)

        assertTrue(AutoBackup.turnOn(context, tree, "correct horse").isSuccess)
        val status = AutoBackup.status(context)
        assertTrue(status.enabled)
        assertEquals(tree.toString(), status.folderUri)
        val job = context.getSystemService(JobScheduler::class.java).getPendingJob(AutoBackup.JOB_ID)
        assertNotNull(job)
        assertTrue(job!!.isPeriodic)
        assertEquals(AutoBackup.INTERVAL_MILLIS, job.intervalMillis)
        assertTrue(job.isPersisted)
        assertTrue(job.isRequireBatteryNotLow)
    }

    @Test
    fun `a backup is the encrypted vault, readable with the passphrase`() {
        AutoBackup.turnOn(context, tree, "correct horse")
        val folder = FakeFolder()
        val name = AutoBackup.runNow(context, folder, nowMillis = 1_796_958_900_000L).getOrThrow()
        val content = folder.files.getValue(name).toString(Charsets.UTF_8)
        assertTrue(VaultCryptoCodec.isEncryptedEnvelope(content))
        val plain = VaultCryptoCodec.decrypt(content, "correct horse").getOrThrow()
        assertTrue(plain.trimStart().startsWith("{"))
        val status = AutoBackup.status(context)
        assertEquals(1_796_958_900_000L, status.lastBackupAtMillis)
        assertEquals(name, status.lastFileName)
        assertNull(status.lastError)
        assertTrue(autoBackupSummary(context).startsWith("On • last backup"))
    }

    @Test
    fun `only the newest four of MyPhone's own backups are kept`() {
        AutoBackup.turnOn(context, tree, "correct horse")
        val folder = FakeFolder()
        folder.files["Someone else's file.pdf"] = ByteArrayOutputStream()
        val week = AutoBackup.INTERVAL_MILLIS
        val names = (0 until 6).map { i -> AutoBackup.runNow(context, folder, nowMillis = 1_796_958_900_000L + i * week).getOrThrow() }
        assertEquals(setOf("Someone else's file.pdf") + names.takeLast(4), folder.files.keys)
    }

    @Test
    fun `a folder that can't be written is reported, and off means no backup`() {
        AutoBackup.turnOn(context, tree, "correct horse")
        val folder = FakeFolder().apply { failCreate = true }
        val result = AutoBackup.runNow(context, folder)
        assertEquals("Can't write to the backup folder. Choose it again.", result.exceptionOrNull()?.message)
        assertEquals("Can't write to the backup folder. Choose it again.", AutoBackup.status(context).lastError)
        assertTrue(autoBackupSummary(context).startsWith("Needs attention"))

        AutoBackup.turnOff(context)
        assertNull(context.getSystemService(JobScheduler::class.java).getPendingJob(AutoBackup.JOB_ID))
        assertEquals("Automatic backup is off", AutoBackup.runNow(context, FakeFolder()).exceptionOrNull()?.message)
        assertTrue(autoBackupSummary(context).startsWith("Off"))
    }

    @Test
    fun `the saved passphrase is sealed, and a tampered copy can't be opened`() {
        val sealed = AutoBackup.Secrets.seal("correct horse")
        assertFalse(sealed.contains("correct"))
        assertEquals("correct horse", AutoBackup.Secrets.open(sealed))
        val bytes = android.util.Base64.decode(sealed, android.util.Base64.NO_WRAP)
        bytes[bytes.size - 1] = (bytes[bytes.size - 1].toInt() xor 1).toByte()
        assertNull(AutoBackup.Secrets.open(android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)))
    }

    private val shot = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.01f))
    private fun screenshotPath(name: String): String {
        val baseDir = if (File("app/src/test").exists()) File("app/src/test/screenshots") else File("src/test/screenshots")
        return File(baseDir, name).path
    }

    @Test
    fun `setting up needs a folder and matching passphrases`() {
        composeRule.setContent { MyPhoneTheme(dynamicColor = false) { AutoBackupDialog(onDismiss = {}) } }
        composeRule.onNodeWithTag("auto_backup_turn_on").assertIsNotEnabled()
        composeRule.onNodeWithTag("auto_backup_passphrase").performTextInput("correct horse")
        composeRule.onNodeWithTag("auto_backup_confirm").performTextInput("correct horse")
        // Still no folder.
        composeRule.onNodeWithTag("auto_backup_turn_on").assertIsNotEnabled()
        composeRule.onNode(isDialog()).captureRoboImage(screenshotPath("auto_backup_setup.png"), roborazziOptions = shot)

        composeRule.onNodeWithTag("auto_backup_pick_folder").performClick()
        val picker = shadowOf(composeRule.activity).nextStartedActivityForResult?.intent
        assertEquals(Intent.ACTION_OPEN_DOCUMENT_TREE, picker?.action)
    }

    @Test
    fun `when on, it shows the last backup and offers Back up now`() {
        AutoBackup.turnOn(context, tree, "correct horse")
        AutoBackup.runNow(context, FakeFolder(), nowMillis = 1_796_958_900_000L)
        composeRule.setContent { MyPhoneTheme(dynamicColor = false) { AutoBackupDialog(onDismiss = {}) } }
        composeRule.onNodeWithTag("auto_backup_last").assertIsDisplayed()
        composeRule.onNodeWithText("Folder: Documents").assertIsDisplayed()
        composeRule.onNodeWithTag("auto_backup_now").assertIsEnabled()
        composeRule.onNode(isDialog()).captureRoboImage(screenshotPath("auto_backup_on.png"), roborazziOptions = shot)

        composeRule.onNodeWithTag("auto_backup_turn_off").performClick()
        composeRule.onNodeWithTag("auto_backup_turn_on").assertIsDisplayed()
        assertFalse(AutoBackup.status(context).enabled)
    }
}
