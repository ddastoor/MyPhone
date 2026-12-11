package com.myphone.dialer.domain.feedback

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.myphone.dialer.BuildConfig
import java.io.File
import java.io.FileOutputStream
import com.myphone.dialer.system.runCatchingLogged

enum class GitHubIssueType(
    val displayLabel: String,
    val githubLabel: String,
    val titlePlaceholder: String,
) {
    BUG(
        displayLabel = "Bug report",
        githubLabel = "bug",
        titlePlaceholder = "Short summary of the bug",
    ),
    ENHANCEMENT(
        displayLabel = "Feature request",
        githubLabel = "enhancement",
        titlePlaceholder = "Short summary of the feature idea",
    ),
}

data class SafeDeviceDiagnostics(
    val appVersionName: String,
    val appVersionCode: Int,
    val androidRelease: String,
    val apiLevel: Int,
    val deviceModel: String,
    val screenSizeDp: String,
    val isDefaultDialer: Boolean,
    val isCallScreeningHeld: Boolean,
)

/**
 * Normalized `[0f, 1f]` blackout rectangle so finger-drawn redaction bars map cleanly onto
 * the full-resolution screenshot regardless of preview size or aspect ratio.
 */
data class NormalizedRedactionRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    fun normalized(): NormalizedRedactionRect {
        val l = minOf(left, right).coerceIn(0f, 1f)
        val r = maxOf(left, right).coerceIn(0f, 1f)
        val t = minOf(top, bottom).coerceIn(0f, 1f)
        val b = maxOf(top, bottom).coerceIn(0f, 1f)
        return NormalizedRedactionRect(l, t, r, b)
    }

    val isMeaningful: Boolean
        get() {
            val n = normalized()
            return (n.right - n.left) >= 0.01f && (n.bottom - n.top) >= 0.01f
        }
}

data class AttachedIssueScreenshot(
    val id: String,
    val sourceUri: Uri,
    val displayUri: Uri = sourceUri,
    val isRedacted: Boolean = false,
    val redactedFileUri: Uri? = null,
    val gallerySavedUri: Uri? = null,
) {
    val preferredClipboardUri: Uri
        get() = redactedFileUri ?: displayUri
}

data class RedactedScreenshotResult(
    val fileProviderUri: Uri,
    val galleryUri: Uri?,
)

data class GitHubIssueLaunchResult(
    val launched: Boolean,
    val issueUri: Uri,
    val copiedScreenshotToClipboard: Boolean,
    val copiedBodyToClipboard: Boolean,
    val feedbackMessage: String,
)

/**
 * 100% offline GitHub Issues composer & browser handoff helper (zero `INTERNET` permission).
 * Builds pre-filled `issues/new` URLs against [BuildConfig.GITHUB_REPO_URL], collects zero-PII
 * diagnostics, applies solid blackout redactions offline, and prefers launching in the browser
 * so GitHub's web form reliably pre-fills title/body/labels and supports screenshot uploads.
 */
object GitHubIssueHelper {

    const val MAX_ATTACHED_SCREENSHOTS = 5
    const val MAX_URL_BODY_CHARS = 5_000
    const val MAX_REDACTION_DIMENSION_PX = 2_048
    private const val CHROME_PACKAGE = "com.android.chrome"
    private const val GITHUB_APP_PACKAGE = "com.github.android"
    private const val FILE_PROVIDER_SUFFIX = ".fileprovider"
    private const val CACHE_DIR_NAME = "issue_reports"

    fun normalizeRepoBaseUrl(rawUrl: String = BuildConfig.GITHUB_REPO_URL): String {
        val trimmed = rawUrl.trim().trimEnd('/')
        return trimmed.ifEmpty { "https://github.com/ddastoor/MyPhone" }
    }

