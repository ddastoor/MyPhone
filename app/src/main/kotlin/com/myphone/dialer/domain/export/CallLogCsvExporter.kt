package com.myphone.dialer.domain.export

import com.myphone.dialer.domain.calllog.CallDirectionType
import com.myphone.dialer.domain.calllog.CallLogEntry
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.ceil

enum class CsvDateRangeFilter(val label: String) {
    ALL("All"),
    LAST_7_DAYS("Last 7d"),
    LAST_30_DAYS("Last 30d"),
}

data class CallLogExportFilter(
    val dateRange: CsvDateRangeFilter = CsvDateRangeFilter.ALL,
    val direction: CallDirectionType? = null,
    val query: String = "",
    val simSlot: String? = null,
)

/**
 * Pure RFC-4180 UTF-8 CSV exporter for call logs and client billing / expense reporting.
 */
object CallLogCsvExporter {

    const val CSV_HEADER =
        "Date,Time,Name,Number,Direction,DurationSeconds,BillableMinutes,SimSlot,SpamVerdict,CallNote"

    private val DATE_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.US)
    private val TIME_FORMATTER = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.US)

    fun billableMinutesFor(type: CallDirectionType, durationSeconds: Long): Int {
        val isConnected = type == CallDirectionType.INCOMING || type == CallDirectionType.OUTGOING
        if (!isConnected || durationSeconds <= 0L) return 0
        return ceil(durationSeconds / 60.0).toInt()
    }

    fun filterEntries(
        entries: List<CallLogEntry>,
        filter: CallLogExportFilter,
        nowMillis: Long = System.currentTimeMillis(),
    ): List<CallLogEntry> {
        val minTimestampMillis = when (filter.dateRange) {
            CsvDateRangeFilter.ALL -> Long.MIN_VALUE
            CsvDateRangeFilter.LAST_7_DAYS -> nowMillis - 7L * 24L * 60L * 60L * 1000L
            CsvDateRangeFilter.LAST_30_DAYS -> nowMillis - 30L * 24L * 60L * 60L * 1000L
        }
        val cleanQuery = filter.query.trim()
        val cleanSim = filter.simSlot?.trim()?.takeIf { it.isNotEmpty() }

        return entries.filter { entry ->
            if (entry.timestampMillis < minTimestampMillis) return@filter false
            if (filter.direction != null && entry.typeForStats != filter.direction) return@filter false
            if (cleanSim != null && !entry.simLabel.orEmpty().equals(cleanSim, ignoreCase = true)) {
                return@filter false
            }
            if (cleanQuery.isNotEmpty()) {
                val matchesName = entry.cachedName.orEmpty().contains(cleanQuery, ignoreCase = true)
                val matchesNumber = entry.number.contains(cleanQuery, ignoreCase = true)
                val matchesNote = entry.note.orEmpty().contains(cleanQuery, ignoreCase = true)
                if (!matchesName && !matchesNumber && !matchesNote) return@filter false
            }
            true
        }.sortedByDescending { it.timestampMillis }
    }

    fun exportCsv(
        entries: List<CallLogEntry>,
        filter: CallLogExportFilter = CallLogExportFilter(),
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): String {
        val filtered = filterEntries(entries, filter, nowMillis)
        return buildString {
            append(CSV_HEADER)
            for (entry in filtered) {
                append('\n')
                val zoned = Instant.ofEpochMilli(entry.timestampMillis).atZone(zoneId)
                val date = zoned.format(DATE_FORMATTER)
                val time = zoned.format(TIME_FORMATTER)
                val name = entry.cachedName.orEmpty()
                val number = entry.number
                // A call answered before the number was blocked is still billable time.
                val direction = entry.typeForStats.name
                val duration = entry.durationSeconds.coerceAtLeast(0L).toString()
                val billable = billableMinutesFor(entry.typeForStats, entry.durationSeconds).toString()
                val simSlot = entry.simLabel.orEmpty()
                val spamVerdict = entry.spamVerdict.name
                val callNote = entry.note.orEmpty()

                val fields = listOf(
                    date,
                    time,
                    name,
                    number,
                    direction,
                    duration,
                    billable,
                    simSlot,
                    spamVerdict,
                    callNote,
                )
                append(fields.joinToString(",") { escapeCsvField(it) })
            }
        }
    }

    fun escapeCsvField(value: String): String {
        val safe = neutralizeSpreadsheetFormula(value)
        val needsQuoting = safe.any { it == ',' || it == '"' || it == '\n' || it == '\r' }
        if (!needsQuoting) return safe
        return "\"${safe.replace("\"", "\"\"")}\""
    }

    /**
     * Excel/Sheets evaluate cells starting with = + - @ (and tab/CR) as formulas and turn "+9198..."
     * into 9.19877E+11. Prefixing a single quote keeps such cells as literal text (OWASP CSV injection).
     */
    fun neutralizeSpreadsheetFormula(value: String): String =
        if (value.isNotEmpty() && value[0] in FORMULA_TRIGGER_CHARS) "'$value" else value

    private val FORMULA_TRIGGER_CHARS = charArrayOf('=', '+', '-', '@', '\t', '\r')
}
