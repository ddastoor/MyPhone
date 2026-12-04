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
     * Discovers installed payment targets in priority order: known payment apps
     * first, then additional handlers discovered via `upi://pay` and `tez://upi/pay`.
     * Strictly prioritizes `ACTION_VIEW` deep-links with recipient parameters over
     * `ACTION_MAIN` launcher fallbacks so payment apps open the recipient's pay screen.
     */
    fun resolvePaymentTargets(
        context: Context,
        payeeAddress: String? = null,
        payeeName: String? = null,
        currencyCode: String = "INR",
    ): List<ResolvedPaymentTarget> {
        val pm = context.packageManager
        val selfPackage = context.packageName
        val targetsByPackage = LinkedHashMap<String, ResolvedPaymentTarget>()

        val upiIntent = buildUpiIntent(payeeAddress, payeeName, currencyCode)
        val tezIntent = buildTezIntent(payeeAddress, payeeName, currencyCode)
        val bareUpiIntent = buildUpiIntent()
        val bareTezIntent = buildTezIntent()

        val globalUpiMatches = querySchemeActivities(pm, upiIntent, bareUpiIntent)
        val globalTezMatches = querySchemeActivities(pm, tezIntent, bareTezIntent)

        for (known in KNOWN_PAYMENT_APPS) {
            val pkg = known.packageName
            if (pkg == selfPackage || targetsByPackage.containsKey(pkg)) continue
            resolveKnownPaymentTarget(
                pm = pm,
                known = known,
                upiIntent = upiIntent,
                tezIntent = tezIntent,
                bareUpiIntent = bareUpiIntent,
                bareTezIntent = bareTezIntent,
                globalUpiMatches = globalUpiMatches,
                globalTezMatches = globalTezMatches,
            )?.let { targetsByPackage[pkg] = it }
        }

        for ((schemeIntent, matches) in listOf(upiIntent to globalUpiMatches, tezIntent to globalTezMatches)) {
            for (resolveInfo in matches) {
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
                val displayName = known?.displayName ?: resolveDisplayName(pm, pkg, resolveInfo)
                val launchIntent = buildTargetedIntent(
                    baseIntent = schemeIntent,
                    packageName = pkg,
                    className = resolveInfo.activityInfo?.name,
                )
                targetsByPackage[pkg] = ResolvedPaymentTarget(
                    packageName = pkg,
                    displayName = displayName,
                    launchIntent = launchIntent,
                    isLauncherIntent = false,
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
        payeeName: String? = null,
        noteOrVpaHint: String? = null,
        savedUpiId: String? = null,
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

        val payeeAddress = resolvePayeeAddress(
            rawNumber = rawNumber,
            defaultCountryIso = defaultCountryIso,
            noteOrVpaHint = noteOrVpaHint,
            savedUpiId = savedUpiId,
        )
        return dispatchPaymentLaunch(
            context = context,
            copiedLabel = payable,
            payeeAddress = payeeAddress,
            payeeName = payeeName,
            onFeedback = onFeedback,
        )
    }

    fun launchPayUpiAddress(
        context: Context,
        upiAddress: String,
        payeeName: String? = null,
        onFeedback: ((String) -> Unit)? = null,
    ): Boolean {
        val cleanUpi = upiAddress.trim().lowercase()
        if (cleanUpi.isEmpty() || '@' !in cleanUpi) {
            emitFeedback(context, "No valid UPI ID to pay", onFeedback)
            return false
        }

        runCatching {
            val clipboard = context.getSystemService(ClipboardManager::class.java)
            clipboard?.setPrimaryClip(ClipData.newPlainText("UPI ID", cleanUpi))
        }

        return dispatchPaymentLaunch(
            context = context,
            copiedLabel = cleanUpi,
            payeeAddress = cleanUpi,
            payeeName = payeeName,
            onFeedback = onFeedback,
        )
    }

    private fun dispatchPaymentLaunch(
        context: Context,
        copiedLabel: String,
        payeeAddress: String?,
        payeeName: String?,
        onFeedback: ((String) -> Unit)?,
    ): Boolean {
        val cleanPayeeName = payeeName?.trim()?.takeIf { it.isNotEmpty() }
        val targets = resolvePaymentTargets(
            context = context,
            payeeAddress = payeeAddress,
            payeeName = cleanPayeeName,
        )
        if (targets.isEmpty()) {
            emitFeedback(context, "Copied $copiedLabel to clipboard (no UPI app installed)", onFeedback)
            return false
        }

        if (targets.size == 1) {
            val only = targets.single()
            if (!only.isLauncherIntent && !only.isKnownPaymentApp) {
                if (launchUpiChooser(context, copiedLabel, payeeAddress, cleanPayeeName)) {
                    emitFeedback(context, "Copied $copiedLabel \u2014 choose a payment app", onFeedback)
                    return true
                }
            } else {
                val directLaunched = runCatching {
                    context.startActivity(Intent(only.launchIntent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    true
                }.getOrDefault(false)
                if (directLaunched) {
                    val label = only.displayName.takeIf { it.isNotBlank() } ?: "payment app"
                    emitFeedback(context, "Copied $copiedLabel \u2022 Opening $label", onFeedback)
                    return true
                }
                val hasUpiHandlers = querySchemeActivities(
                    context.packageManager,
                    buildUpiIntent(payeeAddress, cleanPayeeName),
                    buildUpiIntent(),
                ).isNotEmpty()
                if (hasUpiHandlers && launchUpiChooser(context, copiedLabel, payeeAddress, cleanPayeeName)) {
                    emitFeedback(context, "Copied $copiedLabel \u2014 choose a payment app", onFeedback)
                    return true
                }
            }
            emitFeedback(context, "Copied $copiedLabel to clipboard (no UPI app installed)", onFeedback)
            return false
        }

        val primaryIntent = Intent(targets.first().launchIntent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val extraIntents = targets.drop(1)
            .map { Intent(it.launchIntent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            .toTypedArray()
        val chooserLaunched = runCatching {
            val chooser = Intent.createChooser(primaryIntent, "Pay $copiedLabel via UPI").apply {
                putExtra(Intent.EXTRA_INITIAL_INTENTS, extraIntents)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            true
        }.getOrDefault(false)

        if (chooserLaunched) {
            emitFeedback(context, "Copied $copiedLabel \u2014 choose a payment app", onFeedback)
            return true
        }

        emitFeedback(context, "Copied $copiedLabel to clipboard (no UPI app installed)", onFeedback)
        return false
    }

    private fun resolveKnownPaymentTarget(
        pm: PackageManager,
        known: KnownPaymentApp,
        upiIntent: Intent,
        tezIntent: Intent,
        bareUpiIntent: Intent,
        bareTezIntent: Intent,
        globalUpiMatches: List<ResolveInfo>,
        globalTezMatches: List<ResolveInfo>,
    ): ResolvedPaymentTarget? {
        val pkg = known.packageName

        resolveSchemeTargetForPackage(
            pm = pm,
            pkg = pkg,
            schemeIntent = upiIntent,
            bareSchemeIntent = bareUpiIntent,
            globalMatches = globalUpiMatches,
        )?.let { targetedUpi ->
            return ResolvedPaymentTarget(
                packageName = pkg,
                displayName = known.displayName,
                launchIntent = targetedUpi,
                isLauncherIntent = false,
                isKnownPaymentApp = true,
            )
        }

        resolveSchemeTargetForPackage(
            pm = pm,
            pkg = pkg,
            schemeIntent = tezIntent,
            bareSchemeIntent = bareTezIntent,
            globalMatches = globalTezMatches,
        )?.let { targetedTez ->
            return ResolvedPaymentTarget(
                packageName = pkg,
                displayName = known.displayName,
                launchIntent = targetedTez,
                isLauncherIntent = false,
                isKnownPaymentApp = true,
            )
        }

        resolveLauncherIntent(pm, pkg)?.let { launcher ->
            return ResolvedPaymentTarget(
                packageName = pkg,
                displayName = known.displayName,
                launchIntent = launcher,
                isLauncherIntent = true,
                isKnownPaymentApp = true,
            )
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
                Intent(tezIntent).apply { setPackage(pkg) } to false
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

    private fun querySchemeActivities(
        pm: PackageManager,
        schemeIntent: Intent,
        bareSchemeIntent: Intent,
    ): List<ResolveInfo> {
        val parameterized = queryIntentActivitiesSafe(pm, schemeIntent)
        if (schemeIntent.data == bareSchemeIntent.data) {
            return parameterized
        }
        return parameterized + queryIntentActivitiesSafe(pm, bareSchemeIntent)
    }

    private fun resolveSchemeTargetForPackage(
        pm: PackageManager,
        pkg: String,
        schemeIntent: Intent,
        bareSchemeIntent: Intent,
        globalMatches: List<ResolveInfo>,
    ): Intent? {
        val directMatch = queryIntentActivitiesSafe(pm, Intent(schemeIntent).setPackage(pkg)).firstOrNull()
            ?: if (schemeIntent.data != bareSchemeIntent.data) {
                queryIntentActivitiesSafe(pm, Intent(bareSchemeIntent).setPackage(pkg)).firstOrNull()
            } else {
                null
            }
            ?: globalMatches.firstOrNull { it.activityInfo?.packageName == pkg }
            ?: return null

        return buildTargetedIntent(
            baseIntent = schemeIntent,
            packageName = pkg,
            className = directMatch.activityInfo?.name,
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

    private fun launchUpiChooser(
        context: Context,
        payable: String,
        payeeAddress: String? = null,
        payeeName: String? = null,
        currencyCode: String = "INR",
    ): Boolean {
        return runCatching {
            val chooser = Intent.createChooser(
                buildUpiIntent(payeeAddress, payeeName, currencyCode),
                "Pay $payable via UPI",
            ).apply {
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
