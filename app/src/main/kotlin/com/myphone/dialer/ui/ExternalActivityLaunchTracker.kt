package com.myphone.dialer.ui

/**
 * Remembers that MyPhone itself just opened another screen for a result (file picker, camera,
 * device-credential prompt, system settings), so the privacy re-lock that runs when MainActivity
 * stops does not throw away the in-progress flow (e.g. a Vault restore waiting for its file).
 * If the user stays away longer than [MAX_AWAY_MILLIS], protected hubs re-lock on return anyway.
 */
object ExternalActivityLaunchTracker {

    const val MAX_AWAY_MILLIS: Long = 5L * 60L * 1000L

    @Volatile
    private var launchedAtMillis: Long = 0L

    fun markLaunched(nowMillis: Long = System.currentTimeMillis()) {
        launchedAtMillis = nowMillis
    }

    fun isLaunchInFlight(): Boolean = launchedAtMillis > 0L

    /** Forgets a launch that never happened (the target activity was not found). */
    fun clear() {
        launchedAtMillis = 0L
    }

    /** Clears the in-flight mark when MyPhone is resumed; true when protected hubs must re-lock now. */
    fun consumeOnReturn(nowMillis: Long = System.currentTimeMillis()): Boolean {
        val at = launchedAtMillis
        launchedAtMillis = 0L
        return at > 0L && nowMillis - at > MAX_AWAY_MILLIS
    }
}
