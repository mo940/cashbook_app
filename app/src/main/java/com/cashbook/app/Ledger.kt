package com.cashbook.app

import android.content.Context
import android.provider.Telephony
import java.util.Calendar
import java.util.Locale

/**
 * Merges the SMS inbox with the user's edits, hidden rows and manual entries.
 * Used by the screen and by the SMS receiver (budget alerts).
 */
object Ledger {

    data class Scan(
        val txns: List<Txn>,
        val scanned: Int,
        val matched: Int,
        val unknown: Int,
    )

    fun load(context: Context): Scan {
        val store = Store(context)
        val overrides = store.labelOverrides()
        val merchants = store.merchantLabels()
        val hidden = store.hidden()
        val out = ArrayList<Txn>()
        val seen = HashSet<String>()
        var scanned = 0
        var matched = 0
        var unknown = 0

        // shortcut: last 5 months only; older SMS are not read at all
        val cutoff = Calendar.getInstance().apply { add(Calendar.MONTH, -5) }.timeInMillis
        context.contentResolver.query(
            Telephony.Sms.Inbox.CONTENT_URI,
            arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE),
            "${Telephony.Sms.DATE} >= ?",
            arrayOf(cutoff.toString()),
            Telephony.Sms.DATE + " DESC"
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                scanned++
                val address = cursor.getString(0) ?: ""
                val source = Parser.sourceOf(address)
                if (source != null) {
                    matched++
                    val body = cursor.getString(1) ?: ""
                    // shortcut: VF-Cash sends identical SMS multiple times; count each body once per source
                    if (!seen.add("$source|$body")) continue
                    val parsed = Parser.parse(cursor.getLong(2), body, source)
                    if (parsed != null) {
                        val key = smsKey(source, parsed.millis, body)
                        if (key !in hidden) {
                            val display = displayLabel(parsed.label, key, overrides, merchants)
                            out.add(parsed.copy(key = key, parsedLabel = parsed.label, label = display))
                        }
                    } else {
                        unknown++
                    }
                }
            }
        }

        val manualSource = context.getString(R.string.source_manual)
        for (item in store.manual()) {
            val key = manualKey(item.id)
            if (key in hidden) continue
            out.add(
                Txn(
                    millis = item.millis,
                    cents = item.cents,
                    spent = item.spent,
                    label = item.label,
                    source = manualSource,
                    raw = "",
                    key = key,
                    parsedLabel = "",
                    manual = true,
                )
            )
        }

        out.sortByDescending { it.millis }
        return Scan(out, scanned, matched, unknown)
    }

    fun displayLabel(
        parsed: String,
        key: String,
        overrides: Map<String, String>,
        merchants: Map<String, String>,
    ): String = if (isGeneric(parsed)) {
        overrides[key] ?: parsed
    } else {
        merchants[parsed.uppercase(Locale.ROOT)] ?: parsed
    }

    fun isGeneric(label: String): Boolean = label in GENERIC

    fun smsKey(source: String, millis: Long, body: String): String =
        "s|$source|$millis|${body.hashCode()}"

    fun manualKey(id: Long): String = "m|$id"

    fun monthKey(calendar: Calendar): String = String.format(
        Locale.US, "%04d-%02d", calendar.get(Calendar.YEAR), calendar.get(Calendar.MONTH) + 1
    )

    fun monthStart(calendar: Calendar): Long = (calendar.clone() as Calendar).apply {
        set(Calendar.DAY_OF_MONTH, 1)
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    fun monthEnd(calendar: Calendar): Long = (calendar.clone() as Calendar).apply {
        set(Calendar.DAY_OF_MONTH, 1)
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
        add(Calendar.MONTH, 1)
        add(Calendar.MILLISECOND, -1)
    }.timeInMillis

    fun money(cents: Long): String {
        val abs = if (cents < 0) -cents else cents
        return (if (cents < 0) "-" else "") + String.format(Locale.US, "%,d.%02d", abs / 100, abs % 100)
    }

    /**
     * One account's balance: the newest bank figure wins; otherwise the manual
     * base plus every movement of this account that arrived after it was set.
     * [txns] must be newest-first and already filtered to one source.
     */
    fun balanceFrom(txns: List<Txn>, override: Long, overrideAt: Long): Long? {
        val bank = txns.firstOrNull { it.balance != null }
        if (override <= 0L) return bank?.balance
        if (bank != null && bank.millis > overrideAt) return bank.balance
        return override + txns.filter { it.millis > overrideAt }
            .sumOf { if (it.spent) -it.cents else it.cents }
    }

    /** Whole months to save [remaining] at [perMonth] cents/month; -1 when no plan is set. */
    fun goalMonthsNeeded(remaining: Long, perMonth: Long): Long = when {
        perMonth <= 0L -> -1L
        remaining <= 0L -> 0L
        else -> (remaining + perMonth - 1) / perMonth
    }

    private val GENERIC = setOf("Transfer", "Withdrawal", "Purchase", "Payment", "Other", "ATM")
}