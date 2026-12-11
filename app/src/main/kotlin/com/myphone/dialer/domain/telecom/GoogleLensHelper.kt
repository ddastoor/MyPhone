package com.myphone.dialer.domain.telecom

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import com.myphone.dialer.system.runCatchingLogged

/**
 * Outbound launcher for Google Lens (`com.google.ar.lens` or `googleapp://lens`
 * via Google App), supporting both live Lens camera and direct image sharing
 * via [FileProvider], falling back safely to the device camera or polite Toast feedback.
 */
object GoogleLensHelper {

    const val GOOGLE_LENS_PACKAGE = "com.google.ar.lens"
    const val GOOGLE_QUICK_SEARCH_BOX_PACKAGE = "com.google.android.googlequicksearchbox"
    const val LENS_DEEP_LINK_URI = "googleapp://lens"

    private const val LENS_SCANS_DIR = "lens_scans"
    private const val MAX_STALE_SCAN_AGE_MS = 60 * 60 * 1000L
    private const val MAX_SHARE_IMAGE_BYTES = 20 * 1024 * 1024

    fun buildLensLaunchIntent(context: Context): Intent? {
        val pm = context.packageManager
        val directLens = runCatchingLogged {
            pm.getLaunchIntentForPackage(GOOGLE_LENS_PACKAGE)
        }.getOrNull()
        if (directLens != null) {
            return directLens.apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }

        val quickSearchLens = Intent(Intent.ACTION_VIEW, Uri.parse(LENS_DEEP_LINK_URI)).apply {
            setPackage(GOOGLE_QUICK_SEARCH_BOX_PACKAGE)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (isResolvable(context, quickSearchLens)) {
            return quickSearchLens
        }

        val genericLensUri = Intent(Intent.ACTION_VIEW, Uri.parse(LENS_DEEP_LINK_URI)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (isResolvable(context, genericLensUri)) {
            return genericLensUri
        }
        return null
    }

    fun buildCameraFallbackIntent(): Intent =
        Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

    /**
     * Allocates a temporary image capture [Uri] backed by this app's [FileProvider]
     * under `cacheDir/lens_scans/`, pruning stale temporary scans older than 1 hour.
     */
    fun createCameraCaptureUri(context: Context): Uri? {
        return runCatchingLogged {
            val dir = ensureLensScansDir(context)
            val file = File(dir, "lens_capture_${System.currentTimeMillis()}.jpg")
            getUriForFileSafe(context, "${context.packageName}.fileprovider", file)
        }.getOrNull()
    }

    /**
     * Ensures [sourceUri] is backed by a shareable [FileProvider] URI with resolved MIME type
     * so external targets like Google Lens can read picked gallery/screenshot images reliably.
     */
    fun prepareShareableImageUri(context: Context, sourceUri: Uri): Pair<Uri, String>? {
        val resolvedMime = context.contentResolver?.let { resolver ->
            runCatchingLogged { resolver.getType(sourceUri) }.getOrNull()
        }?.trim()?.takeIf { it.startsWith("image/", ignoreCase = true) } ?: "image/jpeg"

        val selfAuthority = "${context.packageName}.fileprovider"
        if (sourceUri.authority == selfAuthority) {
            return sourceUri to resolvedMime
        }

        val copiedUri = runCatchingLogged {
            val dir = ensureLensScansDir(context)
            val ext = when {
                resolvedMime.contains("png", ignoreCase = true) -> "png"
                resolvedMime.contains("webp", ignoreCase = true) -> "webp"
                else -> "jpg"
            }
            val destFile = File(dir, "lens_pick_${System.currentTimeMillis()}.$ext")
            val input = context.contentResolver?.openInputStream(sourceUri) ?: return@runCatchingLogged null
            var totalBytes = 0
            input.use { stream ->
                FileOutputStream(destFile).use { out ->
                    val buffer = ByteArray(8192)
                    while (totalBytes < MAX_SHARE_IMAGE_BYTES) {
                        val toRead = minOf(buffer.size, MAX_SHARE_IMAGE_BYTES - totalBytes)
                        val read = stream.read(buffer, 0, toRead)
                        if (read <= 0) break
                        out.write(buffer, 0, read)
                        totalBytes += read
                    }
                }
            }
            if (totalBytes <= 0) {
                destFile.delete()
                return@runCatchingLogged null
            }
            getUriForFileSafe(context, selfAuthority, destFile)
        }.getOrNull()

        return (copiedUri ?: sourceUri) to resolvedMime
    }

    /**
     * Builds an image-sharing Intent prioritizing standalone Google Lens (`com.google.ar.lens`),
     * then Google App (`com.google.android.googlequicksearchbox`), via `ACTION_SEND` or
     * `ACTION_VIEW` fallback for image MIME types.
     */
    fun buildLensImageShareIntent(
        context: Context,
        imageUri: Uri,
        mimeType: String = "image/*",
    ): Intent? {
        val cleanMime = mimeType.trim().ifBlank { "image/*" }

        fun buildSendIntent(pkg: String): Intent =
            Intent(Intent.ACTION_SEND).apply {
                type = cleanMime
                putExtra(Intent.EXTRA_STREAM, imageUri)
                clipData = ClipData.newRawUri("Google Lens Scan", imageUri)
                setPackage(pkg)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }

        val lensSend = buildSendIntent(GOOGLE_LENS_PACKAGE)
        if (isResolvable(context, lensSend)) {
            return lensSend
        }

        val quickSearchSend = buildSendIntent(GOOGLE_QUICK_SEARCH_BOX_PACKAGE)
        if (isResolvable(context, quickSearchSend)) {
            return quickSearchSend
        }

        val lensView = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(imageUri, cleanMime)
            clipData = ClipData.newRawUri("Google Lens Scan", imageUri)
            setPackage(GOOGLE_LENS_PACKAGE)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (isResolvable(context, lensView)) {
            return lensView
        }

        return null
    }

    fun launchGoogleLensWithImage(
        context: Context,
        imageUri: Uri,
        onFeedback: ((String) -> Unit)? = null,
    ): Boolean {
        val (shareUri, mimeType) = prepareShareableImageUri(context, imageUri) ?: (imageUri to "image/*")
        val shareIntent = buildLensImageShareIntent(context, shareUri, mimeType)
        if (shareIntent != null) {
            shareIntent.`package`?.let { pkg ->
                runCatchingLogged {
                    context.grantUriPermission(pkg, shareUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            }
            val started = runCatchingLogged {
                context.startActivity(shareIntent)
                true
            }.getOrDefault(false)
            if (started) return true
        }

        val lensIntent = buildLensLaunchIntent(context)
        if (lensIntent != null) {
            val startedLens = runCatchingLogged {
                context.startActivity(lensIntent)
                true
            }.getOrDefault(false)
            if (startedLens) {
                val msg = "Opened Google Lens camera (direct image handoff unavailable)"
                onFeedback?.invoke(msg) ?: Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                return true
            }
        }

        // No Google Lens (common outside Pixels / Google builds): offer the phone's own scanner
        // (Bixby Vision, Xiaomi Scanner...) through the share sheet instead of throwing away the
        // photo the user just picked.
        val genericShare = Intent(Intent.ACTION_SEND).apply {
            type = mimeType.ifBlank { "image/*" }
            putExtra(Intent.EXTRA_STREAM, shareUri)
            clipData = ClipData.newRawUri("Scan", shareUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val startedChooser = runCatchingLogged {
            context.startActivity(
                Intent.createChooser(genericShare, "Scan with").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            true
        }.getOrDefault(false)
        val msg = if (startedChooser) LENS_MISSING_PICK_SCANNER_MESSAGE else "Google Lens is not installed on this device"
        onFeedback?.invoke(msg) ?: Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        return startedChooser
    }

    const val LENS_MISSING_PICK_SCANNER_MESSAGE = "Google Lens isn't installed: pick your phone's scanner app"

    /** True when Google Lens (its app or the Google app) can take an image or open its camera. */
    fun isLensAvailable(context: Context): Boolean =
        buildLensLaunchIntent(context) != null ||
            isResolvable(
                context,
                Intent(Intent.ACTION_SEND).apply {
                    type = "image/*"
                    setPackage(GOOGLE_LENS_PACKAGE)
                },
            )

    fun launchGoogleLens(
        context: Context,
        onFeedback: ((String) -> Unit)? = null,
    ): Boolean {
        val lensIntent = buildLensLaunchIntent(context)
        if (lensIntent != null) {
            val started = runCatchingLogged {
                context.startActivity(lensIntent)
                true
            }.getOrDefault(false)
            if (started) return true
        }

        val cameraIntent = buildCameraFallbackIntent()
        if (isResolvable(context, cameraIntent)) {
            val startedCamera = runCatchingLogged {
                context.startActivity(cameraIntent)
                true
            }.getOrDefault(false)
            if (startedCamera) {
                val msg = "Google Lens not found; opened Camera instead"
                onFeedback?.invoke(msg) ?: Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                return true
            }
        }

        val msg = "Google Lens is not installed on this device"
        onFeedback?.invoke(msg) ?: Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        return false
    }

    private fun ensureLensScansDir(context: Context): File {
        val dir = File(context.cacheDir, LENS_SCANS_DIR).apply { mkdirs() }
        val cutoff = System.currentTimeMillis() - MAX_STALE_SCAN_AGE_MS
        dir.listFiles()?.forEach { child ->
            if (child.isFile && child.lastModified() < cutoff) {
                child.delete()
            }
        }
        return dir
    }

    private fun getUriForFileSafe(context: Context, authority: String, file: File): Uri {
        return try {
            FileProvider.getUriForFile(context, authority, file)
        } catch (_: IllegalArgumentException) {
            evictFileProviderCache(authority)
            FileProvider.getUriForFile(context, authority, file)
        }
    }

    private fun evictFileProviderCache(authority: String) {
        runCatchingLogged {
            val cacheField = FileProvider::class.java.getDeclaredField("sCache").apply {
                isAccessible = true
            }
            val cache = cacheField.get(null) as? MutableMap<*, *> ?: return
            synchronized(cache) {
                cache.remove(authority)
            }
        }
    }

    private fun isResolvable(context: Context, intent: Intent): Boolean {
        return runCatchingLogged {
            context.packageManager.queryIntentActivities(intent, 0).isNotEmpty()
        }.getOrDefault(false)
    }
}