    fun collectSafeDiagnostics(
        context: Context,
        isDefaultDialer: Boolean,
        isCallScreeningHeld: Boolean,
    ): SafeDeviceDiagnostics {
        val cfg = context.resources.configuration
        val manufacturer = Build.MANUFACTURER.orEmpty().trim()
        val model = Build.MODEL.orEmpty().trim()
        val deviceLabel = when {
            manufacturer.isEmpty() -> model.ifEmpty { "Android Device" }
            model.startsWith(manufacturer, ignoreCase = true) -> model
            else -> "$manufacturer $model".trim()
        }
        return SafeDeviceDiagnostics(
            appVersionName = BuildConfig.VERSION_NAME,
            appVersionCode = BuildConfig.VERSION_CODE,
            androidRelease = Build.VERSION.RELEASE.orEmpty().ifBlank { "Unknown" },
            apiLevel = Build.VERSION.SDK_INT,
            deviceModel = deviceLabel,
            screenSizeDp = "${cfg.screenWidthDp}dp x ${cfg.screenHeightDp}dp",
            isDefaultDialer = isDefaultDialer,
            isCallScreeningHeld = isCallScreeningHeld,
        )
    }

    fun buildIssueBodyMarkdown(
        type: GitHubIssueType,
        description: String,
        diagnostics: SafeDeviceDiagnostics?,
        screenshotCount: Int = 0,
        redactedCount: Int = 0,
        recentInternalErrors: List<String> = emptyList(),
    ): String {
        val cleanDesc = description.trim()
        return buildString {
            append(
                if (type == GitHubIssueType.BUG) {
                    "### Bug Description & Steps to Reproduce\n"
                } else {
                    "### Feature Description\n"
                },
            )
            append(cleanDesc.ifEmpty { "_Describe what happened or what you'd like to see._" })

            if (screenshotCount > 0) {
                append("\n\n### Screenshots\n")
                val note = if (redactedCount > 0) {
                    "<!-- Attach your $screenshotCount screenshot(s) here ($redactedCount redacted copy saved to Pictures/MyPhone Reports) via \"Add files\" or Paste -->"
                } else {
                    "<!-- Attach your $screenshotCount screenshot(s) here via \"Add files\" or Paste -->"
                }
                append(note)
            }

            if (diagnostics != null) {
                append("\n\n### App & Device Diagnostics\n")
                append("| Field | Value |\n")
                append("| --- | --- |\n")
                append("| App Version | v").append(diagnostics.appVersionName)
                    .append(" (build ").append(diagnostics.appVersionCode).append(") |\n")
                append("| Android OS | Android ").append(diagnostics.androidRelease)
                    .append(" (API ").append(diagnostics.apiLevel).append(") |\n")
                append("| Device | ").append(diagnostics.deviceModel).append(" |\n")
                append("| Screen | ").append(diagnostics.screenSizeDp).append(" |\n")
                append("| Default Phone Role | ")
                    .append(if (diagnostics.isDefaultDialer) "Held" else "Not held").append(" |\n")
                append("| Call Screening Role | ")
                    .append(if (diagnostics.isCallScreeningHeld) "Held" else "Not held").append(" |\n")
                if (recentInternalErrors.isNotEmpty()) {
                    // Exception types and MyPhone code locations only: no messages, numbers or names.
                    append("\n#### Recent handled errors\n")
                    recentInternalErrors.forEach { append("- `").append(it).append("`\n") }
                }
            }
        }.trim()
    }

    fun buildNewIssueUri(
        repoUrl: String = BuildConfig.GITHUB_REPO_URL,
        type: GitHubIssueType,
        title: String,
        description: String,
        diagnostics: SafeDeviceDiagnostics?,
        screenshotCount: Int = 0,
        redactedCount: Int = 0,
    ): Uri {
        val base = normalizeRepoBaseUrl(repoUrl)
        val fullBody = buildIssueBodyMarkdown(
            type = type,
            description = description,
            diagnostics = diagnostics,
            screenshotCount = screenshotCount,
            redactedCount = redactedCount,
            recentInternalErrors = if (diagnostics != null) com.myphone.dialer.system.AppLog.recentForReport() else emptyList(),
        )
        val urlSafeBody = if (fullBody.length > MAX_URL_BODY_CHARS) {
            fullBody.take(MAX_URL_BODY_CHARS - 60).trimEnd() +
                "\n\n_(Truncated for URL limit — full details copied to clipboard)_"
        } else {
            fullBody
        }
        return Uri.parse("$base/issues/new").buildUpon()
            .appendQueryParameter("title", title.trim())
            .appendQueryParameter("body", urlSafeBody)
            .appendQueryParameter("labels", type.githubLabel)
            .build()
    }

