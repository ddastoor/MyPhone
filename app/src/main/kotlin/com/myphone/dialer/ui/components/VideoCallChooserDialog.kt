package com.myphone.dialer.ui.components

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.myphone.dialer.domain.telecom.VideoCallIntegrationHelper
import com.myphone.dialer.domain.telecom.VideoCallProvider
import com.myphone.dialer.domain.telecom.VideoCallResolution
import com.myphone.dialer.domain.telecom.VideoCallTarget
import com.myphone.dialer.telecom.WhatsAppCallAccessibilityService
import com.myphone.dialer.ui.theme.GoogleSurfaceContainerLowLight
import com.myphone.dialer.ui.theme.InCallOnBackground
import com.myphone.dialer.ui.theme.InCallOnBackgroundSecondary
import com.myphone.dialer.ui.theme.InCallStatusAccent
import com.myphone.dialer.ui.theme.withTabularNumerals
import com.myphone.dialer.system.runCatchingLogged

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VideoCallChooserDialog(
    rawNumber: String,
    targets: List<VideoCallTarget>,
    defaultCountryIso: String = "US",
    lightSurfaceOnly: Boolean = false,
    onDismiss: () -> Unit,
    onSelectTarget: (VideoCallTarget) -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var isAutoCallEnabled by remember(context) {
        mutableStateOf(WhatsAppCallAccessibilityService.isServiceEnabled(context))
    }
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isAutoCallEnabled = WhatsAppCallAccessibilityService.isServiceEnabled(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val normalized = VideoCallIntegrationHelper.normalizeNumberForVideo(rawNumber, defaultCountryIso)
        .ifEmpty { rawNumber.trim() }
    val hasWhatsAppTarget = targets.any {
        it.provider == VideoCallProvider.WHATSAPP_VIDEO ||
            it.provider == VideoCallProvider.WHATSAPP_BUSINESS_VIDEO
    }

    val containerColor = if (lightSurfaceOnly) Color.White else MaterialTheme.colorScheme.surface
    val titleColor = if (lightSurfaceOnly) InCallOnBackground else MaterialTheme.colorScheme.onSurface
    val primaryTextColor = if (lightSurfaceOnly) InCallOnBackground else MaterialTheme.colorScheme.onSurface
    val secondaryTextColor = if (lightSurfaceOnly) {
        InCallOnBackgroundSecondary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    val cardContainerColor = if (lightSurfaceOnly) {
        GoogleSurfaceContainerLowLight
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val accentColor = if (lightSurfaceOnly) InCallStatusAccent else MaterialTheme.colorScheme.primary

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MaterialTheme.shapes.large,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        containerColor = containerColor,
        titleContentColor = titleColor,
        textContentColor = primaryTextColor,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        title = { Text("Video call", color = titleColor) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .testTag("video_call_chooser_dialog"),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (normalized.isNotBlank()) {
                    Text(
                        text = PhoneDisplayFormatter.formatNumberForDisplay(normalized),
                        style = MaterialTheme.typography.bodyMedium.withTabularNumerals(),
                        color = secondaryTextColor,
                    )
                }
                targets.forEach { target ->
                    val optionInteraction = remember(target.provider, target.packageName) {
                        MutableInteractionSource()
                    }
                    TonalSurfaceCard(
                        shape = RoundedCornerShape(14.dp),
                        containerColor = cardContainerColor,
                        modifier = Modifier
                            .fillMaxWidth()
                            .tactilePress(optionInteraction, pressedScale = 0.98f)
                            .clip(RoundedCornerShape(14.dp))
                            .testTag(target.provider.testTag)
                            .clickable(
                                interactionSource = optionInteraction,
                                indication = LocalIndication.current,
                            ) {
                                onSelectTarget(target)
                            },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Videocam,
                                contentDescription = null,
                                tint = accentColor,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = target.displayName,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = primaryTextColor,
                                )
                                val isWhatsAppOption = target.provider == VideoCallProvider.WHATSAPP_VIDEO ||
                                    target.provider == VideoCallProvider.WHATSAPP_BUSINESS_VIDEO
                                Text(
                                    text = when {
                                        target.usesClipboardFallback -> "Copy number and open ${target.displayName}"
                                        isWhatsAppOption && isAutoCallEnabled -> "Auto-start video call via ${target.displayName}"
                                        target.requiresInAppCallTap -> "Open ${target.displayName} chat to start video call"
                                        else -> "Start video call via ${target.displayName}"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = secondaryTextColor,
                                )
                            }
                        }
                    }
                }
                if (hasWhatsAppTarget && !isAutoCallEnabled) {
                    TonalSurfaceCard(
                        shape = RoundedCornerShape(14.dp),
                        containerColor = cardContainerColor,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("whatsapp_auto_call_banner"),
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = "Auto-start WhatsApp video calls",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = primaryTextColor,
                            )
                            Text(
                                text = "WhatsApp blocks non-system apps from auto-ringing. Enable Phone WhatsApp Video Call Helper once in Accessibility so video calls start automatically. (On Android 13+, if greyed out, tap App Info -> top-right menu -> Allow restricted settings.)",
                                style = MaterialTheme.typography.bodySmall,
                                color = secondaryTextColor,
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                OutlinedButton(
                                    onClick = { WhatsAppCallAccessibilityService.openAccessibilitySettings(context) },
                                    modifier = Modifier.testTag("whatsapp_enable_auto_call_button"),
                                ) {
                                    Text("Enable Auto-Call", color = accentColor)
                                }
                                TextButton(
                                    onClick = { WhatsAppCallAccessibilityService.openAppDetailsSettings(context) },
                                    modifier = Modifier.testTag("whatsapp_app_info_button"),
                                ) {
                                    Text("App Info", color = accentColor)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("video_call_chooser_cancel"),
            ) {
                Text("Cancel", color = accentColor)
            }
        },
    )
}

class VideoCallUiLauncher(
    private val context: Context,
    private val onNeedPermissions: (Array<String>, VideoCallTarget) -> Unit,
) {
    fun launchTarget(target: VideoCallTarget) {
        VideoCallIntegrationHelper.launchVideoCallTarget(
            context = context,
            target = target,
            onNeedPermissions = { perms -> onNeedPermissions(perms, target) },
        )
    }

    fun launchOrChoose(
        rawNumber: String,
        contactId: Long? = null,
        defaultCountryIso: String = "US",
        contactName: String? = null,
        onChooseTargets: (List<VideoCallTarget>) -> Unit,
    ): Boolean {
        return when (
            val resolution = VideoCallIntegrationHelper.resolveVideoCall(
                context = context,
                rawNumber = rawNumber,
                contactId = contactId,
                defaultCountryIso = defaultCountryIso,
                contactName = contactName,
            )
        ) {
            is VideoCallResolution.SingleTarget -> {
                launchTarget(resolution.target)
                true
            }
            else -> VideoCallIntegrationHelper.launchOrChooseVideoCall(
                context = context,
                rawNumber = rawNumber,
                contactId = contactId,
                defaultCountryIso = defaultCountryIso,
                contactName = contactName,
                onChooseTargets = onChooseTargets,
            )
        }
    }
}

@Composable
fun rememberVideoCallUiLauncher(): VideoCallUiLauncher {
    val context = LocalContext.current
    var pendingTarget by remember { mutableStateOf<VideoCallTarget?>(null) }
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        val target = pendingTarget
        pendingTarget = null
        if (target != null) {
            VideoCallIntegrationHelper.launchVideoCallTarget(context, target)
        }
    }
    return remember(context, permissionLauncher) {
        VideoCallUiLauncher(context) { perms, target ->
            pendingTarget = target
            val launched = runCatchingLogged {
                permissionLauncher.launch(perms)
                true
            }.getOrDefault(false)
            if (!launched) {
                pendingTarget = null
                VideoCallIntegrationHelper.launchVideoCallTarget(context, target)
            }
        }
    }
}
