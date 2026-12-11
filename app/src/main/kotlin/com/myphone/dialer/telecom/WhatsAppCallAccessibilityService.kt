package com.myphone.dialer.telecom

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.accessibilityservice.GestureDescription
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Path
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.Toast
import com.myphone.dialer.system.runCatchingLogged

enum class AutoCallStage {
    CLICK_TOP_BAR,
    AWAITING_CONFIRM_OR_SHEET,
    CLICK_MENU_OR_CONFIRM,
    AWAITING_CONFIRM_ONLY,
}

data class PendingAutoCall(
    val packageName: String,
    val isVideo: Boolean,
    val rawNumber: String = "",
    val contactName: String? = null,
    val armedAtElapsedMs: Long,
    val expiresAtElapsedMs: Long,
    val stage: AutoCallStage = AutoCallStage.CLICK_TOP_BAR,
    val lastActionElapsedMs: Long = 0L,
    val clickCount: Int = 0,
)

data class AutoCallBounds(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
) {
    val width: Int get() = (right - left).coerceAtLeast(0)
    val height: Int get() = (bottom - top).coerceAtLeast(0)
    val centerX: Int get() = left + width / 2
    val centerY: Int get() = top + height / 2
    val isEmpty: Boolean get() = width <= 0 || height <= 0
}

data class AutoCallNode(
    val id: Int,
    val parentId: Int?,
    val viewIdResourceName: String = "",
    val className: String = "",
    val text: String = "",
    val contentDescription: String = "",
    val bounds: AutoCallBounds = AutoCallBounds(0, 0, 0, 0),
    val isClickable: Boolean = false,
    val isEnabled: Boolean = true,
    val isVisibleToUser: Boolean = true,
    val isScrollable: Boolean = false,
    val hasClickAction: Boolean = isClickable,
)

data class AutoCallWindow(
    val windowId: Int,
    val packageName: String = "",
    val windowType: Int = AccessibilityWindowInfo.TYPE_APPLICATION,
    val layer: Int = 0,
    val bounds: AutoCallBounds = AutoCallBounds(0, 0, 0, 0),
    val isActive: Boolean = false,
    val nodes: List<AutoCallNode>,
)

sealed interface AutoCallDecision {
    data object None : AutoCallDecision
    data object Disarm : AutoCallDecision
    data class Wait(val retryAfterMs: Long) : AutoCallDecision
    data class ClickNode(
        val windowId: Int,
        val nodeId: Int,
        val nextStage: AutoCallStage,
        val disarmAfterClick: Boolean,
    ) : AutoCallDecision
}

/**
 * Coordinates strictly-scoped, one-shot WhatsApp call button clicks.
 * Remains completely inert unless [arm] was invoked by MyPhone within the last [DEFAULT_TTL_MS].
 */
object WhatsAppAutoCallEngine {

    const val DEFAULT_TTL_MS = 10_000L
    const val SETTLE_DELAY_MS = 220L
    const val CLICK_DEBOUNCE_MS = 400L
    const val MAX_CLICKS = 3

    val WHATSAPP_PACKAGES = setOf("com.whatsapp", "com.whatsapp.w4b")

    private val DIRECT_VIDEO_VIEW_IDS = setOf(
        "menuitem_conversations_video_call",
        "video_call",
        "video_call_btn",
        "action_video_call",
        "call_video_btn",
        "conversation_video_call_btn",
    )

    private val DIRECT_VOICE_VIEW_IDS = setOf(
        "menuitem_conversations_voice_call",
        "voice_call_btn",
        "audio_call",
        "action_voice_call",
        "call_voice_btn",
        "conversation_voice_call_btn",
    )

    private val UNIFIED_CALL_VIEW_IDS = setOf(
        "call_btn",
        "menuitem_conversations_call",
        "menuitem_call",
        "conversation_call_btn",
        "call_menu_btn",
        "action_call",
    )

    private val END_CALL_VIEW_IDS = setOf(
        "end_call_button",
        "hangup_button",
        "voip_call_decline",
        "call_end_button",
        "decline_call_btn",
    )

    private val TALL_CHAT_LIST_VIEW_IDS = setOf(
        "list",
        "messages_list",
        "conversation_listview",
    )

    private val HEADER_TITLE_VIEW_IDS = setOf("conversation_contact_name", "toolbar_title", "contact_name")
    private const val MIN_TRUNCATED_TITLE_CHARS = 6

    private val EXCLUDED_TOP_BAR_LABELS = setOf(
        "back",
        "navigate up",
        "more options",
        "search",
        "attach",
        "camera",
        "voice message",
    )

    private val DIALOG_POSITIVE_LABELS = setOf(
        "call",
        "video call",
        "voice call",
        "audio call",
        "start",
        "start call",
        "start video call",
        "start voice call",
        "continue",
        "yes",
    )

    private val DIALOG_CANCEL_LABELS = setOf(
        "cancel",
        "no",
        "dismiss",
        "not now",
    )

    private val TRAMPOLINE_OR_HOME_CLASSES = listOf(
        "HomeActivity",
        "CallContactLandingActivity",
        "TextAndDirectChatDeepLink",
        "ContactPicker",
    )

    @Volatile
    private var pending: PendingAutoCall? = null

