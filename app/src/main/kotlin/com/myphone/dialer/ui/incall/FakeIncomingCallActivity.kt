package com.myphone.dialer.ui.incall

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.myphone.dialer.data.ThemeMode
import com.myphone.dialer.telecom.SafeExitCallScheduler
import com.myphone.dialer.ui.theme.CallAnswerGreen
import com.myphone.dialer.ui.theme.CallEndRed
import com.myphone.dialer.ui.theme.GoogleBluePrimaryLight
import com.myphone.dialer.ui.theme.GoogleOnSurfaceLight
import com.myphone.dialer.ui.theme.GoogleOnSurfaceVariantLight
import com.myphone.dialer.ui.theme.GoogleSurfaceVariantLight
import com.myphone.dialer.ui.theme.MyPhoneTheme
import com.myphone.dialer.ui.theme.withTabularNumerals
import kotlinx.coroutines.delay
import java.util.Locale
import com.myphone.dialer.system.runCatchingLogged

enum class FakeCallPhase {
    RINGING,
    ACTIVE,
}

/**
 * Pure-white (#FFFFFF) Google Phone-style full-screen simulated incoming call screen for Safe Exit.
 * 100% offline, zero cellular network interaction, zero real CallLog entries.
 */
class FakeIncomingCallActivity : ComponentActivity() {

