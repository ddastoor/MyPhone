package com.myphone.dialer.domain.telecom

enum class CallQueueItemStatus {
    PENDING,
    CALLED,
    SKIPPED,
    REMINDED,
}

data class CallQueueItem(
    val phoneNumber: String,
    val displayName: String,
    val status: CallQueueItemStatus = CallQueueItemStatus.PENDING,
)

data class CallQueueState(
    val title: String,
    val items: List<CallQueueItem>,
    val currentIndex: Int = 0,
    val active: Boolean = true,
) {
    val currentItem: CallQueueItem?
        get() = items.getOrNull(currentIndex)

    val completedCount: Int
        get() = items.count { it.status != CallQueueItemStatus.PENDING }

    val remainingCount: Int
        get() = items.count { it.status == CallQueueItemStatus.PENDING }

    val isFinished: Boolean
        get() = !active || currentIndex >= items.size || remainingCount == 0

    fun positionLabel(): String = "${(currentIndex + 1).coerceAtMost(items.size)} of ${items.size}"
}

/**
 * Pure state reducer for Feature 7 (Personal Call Queue / Power Dialer).
 * Never auto-dials without user confirmation — advances cleanly to the next pending target.
 */
object CallQueueReducer {

    fun start(title: String, targets: List<Pair<String, String>>): CallQueueState? {
        val cleaned = targets
            .mapNotNull { (num, name) ->
                val cleanNum = num.trim()
                if (cleanNum.isEmpty()) null
                else CallQueueItem(phoneNumber = cleanNum, displayName = name.trim().ifBlank { cleanNum })
            }
            .distinctBy { it.phoneNumber.filter { ch -> ch.isDigit() }.takeLast(10).ifEmpty { it.phoneNumber } }
        if (cleaned.isEmpty()) return null
        return CallQueueState(title = title.ifBlank { "Call Queue" }, items = cleaned, currentIndex = 0, active = true)
    }

    fun markCurrentAndAdvance(state: CallQueueState, status: CallQueueItemStatus): CallQueueState? {
        if (!state.active || state.currentIndex !in state.items.indices) return null
        val updated = state.items.mapIndexed { idx, item ->
            if (idx == state.currentIndex) item.copy(status = status) else item
        }
        val nextIdx = updated.indexOfFirst { it.status == CallQueueItemStatus.PENDING }
        if (nextIdx < 0) return null
        return state.copy(items = updated, currentIndex = nextIdx)
    }
}