    @Synchronized
    fun arm(
        packageName: String,
        isVideo: Boolean,
        rawNumber: String = "",
        contactName: String? = null,
        ttlMillis: Long = DEFAULT_TTL_MS,
        nowElapsedMs: Long = SystemClock.elapsedRealtime(),
    ) {
        val targetPkg = packageName.takeIf { it in WHATSAPP_PACKAGES } ?: "com.whatsapp"
        val effectiveTtl = ttlMillis.coerceAtLeast(1_000L)
        pending = PendingAutoCall(
            packageName = targetPkg,
            isVideo = isVideo,
            rawNumber = rawNumber,
            contactName = contactName,
            armedAtElapsedMs = nowElapsedMs,
            expiresAtElapsedMs = nowElapsedMs + effectiveTtl,
            stage = AutoCallStage.CLICK_TOP_BAR,
            lastActionElapsedMs = 0L,
            clickCount = 0,
        )
    }

    @Synchronized
    fun disarm() {
        pending = null
    }

    @Synchronized
    fun currentPending(nowElapsedMs: Long = SystemClock.elapsedRealtime()): PendingAutoCall? {
        val active = pending ?: return null
        if (nowElapsedMs > active.expiresAtElapsedMs || active.clickCount >= MAX_CLICKS) {
            pending = null
            return null
        }
        return active
    }

    @Synchronized
    fun recordClickAdvance(
        nextStage: AutoCallStage,
        disarmNow: Boolean,
        nowElapsedMs: Long = SystemClock.elapsedRealtime(),
    ) {
        val active = pending ?: return
        val nextCount = active.clickCount + 1
        if (disarmNow || nextCount >= MAX_CLICKS) {
            pending = null
            return
        }
        pending = active.copy(
            stage = nextStage,
            lastActionElapsedMs = nowElapsedMs,
            clickCount = nextCount,
        )
    }

    fun decideNextAction(
        pending: PendingAutoCall?,
        windows: List<AutoCallWindow>,
        activeWindowClassName: String?,
        screenWidthPx: Int,
        screenHeightPx: Int,
        nowElapsedMs: Long,
    ): AutoCallDecision {
        if (pending == null) return AutoCallDecision.None
        if (nowElapsedMs > pending.expiresAtElapsedMs || pending.clickCount >= MAX_CLICKS) {
            return AutoCallDecision.Disarm
        }

        val relevantWindows = windows
            .filter { win ->
                win.packageName.isBlank() ||
                    win.packageName == pending.packageName ||
                    win.packageName in WHATSAPP_PACKAGES
            }
            .sortedWith(
                compareByDescending<AutoCallWindow> { it.packageName == pending.packageName }
                    .thenByDescending { it.layer }
                    .thenByDescending { it.isActive }
            )

        if (relevantWindows.isEmpty()) {
            return AutoCallDecision.Wait(200L)
        }

        // 1. Disarm immediately if an outgoing/active VoIP screen is already visible.
        if (isActiveVoipCallVisible(activeWindowClassName, relevantWindows, pending.isVideo)) {
            return AutoCallDecision.Disarm
        }

        // 1b. Disarm immediately if WhatsApp shows a "not on WhatsApp" error dialog.
        if (hasNotOnWhatsAppError(relevantWindows)) {
            return AutoCallDecision.Disarm
        }

        // 2. Enforce click debounce so rapid window content updates never double-tap.
        if (pending.lastActionElapsedMs > 0L) {
            val sinceLast = nowElapsedMs - pending.lastActionElapsedMs
            if (sinceLast in 0 until CLICK_DEBOUNCE_MS) {
                return AutoCallDecision.Wait((CLICK_DEBOUNCE_MS - sinceLast).coerceAtLeast(80L))
            }
        }

        // 3. Ignore Home tabs / launcher / trampoline screens until the chat screen renders.
        if (isTrampolineOrHomeScreen(activeWindowClassName, relevantWindows, screenHeightPx)) {
            return AutoCallDecision.Wait(200L)
        }

        // 4. Allow whatsapp://send a brief settle window so it replaces any previously open chat.
        if (pending.stage == AutoCallStage.CLICK_TOP_BAR && pending.clickCount == 0) {
            val sinceArm = nowElapsedMs - pending.armedAtElapsedMs
            if (sinceArm in 0 until SETTLE_DELAY_MS) {
                return AutoCallDecision.Wait((SETTLE_DELAY_MS - sinceArm).coerceAtLeast(50L))
            }
        }

        // 5. Confirmation AlertDialog ([Cancel] [Call]) has top priority across all stages.
        for (window in relevantWindows) {
            findDialogConfirmNode(window, pending.isVideo)?.let { confirmNodeId ->
                return AutoCallDecision.ClickNode(
                    windowId = window.windowId,
                    nodeId = confirmNodeId,
                    nextStage = AutoCallStage.AWAITING_CONFIRM_ONLY,
                    disarmAfterClick = true,
                )
            }
        }

        val mainWindowId = selectMainConversationWindowId(relevantWindows, screenWidthPx, screenHeightPx)

        // 6. 2025/2026 Unified Call Dropdown / PopupWindow / BottomSheet option check.
        val shouldInspectMenus = pending.stage == AutoCallStage.CLICK_MENU_OR_CONFIRM ||
            pending.stage == AutoCallStage.AWAITING_CONFIRM_OR_SHEET ||
            relevantWindows.any { it.windowId != mainWindowId }

        if (shouldInspectMenus && pending.stage != AutoCallStage.AWAITING_CONFIRM_ONLY) {
            val topBarMaxY = computeTopBarMaxY(screenHeightPx)
            for (window in relevantWindows) {
                val isOverlayWindow = window.windowId != mainWindowId
                if (pending.stage == AutoCallStage.CLICK_TOP_BAR && !isOverlayWindow) {
                    continue
                }
                val skipTopBarNodes = (pending.stage == AutoCallStage.AWAITING_CONFIRM_OR_SHEET ||
                    pending.stage == AutoCallStage.CLICK_MENU_OR_CONFIRM) && !isOverlayWindow
                findMenuCallOptionNode(
                    window = window,
                    isVideo = pending.isVideo,
                    screenHeightPx = screenHeightPx,
                    minCenterY = if (skipTopBarNodes) topBarMaxY + 1 else 1,
                )?.let { optionNodeId ->
                    return AutoCallDecision.ClickNode(
                        windowId = window.windowId,
                        nodeId = optionNodeId,
                        nextStage = AutoCallStage.AWAITING_CONFIRM_ONLY,
                        disarmAfterClick = false,
                    )
                }
            }
        }

        // 7. Chat Top App Bar action check (Direct Video/Voice icon or Unified "Call" dropdown icon).
        if (pending.stage == AutoCallStage.CLICK_TOP_BAR) {
            val topBarMaxY = computeTopBarMaxY(screenHeightPx)
            val primaryWindow = relevantWindows.firstOrNull { it.windowId == mainWindowId } ?: relevantWindows.first()
            if (!matchesExpectedConversationHeader(primaryWindow, pending, topBarMaxY)) {
                return AutoCallDecision.Wait(200L)
            }
            findTopBarCallDecision(
                window = primaryWindow,
                isVideo = pending.isVideo,
                screenWidthPx = screenWidthPx,
                screenHeightPx = screenHeightPx,
                topBarMaxY = topBarMaxY,
            )?.let { return it }
        }

        return AutoCallDecision.Wait(200L)
    }

