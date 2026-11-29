package com.myphone.dialer.telecom

import android.telecom.Connection
import android.telecom.TelecomManager
import com.myphone.dialer.MyPhoneApplication
import com.myphone.dialer.data.AddRuleResult
import com.myphone.dialer.domain.blocking.BlockDecision
import com.myphone.dialer.domain.calllog.CallDirectionType
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h914dp-xxhdpi")
class CallBlockingServiceIntegrationTest {

    private lateinit var app: MyPhoneApplication
    private lateinit var service: PhoneCallScreeningService

    @Before
    fun setUp() {
        app = RuntimeEnvironment.getApplication() as MyPhoneApplication
        service = Robolectric.buildService(PhoneCallScreeningService::class.java).create().get()
        app.container.blockedNumbersRepository.getRulesSnapshot().forEach {
            app.container.blockedNumbersRepository.deleteRule(it.id)
        }
        app.container.blockedNumbersRepository.clearBlockedLogs()
        runBlocking {
            app.container.settingsRepository.setDefaultCountryIsoOverride("US")
            app.container.settingsRepository.setBlockUnknownPrivate(false)
        }
    }

    @Test
    fun `PhoneCallScreeningService blocks matching star and question-mark rules and records audit log`() {
        val r1 = app.container.blockedNumbersRepository.addRule("+1800*", "Toll free")
        val r2 = app.container.blockedNumbersRepository.addRule("555????", "Seven digit spam")
        assertTrue(r1 is AddRuleResult.Success)
        assertTrue(r2 is AddRuleResult.Success)

        val (decision1, response1) = service.screenCallValues(
            rawHandle = "+18005551234",
            isIncoming = true,
            presentation = TelecomManager.PRESENTATION_ALLOWED,
            verificationStatus = Connection.VERIFICATION_STATUS_NOT_VERIFIED,
        )
        assertTrue(decision1 is BlockDecision.Blocked)
        assertTrue(response1.disallowCall)
        assertTrue(response1.rejectCall)
        assertTrue(response1.silenceCall)
        assertTrue(response1.skipNotification)
        assertFalse(response1.skipCallLog)

        val (decision2, response2) = service.screenCallValues(
            rawHandle = "5550199",
            isIncoming = true,
            presentation = TelecomManager.PRESENTATION_ALLOWED,
            verificationStatus = Connection.VERIFICATION_STATUS_NOT_VERIFIED,
        )
        assertTrue(decision2 is BlockDecision.Blocked)
        assertTrue(response2.disallowCall)

        // Allowed number passes through cleanly
        val (allowedDecision, allowedResponse) = service.screenCallValues(
            rawHandle = "+14158880001",
            isIncoming = true,
            presentation = TelecomManager.PRESENTATION_ALLOWED,
            verificationStatus = Connection.VERIFICATION_STATUS_PASSED,
        )
        assertEquals(BlockDecision.Allowed, allowedDecision)
        assertFalse(allowedResponse.disallowCall)
        assertFalse(allowedResponse.rejectCall)

        // Verify rule match count and CallLogRepository integration
        val rules = app.container.blockedNumbersRepository.getRulesSnapshot()
        assertEquals(1, rules.first { it.normalizedPattern == "+1800*" }.matchCount)
        assertEquals(1, rules.first { it.normalizedPattern == "555????" }.matchCount)

        val blockedRecents = app.container.callLogRepository.callLogsFlow.value
            .filter { it.type == CallDirectionType.BLOCKED }
        assertEquals(2, blockedRecents.size)
    }

    @Test
    fun `PhoneCallScreeningService allows emergency numbers even with star rule and respects blockUnknownPrivate`() {
        app.container.blockedNumbersRepository.addRule("*", "Block all test")

        val (emergencyDecision, emergencyResponse) = service.screenCallValues(
            rawHandle = "911",
            isIncoming = true,
            presentation = TelecomManager.PRESENTATION_ALLOWED,
            verificationStatus = Connection.VERIFICATION_STATUS_NOT_VERIFIED,
        )
        assertEquals(BlockDecision.Allowed, emergencyDecision)
        assertFalse(emergencyResponse.disallowCall)

        val (restrictedAllowed, _) = service.screenCallValues(
            rawHandle = "",
            isIncoming = true,
            presentation = TelecomManager.PRESENTATION_RESTRICTED,
            verificationStatus = Connection.VERIFICATION_STATUS_NOT_VERIFIED,
        )
        assertEquals(BlockDecision.Allowed, restrictedAllowed)

        runBlocking {
            app.container.settingsRepository.setBlockUnknownPrivate(true)
        }
        val (restrictedBlocked, restrictedResp) = service.screenCallValues(
            rawHandle = "",
            isIncoming = true,
            presentation = TelecomManager.PRESENTATION_RESTRICTED,
            verificationStatus = Connection.VERIFICATION_STATUS_NOT_VERIFIED,
        )
        assertTrue(restrictedBlocked is BlockDecision.Blocked)
        assertTrue(restrictedResp.disallowCall)
    }
}