    private var ringtone: Ringtone? = null
    private var callerNameState by mutableStateOf("Office")
    private var callerSubtitleState by mutableStateOf("Mobile")
    private var callSessionNonce by mutableIntStateOf(0)
    private var isFakeCallAnswered by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(android.graphics.Color.WHITE, android.graphics.Color.WHITE),
            navigationBarStyle = SystemBarStyle.light(android.graphics.Color.WHITE, android.graphics.Color.WHITE),
        )
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.decorView.isForceDarkAllowed = false
        }
        setShowWhenLocked(true)
        setTurnScreenOn(true)

        callerNameState = savedInstanceState?.getString(STATE_CALLER_NAME)
            ?: intent.getStringExtra(SafeExitCallScheduler.EXTRA_CALLER_NAME).orEmpty().ifBlank { "Office" }
        callerSubtitleState = savedInstanceState?.getString(STATE_CALLER_SUBTITLE)
            ?: intent.getStringExtra(SafeExitCallScheduler.EXTRA_CALLER_SUBTITLE).orEmpty().ifBlank { "Mobile" }
        callSessionNonce = savedInstanceState?.getInt(STATE_SESSION_NONCE, 0) ?: 0
        isFakeCallAnswered = savedInstanceState?.getBoolean(STATE_ANSWERED, false) ?: false

        if (savedInstanceState == null) {
            startRingingAlerts()
        }

        setContent {
            MyPhoneTheme(themeMode = ThemeMode.LIGHT, dynamicColor = false) {
                FakeIncomingCallScreen(
                    callerName = callerNameState,
                    callerSubtitle = callerSubtitleState,
                    sessionKey = callSessionNonce,
                    onAnswered = {
                        isFakeCallAnswered = true
                        stopRingingAlerts()
                    },
                    onDismissed = {
                        stopRingingAlerts()
                        SafeExitCallScheduler.dismissNotification(this)
                        finish()
                    },
                )
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_CALLER_NAME, callerNameState)
        outState.putString(STATE_CALLER_SUBTITLE, callerSubtitleState)
        outState.putInt(STATE_SESSION_NONCE, callSessionNonce)
        outState.putBoolean(STATE_ANSWERED, isFakeCallAnswered)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        callerNameState = intent.getStringExtra(SafeExitCallScheduler.EXTRA_CALLER_NAME)
            .orEmpty().ifBlank { "Office" }
        callerSubtitleState = intent.getStringExtra(SafeExitCallScheduler.EXTRA_CALLER_SUBTITLE)
            .orEmpty().ifBlank { "Mobile" }
        callSessionNonce += 1
        isFakeCallAnswered = false
        stopRingingAlerts()
        startRingingAlerts()
    }

    override fun onStop() {
        stopRingingAlerts()
        super.onStop()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (!isFakeCallAnswered && (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || keyCode == KeyEvent.KEYCODE_VOLUME_UP)) {
            stopRingingAlerts()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onDestroy() {
        stopRingingAlerts()
        SafeExitCallScheduler.dismissNotification(this)
        super.onDestroy()
    }

    private fun startRingingAlerts() {
        // The screen is showing and rings itself: stop the notification (it may be the ringing one).
        SafeExitCallScheduler.dismissNotification(this)
        val am = getSystemService(AudioManager::class.java)
        val ringerMode = am?.ringerMode ?: AudioManager.RINGER_MODE_NORMAL
        if (ringerMode == AudioManager.RINGER_MODE_NORMAL) {
            runCatchingLogged {
                val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                val r = RingtoneManager.getRingtone(this, uri)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    r?.isLooping = true
                }
                r?.play()
                ringtone = r
            }
        }
        if (ringerMode != AudioManager.RINGER_MODE_SILENT) {
            runCatchingLogged {
                val vibrator = getSystemService(Vibrator::class.java)
                if (vibrator?.hasVibrator() == true) {
                    vibrator.vibrate(
                        VibrationEffect.createWaveform(longArrayOf(0L, 650L, 950L), 0),
                    )
                }
            }
        }
    }

    private fun stopRingingAlerts() {
        runCatchingLogged { ringtone?.stop() }
        ringtone = null
        runCatchingLogged {
            getSystemService(Vibrator::class.java)?.cancel()
        }
    }

    companion object {
        private const val STATE_CALLER_NAME = "fake_call_caller_name"
        private const val STATE_CALLER_SUBTITLE = "fake_call_caller_subtitle"
        private const val STATE_SESSION_NONCE = "fake_call_session_nonce"
        private const val STATE_ANSWERED = "fake_call_answered"

        fun createIntent(
            context: Context,
            callerName: String,
            callerSubtitle: String,
        ): Intent = Intent(context, FakeIncomingCallActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP,
            )
            putExtra(SafeExitCallScheduler.EXTRA_CALLER_NAME, callerName)
            putExtra(SafeExitCallScheduler.EXTRA_CALLER_SUBTITLE, callerSubtitle)
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun FakeIncomingCallScreen(
    callerName: String,
    callerSubtitle: String,
    sessionKey: Int = 0,
    onAnswered: () -> Unit,
    onDismissed: () -> Unit,
) {
    var phase by rememberSaveable(sessionKey) { mutableStateOf(FakeCallPhase.RINGING) }
    var ended by rememberSaveable(sessionKey) { mutableStateOf(false) }
    var elapsedSeconds by rememberSaveable(sessionKey) { mutableIntStateOf(0) }
    var isMuted by rememberSaveable(sessionKey) { mutableStateOf(false) }
    var isSpeaker by rememberSaveable(sessionKey) { mutableStateOf(false) }
    var isHold by rememberSaveable(sessionKey) { mutableStateOf(false) }

    LaunchedEffect(phase, ended) {
        if (phase == FakeCallPhase.ACTIVE && !ended) {
            while (!ended) {
                delay(1_000L)
                if (!ended) {
                    elapsedSeconds += 1
                }
            }
        }
    }

    val initial = callerName.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "C"
    val timerLabel = String.format(Locale.US, "%02d:%02d", elapsedSeconds / 60, elapsedSeconds % 60)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.White)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 28.dp, vertical = 24.dp)
            .semantics { testTagsAsResourceId = true }
            .testTag("fake_incoming_call_screen"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(28.dp))

        Text(
            text = if (phase == FakeCallPhase.RINGING) "Incoming call" else timerLabel,
            style = MaterialTheme.typography.titleMedium.withTabularNumerals(),
            color = GoogleOnSurfaceVariantLight,
            modifier = Modifier.testTag("fake_call_status_label"),
        )

        Spacer(Modifier.height(28.dp))

        Box(
            modifier = Modifier
                .size(96.dp)
                .background(Color(0xFFD3E3FD), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = initial,
                style = MaterialTheme.typography.displaySmall,
                color = GoogleBluePrimaryLight,
                fontWeight = FontWeight.Medium,
            )
        }

        Spacer(Modifier.height(20.dp))

        Text(
            text = callerName,
            style = MaterialTheme.typography.headlineLarge,
            color = GoogleOnSurfaceLight,
            textAlign = TextAlign.Center,
            modifier = Modifier.testTag("fake_call_caller_name"),
        )

        Spacer(Modifier.height(6.dp))

        Text(
            text = callerSubtitle,
            style = MaterialTheme.typography.bodyLarge,
            color = GoogleOnSurfaceVariantLight,
        )

        Spacer(Modifier.weight(1f))

        if (phase == FakeCallPhase.RINGING) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(
                    onClick = onDismissed,
                    shape = RoundedCornerShape(32.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CallEndRed,
                        contentColor = Color.White,
                    ),
                    modifier = Modifier
                        .height(58.dp)
                        .testTag("fake_call_decline_button"),
                ) {
                    Icon(Icons.Rounded.CallEnd, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Decline", style = MaterialTheme.typography.titleMedium)
                }

                Button(
                    onClick = {
                        phase = FakeCallPhase.ACTIVE
                        onAnswered()
                    },
                    shape = RoundedCornerShape(32.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CallAnswerGreen,
                        contentColor = Color.White,
                    ),
                    modifier = Modifier
                        .height(58.dp)
                        .testTag("fake_call_answer_button"),
                ) {
                    Icon(Icons.Rounded.Call, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Answer", style = MaterialTheme.typography.titleMedium)
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                FakeCallControlButton(
                    icon = Icons.Rounded.MicOff,
                    label = "Mute",
                    active = isMuted,
                    onClick = { isMuted = !isMuted },
                    tag = "fake_call_mute_button",
                )
                FakeCallControlButton(
                    icon = Icons.Rounded.Dialpad,
                    label = "Keypad",
                    active = false,
                    onClick = {},
                    tag = "fake_call_keypad_button",
                )
                FakeCallControlButton(
                    icon = Icons.AutoMirrored.Rounded.VolumeUp,
                    label = "Speaker",
                    active = isSpeaker,
                    onClick = { isSpeaker = !isSpeaker },
                    tag = "fake_call_speaker_button",
                )
                FakeCallControlButton(
                    icon = Icons.Rounded.Pause,
                    label = "Hold",
                    active = isHold,
                    onClick = { isHold = !isHold },
                    tag = "fake_call_hold_button",
                )
            }

            Spacer(Modifier.height(36.dp))

            FloatingActionButton(
                onClick = {
                    ended = true
                    onDismissed()
                },
                shape = CircleShape,
                containerColor = CallEndRed,
                contentColor = Color.White,
                modifier = Modifier
                    .size(72.dp)
                    .testTag("fake_call_end_button"),
            ) {
                Icon(Icons.Rounded.CallEnd, contentDescription = "End call", modifier = Modifier.size(32.dp))
            }
        }

        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun FakeCallControlButton(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    tag: String,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(
            onClick = onClick,
            shape = CircleShape,
            color = if (active) GoogleBluePrimaryLight else GoogleSurfaceVariantLight,
            modifier = Modifier
                .size(56.dp)
                .testTag(tag),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = if (active) Color.White else GoogleOnSurfaceLight,
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = GoogleOnSurfaceVariantLight,
        )
    }
}