    private fun hasNotOnWhatsAppError(windows: List<AutoCallWindow>): Boolean {
        return windows.any { win ->
            win.nodes.any { node ->
                if (!node.isVisibleToUser) return@any false
                val combined = "${normalizeText(node.text)} ${normalizeText(node.contentDescription)}"
                combined.contains("isn't on whatsapp") ||
                    combined.contains("is not on whatsapp") ||
                    combined.contains("not on whatsapp") ||
                    combined.contains("phone number shared via url is invalid")
            }
        }
    }

    /**
     * Prevents calling a stale previously-open chat if WhatsApp has not finished navigating
     * to [pending]'s conversation yet. Returns true if no conversation header is present
     * (e.g., compact/unlabeled layouts) or if the visible header matches [pending.contactName]
     * or the digits of [pending.rawNumber].
     */
    private fun matchesExpectedConversationHeader(
        window: AutoCallWindow,
        pending: PendingAutoCall,
        topBarMaxY: Int,
    ): Boolean {
        val expectedName = normalizeText(pending.contactName.orEmpty())
        val expectedDigits = pending.rawNumber.orEmpty().filter { it in '0'..'9' }
        val expectedTail = expectedDigits.takeLast(minOf(7, expectedDigits.length))
        if (expectedName.isEmpty() && expectedTail.length < 4) return true

        val topBarTextNodes = window.nodes.filter { node ->
            node.isVisibleToUser && !node.bounds.isEmpty && node.bounds.centerY in 1..topBarMaxY &&
                normalizeText(node.text).isNotEmpty()
        }
        // Prefer WhatsApp's own toolbar title views; only fall back to generic top-bar text (which can
        // include the first message bubbles of a still-open chat) when no such view is exposed.
        val idTitleNodes = topBarTextNodes.filter { node ->
            viewIdSuffix(node.viewIdResourceName) in HEADER_TITLE_VIEW_IDS
        }
        val headerTitleNodes = idTitleNodes.ifEmpty {
            topBarTextNodes.filter { node ->
                val txt = normalizeText(node.text)
                txt.length >= 2 && txt !in EXCLUDED_TOP_BAR_LABELS &&
                    txt != "call" && txt != "video call" && txt != "voice call" &&
                    !txt.startsWith("last seen") && txt != "online" && txt != "typing..." &&
                    !txt.contains("tap here for contact info")
            }
        }
        // No identifiable header yet: keep waiting rather than risk pressing Call in a previous chat.
        if (headerTitleNodes.isEmpty()) return false

        return headerTitleNodes.any { node ->
            val titleNorm = normalizeText(node.text)
            val titleDigits = node.text.filter { it in '0'..'9' }
            // Whole-name match only (a shared surname such as "Sharma" must not match another chat);
            // containment covers WhatsApp suffixes/ellipsized titles.
            val nameMatches = expectedName.isNotEmpty() && titleNorm.length >= 2 && (
                titleNorm == expectedName ||
                    titleNorm.startsWith(expectedName) ||
                    (titleNorm.length >= MIN_TRUNCATED_TITLE_CHARS && expectedName.startsWith(titleNorm))
                )
            val digitsMatch = expectedTail.length >= 4 && titleDigits.endsWith(expectedTail)
            nameMatches || digitsMatch
        }
    }

    private fun computeTopBarMaxY(screenHeightPx: Int): Int {
        val safeHeight = screenHeightPx.coerceAtLeast(960)
        return (safeHeight / 4).coerceAtLeast(360)
    }

