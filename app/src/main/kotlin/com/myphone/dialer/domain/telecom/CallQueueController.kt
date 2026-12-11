package com.myphone.dialer.domain.telecom

enum class CallQueueItemStatus {
    PENDING,
    CALLED,
    SKIPPED,
    REMINDED,
}

/** How a call from the list went, asked after each call ("call list mode"). */
enum class QueueOutcome(val label: String) {
    DONE("Done"),
    NO_ANSWER("No answer"),
    CALL_BACK("Call back"),
}

data class CallQueueItem(
    val phoneNumber: String,
    val displayName: String,
    val status: CallQueueItemStatus = CallQueueItemStatus.PENDING,
    val outcome: QueueOutcome? = null,
    val note: String = "",
    val attempts: Int = 0,
    /** When it was last dialled from the list. */
    val calledAtMillis: Long = 0L,
)

data class CallQueueState(
    val title: String,
    val items: List<CallQueueItem>,
    val currentIndex: Int = 0,
    val active: Boolean = true,
    /** The call just made, waiting for "How did it go?". */
    val awaitingOutcomeIndex: Int? = null,
) {
    val currentItem: CallQueueItem?
        get() = items.getOrNull(currentIndex)?.takeIf { it.status == CallQueueItemStatus.PENDING }

    val awaitingOutcomeItem: CallQueueItem?
        get() = awaitingOutcomeIndex?.let { items.getOrNull(it) }

    /** Everything has been called and every outcome recorded: show the summary. */
    val isComplete: Boolean
        get() = remainingCount == 0 && awaitingOutcomeIndex == null

    /** "5 done · 2 to call back · 1 no answer · 1 skipped". */
    fun summaryLine(): String {
        val parts = buildList {
            items.count { it.outcome == QueueOutcome.DONE }.takeIf { it > 0 }?.let { add("$it done") }
            items.count { it.outcome == QueueOutcome.CALL_BACK || it.status == CallQueueItemStatus.REMINDED }
                .takeIf { it > 0 }?.let { add("$it to call back") }
            items.count { it.outcome == QueueOutcome.NO_ANSWER && it.status != CallQueueItemStatus.PENDING }
                .takeIf { it > 0 }?.let { add("$it no answer") }
            items.count { it.status == CallQueueItemStatus.SKIPPED }.takeIf { it > 0 }?.let { add("$it skipped") }
        }
        return parts.joinToString(" · ").ifEmpty { "No calls made" }
    }

    /** A shareable report of the list: one line per person with outcome and note. */
    fun shareableSummary(): String = buildString {
        append(title).append(": ").append(summaryLine()).append('\n')
        items.forEach { item ->
            val result = item.outcome?.label ?: when (item.status) {
                CallQueueItemStatus.SKIPPED -> "Skipped"
                CallQueueItemStatus.REMINDED -> "Call back"
                CallQueueItemStatus.CALLED -> "Called"
                CallQueueItemStatus.PENDING -> "Not called"
            }
            append("• ").append(item.displayName).append(": ").append(result)
            if (item.note.isNotBlank()) append(" – ").append(item.note.trim())
            append('\n')
        }
    }.trimEnd()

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

    /** A "no answer" goes back to the end of the list this many times at most. */
    const val MAX_ATTEMPTS = 2

    /**
     * Call list mode: the current person was dialled. Moves on to the next one and remembers this
     * call so its outcome can be recorded ([recordOutcome]).
     */
    fun markCalledAwaitingOutcome(state: CallQueueState, nowMillis: Long = System.currentTimeMillis()): CallQueueState? {
        if (!state.active || state.currentIndex !in state.items.indices) return null
        val updated = state.items.mapIndexed { idx, item ->
            if (idx == state.currentIndex) {
                item.copy(status = CallQueueItemStatus.CALLED, attempts = item.attempts + 1, calledAtMillis = nowMillis)
            } else {
                item
            }
        }
        val nextIdx = updated.indexOfFirst { it.status == CallQueueItemStatus.PENDING }
        return state.copy(
            items = updated,
            currentIndex = if (nextIdx >= 0) nextIdx else updated.size,
            awaitingOutcomeIndex = state.currentIndex,
        )
    }

    /** "How did it go?": Done, Call back, or No answer (back to the end of the list, up to [MAX_ATTEMPTS] tries). */
    fun recordOutcome(state: CallQueueState, outcome: QueueOutcome, note: String = ""): CallQueueState {
        val idx = state.awaitingOutcomeIndex ?: return state
        val item = state.items.getOrNull(idx) ?: return state.copy(awaitingOutcomeIndex = null)
        val recorded = item.copy(outcome = outcome, note = note.trim().ifEmpty { item.note })
        val items = if (outcome == QueueOutcome.NO_ANSWER && item.attempts < MAX_ATTEMPTS) {
            // Try again at the end of the list.
            state.items.filterIndexed { i, _ -> i != idx } + recorded.copy(status = CallQueueItemStatus.PENDING)
        } else {
            state.items.mapIndexed { i, it -> if (i == idx) recorded else it }
        }
        val nextIdx = items.indexOfFirst { it.status == CallQueueItemStatus.PENDING }
        return state.copy(
            items = items,
            currentIndex = if (nextIdx >= 0) nextIdx else items.size,
            awaitingOutcomeIndex = null,
        )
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
