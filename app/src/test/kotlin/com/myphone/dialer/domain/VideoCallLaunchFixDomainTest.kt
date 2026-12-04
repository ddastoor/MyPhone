package com.myphone.dialer.domain

import android.Manifest
import android.app.Application
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Build
import android.provider.ContactsContract
import android.telecom.TelecomManager
import androidx.test.core.app.ApplicationProvider
import com.myphone.dialer.domain.telecom.VideoCallIntegrationHelper
import com.myphone.dialer.domain.telecom.VideoCallProvider
import com.myphone.dialer.domain.telecom.VideoCallResolution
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
import org.robolectric.shadows.ShadowContentResolver
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VideoCallLaunchFixDomainTest {

    private data class FakeDataRow(
        val dataId: Long,
        val contactId: Long,
        val mimeType: String,
    )

    private class FakeContactsDataProvider : ContentProvider() {
        val rows = mutableListOf<FakeDataRow>()

        override fun onCreate(): Boolean = true

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?,
        ): Cursor {
            val cols = projection ?: arrayOf(ContactsContract.Data._ID, ContactsContract.Data.MIMETYPE)
            val cursor = MatrixCursor(cols)
            if (uri.toString().startsWith(ContactsContract.Data.CONTENT_URI.toString())) {
                val expectedContactId = selectionArgs?.getOrNull(0)?.toLongOrNull()
                val mimeArg = selectionArgs?.getOrNull(1)
                rows.filter { row ->
                    val contactMatch = expectedContactId == null || row.contactId == expectedContactId
                    val mimeMatch = when {
                        mimeArg == null -> true
                        mimeArg.endsWith("%") -> row.mimeType.startsWith(mimeArg.removeSuffix("%"))
                        else -> row.mimeType == mimeArg
                    }
                    contactMatch && mimeMatch
                }.forEach { row ->
                    cursor.addRow(
                        cols.map<String, Any?> { col ->
                            when (col) {
                                ContactsContract.Data._ID -> row.dataId
                                ContactsContract.Data.MIMETYPE -> row.mimeType
                                else -> null
                            }
                        }.toTypedArray()
                    )
                }
            }
            return cursor
        }

        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
    }

    private fun locateMainManifest(): File {
        val candidates = listOf(
            File("src/main/AndroidManifest.xml"),
            File("app/src/main/AndroidManifest.xml"),
        )
        return candidates.firstOrNull { it.isFile }
            ?: generateSequence(File(System.getProperty("user.dir") ?: ".")) { it.parentFile }
                .mapNotNull { dir ->
                    listOf(
                        File(dir, "src/main/AndroidManifest.xml"),
                        File(dir, "app/src/main/AndroidManifest.xml"),
                    ).firstOrNull { it.isFile }
                }
                .firstOrNull()
            ?: error("Unable to locate app/src/main/AndroidManifest.xml from user.dir=${System.getProperty("user.dir")}")
    }

    private fun recordingContext(
        base: Context,
        launched: MutableList<Intent>,
        failPredicate: (Intent) -> Boolean = { false },
    ): Context = object : ContextWrapper(base) {
        override fun startActivity(intent: Intent) {
            launched += intent
            if (failPredicate(intent)) {
                throw ActivityNotFoundException("Blocked in test: ${intent.action} ${intent.`package`}")
            }
        }
    }

    private fun registerResolvableActivity(
        context: Context,
        intent: Intent,
        pkg: String,
        cls: String = "$pkg.VideoActivity",
    ) {
        val resolveInfo = ResolveInfo().apply {
            activityInfo = ActivityInfo().apply {
                packageName = pkg
                name = cls
                enabled = true
                exported = true
            }
        }
        shadowOf(context.packageManager).addResolveInfoForIntent(intent, resolveInfo)
    }

    private fun registerInstalledLauncherApp(
        context: Context,
        packageName: String,
        activityName: String = "$packageName.MainActivity",
        enabled: Boolean = true,
    ) {
        val shadowPm = shadowOf(context.packageManager)
        val component = ComponentName(packageName, activityName)
        val addedActivity = shadowPm.addActivityIfNotPresent(component)
        addedActivity.enabled = enabled
        addedActivity.exported = true
        val appInfo = (addedActivity.applicationInfo ?: ApplicationInfo()).apply {
            this.packageName = packageName
            this.enabled = enabled
        }
        addedActivity.applicationInfo = appInfo
        shadowPm.getInternalMutablePackageInfo(packageName).apply {
            this.packageName = packageName
            this.applicationInfo = appInfo
        }
        shadowPm.addIntentFilterForActivity(
            component,
            IntentFilter(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            },
        )
    }

    private fun Element.androidAttr(localName: String): String {
        val ns = getAttributeNS("http://schemas.android.com/apk/res/android", localName)
        return ns.ifBlank { getAttribute("android:$localName") }
    }

    private fun targetPackageOf(intent: Intent): String? =
        intent.`package`?.takeIf { it.isNotBlank() } ?: intent.component?.packageName

    private fun assertNoCellularCallLaunched(intents: List<Intent>, context: Context) {
        intents.forEach { intent ->
            assertFalse(
                "Must NEVER launch ACTION_CALL: $intent",
                intent.action == Intent.ACTION_CALL,
            )
            assertFalse(
                "Must NEVER launch ACTION_DIAL: $intent",
                intent.action == Intent.ACTION_DIAL,
            )
            assertFalse(
                "Must NEVER launch un-targeted tel: ACTION_VIEW: $intent",
                intent.action == Intent.ACTION_VIEW &&
                    intent.data?.scheme == "tel" &&
                    targetPackageOf(intent).isNullOrBlank(),
            )
        }
        val telecomManager = context.getSystemService(TelecomManager::class.java)
        assertTrue(
            "TelecomManager.placeCall must NEVER be called for video calls",
            shadowOf(telecomManager).allOutgoingCalls.isEmpty(),
        )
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
    fun `AndroidManifest declares video call queries without INTERNET or QUERY_ALL_PACKAGES`() {
        val manifestFile = locateMainManifest()
        val doc = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
        }.newDocumentBuilder().parse(manifestFile)

        val permissionNodes = doc.getElementsByTagName("uses-permission")
        val xmlPermissions = (0 until permissionNodes.length).mapNotNull { idx ->
            (permissionNodes.item(idx) as? Element)?.androidAttr("name")?.takeIf { it.isNotBlank() }
        }.toSet()

        assertFalse("Manifest must NEVER declare INTERNET", Manifest.permission.INTERNET in xmlPermissions)
        assertFalse(
            "Manifest must NEVER declare QUERY_ALL_PACKAGES",
            "android.permission.QUERY_ALL_PACKAGES" in xmlPermissions,
        )

        val context = ApplicationProvider.getApplicationContext<Context>()
        val pmPkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(
                context.packageName,
                PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()),
            )
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
        }
        val runtimePermissions = pmPkgInfo.requestedPermissions?.toSet().orEmpty()
        assertFalse("PackageInfo must NEVER contain INTERNET", Manifest.permission.INTERNET in runtimePermissions)
        assertFalse(
            "PackageInfo must NEVER contain QUERY_ALL_PACKAGES",
            "android.permission.QUERY_ALL_PACKAGES" in runtimePermissions,
        )

        val queriesNodes = doc.getElementsByTagName("queries")
        assertTrue("Manifest must declare <queries>", queriesNodes.length > 0)

        val queriedPackages = mutableSetOf<String>()
        var hasTachyonCallTelQuery = false
        var hasCursorItemViewQuery = false

        for (qIdx in 0 until queriesNodes.length) {
            val queriesEl = queriesNodes.item(qIdx) as? Element ?: continue
            val pkgNodes = queriesEl.getElementsByTagName("package")
            for (pIdx in 0 until pkgNodes.length) {
                val pkgName = (pkgNodes.item(pIdx) as? Element)?.androidAttr("name").orEmpty()
                if (pkgName.isNotBlank()) queriedPackages += pkgName
            }

            val intentNodes = queriesEl.getElementsByTagName("intent")
            for (iIdx in 0 until intentNodes.length) {
                val intentEl = intentNodes.item(iIdx) as? Element ?: continue
                val actionNames = (0 until intentEl.getElementsByTagName("action").length).mapNotNull { aIdx ->
                    (intentEl.getElementsByTagName("action").item(aIdx) as? Element)?.androidAttr("name")
                }
                val dataNodes = intentEl.getElementsByTagName("data")
                for (dIdx in 0 until dataNodes.length) {
                    val dataEl = dataNodes.item(dIdx) as? Element ?: continue
                    val scheme = dataEl.androidAttr("scheme")
                    val mimeType = dataEl.androidAttr("mimeType")
                    if (VideoCallIntegrationHelper.ACTION_MEET_CALL in actionNames && scheme == "tel") {
                        hasTachyonCallTelQuery = true
                    }
                    if (Intent.ACTION_VIEW in actionNames && mimeType == "vnd.android.cursor.item/*") {
                        hasCursorItemViewQuery = true
                    }
                }
            }
        }

        listOf(
            VideoCallIntegrationHelper.GOOGLE_MEET_PACKAGE,
            VideoCallIntegrationHelper.GOOGLE_MEET_MEETINGS_PACKAGE,
            VideoCallIntegrationHelper.WHATSAPP_PACKAGE,
            VideoCallIntegrationHelper.WHATSAPP_BUSINESS_PACKAGE,
        ).forEach { expectedPkg ->
            assertTrue(
                "Manifest <queries> must declare <package android:name=\"$expectedPkg\" />",
                expectedPkg in queriedPackages,
            )
        }
        assertTrue(
            "Manifest <queries> must declare ACTION_MEET_CALL with tel scheme",
            hasTachyonCallTelQuery,
        )
        assertTrue(
            "Manifest <queries> must declare ACTION_VIEW with vnd.android.cursor.item/* mimeType",
            hasCursorItemViewQuery,
        )
    }

    @Test
    fun `normalizeNumberForVideo and empty number handling reject blank or non-dialable input safely`() {
        val baseContext = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("+14155550100", VideoCallIntegrationHelper.normalizeNumberForVideo("(415) 555-0100", "US"))
        assertEquals("+919876543210", VideoCallIntegrationHelper.normalizeNumberForVideo("09876543210", "IN"))
        assertEquals("+14155550100", VideoCallIntegrationHelper.normalizeNumberForVideo("tel:%2B14155550100", "US"))
        assertEquals("", VideoCallIntegrationHelper.normalizeNumberForVideo("   ", "US"))
        assertEquals("", VideoCallIntegrationHelper.normalizeNumberForVideo("---()", "US"))

        listOf("   ", "---()").forEach { invalid ->
            assertEquals(VideoCallResolution.EmptyNumber, VideoCallIntegrationHelper.resolveVideoCall(baseContext, invalid))
            assertNull(VideoCallIntegrationHelper.buildMeetVideoIntent(baseContext, invalid))
            assertNull(VideoCallIntegrationHelper.buildWhatsAppVideoIntent(baseContext, invalid))

            val launched = mutableListOf<Intent>()
            val feedback = mutableListOf<String>()
            var chooserInvoked = false
            val ok = VideoCallIntegrationHelper.launchOrChooseVideoCall(
                context = recordingContext(baseContext, launched),
                rawNumber = invalid,
                onChooseTargets = { chooserInvoked = true },
                onFeedback = { feedback += it },
            )
            assertFalse(ok)
            assertFalse(chooserInvoked)
            assertTrue(launched.isEmpty())
            assertEquals("Enter a valid phone number", feedback.single())
            assertNoCellularCallLaunched(launched, baseContext)
        }
    }

    @Test
    fun `only Google Meet installed launches Meet directly via Data row, tachyon CALL, meetings package, or launcher+clipboard`() {
        val baseContext = ApplicationProvider.getApplicationContext<Application>()
        val fakeProvider = FakeContactsDataProvider()
        val previousProvider = ShadowContentResolver.getProvider(ContactsContract.Data.CONTENT_URI)
        val clipboard = baseContext.getSystemService(ClipboardManager::class.java)

        try {
            ShadowContentResolver.registerProviderInternal(ContactsContract.AUTHORITY, fakeProvider)

            // 1. ContactsContract Data row with READ_CONTACTS granted
            fakeProvider.rows += FakeDataRow(101L, 42L, "vnd.android.cursor.item/com.google.android.apps.tachyon.other")
            fakeProvider.rows += FakeDataRow(102L, 42L, VideoCallIntegrationHelper.MIME_MEET_PHONE)
            shadowOf(baseContext).denyPermissions(Manifest.permission.READ_CONTACTS)
            assertNull(VideoCallIntegrationHelper.lookupMeetDataRow(baseContext, 42L))

            shadowOf(baseContext).grantPermissions(Manifest.permission.READ_CONTACTS)
            assertNull(VideoCallIntegrationHelper.lookupMeetDataRow(baseContext, null))
            assertNull(VideoCallIntegrationHelper.lookupMeetDataRow(baseContext, 0L))
            val meetRow = VideoCallIntegrationHelper.lookupMeetDataRow(baseContext, 42L)
            assertNotNull(meetRow)
            assertEquals("content://com.android.contacts/data/102", meetRow!!.first.toString())
            assertEquals(VideoCallIntegrationHelper.MIME_MEET_PHONE, meetRow.second)

            val dataIntent = VideoCallIntegrationHelper.buildMeetVideoIntent(baseContext, "(415) 555-0100", 42L, "US")!!
            assertEquals(Intent.ACTION_VIEW, dataIntent.action)
            assertEquals(VideoCallIntegrationHelper.MIME_MEET_PHONE, dataIntent.type)
            assertEquals(VideoCallIntegrationHelper.GOOGLE_MEET_PACKAGE, dataIntent.`package`)
            registerResolvableActivity(baseContext, dataIntent, VideoCallIntegrationHelper.GOOGLE_MEET_PACKAGE)

            val launched = mutableListOf<Intent>()
            var chooserCalled = false
            val recCtx = recordingContext(baseContext, launched)
            assertTrue(
                VideoCallIntegrationHelper.launchOrChooseVideoCall(
                    context = recCtx,
                    rawNumber = "(415) 555-0100",
                    contactId = 42L,
                    defaultCountryIso = "US",
                    onChooseTargets = { chooserCalled = true },
                )
            )
            assertFalse("Single Meet target must launch directly without chooser", chooserCalled)
            assertEquals(1, launched.size)
            assertEquals(VideoCallIntegrationHelper.GOOGLE_MEET_PACKAGE, targetPackageOf(launched.single()))
            assertEquals(Intent.ACTION_VIEW, launched.single().action)
            assertEquals(VideoCallIntegrationHelper.MIME_MEET_PHONE, launched.single().type)
            assertNoCellularCallLaunched(launched, baseContext)

            // 2. Without Data row -> ACTION_MEET_CALL on tachyon AND deduplication when meetings is also installed
            launched.clear()
            fakeProvider.rows.clear()
            val tachyonCallIntent = VideoCallIntegrationHelper.buildMeetVideoIntent(baseContext, "+14155550111", null, "US")!!
            assertEquals(VideoCallIntegrationHelper.ACTION_MEET_CALL, tachyonCallIntent.action)
            assertEquals(Uri.parse("tel:+14155550111"), tachyonCallIntent.data)
            assertFalse(tachyonCallIntent.getBooleanExtra(VideoCallIntegrationHelper.EXTRA_MEET_IS_AUDIO_ONLY, true))

            val meetingsCallIntent = VideoCallIntegrationHelper.buildMeetVideoIntent(
                context = baseContext,
                rawNumber = "+14155550111",
                contactId = null,
                defaultCountryIso = "US",
                packageName = VideoCallIntegrationHelper.GOOGLE_MEET_MEETINGS_PACKAGE,
            )!!
            registerResolvableActivity(baseContext, tachyonCallIntent, VideoCallIntegrationHelper.GOOGLE_MEET_PACKAGE)
            registerResolvableActivity(baseContext, meetingsCallIntent, VideoCallIntegrationHelper.GOOGLE_MEET_MEETINGS_PACKAGE)

            val targets = VideoCallIntegrationHelper.resolveAvailableVideoTargets(baseContext, "+14155550111", null, "US")
            assertEquals("Meet variants must deduplicate to 1 target", 1, targets.size)
            assertEquals(VideoCallProvider.GOOGLE_MEET, targets.single().provider)
            assertEquals(VideoCallIntegrationHelper.GOOGLE_MEET_PACKAGE, targets.single().packageName)
            assertTrue(
                VideoCallIntegrationHelper.launchOrChooseVideoCall(
                    context = recCtx,
                    rawNumber = "+14155550111",
                    onChooseTargets = { chooserCalled = true },
                )
            )
            assertFalse(chooserCalled)
            assertEquals(VideoCallIntegrationHelper.ACTION_MEET_CALL, launched.single().action)
            assertEquals(VideoCallIntegrationHelper.GOOGLE_MEET_PACKAGE, launched.single().`package`)
            assertNoCellularCallLaunched(launched, baseContext)

            // 3. Only com.google.android.apps.meetings installed (distinct number) -> launches meetings package
            launched.clear()
            val meetingsOnlyIntent = VideoCallIntegrationHelper.buildMeetVideoIntent(
                context = baseContext,
                rawNumber = "+14155550222",
                contactId = null,
                defaultCountryIso = "US",
                packageName = VideoCallIntegrationHelper.GOOGLE_MEET_MEETINGS_PACKAGE,
            )!!
            registerResolvableActivity(baseContext, meetingsOnlyIntent, VideoCallIntegrationHelper.GOOGLE_MEET_MEETINGS_PACKAGE)
            val resMeetings = VideoCallIntegrationHelper.resolveVideoCall(baseContext, "+14155550222", null, "US")
            assertTrue(resMeetings is VideoCallResolution.SingleTarget)
            assertEquals(
                VideoCallIntegrationHelper.GOOGLE_MEET_MEETINGS_PACKAGE,
                (resMeetings as VideoCallResolution.SingleTarget).target.packageName,
            )
            assertTrue(
                VideoCallIntegrationHelper.launchOrChooseVideoCall(
                    context = recCtx,
                    rawNumber = "+14155550222",
                    onChooseTargets = { chooserCalled = true },
                )
            )
            assertEquals(VideoCallIntegrationHelper.GOOGLE_MEET_MEETINGS_PACKAGE, launched.single().`package`)
            assertNoCellularCallLaunched(launched, baseContext)

            // 4. Runtime ActivityNotFoundException on ACTION_MEET_CALL -> falls back to Meet launcher + clipboard
            launched.clear()
            clipboard.setPrimaryClip(ClipData.newPlainText("clear", ""))
            registerInstalledLauncherApp(baseContext, VideoCallIntegrationHelper.GOOGLE_MEET_PACKAGE)
            val failCallCtx = recordingContext(baseContext, launched) { intent ->
                intent.action == VideoCallIntegrationHelper.ACTION_MEET_CALL
            }
            assertTrue(
                VideoCallIntegrationHelper.launchOrChooseVideoCall(
                    context = failCallCtx,
                    rawNumber = "+14155550111",
                    onChooseTargets = { chooserCalled = true },
                )
            )
            assertEquals(2, launched.size)
            assertEquals(VideoCallIntegrationHelper.ACTION_MEET_CALL, launched[0].action)
            assertEquals(Intent.ACTION_MAIN, launched[1].action)
            assertEquals(VideoCallIntegrationHelper.GOOGLE_MEET_PACKAGE, targetPackageOf(launched[1]))
            assertEquals("+14155550111", clipboard.primaryClip?.getItemAt(0)?.text?.toString())
            assertNoCellularCallLaunched(launched, baseContext)

            // 5. Launcher-only Meet resolution for a fresh number copies to clipboard and opens launcher
            launched.clear()
            clipboard.setPrimaryClip(ClipData.newPlainText("clear", ""))
            val launcherRes = VideoCallIntegrationHelper.resolveVideoCall(baseContext, "09876543210", null, "IN")
            assertTrue(launcherRes is VideoCallResolution.SingleTarget)
            val launcherTarget = (launcherRes as VideoCallResolution.SingleTarget).target
            assertTrue(launcherTarget.usesClipboardFallback)
            assertEquals("+919876543210", launcherTarget.normalizedNumberForClipboard)
            assertTrue(VideoCallIntegrationHelper.launchVideoCallTarget(recCtx, launcherTarget))
            assertEquals("+919876543210", clipboard.primaryClip?.getItemAt(0)?.text?.toString())
            assertEquals(Intent.ACTION_MAIN, launched.single().action)
            assertEquals(VideoCallIntegrationHelper.GOOGLE_MEET_PACKAGE, targetPackageOf(launched.single()))
            assertNoCellularCallLaunched(launched, baseContext)
        } finally {
            ShadowContentResolver.registerProviderInternal(ContactsContract.AUTHORITY, previousProvider)
            shadowOf(baseContext).denyPermissions(Manifest.permission.READ_CONTACTS)
        }
    }

    @Test
    fun `disabled Google Meet package is skipped in favor of enabled alternative or unavailable feedback`() {
        val baseContext = ApplicationProvider.getApplicationContext<Context>()
        registerInstalledLauncherApp(
            context = baseContext,
            packageName = VideoCallIntegrationHelper.GOOGLE_MEET_PACKAGE,
            enabled = false,
        )
        registerInstalledLauncherApp(
            context = baseContext,
            packageName = VideoCallIntegrationHelper.GOOGLE_MEET_MEETINGS_PACKAGE,
            enabled = true,
        )

        val resolution = VideoCallIntegrationHelper.resolveVideoCall(baseContext, "+14155550155")
        assertTrue(resolution is VideoCallResolution.SingleTarget)
        assertEquals(
            VideoCallIntegrationHelper.GOOGLE_MEET_MEETINGS_PACKAGE,
            (resolution as VideoCallResolution.SingleTarget).target.packageName,
        )

        // Disable meetings as well -> NoAppsInstalled
        registerInstalledLauncherApp(
            context = baseContext,
            packageName = VideoCallIntegrationHelper.GOOGLE_MEET_MEETINGS_PACKAGE,
            enabled = false,
        )
        assertEquals(
            VideoCallResolution.NoAppsInstalled,
            VideoCallIntegrationHelper.resolveVideoCall(baseContext, "+14155550155"),
        )
    }

    @Test
    fun `only WhatsApp or WhatsApp Business installed launches video Data row or package-targeted wa me without cellular fallback`() {
        val baseContext = ApplicationProvider.getApplicationContext<Application>()
        val fakeProvider = FakeContactsDataProvider()
        val previousProvider = ShadowContentResolver.getProvider(ContactsContract.Data.CONTENT_URI)
        val clipboard = baseContext.getSystemService(ClipboardManager::class.java)

        try {
            ShadowContentResolver.registerProviderInternal(ContactsContract.AUTHORITY, fakeProvider)
            fakeProvider.rows += FakeDataRow(201L, 50L, VideoCallIntegrationHelper.MIME_WHATSAPP_VIDEO_CALL)
            fakeProvider.rows += FakeDataRow(202L, 50L, VideoCallIntegrationHelper.MIME_WHATSAPP_BUSINESS_VIDEO_CALL)

            // 1. Without READ_CONTACTS -> skips Data row, uses package-targeted https://wa.me/<digits>
            shadowOf(baseContext).denyPermissions(Manifest.permission.READ_CONTACTS)
            assertNull(VideoCallIntegrationHelper.lookupWhatsAppVideoDataRow(baseContext, 50L))

            val waMeIntent = VideoCallIntegrationHelper.buildWhatsAppVideoIntent(
                context = baseContext,
                rawNumber = "09876543210",
                contactId = 50L,
                defaultCountryIso = "IN",
                packageName = VideoCallIntegrationHelper.WHATSAPP_PACKAGE,
            )!!
            assertEquals(Intent.ACTION_VIEW, waMeIntent.action)
            assertEquals(Uri.parse("https://wa.me/919876543210"), waMeIntent.data)
            assertEquals(VideoCallIntegrationHelper.WHATSAPP_PACKAGE, waMeIntent.`package`)
            registerResolvableActivity(baseContext, waMeIntent, VideoCallIntegrationHelper.WHATSAPP_PACKAGE)

            val launched = mutableListOf<Intent>()
            var chooserCalled = false
            val recCtx = recordingContext(baseContext, launched)
            assertTrue(
                VideoCallIntegrationHelper.launchOrChooseVideoCall(
                    context = recCtx,
                    rawNumber = "09876543210",
                    contactId = 50L,
                    defaultCountryIso = "IN",
                    onChooseTargets = { chooserCalled = true },
                )
            )
            assertFalse(chooserCalled)
            assertEquals(1, launched.size)
            assertEquals(VideoCallIntegrationHelper.WHATSAPP_PACKAGE, launched.single().`package`)
            assertEquals("https://wa.me/919876543210", launched.single().data.toString())
            assertNoCellularCallLaunched(launched, baseContext)

            // 2. With READ_CONTACTS granted -> uses ContactsContract Data row for WhatsApp & W4B
            launched.clear()
            shadowOf(baseContext).grantPermissions(Manifest.permission.READ_CONTACTS)
            val waRow = VideoCallIntegrationHelper.lookupWhatsAppVideoDataRow(
                baseContext,
                50L,
                VideoCallIntegrationHelper.WHATSAPP_PACKAGE,
            )
            assertNotNull(waRow)
            assertEquals("content://com.android.contacts/data/201", waRow!!.first.toString())
            assertEquals(VideoCallIntegrationHelper.MIME_WHATSAPP_VIDEO_CALL, waRow.second)

            val waDataIntent = VideoCallIntegrationHelper.buildWhatsAppVideoIntent(
                context = baseContext,
                rawNumber = "+14155550123",
                contactId = 50L,
                defaultCountryIso = "US",
                packageName = VideoCallIntegrationHelper.WHATSAPP_PACKAGE,
            )!!
            assertEquals(VideoCallIntegrationHelper.MIME_WHATSAPP_VIDEO_CALL, waDataIntent.type)
            assertEquals(VideoCallIntegrationHelper.WHATSAPP_PACKAGE, waDataIntent.`package`)
            registerResolvableActivity(baseContext, waDataIntent, VideoCallIntegrationHelper.WHATSAPP_PACKAGE)

            assertTrue(
                VideoCallIntegrationHelper.launchOrChooseVideoCall(
                    context = recCtx,
                    rawNumber = "+14155550123",
                    contactId = 50L,
                    defaultCountryIso = "US",
                    onChooseTargets = { chooserCalled = true },
                )
            )
            assertFalse(chooserCalled)
            assertEquals(VideoCallIntegrationHelper.WHATSAPP_PACKAGE, launched.single().`package`)
            assertEquals(VideoCallIntegrationHelper.MIME_WHATSAPP_VIDEO_CALL, launched.single().type)
            assertEquals("content://com.android.contacts/data/201", launched.single().data.toString())
            assertNoCellularCallLaunched(launched, baseContext)

            // 3. WhatsApp Business only for contact 51L via W4B Data row
            launched.clear()
            fakeProvider.rows.clear()
            fakeProvider.rows += FakeDataRow(301L, 51L, VideoCallIntegrationHelper.MIME_WHATSAPP_BUSINESS_VIDEO_CALL)
            val w4bDataIntent = VideoCallIntegrationHelper.buildWhatsAppVideoIntent(
                context = baseContext,
                rawNumber = "+14155550999",
                contactId = 51L,
                defaultCountryIso = "US",
                packageName = VideoCallIntegrationHelper.WHATSAPP_BUSINESS_PACKAGE,
            )!!
            registerResolvableActivity(baseContext, w4bDataIntent, VideoCallIntegrationHelper.WHATSAPP_BUSINESS_PACKAGE)
            assertTrue(
                VideoCallIntegrationHelper.launchOrChooseVideoCall(
                    context = recCtx,
                    rawNumber = "+14155550999",
                    contactId = 51L,
                    defaultCountryIso = "US",
                    onChooseTargets = { chooserCalled = true },
                )
            )
            assertFalse(chooserCalled)
            assertEquals(VideoCallIntegrationHelper.WHATSAPP_BUSINESS_PACKAGE, launched.single().`package`)
            assertEquals(VideoCallIntegrationHelper.MIME_WHATSAPP_BUSINESS_VIDEO_CALL, launched.single().type)
            assertNoCellularCallLaunched(launched, baseContext)

            // 4. Launcher-only WhatsApp fallback copies number to clipboard and opens launcher
            launched.clear()
            fakeProvider.rows.clear()
            clipboard.setPrimaryClip(ClipData.newPlainText("clear", ""))
            registerInstalledLauncherApp(baseContext, VideoCallIntegrationHelper.WHATSAPP_PACKAGE)
            val launcherRes = VideoCallIntegrationHelper.resolveVideoCall(baseContext, "+14155550777", null, "US")
            assertTrue(launcherRes is VideoCallResolution.SingleTarget)
            val target = (launcherRes as VideoCallResolution.SingleTarget).target
            assertEquals(VideoCallProvider.WHATSAPP_VIDEO, target.provider)
            assertTrue(target.usesClipboardFallback)
            assertTrue(VideoCallIntegrationHelper.launchVideoCallTarget(recCtx, target))
            assertEquals("+14155550777", clipboard.primaryClip?.getItemAt(0)?.text?.toString())
            assertEquals(Intent.ACTION_MAIN, launched.single().action)
            assertEquals(VideoCallIntegrationHelper.WHATSAPP_PACKAGE, targetPackageOf(launched.single()))
            assertNoCellularCallLaunched(launched, baseContext)
        } finally {
            ShadowContentResolver.registerProviderInternal(ContactsContract.AUTHORITY, previousProvider)
            shadowOf(baseContext).denyPermissions(Manifest.permission.READ_CONTACTS)
        }
    }

    @Test
    fun `both Google Meet and WhatsApp installed returns MultipleTargets for chooser and launches picked target without cellular call`() {
        val baseContext = ApplicationProvider.getApplicationContext<Context>()
        val meetIntent = VideoCallIntegrationHelper.buildMeetVideoIntent(baseContext, "+14155550100")!!
        val waIntent = VideoCallIntegrationHelper.buildWhatsAppVideoIntent(
            context = baseContext,
            rawNumber = "+14155550100",
            packageName = VideoCallIntegrationHelper.WHATSAPP_PACKAGE,
        )!!
        val w4bIntent = VideoCallIntegrationHelper.buildWhatsAppVideoIntent(
            context = baseContext,
            rawNumber = "+14155550100",
            packageName = VideoCallIntegrationHelper.WHATSAPP_BUSINESS_PACKAGE,
        )!!

        registerResolvableActivity(baseContext, meetIntent, VideoCallIntegrationHelper.GOOGLE_MEET_PACKAGE)
        registerResolvableActivity(baseContext, waIntent, VideoCallIntegrationHelper.WHATSAPP_PACKAGE)
        registerResolvableActivity(baseContext, w4bIntent, VideoCallIntegrationHelper.WHATSAPP_BUSINESS_PACKAGE)

        val resolution = VideoCallIntegrationHelper.resolveVideoCall(baseContext, "+14155550100")
        assertTrue(resolution is VideoCallResolution.MultipleTargets)
        val targets = (resolution as VideoCallResolution.MultipleTargets).targets
        assertEquals(
            listOf(
                VideoCallProvider.GOOGLE_MEET,
                VideoCallProvider.WHATSAPP_VIDEO,
                VideoCallProvider.WHATSAPP_BUSINESS_VIDEO,
            ),
            targets.map { it.provider },
        )

        val launched = mutableListOf<Intent>()
        val chosen = mutableListOf<VideoCallProvider>()
        val recCtx = recordingContext(baseContext, launched)
        val ok = VideoCallIntegrationHelper.launchOrChooseVideoCall(
            context = recCtx,
            rawNumber = "+14155550100",
            onChooseTargets = { available ->
                chosen += available.map { it.provider }
            },
        )
        assertTrue(ok)
        assertEquals(
            listOf(
                VideoCallProvider.GOOGLE_MEET,
                VideoCallProvider.WHATSAPP_VIDEO,
                VideoCallProvider.WHATSAPP_BUSINESS_VIDEO,
            ),
            chosen,
        )
        assertTrue("Resolution to chooser must NOT start any activity before user picks", launched.isEmpty())

        // Pick Google Meet
        assertTrue(VideoCallIntegrationHelper.launchVideoCallTarget(recCtx, targets[0]))
        assertEquals(VideoCallIntegrationHelper.GOOGLE_MEET_PACKAGE, launched.single().`package`)
        assertEquals(VideoCallIntegrationHelper.ACTION_MEET_CALL, launched.single().action)
        assertNoCellularCallLaunched(launched, baseContext)

        // Pick WhatsApp Video
        launched.clear()
        assertTrue(VideoCallIntegrationHelper.launchVideoCallTarget(recCtx, targets[1]))
        assertEquals(VideoCallIntegrationHelper.WHATSAPP_PACKAGE, launched.single().`package`)
        assertEquals("https://wa.me/14155550100", launched.single().data.toString())
        assertNoCellularCallLaunched(launched, baseContext)

        // Pick WhatsApp Business Video
        launched.clear()
        assertTrue(VideoCallIntegrationHelper.launchVideoCallTarget(recCtx, targets[2]))
        assertEquals(VideoCallIntegrationHelper.WHATSAPP_BUSINESS_PACKAGE, launched.single().`package`)
        assertEquals("https://wa.me/14155550100", launched.single().data.toString())
        assertNoCellularCallLaunched(launched, baseContext)
    }

    @Test
    fun `neither video app installed emits feedback and NEVER falls back to ACTION_CALL, ACTION_DIAL, or TelecomManager`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).grantPermissions(Manifest.permission.CALL_PHONE)

        try {
            // Register carrier handlers to prove VideoCallIntegrationHelper refuses cellular fallback
            registerResolvableActivity(
                app,
                Intent(Intent.ACTION_CALL, Uri.parse("tel:+14155550888")),
                "com.android.server.telecom",
            )
            registerResolvableActivity(
                app,
                Intent(Intent.ACTION_DIAL, Uri.parse("tel:+14155550888")),
                "com.android.dialer",
            )
            registerResolvableActivity(
                app,
                Intent(Intent.ACTION_VIEW, Uri.parse("tel:+14155550888")),
                "com.android.dialer",
            )

            assertEquals(
                VideoCallResolution.NoAppsInstalled,
                VideoCallIntegrationHelper.resolveVideoCall(app, "+14155550888"),
            )

            val launched = mutableListOf<Intent>()
            val feedback = mutableListOf<String>()
            var chooserCalled = false
            val recCtx = recordingContext(app, launched)

            assertFalse(
                VideoCallIntegrationHelper.launchOrChooseVideoCall(
                    context = recCtx,
                    rawNumber = "+14155550888",
                    onChooseTargets = { chooserCalled = true },
                    onFeedback = { feedback += it },
                )
            )
            assertFalse(chooserCalled)
            assertTrue(launched.isEmpty())
            assertEquals(VideoCallIntegrationHelper.VIDEO_UNAVAILABLE_MESSAGE, feedback.single())
            assertNoCellularCallLaunched(launched, app)

            // Failing startActivity on a target without launcher fallback also emits unavailable feedback safely
            feedback.clear()
            val resolvableTarget = com.myphone.dialer.domain.telecom.VideoCallTarget(
                provider = VideoCallProvider.WHATSAPP_VIDEO,
                packageName = VideoCallIntegrationHelper.WHATSAPP_PACKAGE,
                displayName = VideoCallProvider.WHATSAPP_VIDEO.label,
                launchIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/14155550888"))
                    .setPackage(VideoCallIntegrationHelper.WHATSAPP_PACKAGE),
            )
            val failCtx = recordingContext(app, launched) { true }
            assertFalse(
                VideoCallIntegrationHelper.launchVideoCallTarget(
                    context = failCtx,
                    target = resolvableTarget,
                    onFeedback = { feedback += it },
                )
            )
            assertEquals(VideoCallIntegrationHelper.VIDEO_UNAVAILABLE_MESSAGE, feedback.single())
            assertNoCellularCallLaunched(launched, app)
        } finally {
            shadowOf(app).denyPermissions(Manifest.permission.CALL_PHONE)
        }
    }

    @Test
    fun `video provider labels and unavailability feedback contain zero emojis`() {
        VideoCallProvider.entries.forEach { provider ->
            assertFalse("Provider label must not contain emojis: ${provider.label}", containsEmoji(provider.label))
        }
        assertFalse(
            "Feedback message must not contain emojis: ${VideoCallIntegrationHelper.VIDEO_UNAVAILABLE_MESSAGE}",
            containsEmoji(VideoCallIntegrationHelper.VIDEO_UNAVAILABLE_MESSAGE),
        )
    }
}
