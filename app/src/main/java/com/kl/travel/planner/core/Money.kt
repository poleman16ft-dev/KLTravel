package com.kl.travel.planner.core

import java.text.NumberFormat
import java.util.Currency
import java.util.Locale

/**
 * 5.11.0 (King Louie: "When putting in the cost of something have an option to select currency. Also have a default
 * currency for when showing cost. For example I have a rickshaw ride that is 25000 yen but I want to see it auto
 * converted to USD when I look at the trip" -- "If I have to pay at the time of the event show today's rate. If I
 * already paid show at the time"). Currency codes, symbols and formatting, shared by KL Planner and KL Travel.
 */
object Money {
    /** Offered first in pickers (the trip currencies KL Travel is used with most), then any 3-letter code works. */
    val COMMON = listOf("USD", "JPY", "PHP", "TWD", "EUR", "GBP", "CAD", "MXN", "KRW", "CNY", "HKD", "THB", "AUD", "SGD")

    private val SYMBOLS = linkedMapOf(
        "US$" to "USD", "C$" to "CAD", "A$" to "AUD", "S$" to "SGD", "HK$" to "HKD", "NT$" to "TWD", "MX$" to "MXN",
        "¥" to "JPY", "円" to "JPY", "₱" to "PHP", "€" to "EUR", "£" to "GBP", "₩" to "KRW", "฿" to "THB", "$" to "USD",
    )
    private val WORDS = mapOf("YEN" to "JPY", "PESO" to "PHP", "PESOS" to "PHP", "DOLLAR" to "USD", "DOLLARS" to "USD", "EURO" to "EUR", "EUROS" to "EUR", "WON" to "KRW", "BAHT" to "THB")

    fun isCode(c: String) = c.length == 3 && c.all { it in 'A'..'Z' } && runCatching { Currency.getInstance(c) }.isSuccess

    /** "jpy", "¥", "yen" -> "JPY"; blank stays blank; anything unknown is kept (upper-cased) so problems() can say so. */
    fun code(raw: String?): String {
        val s = raw?.trim().orEmpty()
        if (s.isEmpty()) return ""
        val up = s.uppercase(Locale.US)
        if (isCode(up)) return up
        SYMBOLS[s]?.let { return it }
        WORDS[up]?.let { return it }
        return up
    }

    /** The currency a cost cell or an email's price mentions ("20,000 JPY", "¥25000", "PHP 3,400"), or "". */
    fun detect(text: String?): String {
        val t = text.orEmpty()
        Regex("""\b([A-Z]{3})\b""").findAll(t.uppercase(Locale.US)).map { it.groupValues[1] }.firstOrNull { isCode(it) && it != "THE" }?.let { return it }
        SYMBOLS.keys.sortedByDescending { it.length }.firstOrNull { it in t }?.let { return SYMBOLS.getValue(it) }
        Regex("""(?i)\b(yen|pesos?|euros?|won|baht)\b""").find(t)?.let { return WORDS.getValue(it.value.uppercase(Locale.US)) }
        return ""
    }

    fun problems(currency: String, paid: String): List<String> = buildList {
        if (currency.isNotBlank() && !isCode(currency)) add("Currency \"$currency\" isn't a currency code (like USD, JPY, PHP)")
        if (paid.isNotBlank() && !Regex("""^\d{4}-\d{2}-\d{2}$""").matches(paid)) add("Paid date not recognized: \"$paid\"")
    }

    /** "¥25,000", "$166.12", "₱3,400.00" -- the currency's own symbol and decimals. */
    fun format(amount: Double, currencyCode: String): String {
        val code = currencyCode.ifBlank { "USD" }
        return runCatching {
            val cur = Currency.getInstance(code)
            val f = NumberFormat.getCurrencyInstance(Locale.US).apply { currency = cur; maximumFractionDigits = cur.defaultFractionDigits; minimumFractionDigits = cur.defaultFractionDigits }
            var s = f.format(amount)
            // Locale.US writes most foreign currencies as their code ("JPY25,000"); use the everyday symbol instead.
            NICE[code]?.let { sym -> s = s.replace(code, sym).replace(cur.getSymbol(Locale.US), sym) }
            if (s.startsWith(code)) s = s.removePrefix(code) + " " + code
            s
        }.getOrElse { String.format(Locale.US, "%,.2f %s", amount, code) }
    }
    private val NICE = mapOf("JPY" to "¥", "PHP" to "₱", "EUR" to "€", "GBP" to "£", "KRW" to "₩", "THB" to "฿", "CNY" to "CN¥",
        "TWD" to "NT$", "CAD" to "CA$", "AUD" to "A$", "MXN" to "MX$", "HKD" to "HK$", "SGD" to "S$", "USD" to "$")

    /** A Sheets number format for a cost in [code]: "\"¥\"#,##0" for yen, "\"₱\"#,##0.00" for pesos. */
    fun sheetPattern(code: String): String {
        val sym = NICE[code] ?: "$code "
        val decimals = runCatching { Currency.getInstance(code).defaultFractionDigits }.getOrDefault(2)
        return "\"$sym\"#,##0" + if (decimals > 0) "." + "0".repeat(decimals) else ""
    }

    private const val AMOUNT = """((?:US\$|C\$|A\$|S\$|HK\$|NT\$|MX\$|[¥円₱€£₩฿$]|(?:USD|JPY|PHP|TWD|EUR|GBP|CAD|MXN|KRW|CNY|HKD|THB|AUD|SGD)\s)\s?[\d,]+(?:\.\d{1,2})?|[\d,]+(?:\.\d{1,2})?\s?(?:[A-Z]{3}\b|円|yen\b|pesos?\b))"""
    private val TOTAL_LABELLED = listOf(
        Regex("""(?i)(?:grand total|total amount|total price|total due|amount due|amount paid|total paid|total charged|total|合計(?:金額)?|お支払(?:い)?金額|料金合計)\s*(?:\([^)]*\))?\s*[:：]?\s*$AMOUNT"""),
        Regex("""(?i)$AMOUNT\s*(?:in\s+)?total\b"""),
    )

    /**
     * 5.11.2 (King Louie: "Didn't pick up cost when auto making the activity" -- a ResReserve dinner whose email
     * gives "¥16,280/pp (¥32,560 total) + ¥300 seating charge + 10% service"): the booking's total from an email.
     * Prefers an amount labelled total / grand total / amount due / 合計; else the only amount with a currency.
     * Returns (amount as a plain number, currency code), or null when there's no clear total.
     */
    fun findTotal(text: String): Pair<String, String>? {
        val hit = TOTAL_LABELLED.firstNotNullOfOrNull { it.find(text)?.groupValues?.get(1) }
            ?: Regex(AMOUNT).findAll(text).map { it.groupValues[1].trim() }.filter { detect(it).isNotEmpty() }.distinct().toList().singleOrNull()
            ?: return null
        val num = hit.replace(Regex("""[^\d.]"""), "").trimEnd('.')
        val cur = detect(hit)
        if (num.isEmpty() || cur.isEmpty() || (num.toDoubleOrNull() ?: 0.0) <= 0.0) return null
        return num.removeSuffix(".00") to cur
    }

    /**
     * What a cost shows: "¥25,000 (≈ $166.12)" when it's in another currency and a rate is known, else just the cost
     * in its own currency. [currency] blank = [show] (the "Show costs in" currency).
     */
    fun display(amount: Double, currency: String, show: String, rate: Double?): String {
        val c = currency.ifBlank { show }
        if (c == show || rate == null) return format(amount, c)
        return "${format(amount, c)} (≈ ${format(amount * rate, show)})"
    }
}
