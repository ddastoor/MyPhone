package com.myphone.dialer.domain.telecom

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.net.Uri
import android.os.Build
import android.widget.Toast
import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer

/**
 * Extracts clean subscriber digits, copies them to the clipboard, and discovers
 * and launches installed UPI / payment apps (including Google Pay India and
 * Google Pay / Wallet Global) with a safe clipboard-only fallback.
 */
object PaymentLaunchHelper {

    const val GOOGLE_PAY_INDIA_PACKAGE = "com.google.android.apps.nbu.paisa.user"
    const val GOOGLE_PAY_GLOBAL_PACKAGE = "com.google.android.apps.walletnfcrel"
    const val PHONEPE_PACKAGE = "com.phonepe.app"
    const val PAYTM_PACKAGE = "net.one97.paytm"
    const val BHIM_PACKAGE = "in.org.npci.upiapp"
    const val CRED_PACKAGE = "com.dreamplug.androidapp"
    const val SUPER_MONEY_PACKAGE = "money.super.payments"
    const val NAVI_PACKAGE = "com.naviapp"
    const val MOBIKWIK_PACKAGE = "com.mobikwik_new"
    const val FREECHARGE_PACKAGE = "com.freecharge.android"
    const val AMAZON_PACKAGE = "in.amazon.mShop.android.shopping"

    private const val ANDROID_SYSTEM_PACKAGE = "android"
    private const val RESOLVER_ACTIVITY_PACKAGE = "com.android.internal.app.ResolverActivity"

    data class KnownPaymentApp(
        val packageName: String,
        val displayName: String,
    )

    data class ResolvedPaymentTarget(
        val packageName: String,
        val displayName: String,
        val launchIntent: Intent,
        val isLauncherIntent: Boolean,
        val isKnownPaymentApp: Boolean,
    )

    val KNOWN_PAYMENT_APPS: List<KnownPaymentApp> = listOf(
        KnownPaymentApp(GOOGLE_PAY_INDIA_PACKAGE, "Google Pay"),
        KnownPaymentApp(GOOGLE_PAY_GLOBAL_PACKAGE, "Google Pay"),
        KnownPaymentApp(PHONEPE_PACKAGE, "PhonePe"),
        KnownPaymentApp(PAYTM_PACKAGE, "Paytm"),
        KnownPaymentApp(BHIM_PACKAGE, "BHIM"),
        KnownPaymentApp(CRED_PACKAGE, "CRED"),
        KnownPaymentApp(SUPER_MONEY_PACKAGE, "super.money"),
        KnownPaymentApp(NAVI_PACKAGE, "Navi"),
        KnownPaymentApp(MOBIKWIK_PACKAGE, "MobiKwik"),
        KnownPaymentApp(FREECHARGE_PACKAGE, "Freecharge"),
        KnownPaymentApp(AMAZON_PACKAGE, "Amazon Pay"),
    )

    private val knownAppsByPackage: Map<String, KnownPaymentApp> =
        KNOWN_PAYMENT_APPS.associateBy { it.packageName }

    fun extractPayableNumber(
        rawNumber: String,
        defaultCountryIso: String = "US",
    ): String {
        val normalized = PhoneNumberNormalizer.normalizeLookupKey(rawNumber, defaultCountryIso)
        if (normalized.isEmpty()) return ""
        val digitsOnly = normalized.filter { it in '0'..'9' }
        if (digitsOnly.isEmpty()) return ""
        val split = PhoneNumberNormalizer.splitCountryCode(digitsOnly)
        if (split != null && split.second.length >= 10) {
            return split.second
        }
        return if (digitsOnly.length > 10) digitsOnly.takeLast(10) else digitsOnly
    }

