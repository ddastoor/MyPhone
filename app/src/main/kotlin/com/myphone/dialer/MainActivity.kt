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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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

class MainActivity : ComponentActivity() {

    private val mainViewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        if (savedInstanceState == null) {
            handleIncomingIntent(intent)
        }

        setContent {
            val settings by mainViewModel.settingsFlow.collectAsState()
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

            val defaultDialerLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.StartActivityForResult(),
            ) {
                mainViewModel.refreshAll()
                requestMissingPermissions()
            }

            val callScreeningLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.StartActivityForResult(),
            ) {
                mainViewModel.refreshAll()
            }

            fun launchDefaultDialerChooser() {
                val intent = DefaultDialerHelper.createDefaultDialerRequestIntent(this@MainActivity)
                if (intent != null) {
                    runCatching { defaultDialerLauncher.launch(intent) }
                } else {
                    mainViewModel.refreshAll()
                }
            }

            fun launchCallScreeningChooser() {
                val intent = DefaultDialerHelper.createCallScreeningRoleIntent(this@MainActivity)
                if (intent != null) {
                    runCatching { callScreeningLauncher.launch(intent) }
                } else {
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
            ) {
                MainPhoneScreen(
                    viewModel = mainViewModel,
                    onRequestDefaultDialer = ::launchDefaultDialerChooser,
                    onRequestCallScreeningRole = ::launchCallScreeningChooser,
                )
            }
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
            intent?.action == ACTION_OPEN_VOICE_MEMOS ||
            intent?.action == ACTION_START_DIGEST_QUEUE ||
            intent?.action == ACTION_SCHEDULE_CALL_LATER ||
            intent?.action == ACTION_REVIEW_QUICK_ALIASES

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        val isGuestMode = mainViewModel.settingsFlow.value.guestDialerModeEnabled
        if (!isGuestMode) {
            intent.getStringExtra(EXTRA_OPEN_TAB)?.let { tabName ->
                PhoneTab.entries.firstOrNull { it.name == tabName }?.let { tab ->
                    mainViewModel.selectTab(tab)
                }
            }
        }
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
                if (isGuestMode) return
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
            ACTION_TOGGLE_SPAM_SHIELD -> {
                if (isGuestMode) return
                mainViewModel.toggleStrictFocusShield()
            }
            ACTION_OPEN_VOICE_MEMOS -> {
                if (isGuestMode) return
                mainViewModel.requestOpenVoiceMemosHub()
            }
            ACTION_START_DIGEST_QUEUE -> {
                if (isGuestMode) return
                mainViewModel.selectTab(PhoneTab.RECENTS)
                mainViewModel.startDailyDigestCallQueue()
            }
            ACTION_SCHEDULE_CALL_LATER -> {
                if (isGuestMode) return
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
                if (isGuestMode) return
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
    }
}
