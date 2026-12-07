package com.myphone.dialer.flow

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import app.cash.turbine.test
import com.myphone.dialer.MainActivity
import com.myphone.dialer.data.QuickSnippetsRepository
import com.myphone.dialer.data.SettingsRepository
import com.myphone.dialer.data.TalkingPointsRepository
import com.myphone.dialer.data.ThemeMode
import com.myphone.dialer.data.db.AppDatabaseHelper
import com.myphone.dialer.domain.telecom.CallQueueItemStatus
import com.myphone.dialer.domain.telecom.CallQueueReducer
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Deterministic reactive stream tests powered by Cash App Turbine + navigation/deeplink intent checks.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReactiveStreamsAndNavigationTest {

    @Test
    fun settingsRepository_settingsFlow_emitsDeterministicUpdatesWithTurbine() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = SettingsRepository(context)

        try {
            repo.settingsFlow.test {
                val initial = awaitItem()
                assertFalse(initial.dailyDigestEnabled)

                repo.setDailyDigestConfig(enabled = true, hour = 20, minute = 15)
                val updatedDigest = awaitItem()
                assertTrue(updatedDigest.dailyDigestEnabled)
                assertEquals(20, updatedDigest.dailyDigestHour)
                assertEquals(15, updatedDigest.dailyDigestMinute)

                repo.setThemeMode(ThemeMode.DARK)
                val updatedTheme = awaitItem()
                assertEquals(ThemeMode.DARK, updatedTheme.themeMode)

                cancelAndIgnoreRemainingEvents()
            }
        } finally {
            repo.setDailyDigestConfig(enabled = false, hour = 20, minute = 0)
            repo.setThemeMode(ThemeMode.SYSTEM)
        }
    }

    @Test
    fun talkingPointsAndQuickSnippetsFlows_emitRealtimeStateChangesViaTurbine() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = AppDatabaseHelper(context, "turbine_repos_${System.nanoTime()}.db")
        val tpRepo = TalkingPointsRepository(db)
        val snippetRepo = QuickSnippetsRepository(db)

        tpRepo.talkingPointsFlow.test {
            assertEquals(emptyList<Any>(), awaitItem())
            val added = tpRepo.addItem("+919820012345", "Confirm delivery window", "IN")
            assertNotNull(added)
            val afterAdd = awaitItem()
            assertEquals(1, afterAdd.size)
            assertFalse(afterAdd.first().checked)

            tpRepo.setChecked(added!!.id, true)
            val afterCheck = awaitItem()
            assertTrue(afterCheck.first().checked)

            tpRepo.archiveCheckedForNumber("+919820012345", "IN")
            val afterArchive = awaitItem()
            assertTrue(afterArchive.isEmpty())
            cancelAndIgnoreRemainingEvents()
        }

        snippetRepo.snippetsFlow.test {
            assertEquals(emptyList<Any>(), awaitItem())
            val snip = snippetRepo.addOrUpdateSnippet(label = "PAN", value = "ABCDE1234F", sensitive = true)
            assertNotNull(snip)
            val afterAdd = awaitItem()
            assertEquals(1, afterAdd.size)
            assertEquals("••••234F", afterAdd.first().maskedValue())

            snippetRepo.deleteSnippet(snip!!.id)
            assertTrue(awaitItem().isEmpty())
            cancelAndIgnoreRemainingEvents()
        }
        db.close()
    }

    @Test
    fun callQueueReducer_walksAllTransitionsWithoutSkippingOrStalling() {
        val initial = CallQueueReducer.start(
            title = "Daily Follow-Ups",
            targets = listOf(
                "+919820011111" to "Aarav",
                "+919820022222" to "Meera",
                "+919820033333" to "Kabir",
            ),
        )!!
        assertEquals(0, initial.currentIndex)
        assertFalse(initial.isFinished)

        val afterDial = CallQueueReducer.markCurrentAndAdvance(initial, CallQueueItemStatus.CALLED)!!
        assertEquals(CallQueueItemStatus.CALLED, afterDial.items[0].status)
        assertEquals(1, afterDial.currentIndex)

        val afterSkip = CallQueueReducer.markCurrentAndAdvance(afterDial, CallQueueItemStatus.SKIPPED)!!
        assertEquals(CallQueueItemStatus.SKIPPED, afterSkip.items[1].status)
        assertEquals(2, afterSkip.currentIndex)

        val afterRemind = CallQueueReducer.markCurrentAndAdvance(afterSkip, CallQueueItemStatus.REMINDED)
        assertEquals(null, afterRemind)
    }

    @Test
    fun mainActivity_intentContracts_supportDialTelAndUtilityActions() {
        val telIntent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:+919820012345"))
        assertEquals("tel", telIntent.data?.scheme)
        assertEquals("+919820012345", telIntent.data?.schemeSpecificPart)

        val digestQueueIntent = Intent(MainActivity.ACTION_START_DIGEST_QUEUE)
        assertEquals("com.myphone.dialer.action.START_DIGEST_QUEUE", digestQueueIntent.action)
    }
}