    private fun selectMainConversationWindowId(
        windows: List<AutoCallWindow>,
        screenWidthPx: Int,
        screenHeightPx: Int,
    ): Int {
        val screenArea = (screenWidthPx.coerceAtLeast(1).toLong() * screenHeightPx.coerceAtLeast(1).toLong())
        return windows.firstOrNull { win ->
            val winArea = win.bounds.width.toLong() * win.bounds.height.toLong()
            win.windowType == AccessibilityWindowInfo.TYPE_APPLICATION &&
                (win.bounds.isEmpty || winArea >= screenArea / 2L)
        }?.windowId ?: windows.last().windowId
    }

    private fun isActiveVoipCallVisible(
        activeWindowClassName: String?,
        windows: List<AutoCallWindow>,
        isVideo: Boolean,
    ): Boolean {
        val cls = activeWindowClassName.orEmpty()
        if (cls.contains("VoipActivity", ignoreCase = true) ||
            cls.contains("CallGrid", ignoreCase = true) ||
            cls.contains("CallRating", ignoreCase = true) ||
            cls.contains("GroupCallActivity", ignoreCase = true)
        ) {
            return true
        }
        return windows.any { window ->
            window.nodes.any { node ->
                if (!node.isVisibleToUser) return@any false
                val idSuffix = viewIdSuffix(node.viewIdResourceName)
                if (idSuffix in END_CALL_VIEW_IDS) return@any true
                val label = normalizedLabel(node)
                label == "end call" ||
                    label == "leave call" ||
                    label == "hang up" ||
                    label == "mute microphone" ||
                    (isVideo && (label == "switch to voice call" || label == "turn off camera"))
            }
        }
    }

    private fun isTrampolineOrHomeScreen(
        activeWindowClassName: String?,
        windows: List<AutoCallWindow>,
        screenHeightPx: Int,
    ): Boolean {
        val hasChatComposer = windows.any { window ->
            window.nodes.any { node ->
                if (!node.isVisibleToUser) return@any false
                val idSuffix = viewIdSuffix(node.viewIdResourceName)
                idSuffix == "entry" ||
                    idSuffix == "send" ||
                    idSuffix == "voice_note_btn" ||
                    normalizedLabel(node).startsWith("type a message")
            }
        }
        if (hasChatComposer) return false

        val cls = activeWindowClassName.orEmpty()
        val shortName = cls.substringAfterLast('.')
        if (TRAMPOLINE_OR_HOME_CLASSES.any { cls.contains(it, ignoreCase = true) } ||
            shortName.equals("Main", ignoreCase = true)
        ) {
            return true
        }

        val bottomThreshold = (screenHeightPx.coerceAtLeast(960) * 2) / 3
        val lowerLabels = windows.flatMap { it.nodes }
            .asSequence()
            .filter { it.isVisibleToUser && it.bounds.top >= bottomThreshold }
            .flatMap { node -> listOf(normalizeText(node.text), normalizeText(node.contentDescription)) }
            .filter { it.isNotEmpty() }
            .toSet()

        return "chats" in lowerLabels && ("updates" in lowerLabels || "communities" in lowerLabels)
    }

    private fun findDialogConfirmNode(
        window: AutoCallWindow,
        isVideo: Boolean,
    ): Int? {
        val nodeMap = window.nodes.associateBy { it.id }
        val visibleNodes = window.nodes.filter { it.isVisibleToUser && it.isEnabled }
        val hasCancel = visibleNodes.any { node ->
            val idSuffix = viewIdSuffix(node.viewIdResourceName)
            val label = primaryActionText(node)
            (idSuffix == "button2" || label in DIALOG_CANCEL_LABELS) &&
                findClickableTargetId(node, nodeMap) != null
        }
        if (!hasCancel) return null

        val candidates = visibleNodes.mapNotNull { node ->
            val targetId = findClickableTargetId(node, nodeMap) ?: return@mapNotNull null
            val idSuffix = viewIdSuffix(node.viewIdResourceName)
            val label = primaryActionText(node)
            val priority = when {
                idSuffix == "button1" && (label.isEmpty() || label in DIALOG_POSITIVE_LABELS) -> 1
                isVideo && (label == "video call" || label == "start video call") -> 2
                !isVideo && (label == "voice call" || label == "audio call" || label == "start voice call") -> 2
                label == "call" || label == "start call" || label == "start" -> 3
                label == "continue" || label == "yes" -> 4
                else -> return@mapNotNull null
            }
            priority to targetId
        }
        return candidates.minByOrNull { it.first }?.second
    }

