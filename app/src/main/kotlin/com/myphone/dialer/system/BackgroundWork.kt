package com.myphone.dialer.system

import androidx.annotation.VisibleForTesting
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

/**
 * Where database / call-log / contacts work started from the UI or Telecom callbacks runs: a
 * background thread in the app (the main thread must never wait for it), inline in tests so they can
 * assert on the result right after the action.
 */
object BackgroundWork {

    @VisibleForTesting
    @Volatile
    var runInline: Boolean = false

    val io: CoroutineDispatcher
        get() = if (runInline) Dispatchers.Unconfined else Dispatchers.IO

    /** CPU work (search, matching) off the main thread. */
    val cpu: CoroutineDispatcher
        get() = if (runInline) Dispatchers.Unconfined else Dispatchers.Default

    /**
     * A queue on the IO threads: jobs launched on it run one at a time, in the order they were
     * launched (inline in tests). Keep one instance per queue.
     */
    fun serialIo(): CoroutineDispatcher = if (runInline) Dispatchers.Unconfined else Dispatchers.IO.limitedParallelism(1)
}
