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
import com.myphone.dialer.system.runCatchingLogged

/**
 * Copies the full phone number (with country code) or explicit UPI ID to the
 * clipboard, discovers installed UPI / payment apps (including Google Pay India,
 * Google Pay / Wallet Global, PhonePe, Paytm, BHIM, and third-party bank UPI
 * apps), and launches the user-selected app normally (`ACTION_MAIN` /
 * `CATEGORY_LAUNCHER`) without attempting to auto-pay via `upi://pay` deep links.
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
    private const val NPCI_MAPPER_DOMAIN = "mapper.npci"

    private val UPI_VPA_REGEX = Regex(
        """(?:^|(?<=[\s,;:(\["'<>]))([A-Za-z0-9](?:[A-Za-z0-9._-]{0,62}[A-Za-z0-9])?)@([A-Za-z0-9]+(?:\.[A-Za-z0-9]+)*)(?=$|[\s,;:\)\]"'<>.!?])"""
    )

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

    data class UpiPickerRequest(
        val copiedText: String,
        val isUpiId: Boolean,
        val targets: List<ResolvedPaymentTarget>,
        val payeeName: String? = null,
        val payeePhone: String? = null,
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

    /**
     * Formats the full phone number including its country code (e.g. `+919876543210`,
     * `+14155550199`) for copying to the clipboard before opening a UPI app.
     */
    fun extractClipboardPhoneNumber(
        rawNumber: String,
        defaultCountryIso: String = "US",
    ): String {
        val normalized = PhoneNumberNormalizer.normalizeLookupKey(rawNumber, defaultCountryIso)
        if (normalized.isEmpty() || !normalized.any { it in '0'..'9' }) return ""
        return normalized
    }

    /**
     * Extracts the first valid UPI VPA (`handle@psp` or `<digits>@mapper.npci`)
     * from freeform call or contact notes while rejecting standard email domains.
     */
    fun extractUpiVpa(text: String?): String? {
        if (text.isNullOrBlank()) return null
        for (match in UPI_VPA_REGEX.findAll(text)) {
            val local = match.groupValues[1].trim().lowercase()
            val psp = match.groupValues[2].trim().lowercase()
            val validPsp = psp == NPCI_MAPPER_DOMAIN || (
                '.' !in psp &&
                    psp.length in 2..32 &&
                    psp[0] in 'a'..'z' &&
                    psp.all { it in 'a'..'z' || it in '0'..'9' }
                )
            if (validPsp) {
                return "$local@$psp"
            }
        }
        return null
    }

    /**
     * Resolves a recipient UPI payee address (`pa`):
     * Tier 1 uses an explicit [savedUpiId] stored for the contact;
     * Tier 2 extracts an explicit VPA from [noteOrVpaHint];
     * Tier 3 falls back to the NPCI Centralized UPI Number Mapper (`<digits>@mapper.npci`)
     * for 8-to-10-digit subscriber numbers.
     */
    fun resolvePayeeAddress(
        rawNumber: String,
        defaultCountryIso: String = "US",
        noteOrVpaHint: String? = null,
        savedUpiId: String? = null,
    ): String? {
        val cleanSaved = savedUpiId?.trim()?.takeIf { it.isNotEmpty() }
        if (cleanSaved != null) {
            extractUpiVpa(cleanSaved)?.let { return it }
            if ('@' in cleanSaved && !cleanSaved.startsWith("@") && !cleanSaved.endsWith("@")) {
                return cleanSaved
            }
        }
        extractUpiVpa(noteOrVpaHint)?.let { return it }
        val payable = extractPayableNumber(rawNumber, defaultCountryIso)
        return if (payable.length in 8..10 && payable.all { it in '0'..'9' }) {
            "$payable@$NPCI_MAPPER_DOMAIN"
        } else {
            null
        }
    }

    fun buildUpiPayUri(
        payeeAddress: String?,
        payeeName: String? = null,
        currencyCode: String = "INR",
        amount: String? = null,
        transactionNote: String? = null,
    ): Uri = buildPaymentUri(
        builder = Uri.Builder().scheme("upi").authority("pay"),
        payeeAddress = payeeAddress,
        payeeName = payeeName,
        currencyCode = currencyCode,
        amount = amount,
        transactionNote = transactionNote,
    )

    fun buildPersonalReceiveUpiUri(
        personalUpiId: String,
        personalUpiName: String = "",
        amount: String? = null,
        note: String? = null,
    ): Uri? {
        val cleanVpa = personalUpiId.trim()
        if (cleanVpa.isEmpty() || '@' !in cleanVpa) return null
        return buildUpiPayUri(
            payeeAddress = cleanVpa,
            payeeName = personalUpiName.trim().ifEmpty { null },
            currencyCode = "INR",
            amount = amount,
            transactionNote = note,
        )
    }

    fun buildTezPayUri(
        payeeAddress: String?,
        payeeName: String? = null,
        currencyCode: String = "INR",
        amount: String? = null,
        transactionNote: String? = null,
    ): Uri = buildPaymentUri(
        builder = Uri.Builder().scheme("tez").authority("upi").appendPath("pay"),
        payeeAddress = payeeAddress,
        payeeName = payeeName,
        currencyCode = currencyCode,
        amount = amount,
        transactionNote = transactionNote,
    )

    private fun buildPaymentUri(
        builder: Uri.Builder,
        payeeAddress: String?,
        payeeName: String?,
        currencyCode: String,
        amount: String? = null,
        transactionNote: String? = null,
    ): Uri {
        val cleanPa = payeeAddress?.trim().orEmpty()
        if (cleanPa.isNotEmpty()) {
            builder.appendQueryParameter("pa", cleanPa)
            val cleanPn = payeeName?.trim().orEmpty()
            if (cleanPn.isNotEmpty()) {
                builder.appendQueryParameter("pn", cleanPn)
            }
            val cleanAmount = amount?.trim().orEmpty()
            if (cleanAmount.isNotEmpty() && (cleanAmount.toDoubleOrNull() ?: 0.0) > 0.0) {
                builder.appendQueryParameter("am", cleanAmount)
            }
            val cleanNote = transactionNote?.trim().orEmpty()
            if (cleanNote.isNotEmpty()) {
                builder.appendQueryParameter("tn", cleanNote)
            }
            val cleanCu = currencyCode.trim().ifEmpty { "INR" }
            builder.appendQueryParameter("cu", cleanCu)
        }
        return builder.build()
    }

    fun buildUpiIntent(
        payeeAddress: String? = null,
        payeeName: String? = null,
        currencyCode: String = "INR",
    ): Intent = Intent(Intent.ACTION_VIEW, buildUpiPayUri(payeeAddress, payeeName, currencyCode)).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun buildTezIntent(
        payeeAddress: String? = null,
        payeeName: String? = null,
        currencyCode: String = "INR",
    ): Intent = Intent(Intent.ACTION_VIEW, buildTezPayUri(payeeAddress, payeeName, currencyCode)).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    /**
     * Discovers installed UPI / payment apps in priority order: known payment apps
     * first, then any additional third-party UPI apps discovered via `upi://pay`
     * and `tez://upi/pay`. Every returned target uses a normal app launcher intent
     * (`ACTION_MAIN` / `CATEGORY_LAUNCHER`) so choosing an app opens its normal
     * home screen instead of triggering an auto-pay deep link.
     */
    fun resolveUpiApps(context: Context): List<ResolvedPaymentTarget> {
        val pm = context.packageManager
        val selfPackage = context.packageName
        val targetsByPackage = LinkedHashMap<String, ResolvedPaymentTarget>()

        val bareUpiIntent = buildUpiIntent()
        val bareTezIntent = buildTezIntent()

        val globalUpiMatches = queryIntentActivitiesSafe(pm, bareUpiIntent)
        val globalTezMatches = queryIntentActivitiesSafe(pm, bareTezIntent)
        val schemeMatchedPackages = (globalUpiMatches + globalTezMatches)
            .mapNotNull { it.activityInfo?.packageName?.trim()?.takeIf { pkg -> pkg.isNotEmpty() } }
            .toSet()

        for (known in KNOWN_PAYMENT_APPS) {
            val pkg = known.packageName
            if (pkg == selfPackage || targetsByPackage.containsKey(pkg)) continue
            resolveKnownNormalTarget(
                pm = pm,
                known = known,
                inSchemeMatches = pkg in schemeMatchedPackages,
            )?.let { targetsByPackage[pkg] = it }
        }

        for (resolveInfo in globalUpiMatches + globalTezMatches) {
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
            val known = knownAppsByPackage[pkg]
            val displayName = known?.displayName
                ?: resolveDisplayName(pm, pkg, resolveInfo).ifBlank { pkg }
            val launchIntent = resolveNormalAppLaunchIntent(pm, pkg)
            targetsByPackage[pkg] = ResolvedPaymentTarget(
                packageName = pkg,
                displayName = displayName,
                launchIntent = launchIntent,
                isLauncherIntent = true,
                isKnownPaymentApp = known != null,
            )
        }

        return targetsByPackage.values.toList()
    }

    /**
     * Discovers installed UPI / payment apps, always returning normal app launcher
     * intents (`ACTION_MAIN` / `CATEGORY_LAUNCHER`) without auto-pay deep links.
     */
    @Suppress("UNUSED_PARAMETER")
    fun resolvePaymentTargets(
        context: Context,
        payeeAddress: String? = null,
        payeeName: String? = null,
        currencyCode: String = "INR",
    ): List<ResolvedPaymentTarget> = resolveUpiApps(context)

    /**
     * Copies the full phone number with country code (e.g. `+919876543210`) to the
     * clipboard and returns an in-app UPI picker request if at least one UPI app is
     * installed, without launching any app automatically.
     */
    fun preparePayNumber(
        context: Context,
        rawNumber: String,
        defaultCountryIso: String = "US",
        payeeName: String? = null,
        onFeedback: ((String) -> Unit)? = null,
    ): UpiPickerRequest? {
        val fullNumber = extractClipboardPhoneNumber(rawNumber, defaultCountryIso)
        if (fullNumber.isEmpty()) {
            emitFeedback(context, "No valid phone number to copy for payment", onFeedback)
            return null
        }

        copyToClipboard(context, "Phone number", fullNumber)

        val targets = resolveUpiApps(context)
        if (targets.isEmpty()) {
            emitFeedback(context, "Copied $fullNumber to clipboard (no UPI app installed)", onFeedback)
            return null
        }

        return UpiPickerRequest(
            copiedText = fullNumber,
            isUpiId = false,
            targets = targets,
            payeeName = payeeName?.trim()?.takeIf { it.isNotEmpty() },
        )
    }

    /**
     * Copies the explicit UPI VPA (e.g. `name@okicici`) to the clipboard and returns
     * an in-app UPI picker request if at least one UPI app is installed, without
     * launching any app automatically.
     */
    fun preparePayUpiAddress(
        context: Context,
        upiAddress: String,
        payeeName: String? = null,
        payeePhone: String? = null,
        onFeedback: ((String) -> Unit)? = null,
    ): UpiPickerRequest? {
        val cleanUpi = upiAddress.trim().lowercase()
        if (cleanUpi.isEmpty() || '@' !in cleanUpi) {
            emitFeedback(context, "No valid UPI ID to pay", onFeedback)
            return null
        }

        copyToClipboard(context, "UPI ID", cleanUpi)

        val targets = resolveUpiApps(context)
        if (targets.isEmpty()) {
            emitFeedback(context, "Copied $cleanUpi to clipboard (no UPI app installed)", onFeedback)
            return null
        }

        return UpiPickerRequest(
            copiedText = cleanUpi,
            isUpiId = true,
            targets = targets,
            payeeName = payeeName?.trim()?.takeIf { it.isNotEmpty() },
            payeePhone = payeePhone?.trim()?.takeIf { it.isNotEmpty() },
        )
    }

    /**
     * Launches the user-chosen UPI app normally (via `ACTION_MAIN` / `CATEGORY_LAUNCHER`,
     * never via a `upi://pay` auto-pay deep link).
     */
    fun launchUpiAppNormally(
        context: Context,
        target: ResolvedPaymentTarget,
        copiedText: String,
        onFeedback: ((String) -> Unit)? = null,
    ): Boolean {
        val label = target.displayName.takeIf { it.isNotBlank() } ?: "UPI app"
        val launched = runCatchingLogged {
            context.startActivity(Intent(target.launchIntent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        }.getOrDefault(false)

        return if (launched) {
            emitFeedback(context, "Copied $copiedText \u2022 Opening $label", onFeedback)
            true
        } else {
            emitFeedback(context, "Copied $copiedText \u2014 couldn't open $label", onFeedback)
            false
        }
    }

    @Suppress("UNUSED_PARAMETER")
    fun launchPayNumber(
        context: Context,
        rawNumber: String,
        defaultCountryIso: String = "US",
        payeeName: String? = null,
        noteOrVpaHint: String? = null,
        savedUpiId: String? = null,
        onFeedback: ((String) -> Unit)? = null,
    ): Boolean {
        val request = preparePayNumber(
            context = context,
            rawNumber = rawNumber,
            defaultCountryIso = defaultCountryIso,
            payeeName = payeeName,
            onFeedback = onFeedback,
        ) ?: return false

        return dispatchNormalAppLaunch(context, request, onFeedback)
    }

    fun launchPayUpiAddress(
        context: Context,
        upiAddress: String,
        payeeName: String? = null,
        onFeedback: ((String) -> Unit)? = null,
    ): Boolean {
        val request = preparePayUpiAddress(
            context = context,
            upiAddress = upiAddress,
            payeeName = payeeName,
            onFeedback = onFeedback,
        ) ?: return false

        return dispatchNormalAppLaunch(context, request, onFeedback)
    }

    private fun copyToClipboard(context: Context, label: String, text: String) {
        runCatchingLogged {
            val clipboard = context.getSystemService(ClipboardManager::class.java)
            clipboard?.setPrimaryClip(ClipData.newPlainText(label, text))
        }
    }

    private fun dispatchNormalAppLaunch(
        context: Context,
        request: UpiPickerRequest,
        onFeedback: ((String) -> Unit)?,
    ): Boolean {
        val targets = request.targets
        if (targets.isEmpty()) {
            emitFeedback(context, "Copied ${request.copiedText} to clipboard (no UPI app installed)", onFeedback)
            return false
        }

        if (targets.size == 1) {
            return launchUpiAppNormally(context, targets.single(), request.copiedText, onFeedback)
        }

        val primaryIntent = Intent(targets.first().launchIntent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val extraIntents = targets.drop(1)
            .map { Intent(it.launchIntent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            .toTypedArray()
        val chooserLaunched = runCatchingLogged {
            val chooser = Intent.createChooser(primaryIntent, "Open a UPI app").apply {
                putExtra(Intent.EXTRA_INITIAL_INTENTS, extraIntents)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            true
        }.getOrDefault(false)

        if (chooserLaunched) {
            emitFeedback(context, "Copied ${request.copiedText} \u2014 choose a payment app", onFeedback)
            return true
        }

        emitFeedback(context, "Copied ${request.copiedText} to clipboard (no UPI app installed)", onFeedback)
        return false
    }

    private fun resolveKnownNormalTarget(
        pm: PackageManager,
        known: KnownPaymentApp,
        inSchemeMatches: Boolean,
    ): ResolvedPaymentTarget? {
        val pkg = known.packageName
        val launcher = resolveLauncherIntent(pm, pkg)
        if (launcher != null) {
            return ResolvedPaymentTarget(
                packageName = pkg,
                displayName = known.displayName,
                launchIntent = launcher,
                isLauncherIntent = true,
                isKnownPaymentApp = true,
            )
        }

        val installed = inSchemeMatches ||
            isPackageInstalledAndEnabled(pm, pkg) ||
            queryIntentActivitiesSafe(pm, Intent(buildUpiIntent()).setPackage(pkg)).isNotEmpty() ||
            queryIntentActivitiesSafe(pm, Intent(buildTezIntent()).setPackage(pkg)).isNotEmpty()
        if (!installed) return null

        return ResolvedPaymentTarget(
            packageName = pkg,
            displayName = known.displayName,
            launchIntent = resolveNormalAppLaunchIntent(pm, pkg),
            isLauncherIntent = true,
            isKnownPaymentApp = true,
        )
    }

    private fun resolveNormalAppLaunchIntent(pm: PackageManager, pkg: String): Intent {
        resolveLauncherIntent(pm, pkg)?.let { return it }

        val exportedActivity = getPackageInfoCompat(pm, pkg, PackageManager.GET_ACTIVITIES)
            ?.activities
            ?.firstOrNull { it.enabled && it.exported && !it.name.isNullOrBlank() }

        return Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
            setPackage(pkg)
            if (exportedActivity != null) {
                setClassName(pkg, exportedActivity.name)
            }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    private fun resolveLauncherIntent(pm: PackageManager, packageName: String): Intent? {
        val direct = runCatchingLogged { pm.getLaunchIntentForPackage(packageName) }.getOrNull()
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
        val resolveLabel = runCatchingLogged {
            resolveInfo?.loadLabel(pm)?.toString()?.trim().orEmpty()
        }.getOrDefault("")
        if (resolveLabel.isNotBlank() && resolveLabel != packageName) {
            return resolveLabel
        }
        val appInfo = getApplicationInfoCompat(pm, packageName)
        if (appInfo != null) {
            val appLabel = runCatchingLogged { pm.getApplicationLabel(appInfo).toString().trim() }.getOrDefault("")
            if (appLabel.isNotBlank() && appLabel != packageName) {
                return appLabel
            }
        }
        return ""
    }

    private fun emitFeedback(
        context: Context,
        message: String,
        onFeedback: ((String) -> Unit)?,
    ) {
        onFeedback?.invoke(message) ?: Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    private fun queryIntentActivitiesSafe(pm: PackageManager, intent: Intent): List<ResolveInfo> {
        return runCatchingLogged {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, 0)
        }.getOrDefault(emptyList())
    }

    private fun getApplicationInfoCompat(pm: PackageManager, packageName: String): ApplicationInfo? {
        return runCatchingLogged {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getApplicationInfo(packageName, 0)
            }
        }.getOrNull()
    }

    private fun getPackageInfoCompat(pm: PackageManager, packageName: String, flags: Int): PackageInfo? {
        return runCatchingLogged {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(flags.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, flags)
            }
        }.getOrNull()
    }
}