    private fun findMenuCallOptionNode(
        window: AutoCallWindow,
        isVideo: Boolean,
        screenHeightPx: Int,
        minCenterY: Int,
    ): Int? {
        val nodeMap = window.nodes.associateBy { it.id }
        val excludedAncestors = findTallChatListNodeIds(window.nodes, screenHeightPx)
        val visibleLabels = window.nodes
            .asSequence()
            .filter { it.isVisibleToUser && !hasAncestorIn(it, nodeMap, excludedAncestors) }
            .map { primaryActionText(it) }
            .filter { it.isNotEmpty() }
            .toSet()

        val hasVoiceSibling = "voice" in visibleLabels || "voice call" in visibleLabels ||
            "audio" in visibleLabels || "audio call" in visibleLabels
        val hasVideoSibling = "video" in visibleLabels || "video call" in visibleLabels

        val candidates = window.nodes.mapNotNull { node ->
            if (!node.isVisibleToUser || !node.isEnabled) return@mapNotNull null
            if (hasAncestorIn(node, nodeMap, excludedAncestors)) return@mapNotNull null
            if (!node.bounds.isEmpty && node.bounds.centerY < minCenterY) return@mapNotNull null

            val label = primaryActionText(node)
            if (label.isEmpty()) return@mapNotNull null

            val matchPriority = if (isVideo) {
                when {
                    label == "video call" || label == "start video call" -> 1
                    label == "video" && hasVoiceSibling -> 2
                    label.startsWith("video call") && !label.contains("voice") -> 3
                    else -> return@mapNotNull null
                }
            } else {
                when {
                    label == "voice call" || label == "audio call" || label == "start voice call" -> 1
                    (label == "voice" || label == "audio") && hasVideoSibling -> 2
                    (label.startsWith("voice call") || label.startsWith("audio call")) &&
                        !label.contains("video") -> 3
                    else -> return@mapNotNull null
                }
            }

            val clickableId = findClickableTargetId(node, nodeMap)
                ?: node.id.takeIf { !node.bounds.isEmpty }
                ?: return@mapNotNull null

            Triple(matchPriority, if (findClickableTargetId(node, nodeMap) != null) 0 else 1, clickableId)
        }

        return candidates.minWithOrNull(compareBy<Triple<Int, Int, Int>> { it.first }.thenBy { it.second })?.third
    }

    private fun findTopBarCallDecision(
        window: AutoCallWindow,
        isVideo: Boolean,
        screenWidthPx: Int,
        screenHeightPx: Int,
        topBarMaxY: Int,
    ): AutoCallDecision.ClickNode? {
        val nodeMap = window.nodes.associateBy { it.id }
        val excludedAncestors = findTallChatListNodeIds(window.nodes, screenHeightPx)
        val safeWidth = screenWidthPx.coerceAtLeast(720)

        val topBarNodes = window.nodes.filter { node ->
            node.isVisibleToUser &&
                node.isEnabled &&
                !node.bounds.isEmpty &&
                node.bounds.centerY in 1..topBarMaxY &&
                node.bounds.bottom <= topBarMaxY + 140 &&
                !hasAncestorIn(node, nodeMap, excludedAncestors)
        }

        // Priority A: Direct Video/Voice Call button in chat top bar.
        val directMatch = topBarNodes.mapNotNull { node ->
            val label = primaryActionText(node)
            if (label in EXCLUDED_TOP_BAR_LABELS) return@mapNotNull null
            val idSuffix = viewIdSuffix(node.viewIdResourceName)
            val priority = if (isVideo) {
                when {
                    idSuffix in DIRECT_VIDEO_VIEW_IDS -> 1
                    label == "video call" || label == "start video call" -> 2
                    label.contains("video call") && !label.contains("voice") && !label.contains("end") -> 3
                    else -> return@mapNotNull null
                }
            } else {
                when {
                    idSuffix in DIRECT_VOICE_VIEW_IDS -> 1
                    label == "voice call" || label == "audio call" || label == "start voice call" -> 2
                    (label.contains("voice call") || label.contains("audio call")) &&
                        !label.contains("video") && !label.contains("end") -> 3
                    else -> return@mapNotNull null
                }
            }
            val clickableId = findTopBarClickableId(node, nodeMap, topBarMaxY) ?: return@mapNotNull null
            priority to clickableId
        }.minByOrNull { it.first }

        if (directMatch != null) {
            return AutoCallDecision.ClickNode(
                windowId = window.windowId,
                nodeId = directMatch.second,
                nextStage = AutoCallStage.AWAITING_CONFIRM_OR_SHEET,
                disarmAfterClick = false,
            )
        }

        // Priority B: 2025/2026 Unified "Call" dropdown button in chat top bar.
        val unifiedMatch = topBarNodes.mapNotNull { node ->
            val desc = normalizeText(node.contentDescription)
            val txt = normalizeText(node.text)
            val label = desc.ifEmpty { txt }
            if (label in EXCLUDED_TOP_BAR_LABELS) return@mapNotNull null
            if (isVideo && (label == "voice call" || label == "audio call")) return@mapNotNull null
            if (!isVideo && label == "video call") return@mapNotNull null

            val idSuffix = viewIdSuffix(node.viewIdResourceName)
            val isRightSideAction = node.bounds.centerX >= safeWidth / 3
            val priority = when {
                idSuffix in UNIFIED_CALL_VIEW_IDS -> 1
                desc == "call" || desc == "calls" || desc == "make a call" ||
                    desc == "voice or video call" || desc == "video or voice call" ||
                    desc == "call options" -> 2
                desc.startsWith("call ") && !desc.contains("info") && isRightSideAction -> 3
                txt == "call" && isRightSideAction -> 4
                else -> return@mapNotNull null
            }
            val clickableId = findTopBarClickableId(node, nodeMap, topBarMaxY) ?: return@mapNotNull null
            priority to clickableId
        }.minByOrNull { it.first }

        if (unifiedMatch != null) {
            return AutoCallDecision.ClickNode(
                windowId = window.windowId,
                nodeId = unifiedMatch.second,
                nextStage = AutoCallStage.CLICK_MENU_OR_CONFIRM,
                disarmAfterClick = false,
            )
        }

        return null
    }

