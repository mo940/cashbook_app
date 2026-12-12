package com.cashbook.app

import java.util.Locale

data class Txn(
    val millis: Long,
    val cents: Long,
    val spent: Boolean,
    val label: String,
    val source: String,
    val raw: String,
    val key: String = "",
    val parsedLabel: String = label,
    val manual: Boolean = false,
    val balance: Long? = null,
)

/**
 * Understands CIB and Vodafone Cash SMS. Bank wording changes over time, so a
 * message it does not understand is skipped and reported as "not recognised".
 */
object Parser {

    private val ARABIC_DIGITS = "٠١٢٣٤٥٦٧٨٩"

    private val AMOUNT_AFTER = Regex(
        "(?:EGP|LE|L\\.E|جنيه|جنية|ج\\.م|جم|بمبلغ)\\s*([0-9][0-9,]*(?:\\.[0-9]{1,2})?)",
        RegexOption.IGNORE_CASE
    )
    private val AMOUNT_BEFORE = Regex(
        "([0-9][0-9,]*(?:\\.[0-9]{1,2})?)\\s*(?:EGP|LE|L\\.E|جنيه|جنية|ج\\.م|جم)",
        RegexOption.IGNORE_CASE
    )

    private val INCOME_WORDS = listOf(
        "credit", "deposit", "refund", "received", "transfer from", "salary",
        "استلم", "استلام", "إيداع", "ايداع", "وارد", "إضافة", "اضافة", "راتب", "إلى حسابك",
        "الي حسابك", "في حسابك", "to your account", "into your account", "transferred from"
    )
    private val SPEND_WORDS = listOf(
        "purchase", "withdrawal", "debit", "payment", "paid", "transfer to",
        "sent", "spent", "cash advance", "charge", "transferred to", "recharge",
        "شراء", "سحب", "خصم مبلغ", "خصم المبلغ", "مدفوع", "تحويل", "مرسل", "دفعت"
    )

    // shortcut: merchant is the first "at X"/"عند X" up to "on"/"dated"/"في"/punct; change when a real sample shows other wording
    private val MERCHANT = Regex(
        "(?:at|عند)\\s+(.+?)(?=\\s+on\\s|\\s+dated\\s|\\s+في\\s|[.,،]|$)",
        RegexOption.IGNORE_CASE
    )

    // CIB sub-accounts whose messages must never be counted; extend this set if another account shows up
    private val HIDDEN_ACCOUNTS = setOf("1053")

    // account/card number within a short phrase after "account"/"card"/"حساب"/"بطاق"/"منته"; last 4 digits identify it
    private val ACCOUNT_REF = Regex(
        "(?:account|a/c|card|بطاق|حساب|كارت|منته)[^.\\n،]{0,15}?(\\d{3,16})(?!\\d)",
        RegexOption.IGNORE_CASE
    )

    // phrases that state the usable balance; "statement balance" is a bill, not the balance
    private val BALANCE = Regex(
        "(?:available balance|your balance|new balance|final balance|current[^0-9]{0,20}?balance|" +
            "الرصيد المتاح|الرصيد الحالي|رصيدك الحالي|رصيد حسابك)[^0-9]{0,14}?([0-9][0-9,]*(?:\\.[0-9]{1,2})?)",
        RegexOption.IGNORE_CASE
    )

    fun sourceOf(address: String): String? {
        val upper = address.uppercase(Locale.ROOT)
        // OTP senders never carry real transactions
        if (upper.contains("OTP")) return null
        return when {
            upper.contains("CIB") -> "CIB"
            upper.contains("VF-CASH") || upper.contains("VFCASH") -> "Vodafone Cash"
            else -> null
        }
    }