    /**
     * Resolves a browser Intent for [issueUri] (preferring Chrome or the device's default browser
     * instead of `com.github.android`, which often drops `title`/`body` query parameters).
     */
    fun buildBrowserIssueIntent(context: Context, issueUri: Uri): Intent {
        val chromeIntent = Intent(Intent.ACTION_VIEW, issueUri).apply {
            setPackage(CHROME_PACKAGE)
            addCategory(Intent.CATEGORY_BROWSABLE)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (isResolvable(context, chromeIntent)) {
            return chromeIntent
        }

        val browserProbe = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
        }
        val browserPkg = runCatchingLogged {
            val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.queryIntentActivities(
                    browserProbe,
                    PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()),
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.queryIntentActivities(browserProbe, PackageManager.MATCH_DEFAULT_ONLY)
            }
            resolved.firstOrNull { info ->
                val pkg = info.activityInfo?.packageName.orEmpty()
                pkg.isNotBlank() && pkg != GITHUB_APP_PACKAGE && pkg != context.packageName
            }?.activityInfo?.packageName
        }.getOrNull()

        return Intent(Intent.ACTION_VIEW, issueUri).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
            if (!browserPkg.isNullOrBlank()) {
                setPackage(browserPkg)
            }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun launchGitHubIssue(
        context: Context,
        type: GitHubIssueType,
        title: String,
        description: String,
        diagnostics: SafeDeviceDiagnostics?,
        screenshots: List<AttachedIssueScreenshot>,
        repoUrl: String = BuildConfig.GITHUB_REPO_URL,
    ): GitHubIssueLaunchResult {
        val redactedCount = screenshots.count { it.isRedacted }
        val fullBody = buildIssueBodyMarkdown(
            type = type,
            description = description,
            diagnostics = diagnostics,
            screenshotCount = screenshots.size,
            redactedCount = redactedCount,
            recentInternalErrors = if (diagnostics != null) com.myphone.dialer.system.AppLog.recentForReport() else emptyList(),
        )
        val issueUri = buildNewIssueUri(
            repoUrl = repoUrl,
            type = type,
            title = title,
            description = description,
            diagnostics = diagnostics,
            screenshotCount = screenshots.size,
            redactedCount = redactedCount,
        )

        var copiedScreenshot = false
        var copiedBody = false
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        if (clipboard != null) {
            val firstScreenshot = screenshots.firstOrNull()
            if (firstScreenshot != null) {
                copiedScreenshot = runCatchingLogged {
                    val clip = ClipData.newUri(
                        context.contentResolver,
                        "MyPhone Issue Screenshot",
                        firstScreenshot.preferredClipboardUri,
                    )
                    clipboard.setPrimaryClip(clip)
                    true
                }.getOrDefault(false)
            }
            if (!copiedScreenshot) {
                copiedBody = runCatchingLogged {
                    clipboard.setPrimaryClip(ClipData.newPlainText("GitHub Issue Report", fullBody))
                    true
                }.getOrDefault(false)
            }
        }

        val browserIntent = buildBrowserIssueIntent(context, issueUri)
        val launched = runCatchingLogged {
            context.startActivity(browserIntent)
            true
        }.getOrElse {
            val fallback = Intent(Intent.ACTION_VIEW, issueUri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatchingLogged {
                context.startActivity(fallback)
                true
            }.getOrDefault(false)
        }

        val feedback = when {
            !launched -> "No browser found — issue text copied to clipboard"
            screenshots.isEmpty() -> "GitHub issue form opened with your report"
            redactedCount > 0 ->
                "Issue opened — tap \"Add files\" or Paste to attach your ${screenshots.size} screenshot(s) (redacted copy saved at top of Photos)"
            else ->
                "Issue opened — tap \"Add files\" or Paste to attach your ${screenshots.size} screenshot(s)"
        }

        return GitHubIssueLaunchResult(
            launched = launched,
            issueUri = issueUri,
            copiedScreenshotToClipboard = copiedScreenshot,
            copiedBodyToClipboard = copiedBody,
            feedbackMessage = feedback,
        )
    }

    /**
     * Pure offline bitmap redactor: renders solid opaque black bars over each normalized rectangle
     * on a fresh mutable ARGB_8888 copy without modifying [source].
     */
    fun applyBlackoutRects(
        source: Bitmap,
        normalizedRects: List<NormalizedRedactionRect>,
    ): Bitmap {
        val copy = source.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(copy)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            style = Paint.Style.FILL
        }
        val w = copy.width.toFloat()
        val h = copy.height.toFloat()
        for (raw in normalizedRects) {
            if (!raw.isMeaningful) continue
            val rect = raw.normalized()
            canvas.drawRect(
                rect.left * w,
                rect.top * h,
                rect.right * w,
                rect.bottom * h,
                paint,
            )
        }
        return copy
    }

