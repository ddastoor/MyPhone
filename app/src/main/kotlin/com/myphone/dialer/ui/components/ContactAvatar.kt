package com.myphone.dialer.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.myphone.dialer.ui.theme.AvatarPalette
import com.myphone.dialer.ui.theme.AvatarPaletteDark
import com.myphone.dialer.ui.theme.InCallStatusAccent
import com.myphone.dialer.ui.theme.callBlockedColor
import com.myphone.dialer.ui.theme.isAppDarkSurface
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ContactAvatar(
    displayName: String?,
    number: String,
    isBlocked: Boolean = false,
    size: Dp = 44.dp,
    modifier: Modifier = Modifier,
    showHaloRing: Boolean = false,
) {
    if (isBlocked) {
        Box(
            modifier = modifier
                .size(size)
                .clip(CircleShape)
                // Neutral disc: the red "Spam" pill and amber name already say it; three alarm colours
                // on one row was noise.
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                .border(0.75.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Block,
                contentDescription = "Blocked",
                tint = callBlockedColor(),
                modifier = Modifier.size(size * 0.5f),
            )
        }
        return
    }

    val key = displayName?.takeIf { it.isNotBlank() } ?: number
    // The call screen (halo avatar) is always white, whatever the app theme.
    val palette = if (isAppDarkSurface() && !showHaloRing) AvatarPaletteDark else AvatarPalette
    val paletteIndex = Math.floorMod(key.hashCode(), palette.size)
    val (bg, fg) = palette[paletteIndex]
    val initial = displayName?.trim()?.firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()

    val avatarContent: @Composable (Modifier) -> Unit = { circleModifier ->
        Box(
            modifier = circleModifier
                .size(size)
                .clip(CircleShape)
                .background(bg)
                .border(0.75.dp, fg.copy(alpha = 0.12f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (initial != null) {
                Text(
                    text = initial.toString(),
                    color = fg,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = (size.value * 0.41f).sp,
                        letterSpacing = (-0.2).sp,
                    ),
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.Person,
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(size * 0.52f),
                )
            }
        }
    }

    if (showHaloRing) {
        Box(
            modifier = modifier
                .size(size + 18.dp)
                .clip(CircleShape)
                .background(InCallStatusAccent.copy(alpha = 0.05f))
                .border(1.dp, InCallStatusAccent.copy(alpha = 0.14f), CircleShape)
                .padding(5.dp),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(size + 8.dp)
                    .clip(CircleShape)
                    .background(InCallStatusAccent.copy(alpha = 0.06f))
                    .padding(4.dp),
                contentAlignment = Alignment.Center,
            ) {
                avatarContent(Modifier)
            }
        }
    } else {
        avatarContent(modifier)
    }
}

object PhoneDisplayFormatter {

    /** The user's home (SIM) country, set at app start; national numbers are formatted for it. */
    @Volatile
    var homeCountryIso: String = "US"

    private val NANP_COUNTRIES = setOf("US", "CA")

    /** Formatting runs for every visible row on every scroll: remember recent results. */
    private const val FORMAT_CACHE_SIZE = 512
    private val formatCache = object : LinkedHashMap<String, String>(FORMAT_CACHE_SIZE, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean =
            size > FORMAT_CACHE_SIZE
    }

    fun formatNumberForDisplay(raw: String, countryIso: String = homeCountryIso): String {
        val country = countryIso.trim().uppercase(Locale.ROOT).ifEmpty { homeCountryIso }
        val key = "$country|$raw"
        synchronized(formatCache) { formatCache[key] }?.let { return it }
        val formatted = formatUncached(raw, country)
        synchronized(formatCache) { formatCache[key] = formatted }
        return formatted
    }

    private fun formatUncached(raw: String, country: String): String {
        val trimmed = raw.trim()
        val digits = trimmed.filter { it in '0'..'9' }
        return when {
            trimmed.startsWith("+1") && digits.length == 11 -> {
                val n = digits.substring(1)
                "+1 (${n.substring(0, 3)}) ${n.substring(3, 6)}-${n.substring(6)}"
            }
            // A bare 10-digit number is only North American when the user is: an Indian mobile
            // "9876543210" must not be shown as "(987) 654-3210".
            country in NANP_COUNTRIES &&
                !trimmed.startsWith("+") && digits.length == 10 && trimmed.all { it.isDigit() || it in " ()-" } -> {
                "(${digits.substring(0, 3)}) ${digits.substring(3, 6)}-${digits.substring(6)}"
            }
            country !in NANP_COUNTRIES && !trimmed.startsWith("+") &&
                digits.length >= 6 && trimmed.all { it.isDigit() || it in " ()-" } ->
                runCatching { android.telephony.PhoneNumberUtils.formatNumber(trimmed, country) }
                    .getOrNull() ?: trimmed
            // International numbers in their country's grouping: "+91 98200 11223", "+44 20 7946 0958".
            trimmed.startsWith("+") && digits.length in 8..15 && trimmed.drop(1).all { it.isDigit() || it in " ()-" } ->
                runCatching { android.telephony.PhoneNumberUtils.formatNumber(trimmed, country) }
                    .getOrNull()
                    ?.takeIf { formatted -> formatted.filter { it in '0'..'9' } == digits }
                    ?: trimmed
            else -> trimmed
        }
    }

    /**
     * Recents row timestamp: relative for the last hour, time today, then "Yesterday", weekday within
     * a week, otherwise the date (older calls previously showed only a time, with no date at all).
     */
    fun formatRelativeTimestamp(
        timestampMillis: Long,
        is24Hour: Boolean = false,
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: java.time.ZoneId = java.time.ZoneId.systemDefault(),
    ): String {
        val diff = nowMillis - timestampMillis
        if (diff in 0 until 60_000L) return "Just now"
        if (diff in 60_000L until 3_600_000L) return "${diff / 60_000L}m ago"
        val locale = Locale.getDefault()
        val callDate = java.time.Instant.ofEpochMilli(timestampMillis).atZone(zoneId)
        val today = java.time.Instant.ofEpochMilli(nowMillis).atZone(zoneId).toLocalDate()
        val days = java.time.temporal.ChronoUnit.DAYS.between(callDate.toLocalDate(), today)
        val pattern = when {
            days <= 0L -> if (is24Hour) "HH:mm" else "h:mm a"
            days == 1L -> return "Yesterday"
            days < 7L -> "EEE"
            callDate.year == today.year -> "MMM d"
            else -> "MMM d, yyyy"
        }
        return java.time.format.DateTimeFormatter.ofPattern(pattern, locale).format(callDate)
    }

    fun formatDateTime(timestampMillis: Long): String =
        SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()).format(Date(timestampMillis))

    fun formatDuration(seconds: Long): String {
        if (seconds <= 0L) return "0s"
        val hrs = seconds / 3600L
        val mins = (seconds % 3600L) / 60L
        val secs = seconds % 60L
        return when {
            hrs > 0L -> String.format(Locale.US, "%d:%02d:%02d", hrs, mins, secs)
            mins > 0L -> String.format(Locale.US, "%d:%02d", mins, secs)
            else -> "${secs}s"
        }
    }
}
