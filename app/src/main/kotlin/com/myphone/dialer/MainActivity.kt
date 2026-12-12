package com.myphone.dialer

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.myphone.dialer.domain.telecom.ParsedBusinessCard
import com.myphone.dialer.telecom.DefaultDialerHelper
import com.myphone.dialer.ui.MainPhoneScreen
import com.myphone.dialer.ui.MainViewModel
import com.myphone.dialer.ui.PhoneTab
import com.myphone.dialer.ui.theme.MyPhoneTheme
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.myphone.dialer.system.runCatchingLogged

class MainActivity : ComponentActivity() {

    private val mainViewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        if (savedInstanceState == null) {
            handleIncomingIntent(intent)
        }

        setContent {
            val settings by mainViewModel.settingsFlow.collectAsStateWithLifecycle()
            val lifecycleOwner = LocalLifecycleOwner.current

            var hasPromptedDefaultOnLaunch by rememberSaveable { mutableStateOf(false) }

            val permissionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestMultiplePermissions(),
            ) {
                mainViewModel.refreshAll()
            }

            fun requestMissingPermissions() {
                val missing = DefaultDialerHelper.requiredRuntimePermissions().filter { perm ->
                    ContextCompat.checkSelfPermission(this@MainActivity, perm) !=
                        PackageManager.PERMISSION_GRANTED
                }
                if (missing.isNotEmpty()) {
                    permissionLauncher.launch(missing.toTypedArray())
                }
            }

            // Tracks the last role request so an instant denial (Android no longer shows the chooser
            // after "Don't ask again") on a user tap can fall back to the Default apps settings page.
            var roleRequestStartedAt by remember { mutableLongStateOf(0L) }
            var roleRequestUserInitiated by remember { mutableStateOf(false) }
            fun roleRequestWasSilentlyDenied(): Boolean = roleRequestUserInitiated &&
                android.os.SystemClock.elapsedRealtime() - roleRequestStartedAt <
                com.myphone.dialer.system.SettingsFallback.INSTANT_DENIAL_MILLIS