    fun parse(millis: Long, body: String, source: String): Txn? {
        val text = normalizeDigits(body)
        if (isOtp(text)) return null
        if (source == "CIB" && referencesHiddenAccount(text)) return null
        val cents = firstAmount(text) ?: return null
        // "credit card" must not read as the income word "credit"
        val lower = text.lowercase(Locale.ROOT).replace("credit card", "cc")
        val spent = when {
            INCOME_WORDS.any { lower.contains(it) } -> false
            SPEND_WORDS.any { lower.contains(it) } -> true
            else -> return null
        }
        return Txn(
            millis, cents, spent, labelOf(text), source, body,
            balance = BALANCE.find(text)?.groupValues?.get(1)?.let { toCents(it) },
        )
    }

    /** Parses a typed amount such as "1,250.5" into cents; null when invalid. */
    fun parseCents(input: String): Long? {
        val clean = normalizeDigits(input).trim().replace(",", "").replace("٫", ".")
        if (clean.isEmpty()) return null
        val negative = clean.startsWith('-')
        val s = if (negative) clean.drop(1) else clean
        val parts = s.split('.')
        if (parts.size > 2) return null
        val whole = if (parts[0].isEmpty()) 0L else parts[0].toLongOrNull() ?: return null
        val fracPart = if (parts.size > 1) parts[1] else ""
        if (fracPart.length > 2) return null
        val frac = if (fracPart.isEmpty()) 0L else fracPart.padEnd(2, '0').toLongOrNull() ?: return null
        val abs = whole * 100 + frac
        return if (negative) -abs else abs
    }

    private fun normalizeDigits(s: String): String {
        var out = s
        ARABIC_DIGITS.forEachIndexed { i, c -> out = out.replace(c, ('0' + i)) }
        return out
    }

    private fun isOtp(text: String): Boolean {
        // Messages carrying a one-time password / verification code — never real transactions
        val lower = text.lowercase(Locale.ROOT)
        if (Regex("otp\\s*:\\s*\\d").containsMatchIn(lower)) return true
        if (Regex("otp\\s+\\d{4,}").containsMatchIn(lower)) return true
        if (lower.contains("الرقم السري المتغير")) return true
        if (lower.contains("يرجى عدم مشاركة") || lower.contains("يرجي عدم مشاركة")) {
            // "please don't share" is a strong OTP signal when a code number is nearby
            if (Regex("\\d{4,}").containsMatchIn(text)) return true
        }
        return false
    }

    private fun referencesHiddenAccount(text: String): Boolean =
        ACCOUNT_REF.findAll(text).any { it.groupValues[1].takeLast(4) in HIDDEN_ACCOUNTS }

    /** First amount in reading order: the transaction amount normally comes before the balance. */
    private fun firstAmount(text: String): Long? {
        val lower = text.lowercase(Locale.ROOT)
        val match = (AMOUNT_AFTER.findAll(text) + AMOUNT_BEFORE.findAll(text))
            .filter { m ->
                val before = lower.substring(maxOf(0, m.range.first - 20), m.range.first)
                !before.contains("statement balance") && !before.contains("رصيد")
            }
            .minByOrNull { it.range.first } ?: return null
        return toCents(match.groupValues[1])
    }

    private fun toCents(number: String): Long? {
        val parts = number.replace(",", "").split('.')
        val whole = parts[0].toLongOrNull() ?: return null
        val frac = if (parts.size > 1) parts[1].padEnd(2, '0').take(2).toLongOrNull() ?: 0L else 0L
        return whole * 100 + frac
    }

    private fun labelOf(text: String): String {
        if (text.uppercase(Locale.ROOT).contains("ATM")) return "ATM"
        MERCHANT.find(text)?.let { return it.groupValues[1].trim().take(30) }
        val lower = text.lowercase(Locale.ROOT)
        return when {
            lower.contains("transfer") || lower.contains("تحويل") -> "Transfer"
            lower.contains("withdraw") || lower.contains("سحب") -> "Withdrawal"
            lower.contains("purchase") || lower.contains("شراء") -> "Purchase"
            lower.contains("payment") || lower.contains("paid") || lower.contains("مدفوع") -> "Payment"
            else -> "Other"
        }
    }
}