    fun decodeScaledBitmap(
        context: Context,
        uri: Uri,
        maxDimensionPx: Int = MAX_REDACTION_DIMENSION_PX,
    ): Bitmap? {
        return runCatchingLogged {
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, boundsOpts)
            }
            val srcW = boundsOpts.outWidth
            val srcH = boundsOpts.outHeight
            if (srcW <= 0 || srcH <= 0) return@runCatchingLogged null

            var sampleSize = 1
            while ((srcW / sampleSize) > maxDimensionPx || (srcH / sampleSize) > maxDimensionPx) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            }
        }.getOrNull()
    }

    /**
     * Applies [normalizedRects] to [sourceUri], writes a metadata-stripped redacted PNG to both
     * FileProvider cache (for clipboard paste & preview) and `Pictures/MyPhone Reports` via
     * MediaStore (zero storage permissions on Android 10+) so the redacted copy appears at #1
     * in GitHub's "Add files" picker without touching the user's original photo.
     */
    fun saveRedactedScreenshot(
        context: Context,
        sourceUri: Uri,
        normalizedRects: List<NormalizedRedactionRect>,
        nowMillis: Long = System.currentTimeMillis(),
    ): RedactedScreenshotResult? {
        val sourceBitmap = decodeScaledBitmap(context, sourceUri) ?: return null
        val redactedBitmap = try {
            applyBlackoutRects(sourceBitmap, normalizedRects)
        } finally {
            if (!sourceBitmap.isRecycled) sourceBitmap.recycle()
        }

        return try {
            val cacheDir = File(context.cacheDir, CACHE_DIR_NAME).apply { mkdirs() }
            val fileName = "redacted_issue_$nowMillis.png"
            val cacheFile = File(cacheDir, fileName)
            FileOutputStream(cacheFile).use { out ->
                redactedBitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            val fileProviderUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}$FILE_PROVIDER_SUFFIX",
                cacheFile,
            )

            // Also publish redacted copy to Pictures/MyPhone Reports so GitHub's file picker shows it first
            val galleryUri = runCatchingLogged {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                    put(
                        MediaStore.Images.Media.RELATIVE_PATH,
                        "${Environment.DIRECTORY_PICTURES}/MyPhone Reports",
                    )
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val insertedUri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: return@runCatchingLogged null
                resolver.openOutputStream(insertedUri)?.use { out ->
                    redactedBitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                }
                val doneValues = ContentValues().apply {
                    put(MediaStore.Images.Media.IS_PENDING, 0)
                }
                resolver.update(insertedUri, doneValues, null, null)
                insertedUri
            }.getOrNull()

            RedactedScreenshotResult(
                fileProviderUri = fileProviderUri,
                galleryUri = galleryUri,
            )
        } catch (_: Throwable) {
            null
        } finally {
            if (!redactedBitmap.isRecycled) redactedBitmap.recycle()
        }
    }

    private fun isResolvable(context: Context, intent: Intent): Boolean {
        return runCatchingLogged {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.resolveActivity(
                    intent,
                    PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()),
                ) != null
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY) != null
            }
        }.getOrDefault(false)
    }
}