            val defaultDialerLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.StartActivityForResult(),
            ) {
                mainViewModel.refreshAll()
                if (!DefaultDialerHelper.isDefaultDialer(this@MainActivity) && roleRequestWasSilentlyDenied()) {
                    com.myphone.dialer.system.SettingsFallback.openDefaultAppsSettings(
                        this@MainActivity,
                        "Choose MyPhone under Phone app",
                    )
                } else {
                    requestMissingPermissions()
                }
            }

            val callScreeningLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.StartActivityForResult(),
            ) {
                mainViewModel.refreshAll()
                if (!DefaultDialerHelper.isCallScreeningRoleHeld(this@MainActivity) && roleRequestWasSilentlyDenied()) {
                    com.myphone.dialer.system.SettingsFallback.openDefaultAppsSettings(
                        this@MainActivity,
                        "Choose MyPhone under Caller ID & spam app",
                    )
                }
            }

            fun launchDefaultDialerChooser(userInitiated: Boolean = false) {
                val intent = DefaultDialerHelper.createDefaultDialerRequestIntent(this@MainActivity)
                if (intent != null) {
                    roleRequestUserInitiated = userInitiated
                    roleRequestStartedAt = android.os.SystemClock.elapsedRealtime()
                    runCatchingLogged { defaultDialerLauncher.launch(intent) }
                } else {
                    mainViewModel.refreshAll()
                }
            }

            fun launchCallScreeningChooser(userInitiated: Boolean = false) {
                val intent = DefaultDialerHelper.createCallScreeningRoleIntent(this@MainActivity)
                if (intent != null) {
                    roleRequestUserInitiated = userInitiated
                    roleRequestStartedAt = android.os.SystemClock.elapsedRealtime()
                    runCatchingLogged { callScreeningLauncher.launch(intent) }
                } else {
                    if (userInitiated && !DefaultDialerHelper.isCallScreeningRoleHeld(this@MainActivity)) {
                        android.widget.Toast.makeText(
                            this@MainActivity,
                            "This phone doesn't offer the Caller ID & spam role. As your phone app, MyPhone still blocks calls.",
                            android.widget.Toast.LENGTH_LONG,
                        ).show()
                    }
                    mainViewModel.refreshAll()
                }
            }

            // Prompt the system Default Phone App chooser on launch if not currently default
            LaunchedEffect(Unit) {
                if (!hasPromptedDefaultOnLaunch) {
                    hasPromptedDefaultOnLaunch = true
                    if (!isDirectUtilityLaunch(intent)) {
                        if (!DefaultDialerHelper.isDefaultDialer(this@MainActivity)) {
                            launchDefaultDialerChooser()
                        } else {
                            requestMissingPermissions()
                        }
                    }
                }
            }

            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME) {
                        mainViewModel.refreshAll()
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }

            MyPhoneTheme(
                themeMode = settings.themeMode,
                dynamicColor = settings.dynamicColorEnabled,
                syncSystemBarIcons = true,
            ) {
                MainPhoneScreen(
                    viewModel = mainViewModel,
                    onRequestDefaultDialer = { launchDefaultDialerChooser(userInitiated = true) },
                    onRequestCallScreeningRole = { launchCallScreeningChooser(userInitiated = true) },
                )
            }
        }
    }

    // Every ActivityResult launcher (pickers, camera, credential prompt, role request) routes through
    // here, so the privacy re-lock can tell "MyPhone opened this screen" from "the user left the app".
    @Deprecated("Deprecated in ComponentActivity; still the single funnel for ActivityResult launches")
    override fun startActivityForResult(intent: Intent, requestCode: Int, options: Bundle?) {
        com.myphone.dialer.ui.ExternalActivityLaunchTracker.markLaunched()
        try {
            @Suppress("DEPRECATION")
            super.startActivityForResult(intent, requestCode, options)
        } catch (e: RuntimeException) {
            // Nothing opened (e.g. no app handles it): a stale mark would skip the next privacy re-lock.
            com.myphone.dialer.ui.ExternalActivityLaunchTracker.clear()
            throw e
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun isDirectUtilityLaunch(intent: Intent?): Boolean =
        intent?.action == ACTION_PROCESS_TEXT_DIAL ||
            intent?.action == ACTION_TOGGLE_SPAM_SHIELD ||
            intent?.action == ACTION_IMPORT_SHARED_CONTACT ||
            intent?.action == ACTION_SEND_TEXT_TO_CONTACT ||
            intent?.action == ACTION_SET_CONTACT_PHOTO ||
            intent?.action == ACTION_OPEN_VOICE_MEMOS ||
            intent?.action == ACTION_START_DIGEST_QUEUE ||
            intent?.action == ACTION_SCHEDULE_CALL_LATER ||
            intent?.action == ACTION_REVIEW_QUICK_ALIASES

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        // Another app can send extras that fail to unpack (BadParcelableException on Android 10-12):
        // ignore such an intent instead of crashing.
        if (runCatching { intent.extras?.size() }.isFailure) {
            runCatching { intent.replaceExtras(null as Bundle?) }
            return
        }
        val app = application as? MyPhoneApplication
        val persistedSettings = app?.container?.settingsRepository?.readSnapshotBlocking()
        val isGuestMode = persistedSettings?.guestDialerModeEnabled
            ?: mainViewModel.settingsFlow.value.guestDialerModeEnabled
        if (!isGuestMode) {
            intent.getStringExtra(EXTRA_OPEN_TAB)?.let { tabName ->
                PhoneTab.entries.firstOrNull { it.name == tabName }?.let { tab ->
                    mainViewModel.selectTab(tab)
                }
            }
        }
        val hasInternalAuth = hasValidInternalToken(this, intent)
        when (intent.action) {
            ACTION_OPEN_DIALPAD, Intent.ACTION_CALL_BUTTON -> {
                mainViewModel.openDialpad()
            }
            ACTION_PROCESS_TEXT_DIAL -> {
                val number = intent.getStringExtra(EXTRA_DIAL_NUMBER).orEmpty()
                if (number.isNotBlank()) {
                    mainViewModel.openDialpad(number)
                }
            }
            ACTION_IMPORT_SHARED_CONTACT -> {
                if (isGuestMode || !hasInternalAuth) return
                val card = ParsedBusinessCard(
                    displayName = intent.getStringExtra(EXTRA_SHARED_NAME).orEmpty(),
                    primaryPhone = intent.getStringExtra(EXTRA_SHARED_PHONE).orEmpty(),
                    email = intent.getStringExtra(EXTRA_SHARED_EMAIL).orEmpty(),
                    postalAddress = intent.getStringExtra(EXTRA_SHARED_ADDRESS).orEmpty(),
                    notes = intent.getStringExtra(EXTRA_SHARED_NOTES).orEmpty(),
                    upiId = intent.getStringExtra(EXTRA_SHARED_UPI).orEmpty(),
                )
                if (card.hasUsefulData) {
                    mainViewModel.presentSharedContactImport(card)
                }
            }
            ACTION_SEND_TEXT_TO_CONTACT -> {
                if (isGuestMode || !hasInternalAuth) return
                intent.getStringExtra(EXTRA_SHARED_TEXT)?.takeIf { it.isNotBlank() }?.let {
                    mainViewModel.presentShareTextToContact(it)
                }
            }
            ACTION_SET_CONTACT_PHOTO -> {
                if (isGuestMode || !hasInternalAuth) return
                mainViewModel.presentContactPhotoPick()
            }
            ACTION_TOGGLE_SPAM_SHIELD -> {
                if (isGuestMode || !hasInternalAuth) return
                mainViewModel.toggleStrictFocusShield()
            }
            ACTION_OPEN_VOICE_MEMOS -> {
                if (isGuestMode || !hasInternalAuth) return
                mainViewModel.requestOpenVoiceMemosHub()
            }
            ACTION_START_DIGEST_QUEUE -> {
                if (isGuestMode || !hasInternalAuth) return
                mainViewModel.selectTab(PhoneTab.RECENTS)
                mainViewModel.startDailyDigestCallQueue()
            }
            ACTION_SCHEDULE_CALL_LATER -> {
                if (isGuestMode || !hasInternalAuth) return
                val number = intent.getStringExtra(EXTRA_DIAL_NUMBER).orEmpty()
                val name = intent.getStringExtra(EXTRA_CALL_LATER_NAME).orEmpty()
                val note = intent.getStringExtra(EXTRA_CALL_LATER_NOTE).orEmpty()
                if (number.isNotBlank()) {
                    mainViewModel.presentCallLaterPrompt(
                        phoneNumber = number,
                        displayName = name,
                        initialNote = note,
                    )
                }
            }
            ACTION_REVIEW_QUICK_ALIASES -> {
                if (isGuestMode || !hasInternalAuth) return
                mainViewModel.selectTab(PhoneTab.RECENTS)
                mainViewModel.requestOpenQuickAliasReview()
            }
            Intent.ACTION_DIAL, Intent.ACTION_VIEW -> {
                val data: Uri? = intent.data
                val type = intent.type
                if (type == "vnd.android.cursor.dir/calls") {
                    if (!isGuestMode) {
                        mainViewModel.selectTab(PhoneTab.RECENTS)
                    }
                    return
                }
                if (data != null && data.scheme.equals("tel", ignoreCase = true)) {
                    val number = data.schemeSpecificPart.orEmpty()
                    mainViewModel.openDialpad(number)
                } else if (intent.action == Intent.ACTION_DIAL) {
                    mainViewModel.openDialpad()
                }
            }
        }
    }

    companion object {
        const val ACTION_OPEN_DIALPAD = "com.myphone.dialer.action.OPEN_DIALPAD"
        const val ACTION_PROCESS_TEXT_DIAL = "com.myphone.dialer.action.PROCESS_TEXT_DIAL"
        const val ACTION_TOGGLE_SPAM_SHIELD = "com.myphone.dialer.action.TOGGLE_SPAM_SHIELD"
        const val ACTION_IMPORT_SHARED_CONTACT = "com.myphone.dialer.action.IMPORT_SHARED_CONTACT"
        const val ACTION_SEND_TEXT_TO_CONTACT = "com.myphone.dialer.action.SEND_TEXT_TO_CONTACT"
        const val EXTRA_SHARED_TEXT = "extra_shared_text"
        const val ACTION_SET_CONTACT_PHOTO = "com.myphone.dialer.action.SET_CONTACT_PHOTO"
        const val ACTION_OPEN_VOICE_MEMOS = "com.myphone.dialer.action.OPEN_VOICE_MEMOS"
        const val ACTION_START_DIGEST_QUEUE = "com.myphone.dialer.action.START_DIGEST_QUEUE"
        const val ACTION_SCHEDULE_CALL_LATER = "com.myphone.dialer.action.SCHEDULE_CALL_LATER"
        const val ACTION_REVIEW_QUICK_ALIASES = "com.myphone.dialer.action.REVIEW_QUICK_ALIASES"
        const val EXTRA_DIAL_NUMBER = "extra_dial_number"
        const val EXTRA_CALL_LATER_NAME = "extra_call_later_name"
        const val EXTRA_CALL_LATER_NOTE = "extra_call_later_note"
        const val EXTRA_OPEN_TAB = "extra_open_tab"
        const val EXTRA_SHARED_NAME = "extra_shared_name"
        const val EXTRA_SHARED_PHONE = "extra_shared_phone"
        const val EXTRA_SHARED_EMAIL = "extra_shared_email"
        const val EXTRA_SHARED_ADDRESS = "extra_shared_address"
        const val EXTRA_SHARED_NOTES = "extra_shared_notes"
        const val EXTRA_SHARED_UPI = "extra_shared_upi"
        private const val EXTRA_INTERNAL_AUTH_TOKEN = "extra_internal_auth_token"
        private const val INTERNAL_AUTH_PREFS = "myphone_internal_intent_auth"
        private const val INTERNAL_AUTH_KEY = "token_v1"

        private fun getOrCreateInternalToken(context: android.content.Context): String {
            val prefs = context.applicationContext.getSharedPreferences(
                INTERNAL_AUTH_PREFS,
                android.content.Context.MODE_PRIVATE,
            )
            val existing = prefs.getString(INTERNAL_AUTH_KEY, null)
            if (!existing.isNullOrBlank()) return existing
            val bytes = ByteArray(16)
            java.security.SecureRandom().nextBytes(bytes)
            val generated = bytes.joinToString("") { "%02x".format(it) }
            prefs.edit().putString(INTERNAL_AUTH_KEY, generated).apply()
            return generated
        }

        fun attachInternalToken(context: android.content.Context, intent: Intent): Intent {
            intent.putExtra(EXTRA_INTERNAL_AUTH_TOKEN, getOrCreateInternalToken(context))
            return intent
        }

        fun hasValidInternalToken(context: android.content.Context, intent: Intent?): Boolean {
            if (intent == null) return false
            val provided = runCatchingLogged { intent.getStringExtra(EXTRA_INTERNAL_AUTH_TOKEN) }.getOrNull()
                ?: return false
            val expected = getOrCreateInternalToken(context)
            return java.security.MessageDigest.isEqual(
                provided.toByteArray(Charsets.UTF_8),
                expected.toByteArray(Charsets.UTF_8),
            )
        }
    }
}
