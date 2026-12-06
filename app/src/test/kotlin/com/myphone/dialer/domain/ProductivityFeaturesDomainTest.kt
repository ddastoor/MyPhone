package com.myphone.dialer.domain

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.net.Uri
import android.os.Build
import android.telecom.Connection
import android.telecom.TelecomManager
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import com.myphone.dialer.MainActivity
import com.myphone.dialer.data.BlockedNumbersRepository
import com.myphone.dialer.data.ContactPhone
import com.myphone.dialer.data.ContactTagsRepository
import com.myphone.dialer.data.PhoneContact
import com.myphone.dialer.data.SettingsRepository
import com.myphone.dialer.data.db.AppDatabaseHelper
import com.myphone.dialer.domain.blocking.BlockDecision
import com.myphone.dialer.domain.blocking.BlockReason
import com.myphone.dialer.domain.blocking.BlockRule
import com.myphone.dialer.domain.blocking.BlockingScheduleMode
import com.myphone.dialer.domain.blocking.BlockingSettings
import com.myphone.dialer.domain.blocking.CallBlockingEvaluator
import com.myphone.dialer.domain.blocking.IncomingCallContext
import com.myphone.dialer.domain.blocking.RuleKind
import com.myphone.dialer.domain.calllog.CallContextSummarizer
import com.myphone.dialer.domain.contacts.ContactHygieneAnalyzer
import com.myphone.dialer.domain.contacts.ContactOccasionEvaluator
import com.myphone.dialer.domain.contacts.OccasionKind
import com.myphone.dialer.domain.qr.QrCodeGenerator
import com.myphone.dialer.domain.spam.SpamAssessment
import com.myphone.dialer.domain.spam.SpamCategory
import com.myphone.dialer.domain.spam.SpamProtectionMode
import com.myphone.dialer.domain.spam.SpamVerdict
import com.myphone.dialer.domain.telecom.PaymentLaunchHelper
import com.myphone.dialer.domain.telecom.PreCallContextChannel
import com.myphone.dialer.domain.telecom.PreCallContextHelper
import com.myphone.dialer.domain.telecom.SimRoutingEvaluator
import com.myphone.dialer.domain.telecom.SimRoutingRule
import com.myphone.dialer.telecom.DefaultDialerHelper
import com.myphone.dialer.telecom.PhoneCallScreeningService
import com.myphone.dialer.telecom.SimAccountOption
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.MonthDay
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ProductivityFeaturesDomainTest {

    private fun locateFile(relativePath: String): File {
        val candidates = listOf(
            File(relativePath),
            File("app", relativePath.removePrefix("app/")),
        )
        return candidates.firstOrNull { it.isFile }
            ?: generateSequence(File(System.getProperty("user.dir") ?: ".")) { it.parentFile }
                .mapNotNull { dir ->
                    listOf(
                        File(dir, relativePath),
                        File(dir, relativePath.removePrefix("app/")),
                    ).firstOrNull { it.isFile }
                }
                .firstOrNull()
            ?: error("Unable to locate $relativePath from user.dir=${System.getProperty("user.dir")}")
    }

    private fun containsEmoji(text: String): Boolean {
        var i = 0
        while (i < text.length) {
            val cp = Character.codePointAt(text, i)
            if (cp in 0x1F300..0x1FAFF || cp in 0x2600..0x27BF || cp == 0xFE0F) {
                return true
            }
            i += Character.charCount(cp)
        }
        return false
    }

    @Test
    fun `Global privacy invariants enforce zero INTERNET or QUERY_ALL_PACKAGES, runtime-only RECORD_AUDIO, and zero emojis in strings`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pm = context.packageManager
        val pkgInfo = pm.getPackageInfo(
            context.packageName,
            PackageManager.GET_PERMISSIONS or PackageManager.GET_SERVICES,
        )
        val permissions = pkgInfo.requestedPermissions?.toSet().orEmpty()

        assertFalse("Manifest must NEVER declare INTERNET", Manifest.permission.INTERNET in permissions)
        assertFalse(
            "Manifest must NEVER declare QUERY_ALL_PACKAGES",
            "android.permission.QUERY_ALL_PACKAGES" in permissions,
        )
        assertTrue("Manifest must declare RECORD_AUDIO for Feature 8", Manifest.permission.RECORD_AUDIO in permissions)

        // RECORD_AUDIO must NEVER be requested on startup
        assertFalse(Manifest.permission.RECORD_AUDIO in DefaultDialerHelper.requiredRuntimePermissions(Build.VERSION_CODES.Q))
        assertFalse(
            Manifest.permission.RECORD_AUDIO in DefaultDialerHelper.requiredRuntimePermissions(Build.VERSION_CODES.UPSIDE_DOWN_CAKE),
        )

        // Manifest text check for zero INTERNET / QUERY_ALL_PACKAGES
        val manifestText = locateFile("app/src/main/AndroidManifest.xml").readText(Charsets.UTF_8)
        assertFalse(manifestText.contains("android.permission.INTERNET"))
        assertFalse(manifestText.contains("android.permission.QUERY_ALL_PACKAGES"))

        // ROLE_DIALER and ROLE_CALL_SCREENING eligibility preserved
        assertTrue(
            pm.queryIntentActivities(Intent(Intent.ACTION_DIAL, Uri.parse("tel:+14155550101")), 0)
                .any { it.activityInfo.name == MainActivity::class.java.name },
        )
        val screeningInfo = pm.getServiceInfo(ComponentName(context, PhoneCallScreeningService::class.java), 0)
        assertEquals(Manifest.permission.BIND_SCREENING_SERVICE, screeningInfo.permission)

        // Zero emoji characters in strings.xml
        val stringsXml = locateFile("app/src/main/res/values/strings.xml").readText(Charsets.UTF_8)
        assertFalse("strings.xml must contain zero emojis", containsEmoji(stringsXml))
    }

    @Test
    fun `Feature 1 PaymentLaunchHelper prioritizes saved UPI ID ahead of note VPA and mapper npci and generates offline QR URI`() {
        // Tier 1 saved UPI ID beats Tier 2 note VPA and Tier 3 mapper.npci
        assertEquals(
            "rahul.biz@hdfcbank",
            PaymentLaunchHelper.resolvePayeeAddress(
                rawNumber = "+91 98765 43210",
                defaultCountryIso = "IN",
                noteOrVpaHint = "Pay rahul@okicici",
                savedUpiId = "rahul.biz@hdfcbank",
            ),
        )
        // Tier 2 note VPA beats Tier 3 mapper.npci
        assertEquals(
            "rahul@okicici",
            PaymentLaunchHelper.resolvePayeeAddress(
                rawNumber = "+91 98765 43210",
                defaultCountryIso = "IN",
                noteOrVpaHint = "Pay rahul@okicici",
                savedUpiId = null,
            ),
        )
        // Tier 3 falls back to mapper.npci
        assertEquals(
            "9876543210@mapper.npci",
            PaymentLaunchHelper.resolvePayeeAddress(
                rawNumber = "+91 98765 43210",
                defaultCountryIso = "IN",
            ),
        )

        // Personal Receive UPI URI + QR code generation
        val withAmount = PaymentLaunchHelper.buildPersonalReceiveUpiUri(
            personalUpiId = "dastoor@okicici",
            personalUpiName = "Dastoor",
            amount = "250.50",
            note = "Dinner",
        )
        assertNotNull(withAmount)
        assertEquals("upi", withAmount!!.scheme)
        assertEquals("pay", withAmount.host)
        assertEquals("dastoor@okicici", withAmount.getQueryParameter("pa"))
        assertEquals("Dastoor", withAmount.getQueryParameter("pn"))
        assertEquals("250.50", withAmount.getQueryParameter("am"))
        assertEquals("Dinner", withAmount.getQueryParameter("tn"))
        assertEquals("INR", withAmount.getQueryParameter("cu"))

        val qrMatrix = QrCodeGenerator.encode(withAmount.toString())
        assertTrue(qrMatrix.size >= 21)

        val noAmount = PaymentLaunchHelper.buildPersonalReceiveUpiUri(
            personalUpiId = "dastoor@okicici",
            personalUpiName = "Dastoor",
            amount = "0",
            note = "  ",
        )
        assertNotNull(noAmount)
        assertNull(noAmount!!.getQueryParameter("am"))
        assertNull(noAmount.getQueryParameter("tn"))
        assertNull(PaymentLaunchHelper.buildPersonalReceiveUpiUri("invalid-vpa"))

        // End-to-end launchPayNumber copies full E.164 number and opens the UPI app normally without auto-pay
        val base = ApplicationProvider.getApplicationContext<Context>()
        val shadowPm = shadowOf(base.packageManager)
        val gpayPkg = PaymentLaunchHelper.GOOGLE_PAY_INDIA_PACKAGE
        val component = ComponentName(gpayPkg, "$gpayPkg.UpiActivity")
        val actInfo = shadowPm.addActivityIfNotPresent(component).apply {
            enabled = true
            exported = true
            applicationInfo = ApplicationInfo().apply {
                packageName = gpayPkg
                enabled = true
            }
        }
        shadowPm.addIntentFilterForActivity(
            component,
            IntentFilter(Intent.ACTION_VIEW).apply {
                addCategory(Intent.CATEGORY_DEFAULT)
                addCategory(Intent.CATEGORY_BROWSABLE)
                addDataScheme("upi")
                addDataAuthority("pay", null)
            },
        )
        shadowPm.addResolveInfoForIntent(
            PaymentLaunchHelper.buildUpiIntent(),
            ResolveInfo().apply {
                activityInfo = ActivityInfo().apply {
                    packageName = gpayPkg
                    name = "$gpayPkg.UpiActivity"
                    enabled = true
                    exported = true
                    applicationInfo = actInfo.applicationInfo
                }
            },
        )

        val launched = mutableListOf<Intent>()
        val wrapper = object : ContextWrapper(base) {
            override fun startActivity(intent: Intent) {
                launched += intent
            }
        }
        assertTrue(
            PaymentLaunchHelper.launchPayNumber(
                context = wrapper,
                rawNumber = "+91 98765 43210",
                defaultCountryIso = "IN",
                payeeName = "Rahul",
                noteOrVpaHint = "rahul@okicici",
                savedUpiId = "rahul.biz@hdfcbank",
            ),
        )
        assertEquals(Intent.ACTION_MAIN, launched.last().action)
        assertEquals(gpayPkg, launched.last().`package` ?: launched.last().component?.packageName)
        assertNull("Pay Number must open the UPI app normally without auto-pay URI", launched.last().data)
    }

    @Test
    fun `Feature 2 PreCallContextHelper formats heads-up messages and builds SMS or WhatsApp intents paired with call`() {
        assertEquals("Calling now: Urgent", PreCallContextHelper.formatHeadsUpMessage("Urgent"))
        assertEquals(
            "Calling now: Quick question",
            PreCallContextHelper.formatHeadsUpMessage("Calling now: Quick question"),
        )
        assertEquals("Calling now", PreCallContextHelper.formatHeadsUpMessage("   "))

        val smsIntent = PreCallContextHelper.buildSmsIntent(
            rawNumber = "09876543210",
            message = "Calling now: At the gate",
            defaultCountryIso = "IN",
        )
        assertNotNull(smsIntent)
        assertEquals(Intent.ACTION_SENDTO, smsIntent!!.action)
        assertEquals("smsto:+919876543210", smsIntent.dataString)
        assertEquals("Calling now: At the gate", smsIntent.getStringExtra("sms_body"))

        val base = ApplicationProvider.getApplicationContext<Context>()
        val waIntent = PreCallContextHelper.buildWhatsAppIntent(
            context = base,
            rawNumber = "09876543210",
            message = "Calling now: Urgent",
            defaultCountryIso = "IN",
        )
        assertNotNull(waIntent)
        assertEquals("whatsapp", waIntent!!.data?.scheme)
        assertEquals("919876543210", waIntent.data?.getQueryParameter("phone"))
        assertEquals("Calling now: Urgent", waIntent.data?.getQueryParameter("text"))

        val launched = mutableListOf<Intent>()
        val dialed = mutableListOf<String>()
        val wrapper = object : ContextWrapper(base) {
            override fun startActivity(intent: Intent) {
                launched += intent
            }
        }

        assertTrue(
            PreCallContextHelper.dispatchAndCall(
                context = wrapper,
                rawNumber = "09876543210",
                contextText = "At the gate",
                channel = PreCallContextChannel.SMS,
                defaultCountryIso = "IN",
                onPlaceCall = { dialed += it },
            ),
        )
        assertEquals(listOf("09876543210"), dialed)
        assertEquals("smsto:+919876543210", launched.single().dataString)

        assertFalse(
            PreCallContextHelper.dispatchAndCall(
                context = wrapper,
                rawNumber = "   ",
                contextText = "Urgent",
                channel = PreCallContextChannel.SMS,
                onPlaceCall = { dialed += it },
                onFeedback = {},
            ),
        )
        assertEquals(1, dialed.size)
    }

    @Test
    fun `Feature 4 VIP breakthrough bypasses Strict Focus Shield, wildcard rules, unknown blocks, and heuristic spam on first ring`() = runTest {
        val wildcardRule = BlockRule(
            id = 1L,
            rawPattern = "+1415*",
            normalizedPattern = "+1415*",
            kind = RuleKind.WILDCARD,
        )
        val exactRule = BlockRule(
            id = 2L,
            rawPattern = "+14155550999",
            normalizedPattern = "+14155550999",
            kind = RuleKind.EXACT,
        )
        val aggressiveSettings = BlockingSettings(
            blockUnknownPrivate = true,
            allowContactsBypassPatterns = false,
            filterSuspectedSpam = true,
            allowRepeatCallerBreakthrough = false,
            blockingScheduleMode = BlockingScheduleMode.STRICTLY_ALL,
            spamProtectionMode = SpamProtectionMode.AUTO_REJECT_SPAM,
            strictTelemarketerScreening = true,
            strictFocusShieldActive = true,
        )

        val vipAllowed = CallBlockingEvaluator.evaluate(
            context = IncomingCallContext(
                rawHandle = "+14155550101",
                isIncoming = true,
                isSavedContact = true,
                defaultCountryIso = "US",
                verificationStatus = Connection.VERIFICATION_STATUS_FAILED,
                spamAssessment = SpamAssessment(
                    verdict = SpamVerdict.HIGH_CONFIDENCE_SPAM,
                    category = SpamCategory.TELEMARKETER,
                ),
                isVipContact = true,
            ),
            rules = listOf(wildcardRule),
            settings = aggressiveSettings,
        )
        assertEquals(BlockDecision.Allowed, vipAllowed)

        // VIP also breaks through unknown/private restriction if flagged VIP
        val vipPrivateAllowed = CallBlockingEvaluator.evaluate(
            context = IncomingCallContext(
                rawHandle = null,
                isIncoming = true,
                presentation = TelecomManager.PRESENTATION_RESTRICTED,
                isVipContact = true,
            ),
            rules = emptyList(),
            settings = aggressiveSettings,
        )
        assertEquals(BlockDecision.Allowed, vipPrivateAllowed)

        // Non-VIP unknown caller under Strict Focus Shield is blocked
        val nonVipUnknown = CallBlockingEvaluator.evaluate(
            context = IncomingCallContext(
                rawHandle = "+14155550101",
                isIncoming = true,
                isSavedContact = false,
                isVipContact = false,
            ),
            rules = emptyList(),
            settings = BlockingSettings(strictFocusShieldActive = true),
        )
        assertTrue(nonVipUnknown is BlockDecision.Blocked)

        // Explicit exact block rule still wins
        val exactBlocked = CallBlockingEvaluator.evaluate(
            context = IncomingCallContext(
                rawHandle = "+14155550999",
                isIncoming = true,
                isSavedContact = true,
                isVipContact = true,
            ),
            rules = listOf(exactRule),
            settings = aggressiveSettings,
        )
        assertEquals(BlockReason.EXACT_RULE, (exactBlocked as BlockDecision.Blocked).reason)

        // BlockedNumbersRepository integration resolves VIP automatically from ContactTagsRepository
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "test_vip_repo_${System.nanoTime()}.db"
        val dsFile = File(context.filesDir, "test_vip_repo_${System.nanoTime()}.preferences_pb")
        val dbHelper = AppDatabaseHelper(context, dbName)
        try {
            val settingsRepo = SettingsRepository(context, PreferenceDataStoreFactory.create { dsFile })
            settingsRepo.setStrictFocusShield(true, durationMillis = 3_600_000L)
            val tagsRepo = ContactTagsRepository(dbHelper)
            tagsRepo.addTag("+14155550123", "VIP", "US")
            val blockedRepo = BlockedNumbersRepository(
                context = context,
                dbHelper = dbHelper,
                settingsRepository = settingsRepo,
                contactTagsRepository = tagsRepo,
            )
            blockedRepo.addRule("+1415*")
            val decision = blockedRepo.evaluateIncomingNumber(
                rawNumber = "+14155550123",
                isSavedContact = false,
                defaultCountryIso = "US",
            )
            assertEquals(BlockDecision.Allowed, decision)
        } finally {
            dbHelper.close()
            context.deleteDatabase(dbName)
            dsFile.delete()
        }
    }

    @Test
    fun `Feature 5 ContactOccasionEvaluator and CallContextSummarizer handle ISO dates, year-wrap, leap years, and 0-to-2 day window`() {
        assertEquals(MonthDay.of(12, 6), ContactOccasionEvaluator.parseMonthDay("1995-12-06"))
        assertEquals(MonthDay.of(12, 6), ContactOccasionEvaluator.parseMonthDay("--12-06"))
        assertNull(ContactOccasionEvaluator.parseMonthDay("not-a-date"))

        val today = LocalDate.of(2026, 12, 4)
        val sameDay = ContactOccasionEvaluator.evaluateDates("1990-12-04", null, today)
        assertEquals(OccasionKind.BIRTHDAY, sameDay?.kind)
        assertEquals("Birthday today", sameDay?.label)
        assertEquals(0, sameDay?.daysUntil)

        val tomorrow = ContactOccasionEvaluator.evaluateDates(null, "--12-05", today)
        assertEquals(OccasionKind.ANNIVERSARY, tomorrow?.kind)
        assertEquals("Anniversary tomorrow", tomorrow?.label)
        assertEquals(1, tomorrow?.daysUntil)

        val twoDays = ContactOccasionEvaluator.evaluateDates("--12-06", null, today)
        assertEquals("Birthday in 2 days", twoDays?.label)
        assertEquals(2, twoDays?.daysUntil)

        assertNull(ContactOccasionEvaluator.evaluateDates("--12-07", null, today))
        assertNull(ContactOccasionEvaluator.evaluateDates("--12-03", null, today))

        // Year-end wrap-around
        val dec31 = LocalDate.of(2026, 12, 31)
        val newYearsMatch = ContactOccasionEvaluator.evaluateDates("1992-01-01", null, dec31)
        assertEquals("Birthday tomorrow", newYearsMatch?.label)
        assertEquals(1, newYearsMatch?.daysUntil)

        // Leap year Feb 29 in non-leap year 2026 -> Feb 28
        val feb27NonLeap = LocalDate.of(2026, 2, 27)
        val leapMatch = ContactOccasionEvaluator.evaluateDates("1996-02-29", null, feb27NonLeap)
        assertEquals("Birthday tomorrow", leapMatch?.label)
        assertEquals(1, leapMatch?.daysUntil)

        // CallContextSummarizer preserves occasionLabel even with empty call logs & notes
        val summary = CallContextSummarizer.summarize(
            rawNumber = "+14155550101",
            callLogs = emptyList(),
            notes = emptyList(),
            occasionLabel = "Birthday today",
        )
        assertNotNull(summary)
        assertTrue(summary!!.hasContent)
        assertEquals("Birthday today", summary.occasionLabel)
    }

    @Test
    fun `Feature 6 ContactHygieneAnalyzer identifies duplicates by number or name and detects non-E164 numbers`() {
        assertEquals("+919876543210", ContactHygieneAnalyzer.toE164IfPossible("09876543210", "IN"))
        assertEquals("+14155550101", ContactHygieneAnalyzer.toE164IfPossible("(415) 555-0101", "US"))
        assertEquals("+14155550101", ContactHygieneAnalyzer.toE164IfPossible("+14155550101", "US"))
        assertNull(ContactHygieneAnalyzer.toE164IfPossible("*86", "US"))

        val c1 = PhoneContact(1L, "Aarav", listOf(ContactPhone("09876543210")))
        val c2 = PhoneContact(2L, "Aarav Mehta", listOf(ContactPhone("+91 98765 43210")))
        val c3 = PhoneContact(3L, "  rohan  ", listOf(ContactPhone("+919800011122")))
        val c4 = PhoneContact(4L, "Rohan", listOf(ContactPhone("+919800011133")))
        val c5 = PhoneContact(5L, "Unique Clean", listOf(ContactPhone("+919811122233")))

        val report = ContactHygieneAnalyzer.analyze(listOf(c1, c2, c3, c4, c5), defaultCountryIso = "IN")
        assertEquals(2, report.duplicateGroups.size)
        // c1 ("09876543210") and c2 ("+91 98765 43210") both lack explicit canonical E.164 string
        assertEquals(2, report.unformattedNumbers.size)
        assertTrue(report.unformattedNumbers.all { it.e164Number == "+919876543210" })
    }

    @Test
    fun `Feature 7 SimRoutingEvaluator evaluates work hours, tags, prefixes, and disabled rules`() {
        val utc = ZoneId.of("UTC")
        // Mon 2026-11-30 10:00 UTC -> work hours
        val monWork = Instant.parse("2026-11-30T10:00:00Z").toEpochMilli()
        // Mon 2026-11-30 08:30 UTC -> before work hours
        val monEarly = Instant.parse("2026-11-30T08:30:00Z").toEpochMilli()
        // Mon 2026-11-30 18:00 UTC -> after work hours
        val monEvening = Instant.parse("2026-11-30T18:00:00Z").toEpochMilli()
        // Sat 2026-12-05 11:00 UTC -> weekend
        val satNoon = Instant.parse("2026-12-05T11:00:00Z").toEpochMilli()

        assertTrue(SimRoutingEvaluator.isWorkHours(monWork, utc))
        assertFalse(SimRoutingEvaluator.isWorkHours(monEarly, utc))
        assertFalse(SimRoutingEvaluator.isWorkHours(monEvening, utc))
        assertFalse(SimRoutingEvaluator.isWorkHours(satNoon, utc))

        val sims = listOf(
            SimAccountOption(index = 0, label = "SIM 1 - Personal", accountId = "sim-1"),
            SimAccountOption(index = 1, label = "SIM 2 - Work", accountId = "sim-2"),
        )
        val rules = listOf(
            SimRoutingRule(
                id = "disabled",
                label = "Disabled rule",
                contactTag = "VIP",
                simSlotIndex = 0,
                enabled = false,
            ),
            SimRoutingRule(
                id = "work-hours-tag",
                label = "Work hours",
                contactTag = "Work",
                workHoursOnly = true,
                simSlotIndex = 1,
                accountId = "sim-2",
                enabled = true,
            ),
            SimRoutingRule(
                id = "india-prefix",
                label = "India",
                dialPrefix = "+91",
                simSlotIndex = 1,
                accountId = "sim-2",
                enabled = true,
            ),
        )

        // Work tag during work hours -> SIM 2
        assertEquals(
            "sim-2",
            SimRoutingEvaluator.selectTargetSim(
                rawNumber = "+14155550101",
                contactTags = setOf("work"),
                rules = rules,
                availableSims = sims,
                nowMillis = monWork,
                zoneId = utc,
            )?.accountId,
        )
        // Work tag outside work hours -> no match for US number
        assertNull(
            SimRoutingEvaluator.selectTargetSim(
                rawNumber = "+14155550101",
                contactTags = setOf("Work"),
                rules = rules,
                availableSims = sims,
                nowMillis = satNoon,
                zoneId = utc,
            ),
        )
        // Prefix +91 matches regardless of work hours
        assertEquals(
            "sim-2",
            SimRoutingEvaluator.selectTargetSim(
                rawNumber = "+919876543210",
                contactTags = emptySet(),
                rules = rules,
                availableSims = sims,
                nowMillis = satNoon,
                zoneId = utc,
            )?.accountId,
        )
    }
}
