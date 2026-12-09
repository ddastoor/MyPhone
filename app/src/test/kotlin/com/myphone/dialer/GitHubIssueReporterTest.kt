package com.myphone.dialer

import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ResolveInfo
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.myphone.dialer.domain.feedback.GitHubIssueHelper
import com.myphone.dialer.domain.feedback.GitHubIssueType
import com.myphone.dialer.domain.feedback.NormalizedRedactionRect
import com.myphone.dialer.domain.feedback.SafeDeviceDiagnostics
import com.myphone.dialer.domain.search.AppQuickActionId
import com.myphone.dialer.domain.search.UniversalSearchEngine
import com.myphone.dialer.ui.components.ReportGitHubIssueDialog
import com.myphone.dialer.ui.theme.MyPhoneTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GitHubIssueReporterTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun buildConfig_bakesExpectedGitHubRepoUrl_andBuildsValidEncodedIssueUri() {
        assertEquals("https://github.com/ddastoor/MyPhone", BuildConfig.GITHUB_REPO_URL)

        val diag = SafeDeviceDiagnostics(
            appVersionName = "1.32.0",
            appVersionCode = 61,
            androidRelease = "16",
            apiLevel = 36,
            deviceModel = "Google Pixel 9",
            screenSizeDp = "411dp x 914dp",
            isDefaultDialer = true,
            isCallScreeningHeld = true,
        )

        val bugUri = GitHubIssueHelper.buildNewIssueUri(
            type = GitHubIssueType.BUG,
            title = "Dialpad beep issue",
            description = "Steps:\n1. Open dialpad\n2. Tap 5",
            diagnostics = diag,
            screenshotCount = 2,
            redactedCount = 1,
        )
        assertEquals("https", bugUri.scheme)
        assertEquals("github.com", bugUri.host)
        assertEquals("/ddastoor/MyPhone/issues/new", bugUri.path)
        assertEquals("Dialpad beep issue", bugUri.getQueryParameter("title"))
        assertEquals("bug", bugUri.getQueryParameter("labels"))
        val body = bugUri.getQueryParameter("body").orEmpty()
        assertTrue(body.contains("### Bug Description & Steps to Reproduce"))
        assertTrue(body.contains("Google Pixel 9"))
        assertTrue(body.contains("v1.32.0 (build 61)"))
        assertTrue(body.contains("1 redacted copy saved to Pictures/MyPhone Reports"))

        // Feature request without diagnostics omits diagnostics table
        val featUri = GitHubIssueHelper.buildNewIssueUri(
            type = GitHubIssueType.ENHANCEMENT,
            title = "Dark dialer accent",
            description = "Add an option",
            diagnostics = null,
            screenshotCount = 0,
        )
        assertEquals("enhancement", featUri.getQueryParameter("labels"))
        val featBody = featUri.getQueryParameter("body").orEmpty()
        assertTrue(featBody.contains("### Feature Description"))
        assertFalse(featBody.contains("### App & Device Diagnostics"))
        assertFalse(featBody.contains("### Screenshots"))
    }

    @Test
    fun buildNewIssueUri_truncatesOverlyLongBodiesSafely() {
        val hugeDesc = "A".repeat(8_000)
        val uri = GitHubIssueHelper.buildNewIssueUri(
            type = GitHubIssueType.BUG,
            title = "Long report",
            description = hugeDesc,
            diagnostics = null,
        )
        val body = uri.getQueryParameter("body").orEmpty()
        assertTrue(body.length <= GitHubIssueHelper.MAX_URL_BODY_CHARS + 10)
        assertTrue(body.contains("Truncated for URL limit"))
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun redactionEngine_blacksOutExactNormalizedPixelsWithoutMutatingSourceBitmap() {
        // Reverse-dragged & out-of-bounds rect should normalize cleanly
        val reversed = NormalizedRedactionRect(left = 0.8f, top = 0.6f, right = 0.2f, bottom = 0.2f).normalized()
        assertEquals(0.2f, reversed.left, 0.0001f)
        assertEquals(0.2f, reversed.top, 0.0001f)
        assertEquals(0.8f, reversed.right, 0.0001f)
        assertEquals(0.6f, reversed.bottom, 0.0001f)
        assertTrue(reversed.isMeaningful)
        assertFalse(NormalizedRedactionRect(0.5f, 0.5f, 0.502f, 0.502f).isMeaningful)

        val source = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.WHITE)
        }
        val redacted = GitHubIssueHelper.applyBlackoutRects(
            source = source,
            normalizedRects = listOf(reversed),
        )
        assertNotSame(source, redacted)
        // Original bitmap must remain 100% untouched (still WHITE)
        assertEquals(Color.WHITE, source.getPixel(50, 40))
        // Redacted copy must have solid BLACK inside [20..80, 20..60] and WHITE outside
        assertEquals(Color.BLACK, redacted.getPixel(50, 40))
        assertEquals(Color.WHITE, redacted.getPixel(10, 10))
        assertEquals(Color.WHITE, redacted.getPixel(90, 90))
    }

    @Test
    fun browserIntent_prefersChromeOverGitHubAppForReliableQueryPrefill() {
        val app = RuntimeEnvironment.getApplication()
        val pm = Shadows.shadowOf(app.packageManager)
        val issueUri = Uri.parse("https://github.com/ddastoor/MyPhone/issues/new?title=Test&labels=bug")
        val chromeProbe = Intent(Intent.ACTION_VIEW, issueUri).apply {
            setPackage("com.android.chrome")
            addCategory(Intent.CATEGORY_BROWSABLE)
        }
        val chromeInfo = ResolveInfo().apply {
            activityInfo = ActivityInfo().apply {
                packageName = "com.android.chrome"
                name = "com.google.android.apps.chrome.Main"
            }
        }
        @Suppress("DEPRECATION")
        pm.addResolveInfoForIntent(chromeProbe, chromeInfo)

        val resolved = GitHubIssueHelper.buildBrowserIssueIntent(app, issueUri)
        assertEquals("com.android.chrome", resolved.`package`)
        assertEquals(issueUri, resolved.data)
    }

    @Test
    fun universalSearch_matchesReportGitHubIssueAction() {
        val bugMatches = UniversalSearchEngine.matchQuickActions("report bug")
        assertTrue(bugMatches.any { it.id == AppQuickActionId.REPORT_GITHUB_ISSUE })

        val githubMatches = UniversalSearchEngine.matchQuickActions("github issue")
        assertTrue(githubMatches.any { it.id == AppQuickActionId.REPORT_GITHUB_ISSUE })
    }

    @Test
    fun reportGitHubIssueDialog_showsPrivacyReminderBakedRepoAndValidatesSubmission() {
        var dismissed = false
        composeRule.setContent {
            MyPhoneTheme {
                ReportGitHubIssueDialog(
                    isDefaultDialer = true,
                    isCallScreeningHeld = false,
                    onDismiss = { dismissed = true },
                )
            }
        }

        // Displays baked-in repo name & privacy reminder
        composeRule.onNodeWithText("ddastoor/MyPhone").assertIsDisplayed()
        composeRule.onNodeWithTag("issue_privacy_reminder").performScrollTo().assertIsDisplayed()

        // Submit disabled until title is provided
        composeRule.onNodeWithTag("issue_submit_button").assertIsNotEnabled()
        composeRule.onNodeWithTag("issue_title_input").performScrollTo().performTextInput("Test bug title")
        composeRule.onNodeWithTag("issue_submit_button").assertIsEnabled()

        // Diagnostics switch defaults ON and can be toggled OFF
        composeRule.onNodeWithTag("issue_include_diagnostics_switch").performScrollTo().assertIsOn().performClick()
        composeRule.onNodeWithTag("issue_include_diagnostics_switch").assertIsOff()

        // Cancel dismisses dialog
        composeRule.onNodeWithTag("issue_cancel_button").performClick()
        assertTrue(dismissed)
    }
}