    fun buildUpiIntent(): Intent =
        Intent(Intent.ACTION_VIEW, Uri.parse("upi://pay")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

    fun buildTezIntent(): Intent =
        Intent(Intent.ACTION_VIEW, Uri.parse("tez://upi/pay")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

    /**
     * Discovers installed payment targets in priority order: known payment apps
     * via launcher, deep-link scheme, or installed package metadata first, then
     * any additional handlers discovered via `tez://upi/pay` and `upi://pay`.
     */
    fun resolvePaymentTargets(context: Context): List<ResolvedPaymentTarget> {
        val pm = context.packageManager
        val selfPackage = context.packageName
        val targetsByPackage = LinkedHashMap<String, ResolvedPaymentTarget>()

        for (known in KNOWN_PAYMENT_APPS) {
            val pkg = known.packageName
            if (pkg == selfPackage || targetsByPackage.containsKey(pkg)) continue
            resolveKnownPaymentTarget(pm, known)?.let { targetsByPackage[pkg] = it }
        }

        for (schemeIntent in listOf(buildTezIntent(), buildUpiIntent())) {
            for (resolveInfo in queryIntentActivitiesSafe(pm, schemeIntent)) {
                val pkg = resolveInfo.activityInfo?.packageName?.trim().orEmpty()
                if (
                    pkg.isEmpty() ||
                    pkg == ANDROID_SYSTEM_PACKAGE ||
                    pkg == RESOLVER_ACTIVITY_PACKAGE ||
                    pkg == selfPackage ||
                    targetsByPackage.containsKey(pkg)
                ) {
                    continue
                }
                val launcherIntent = resolveLauncherIntent(pm, pkg)
                val known = knownAppsByPackage[pkg]
                val displayName = known?.displayName ?: resolveDisplayName(pm, pkg, resolveInfo)
                val launchIntent = launcherIntent ?: buildTargetedIntent(
                    baseIntent = schemeIntent,
                    packageName = pkg,
                    className = resolveInfo.activityInfo?.name,
                )
                targetsByPackage[pkg] = ResolvedPaymentTarget(
                    packageName = pkg,
                    displayName = displayName,
                    launchIntent = launchIntent,
                    isLauncherIntent = launcherIntent != null,
                    isKnownPaymentApp = known != null,
                )
            }
        }

        return targetsByPackage.values.toList()
    }

    fun launchPayNumber(
        context: Context,
        rawNumber: String,
        defaultCountryIso: String = "US",
        onFeedback: ((String) -> Unit)? = null,
    ): Boolean {
        val payable = extractPayableNumber(rawNumber, defaultCountryIso)
        if (payable.isEmpty()) {
            emitFeedback(context, "No valid phone number to copy for payment", onFeedback)
            return false
        }

        runCatching {
            val clipboard = context.getSystemService(ClipboardManager::class.java)
            clipboard?.setPrimaryClip(ClipData.newPlainText("Phone number", payable))
        }

        val targets = resolvePaymentTargets(context)
        if (targets.isEmpty()) {
            emitFeedback(context, "Copied $payable to clipboard (no UPI app installed)", onFeedback)
            return false
        }

        if (targets.size == 1) {
            val only = targets.single()
            if (!only.isLauncherIntent && !only.isKnownPaymentApp) {
                if (launchUpiChooser(context, payable)) {
                    emitFeedback(context, "Copied $payable \u2014 choose a payment app", onFeedback)
                    return true
                }
            } else {
                val directLaunched = runCatching {
                    context.startActivity(Intent(only.launchIntent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    true
                }.getOrDefault(false)
                if (directLaunched) {
                    val label = only.displayName.takeIf { it.isNotBlank() } ?: "payment app"
                    emitFeedback(context, "Copied $payable \u2022 Opening $label", onFeedback)
                    return true
                }
                if (queryIntentActivitiesSafe(context.packageManager, buildUpiIntent()).isNotEmpty() &&
                    launchUpiChooser(context, payable)
                ) {
                    emitFeedback(context, "Copied $payable \u2014 choose a payment app", onFeedback)
                    return true
                }
            }
            emitFeedback(context, "Copied $payable to clipboard (no UPI app installed)", onFeedback)
            return false
        }

        val primaryIntent = Intent(targets.first().launchIntent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val extraIntents = targets.drop(1)
            .map { Intent(it.launchIntent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            .toTypedArray()
        val chooserLaunched = runCatching {
            val chooser = Intent.createChooser(primaryIntent, "Pay $payable via UPI").apply {
                putExtra(Intent.EXTRA_INITIAL_INTENTS, extraIntents)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            true
        }.getOrDefault(false)

        if (chooserLaunched) {
            emitFeedback(context, "Copied $payable \u2014 choose a payment app", onFeedback)
            return true
        }

        emitFeedback(context, "Copied $payable to clipboard (no UPI app installed)", onFeedback)
        return false
    }

    private fun resolveKnownPaymentTarget(
        pm: PackageManager,
        known: KnownPaymentApp,
    ): ResolvedPaymentTarget? {
        val pkg = known.packageName

        resolveLauncherIntent(pm, pkg)?.let { launcher ->
            return ResolvedPaymentTarget(
                packageName = pkg,
                displayName = known.displayName,
                launchIntent = launcher,
                isLauncherIntent = true,
                isKnownPaymentApp = true,
            )
        }

        for (schemeIntent in listOf(buildTezIntent(), buildUpiIntent())) {
            val targeted = Intent(schemeIntent).apply { setPackage(pkg) }
            val resolved = queryIntentActivitiesSafe(pm, targeted).firstOrNull()
            if (resolved != null) {
                return ResolvedPaymentTarget(
                    packageName = pkg,
                    displayName = known.displayName,
                    launchIntent = buildTargetedIntent(
                        baseIntent = schemeIntent,
                        packageName = pkg,
                        className = resolved.activityInfo?.name,
                    ),
                    isLauncherIntent = false,
                    isKnownPaymentApp = true,
                )
            }
        }

        if (!isPackageInstalledAndEnabled(pm, pkg)) return null

        val exportedActivity = getPackageInfoCompat(pm, pkg, PackageManager.GET_ACTIVITIES)
            ?.activities
            ?.firstOrNull { it.enabled && it.exported && !it.name.isNullOrBlank() }

        val (fallbackIntent, isLauncher) = when {
            exportedActivity != null -> {
                Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_LAUNCHER)
                    setPackage(pkg)
                    setClassName(pkg, exportedActivity.name)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                } to true
            }
            pkg == GOOGLE_PAY_INDIA_PACKAGE -> {
                buildTezIntent().apply { setPackage(pkg) } to false
            }
            else -> {
                Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_LAUNCHER)
                    setPackage(pkg)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                } to true
            }
        }

        return ResolvedPaymentTarget(
            packageName = pkg,
            displayName = known.displayName,
            launchIntent = fallbackIntent,
            isLauncherIntent = isLauncher,
            isKnownPaymentApp = true,
        )
    }

    private fun resolveLauncherIntent(pm: PackageManager, packageName: String): Intent? {
        val direct = runCatching { pm.getLaunchIntentForPackage(packageName) }.getOrNull()
        if (direct != null) {
            return Intent(direct).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        for (category in listOf(Intent.CATEGORY_LAUNCHER, Intent.CATEGORY_INFO)) {
            val query = Intent(Intent.ACTION_MAIN).apply {
                addCategory(category)
                setPackage(packageName)
            }
            val match = queryIntentActivitiesSafe(pm, query)
                .firstOrNull { !it.activityInfo?.name.isNullOrBlank() }
            if (match != null) {
                return Intent(Intent.ACTION_MAIN).apply {
                    addCategory(category)
                    setPackage(packageName)
                    setClassName(packageName, match.activityInfo.name)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
        }
        return null
    }

    private fun buildTargetedIntent(
        baseIntent: Intent,
        packageName: String,
        className: String?,
    ): Intent = Intent(baseIntent).apply {
        setPackage(packageName)
        if (!className.isNullOrBlank()) {
            setClassName(packageName, className)
        }
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    private fun isPackageInstalledAndEnabled(pm: PackageManager, packageName: String): Boolean {
        val appInfo = getApplicationInfoCompat(pm, packageName)
        if (appInfo != null) {
            return appInfo.enabled
        }
        val pkgInfo = getPackageInfoCompat(pm, packageName, 0)
        if (pkgInfo != null) {
            return pkgInfo.applicationInfo?.enabled != false
        }
        return false
    }

    private fun resolveDisplayName(
        pm: PackageManager,
        packageName: String,
        resolveInfo: ResolveInfo?,
    ): String {
        val resolveLabel = runCatching {
            resolveInfo?.loadLabel(pm)?.toString()?.trim().orEmpty()
        }.getOrDefault("")
        if (resolveLabel.isNotBlank() && resolveLabel != packageName) {
            return resolveLabel
        }
        val appInfo = getApplicationInfoCompat(pm, packageName)
        if (appInfo != null) {
            val appLabel = runCatching { pm.getApplicationLabel(appInfo).toString().trim() }.getOrDefault("")
            if (appLabel.isNotBlank() && appLabel != packageName) {
                return appLabel
            }
        }
        return ""
    }

    private fun launchUpiChooser(context: Context, payable: String): Boolean {
        return runCatching {
            val chooser = Intent.createChooser(buildUpiIntent(), "Pay $payable via UPI").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            true
        }.getOrDefault(false)
    }

    private fun emitFeedback(
        context: Context,
        message: String,
        onFeedback: ((String) -> Unit)?,
    ) {
        onFeedback?.invoke(message) ?: Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    private fun queryIntentActivitiesSafe(pm: PackageManager, intent: Intent): List<ResolveInfo> {
        return runCatching {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, 0)
        }.getOrDefault(emptyList())
    }

    private fun getApplicationInfoCompat(pm: PackageManager, packageName: String): ApplicationInfo? {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getApplicationInfo(packageName, 0)
            }
        }.getOrNull()
    }

    private fun getPackageInfoCompat(pm: PackageManager, packageName: String, flags: Int): PackageInfo? {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(flags.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, flags)
            }
        }.getOrNull()
    }
}