    private fun findTallChatListNodeIds(
        nodes: List<AutoCallNode>,
        screenHeightPx: Int,
    ): Set<Int> {
        val minListHeight = (screenHeightPx.coerceAtLeast(960) * 40) / 100
        return nodes.asSequence()
            .filter { node ->
                val idSuffix = viewIdSuffix(node.viewIdResourceName)
                val isNamedChatList = idSuffix == "messages_list" || idSuffix == "conversation_listview"
                val isTallScrollable = (node.isScrollable || idSuffix in TALL_CHAT_LIST_VIEW_IDS) &&
                    node.bounds.height > minListHeight
                isNamedChatList || isTallScrollable
            }
            .map { it.id }
            .toSet()
    }

    private fun hasAncestorIn(
        node: AutoCallNode,
        nodeMap: Map<Int, AutoCallNode>,
        ancestorIds: Set<Int>,
    ): Boolean {
        if (ancestorIds.isEmpty()) return false
        var currentId = node.parentId
        var depth = 0
        while (currentId != null && depth < 16) {
            if (currentId in ancestorIds) return true
            currentId = nodeMap[currentId]?.parentId
            depth++
        }
        return false
    }

    private fun findClickableTargetId(
        node: AutoCallNode,
        nodeMap: Map<Int, AutoCallNode>,
    ): Int? {
        var current: AutoCallNode? = node
        var depth = 0
        while (current != null && depth < 6) {
            if (current.isEnabled && (current.isClickable || current.hasClickAction)) {
                return current.id
            }
            current = current.parentId?.let { nodeMap[it] }
            depth++
        }
        return null
    }

    private fun findTopBarClickableId(
        node: AutoCallNode,
        nodeMap: Map<Int, AutoCallNode>,
        topBarMaxY: Int,
    ): Int? {
        var current: AutoCallNode? = node
        var depth = 0
        while (current != null && depth < 6) {
            if (current.isEnabled && (current.isClickable || current.hasClickAction)) {
                if (current.bounds.isEmpty || current.bounds.bottom <= topBarMaxY + 140) {
                    return current.id
                }
                break
            }
            current = current.parentId?.let { nodeMap[it] }
            depth++
        }
        return node.id.takeIf { !node.bounds.isEmpty }
    }

    private fun viewIdSuffix(viewId: String): String {
        val afterColon = viewId.substringAfter(":id/", "")
        if (afterColon.isNotEmpty()) return afterColon.lowercase()
        return viewId.substringAfterLast('/', "").lowercase()
    }

    private fun normalizedLabel(node: AutoCallNode): String = primaryActionText(node)

    private fun primaryActionText(node: AutoCallNode): String {
        val desc = normalizeText(node.contentDescription)
        if (desc.isNotEmpty()) return desc
        return normalizeText(node.text)
    }

    private fun normalizeText(value: String): String =
        value.trim().lowercase().replace(Regex("\\s+"), " ")
}

