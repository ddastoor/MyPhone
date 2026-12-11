package com.myphone.dialer.system

import android.util.Log
import com.myphone.dialer.BuildConfig
import kotlinx.coroutines.CancellationException

/**
 * On-device record of failures that MyPhone deliberately survives (provider queries, intents,
 * system services). Nothing leaves the phone: entries live only in memory, hold no exception
 * messages (they can contain numbers or names), only the exception type and MyPhone's own
 * code location, and are shown in the GitHub issue reporter only when the user includes diagnostics.
 */
object AppLog {

    data class Entry(
        val atMillis: Long,
        val exceptionType: String,
        val location: String,
    )

    private const val MAX_ENTRIES = 100
    private const val TAG = "MyPhone"
    private val entries = ArrayDeque<Entry>(MAX_ENTRIES)

    fun record(throwable: Throwable, nowMillis: Long = System.currentTimeMillis()) {
        val entry = Entry(
            atMillis = nowMillis,
            exceptionType = throwable.javaClass.name,
            location = appFrameOf(throwable),
        )
        synchronized(entries) {
            if (entries.size == MAX_ENTRIES) entries.removeFirst()
            entries.addLast(entry)
        }
        if (BuildConfig.DEBUG) {
            Log.w(TAG, "Handled failure ${entry.exceptionType} at ${entry.location}", throwable)
        }
    }

    fun snapshot(): List<Entry> = synchronized(entries) { entries.toList() }

    fun clear() = synchronized(entries) { entries.clear() }

    /** "Type at File.kt:line", most recent first, de-duplicated: safe to paste into a public issue. */
    fun recentForReport(limit: Int = 10): List<String> =
        snapshot().asReversed()
            .map { "${it.exceptionType.substringAfterLast('.')} at ${it.location}" }
            .distinct()
            .take(limit)

    private fun appFrameOf(throwable: Throwable): String {
        val frame = throwable.stackTrace.firstOrNull { it.className.startsWith("com.myphone.dialer") }
            ?: throwable.stackTrace.firstOrNull()
            ?: return "unknown"
        return "${frame.fileName ?: frame.className.substringAfterLast('.')}:${frame.lineNumber}"
    }
}

/**
 * Drop-in replacement for [runCatching] that records the failure in [AppLog] and never swallows
 * coroutine cancellation (stdlib runCatching catches CancellationException, which breaks
 * structured concurrency when used inside suspend code).
 */
@Suppress("TooGenericExceptionCaught")
inline fun <R> runCatchingLogged(block: () -> R): Result<R> =
    try {
        Result.success(block())
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (failure: Throwable) {
        AppLog.record(failure)
        Result.failure(failure)
    }

/** Receiver variant of [runCatchingLogged], mirroring `T.runCatching {}`. */
@Suppress("TooGenericExceptionCaught")
inline fun <T, R> T.runCatchingLogged(block: T.() -> R): Result<R> =
    try {
        Result.success(block())
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (failure: Throwable) {
        AppLog.record(failure)
        Result.failure(failure)
    }
