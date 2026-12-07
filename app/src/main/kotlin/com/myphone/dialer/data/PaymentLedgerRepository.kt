package com.myphone.dialer.data

import android.content.ContentValues
import com.myphone.dialer.data.db.AppDatabaseHelper
import com.myphone.dialer.domain.blocking.PhoneNumberNormalizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class PaymentLedgerEntry(
    val id: Long,
    val phoneKey: String,
    val displayName: String,
    val rawNumber: String,
    val amountText: String,
    val amountValue: Double,
    val currencySymbol: String = "₹",
    val note: String = "",
    val upiAppLabel: String = "",
    val paidAtMillis: Long,
) {
    fun formattedAmount(): String {
        val clean = amountText.trim()
        return if (clean.isNotEmpty()) "$currencySymbol$clean" else String.format(Locale.US, "%s%.2f", currencySymbol, amountValue)
    }
}

class PaymentLedgerRepository(
    private val dbHelper: AppDatabaseHelper,
) {
    private val _payments = MutableStateFlow<List<PaymentLedgerEntry>>(emptyList())
    val paymentsFlow: StateFlow<List<PaymentLedgerEntry>> = _payments.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        _payments.value = readAll()
    }

    fun readAll(): List<PaymentLedgerEntry> {
        val db = dbHelper.readableDatabase
        val out = mutableListOf<PaymentLedgerEntry>()
        db.rawQuery(
            """
            SELECT id, phone_key, display_name, raw_number, amount_text, amount_value,
                   currency_symbol, note, upi_app_label, paid_at_millis
            FROM ${AppDatabaseHelper.TABLE_PAYMENT_LEDGER}
            ORDER BY paid_at_millis DESC, id DESC
            """.trimIndent(),
            null,
        ).use { cursor ->
            while (cursor.moveToNext()) {
                out += PaymentLedgerEntry(
                    id = cursor.getLong(0),
                    phoneKey = cursor.getString(1),
                    displayName = cursor.getString(2),
                    rawNumber = cursor.getString(3),
                    amountText = cursor.getString(4),
                    amountValue = cursor.getDouble(5),
                    currencySymbol = cursor.getString(6).ifBlank { "₹" },
                    note = cursor.getString(7),
                    upiAppLabel = cursor.getString(8),
                    paidAtMillis = cursor.getLong(9),
                )
            }
        }
        return out
    }

    fun addPayment(
        rawNumber: String,
        displayName: String,
        amountRaw: String,
        note: String = "",
        upiAppLabel: String = "",
        currencySymbol: String = "₹",
        defaultCountryIso: String = "IN",
        paidAtMillis: Long = System.currentTimeMillis(),
    ): PaymentLedgerEntry? {
        val parsed = parseAmount(amountRaw) ?: return null
        val (cleanText, numericValue) = parsed
        val phoneKey = PhoneNumberNormalizer.normalizeLookupKey(rawNumber, defaultCountryIso)
            .ifBlank { rawNumber.trim() }
        if (phoneKey.isBlank()) return null

        val cv = ContentValues().apply {
            put("phone_key", phoneKey)
            put("display_name", displayName.trim())
            put("raw_number", rawNumber.trim())
            put("amount_text", cleanText)
            put("amount_value", numericValue)
            put("currency_symbol", currencySymbol.ifBlank { "₹" })
            put("note", note.trim())
            put("upi_app_label", upiAppLabel.trim())
            put("paid_at_millis", paidAtMillis)
        }
        val id = dbHelper.writableDatabase.insert(AppDatabaseHelper.TABLE_PAYMENT_LEDGER, null, cv)
        if (id <= 0L) return null
        refresh()
        return _payments.value.firstOrNull { it.id == id }
    }

    fun deletePayment(id: Long) {
        dbHelper.writableDatabase.delete(AppDatabaseHelper.TABLE_PAYMENT_LEDGER, "id = ?", arrayOf(id.toString()))
        refresh()
    }

    fun clearAll() {
        dbHelper.writableDatabase.delete(AppDatabaseHelper.TABLE_PAYMENT_LEDGER, null, null)
        refresh()
    }

    fun restorePayments(
        entries: List<PaymentLedgerEntry>,
        replaceExisting: Boolean = false,
        defaultCountryIso: String = "IN",
    ): Int {
        val db = dbHelper.writableDatabase
        var inserted = 0
        db.beginTransaction()
        try {
            if (replaceExisting) {
                db.delete(AppDatabaseHelper.TABLE_PAYMENT_LEDGER, null, null)
            }
            val existingKeys = if (replaceExisting) {
                mutableSetOf()
            } else {
                readAll().mapTo(mutableSetOf()) { rec ->
                    "${rec.phoneKey}|${rec.amountText}|${rec.currencySymbol}|${rec.paidAtMillis}|${rec.note.trim()}"
                }
            }
            for (entry in entries) {
                val parsed = parseAmount(entry.amountText) ?: continue
                val (cleanText, numericValue) = parsed
                val rawNum = entry.rawNumber.trim().ifBlank { entry.phoneKey.trim() }
                val phoneKey = entry.phoneKey.trim().ifBlank {
                    PhoneNumberNormalizer.normalizeLookupKey(rawNum, defaultCountryIso).ifBlank { rawNum }
                }
                if (phoneKey.isBlank()) continue
                val currency = entry.currencySymbol.ifBlank { "₹" }
                val cleanNote = entry.note.trim()
                val dedupKey = "$phoneKey|$cleanText|$currency|${entry.paidAtMillis}|$cleanNote"
                if (!existingKeys.add(dedupKey)) continue
                val cv = ContentValues().apply {
                    put("phone_key", phoneKey)
                    put("display_name", entry.displayName.trim())
                    put("raw_number", rawNum)
                    put("amount_text", cleanText)
                    put("amount_value", numericValue)
                    put("currency_symbol", currency)
                    put("note", cleanNote)
                    put("upi_app_label", entry.upiAppLabel.trim())
                    put("paid_at_millis", entry.paidAtMillis)
                }
                val id = db.insert(AppDatabaseHelper.TABLE_PAYMENT_LEDGER, null, cv)
                if (id > 0L) inserted++
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        refresh()
        return inserted
    }

    fun paymentsForNumber(rawNumber: String, defaultCountryIso: String = "IN"): List<PaymentLedgerEntry> {
        if (rawNumber.isBlank()) return emptyList()
        return _payments.value.filter { entry ->
            PhoneNumberNormalizer.numbersMatch(entry.phoneKey, rawNumber, defaultCountryIso) ||
                PhoneNumberNormalizer.numbersMatch(entry.rawNumber, rawNumber, defaultCountryIso)
        }
    }

    companion object {
        fun parseAmount(raw: String): Pair<String, Double>? {
            val cleaned = raw.trim()
                .replace("₹", "")
                .replace("$", "")
                .replace(",", "")
                .replace(" ", "")
            val value = cleaned.toDoubleOrNull() ?: return null
            if (!value.isFinite() || value <= 0.0) return null
            val formatted = if (value % 1.0 == 0.0) {
                value.toLong().toString()
            } else {
                String.format(Locale.US, "%.2f", value)
            }
            return formatted to value
        }

        fun formatTotal(entries: List<PaymentLedgerEntry>, currencySymbol: String = "₹"): String {
            val sum = entries.sumOf { it.amountValue }
            return if (sum % 1.0 == 0.0) {
                "$currencySymbol${sum.toLong()}"
            } else {
                String.format(Locale.US, "%s%.2f", currencySymbol, sum)
            }
        }

        fun exportToCsv(entries: List<PaymentLedgerEntry>): String {
            val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
            val sb = StringBuilder()
            sb.appendLine("Date,Payee,Phone,Currency,Amount,UPI App,Note")
            entries.forEach { e ->
                sb.append(csvEscape(sdf.format(Date(e.paidAtMillis)))).append(',')
                sb.append(csvEscape(e.displayName)).append(',')
                sb.append(csvEscape(e.rawNumber.ifBlank { e.phoneKey })).append(',')
                sb.append(csvEscape(e.currencySymbol)).append(',')
                sb.append(csvEscape(e.amountText)).append(',')
                sb.append(csvEscape(e.upiAppLabel)).append(',')
                sb.appendLine(csvEscape(e.note))
            }
            return sb.toString()
        }

        private fun csvEscape(value: String): String {
            val needsQuote = value.any { it == ',' || it == '"' || it == '\n' || it == '\r' }
            return if (needsQuote) "\"${value.replace("\"", "\"\"")}\"" else value
        }
    }
}