class WhatsAppCallAccessibilityService : AccessibilityService() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var lastWindowClassName: String? = null
    private var lastArmedAtElapsedMs: Long = -1L
    private var pendingRetryRunnable: Runnable? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        serviceInfo = serviceInfo?.apply {
            flags = flags or
                AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS or
                AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS or
                AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val activePending = WhatsAppAutoCallEngine.currentPending()
        if (activePending == null) {
            lastWindowClassName = null
            lastArmedAtElapsedMs = -1L
            cancelScheduledRetry()
            return
        }
        if (activePending.armedAtElapsedMs != lastArmedAtElapsedMs) {
            lastWindowClassName = null
            lastArmedAtElapsedMs = activePending.armedAtElapsedMs
        }
        if (event != null) {
            val eventPkg = event.packageName?.toString().orEmpty()
            if (eventPkg.isNotEmpty() && eventPkg !in WhatsAppAutoCallEngine.WHATSAPP_PACKAGES) {
                return
            }
            if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
                val cls = event.className?.toString()
                if (!cls.isNullOrBlank()) {
                    lastWindowClassName = cls
                }
            }
        }
        evaluateLiveWindows()
    }

    override fun onInterrupt() {
        lastWindowClassName = null
        lastArmedAtElapsedMs = -1L
        cancelScheduledRetry()
    }

    override fun onDestroy() {
        lastWindowClassName = null
        lastArmedAtElapsedMs = -1L
        cancelScheduledRetry()
        super.onDestroy()
    }

    private fun evaluateLiveWindows() {
        val activePending = WhatsAppAutoCallEngine.currentPending()
        if (activePending == null) {
            lastWindowClassName = null
            lastArmedAtElapsedMs = -1L
            cancelScheduledRetry()
            return
        }
        if (activePending.armedAtElapsedMs != lastArmedAtElapsedMs) {
            lastWindowClassName = null
            lastArmedAtElapsedMs = activePending.armedAtElapsedMs
        }

        val liveSnapshots = mutableListOf<LiveWindowSnapshot>()
        val windowList = runCatchingLogged { windows }.getOrNull().orEmpty()
        if (windowList.isNotEmpty()) {
            var nextNodeId = 1
            for (winInfo in windowList) {
                val root = runCatchingLogged { winInfo.root }.getOrNull() ?: continue
                val pkg = root.packageName?.toString().orEmpty()
                if (pkg.isNotEmpty() && pkg !in WhatsAppAutoCallEngine.WHATSAPP_PACKAGES) {
                    recycleSafe(root)
                    continue
                }
                val winRect = Rect().apply { winInfo.getBoundsInScreen(this) }
                val nodeRefs = mutableMapOf<Int, AccessibilityNodeInfo>()
                val nodes = mutableListOf<AutoCallNode>()
                nextNodeId = collectSubtree(root, parentId = null, nextIdStart = nextNodeId, outNodes = nodes, outRefs = nodeRefs)
                liveSnapshots += LiveWindowSnapshot(
                    window = AutoCallWindow(
                        windowId = winInfo.id,
                        packageName = pkg,
                        windowType = winInfo.type,
                        layer = winInfo.layer,
                        bounds = winRect.toAutoCallBounds(),
                        isActive = winInfo.isActive,
                        nodes = nodes,
                    ),
                    nodeRefs = nodeRefs,
                )
            }
        } else {
            val root = runCatchingLogged { rootInActiveWindow }.getOrNull()
            if (root != null) {
                val pkg = root.packageName?.toString().orEmpty()
                if (pkg.isEmpty() || pkg in WhatsAppAutoCallEngine.WHATSAPP_PACKAGES) {
                    val winRect = Rect().apply { root.getBoundsInScreen(this) }
                    val nodeRefs = mutableMapOf<Int, AccessibilityNodeInfo>()
                    val nodes = mutableListOf<AutoCallNode>()
                    collectSubtree(root, parentId = null, nextIdStart = 1, outNodes = nodes, outRefs = nodeRefs)
                    liveSnapshots += LiveWindowSnapshot(
                        window = AutoCallWindow(
                            windowId = root.windowId,
                            packageName = pkg,
                            windowType = AccessibilityWindowInfo.TYPE_APPLICATION,
                            layer = 0,
                            bounds = winRect.toAutoCallBounds(),
                            isActive = true,
                            nodes = nodes,
                        ),
                        nodeRefs = nodeRefs,
                    )
                } else {
                    recycleSafe(root)
                }
            }
        }

        val dm = resources.displayMetrics
        val decision = WhatsAppAutoCallEngine.decideNextAction(
            pending = activePending,
            windows = liveSnapshots.map { it.window },
            activeWindowClassName = lastWindowClassName,
            screenWidthPx = dm.widthPixels,
            screenHeightPx = dm.heightPixels,
            nowElapsedMs = SystemClock.elapsedRealtime(),
        )

        var selectedNode: AccessibilityNodeInfo? = null
        var selectedBounds: AutoCallBounds? = null
        if (decision is AutoCallDecision.ClickNode) {
            val targetSnapshot = liveSnapshots.firstOrNull { it.window.windowId == decision.windowId }
            selectedNode = targetSnapshot?.nodeRefs?.get(decision.nodeId)
            selectedBounds = targetSnapshot?.window?.nodes?.firstOrNull { it.id == decision.nodeId }?.bounds
        }

        when (decision) {
            AutoCallDecision.None -> cancelScheduledRetry()
            AutoCallDecision.Disarm -> {
                WhatsAppAutoCallEngine.disarm()
                lastWindowClassName = null
                lastArmedAtElapsedMs = -1L
                cancelScheduledRetry()
            }
            is AutoCallDecision.Wait -> {
                scheduleRetry(decision.retryAfterMs)
            }
            is AutoCallDecision.ClickNode -> {
                cancelScheduledRetry()
                val clicked = if (selectedNode != null) {
                    performClickUpTree(selectedNode, selectedBounds)
                } else {
                    false
                }
                if (clicked) {
                    WhatsAppAutoCallEngine.recordClickAdvance(
                        nextStage = decision.nextStage,
                        disarmNow = decision.disarmAfterClick,
                    )
                    if (decision.disarmAfterClick) {
                        lastWindowClassName = null
                        lastArmedAtElapsedMs = -1L
                    } else {
                        scheduleRetry(WhatsAppAutoCallEngine.CLICK_DEBOUNCE_MS + 40L)
                    }
                } else {
                    scheduleRetry(200L)
                }
            }
        }

        liveSnapshots.forEach { snapshot ->
            snapshot.nodeRefs.values.forEach { recycleSafe(it) }
        }
    }

    private fun performClickUpTree(
        node: AccessibilityNodeInfo,
        fallbackBounds: AutoCallBounds?,
    ): Boolean {
        var current: AccessibilityNodeInfo? = node
        val visited = mutableListOf<AccessibilityNodeInfo>()
        var depth = 0
        try {
            while (current != null && depth < 6) {
                val supportsClick = current.isClickable ||
                    current.actionList.any { it.id == AccessibilityNodeInfo.ACTION_CLICK }
                if (current.isEnabled && supportsClick &&
                    current.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                ) {
                    return true
                }
                val parent = runCatchingLogged { current.parent }.getOrNull()
                if (parent != null) {
                    visited += parent
                }
                current = parent
                depth++
            }
        } finally {
            visited.forEach { recycleSafe(it) }
        }

        val bounds = fallbackBounds ?: Rect().apply { node.getBoundsInScreen(this) }.toAutoCallBounds()
        if (!bounds.isEmpty && bounds.centerX > 0 && bounds.centerY > 0) {
            return dispatchTapGesture(bounds.centerX.toFloat(), bounds.centerY.toFloat())
        }
        return false
    }

    private fun dispatchTapGesture(x: Float, y: Float): Boolean {
        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 60L)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        return runCatchingLogged { dispatchGesture(gesture, null, null) }.getOrDefault(false)
    }

    private fun scheduleRetry(delayMs: Long) {
        cancelScheduledRetry()
        val runnable = Runnable {
            pendingRetryRunnable = null
            if (WhatsAppAutoCallEngine.currentPending() != null) {
                evaluateLiveWindows()
            }
        }
        pendingRetryRunnable = runnable
        mainHandler.postDelayed(runnable, delayMs.coerceIn(50L, 600L))
    }

    private fun cancelScheduledRetry() {
        pendingRetryRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingRetryRunnable = null
    }

    private fun collectSubtree(
        node: AccessibilityNodeInfo,
        parentId: Int?,
        nextIdStart: Int,
        outNodes: MutableList<AutoCallNode>,
        outRefs: MutableMap<Int, AccessibilityNodeInfo>,
        depth: Int = 0,
    ): Int {
        var nextId = nextIdStart
        val myId = nextId++
        val rect = Rect().apply { node.getBoundsInScreen(this) }
        val hasClickAction = node.isClickable ||
            node.actionList.any { it.id == AccessibilityNodeInfo.ACTION_CLICK }

        outRefs[myId] = node
        outNodes += AutoCallNode(
            id = myId,
            parentId = parentId,
            viewIdResourceName = node.viewIdResourceName.orEmpty(),
            className = node.className?.toString().orEmpty(),
            text = node.text?.toString().orEmpty(),
            contentDescription = node.contentDescription?.toString().orEmpty(),
            bounds = rect.toAutoCallBounds(),
            isClickable = node.isClickable,
            isEnabled = node.isEnabled,
            isVisibleToUser = node.isVisibleToUser,
            isScrollable = node.isScrollable,
            hasClickAction = hasClickAction,
        )

        if (depth < 24 && outNodes.size < 350) {
            val childCount = node.childCount
            for (i in 0 until childCount) {
                val child = runCatchingLogged { node.getChild(i) }.getOrNull() ?: continue
                nextId = collectSubtree(child, parentId = myId, nextIdStart = nextId, outNodes = outNodes, outRefs = outRefs, depth = depth + 1)
            }
        }
        return nextId
    }

    private fun Rect.toAutoCallBounds(): AutoCallBounds =
        AutoCallBounds(left = left, top = top, right = right, bottom = bottom)

    private fun recycleSafe(node: AccessibilityNodeInfo) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            @Suppress("DEPRECATION")
            runCatchingLogged { node.recycle() }
        }
    }

    private data class LiveWindowSnapshot(
        val window: AutoCallWindow,
        val nodeRefs: Map<Int, AccessibilityNodeInfo>,
    )

    companion object {

        private const val EXTRA_FRAGMENT_ARGS_KEY = ":settings:fragment_args_key"
        private const val EXTRA_SHOW_FRAGMENT_ARGS = ":settings:show_fragment_args"

        fun componentName(context: Context): ComponentName =
            ComponentName(context.packageName, WhatsAppCallAccessibilityService::class.java.name)

        fun isServiceEnabled(context: Context): Boolean {
            val expectedComponent = componentName(context)
            val fullFlat = expectedComponent.flattenToString()
            val shortFlat = expectedComponent.flattenToShortString()
            val clsName = WhatsAppCallAccessibilityService::class.java.name

            val am = runCatchingLogged {
                context.getSystemService(AccessibilityManager::class.java)
            }.getOrNull()
            val enabledByManager = am != null && runCatchingLogged {
                am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
                    .any { info ->
                        val si = info.resolveInfo?.serviceInfo
                        val candidateId = info.id.orEmpty()
                        (si != null &&
                            si.packageName == context.packageName &&
                            si.name == clsName) ||
                            candidateId.equals(fullFlat, ignoreCase = true) ||
                            candidateId.equals(shortFlat, ignoreCase = true)
                    }
            }.getOrDefault(false)
            if (enabledByManager) return true

            val enabledSetting = runCatchingLogged {
                Settings.Secure.getString(
                    context.contentResolver,
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
                )
            }.getOrNull().orEmpty()
            if (enabledSetting.isBlank()) return false

            return enabledSetting.split(':')
                .map { it.trim() }
                .any { entry ->
                    entry.equals(fullFlat, ignoreCase = true) ||
                        entry.equals(shortFlat, ignoreCase = true)
                }
        }

        fun buildAccessibilitySettingsIntent(context: Context): Intent {
            val flattened = componentName(context).flattenToString()
            val args = Bundle().apply {
                putString(EXTRA_FRAGMENT_ARGS_KEY, flattened)
            }
            return Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                putExtra(EXTRA_FRAGMENT_ARGS_KEY, flattened)
                putExtra(EXTRA_SHOW_FRAGMENT_ARGS, args)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }

        fun openAccessibilitySettings(context: Context): Boolean {
            val targeted = buildAccessibilitySettingsIntent(context)
            val launched = runCatchingLogged {
                context.startActivity(targeted)
                true
            }.getOrElse {
                runCatchingLogged {
                    context.startActivity(
                        Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                    true
                }.getOrDefault(false)
            }
            val msg = if (launched) {
                "Enable 'Phone WhatsApp Video Call Helper' in Accessibility Settings"
            } else {
                "Unable to open Accessibility Settings"
            }
            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
            return launched
        }

        fun openAppDetailsSettings(context: Context): Boolean {
            val intent = Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", context.packageName, null),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val launched = runCatchingLogged {
                context.startActivity(intent)
                true
            }.getOrDefault(false)
            if (launched) {
                Toast.makeText(
                    context,
                    "Tap top-right menu -> Allow restricted settings, then enable Accessibility",
                    Toast.LENGTH_LONG,
                ).show()
            }
            return launched
        }
    }
}
