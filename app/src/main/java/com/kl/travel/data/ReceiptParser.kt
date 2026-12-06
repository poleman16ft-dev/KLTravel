package com.kl.travel.data

import java.time.LocalDate

data class ParsedReceipt(val merchant: String, val date: LocalDate?, val total: Double?, val currency: String, val category: String)

/** Pulls merchant, date, total, currency and a category guess out of receipt text read by OCR. Everything is editable in the app afterwards. */
object ReceiptParser {
    fun parse(text: String): ParsedReceipt {
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val currency = detectCurrency(text)
        return ParsedReceipt(
            merchant = merchant(lines),
            date = date(text, currency),
            total = total(lines),
            currency = currency,
            category = category(text),
        )
    }

    // ---------------------------------------------------------------- amounts

    /** "1,250.00", "1.250,50", "3,480", "12.5" -> number. A separator followed by exactly 3 digits is a thousands separator. */
    fun toAmount(token: String): Double? {
        val s = token.trim().trimEnd('.', ',')
        if (s.isEmpty()) return null
        val dec = maxOf(s.lastIndexOf('.'), s.lastIndexOf(','))
        if (dec < 0) return s.toDoubleOrNull()
        val after = s.length - dec - 1
        val cleaned = if (after in 1..2) s.substring(0, dec).replace(Regex("[.,]"), "") + "." + s.substring(dec + 1)
        else s.replace(Regex("[.,]"), "")
        return cleaned.toDoubleOrNull()
    }

    private val NUMBER = Regex("""\d[\d.,]*""")

    /** Amounts on a line, ignoring things glued to letters (like B12). */
    private fun amountsIn(line: String): List<Pair<String, Double>> =
        NUMBER.findAll(line).mapNotNull { m ->
            val before = line.getOrNull(m.range.first - 1)
            if (before != null && before.isLetter()) return@mapNotNull null
            toAmount(m.value)?.let { m.value.trimEnd('.', ',') to it }
        }.toList()

    private fun hasTwoDecimals(token: String) = Regex("""[.,]\d{2}$""").containsMatchIn(token)

    private val STRONG = listOf("grand total", "total due", "amount due", "balance due", "total amount", "amount payable", "net total", "total payable", "total to pay")
    private val WEAK = listOf("total", "amount", "balance", "合計", "合计", "總計", "总计")
    private val NOT_TOTAL = listOf("subtotal", "sub total", "sub-total", "change", "cash", "tender", "tip", "discount", "total items", "total qty", "item", "gratuity")
    // A line naming the card that was charged, or a masked card number, mentions "amount"/"total"/"balance"
    // often enough (e.g. "Amount charged to card ending 1234") that it can otherwise look like the strongest
    // match on the receipt -- with its last 4 digits then mistaken for the total. Never a source of the total.
    private val CARD_LINE = listOf(
        "visa", "mastercard", "amex", "american express", "discover", "jcb", "unionpay",
        "card no", "card num", "card #", "card ending", "acct ending", "account ending", "ending in", "last 4", "last four", "xxxx", "****",
    )

    private fun pick(list: List<Pair<String, Double>>): Double? {
        if (list.isEmpty()) return null
        val decimals = list.filter { hasTwoDecimals(it.first) }
        return (decimals.ifEmpty { list }).maxOf { it.second }
    }

    private fun looksLikeCardLine(line: String) = CARD_LINE.any { line.lowercase().contains(it) }

    /**
     * 5.13.1 (King Louie, a Luchini Italian check at MGM Grand: "The app grab the check number and not the total
     * cost"). Phone OCR often reads a receipt in columns -- every label first ("CHECK:", "TABLE:" ... "TOTAL:"),
     * then every value ("3861329", "15" ... "214.58") -- so the line after "TOTAL:" was the check number. When the
     * receipt has prices with cents, a total must have cents too: check, table, room and phone numbers never do.
     * The last total on the receipt wins, so a handwritten total with the tip beats the printed one.
     */
    fun total(lines: List<String>): Double? {
        val receiptHasCents = lines.any { l -> amountsIn(l).any { hasTwoDecimals(it.first) } }
        fun usable(list: List<Pair<String, Double>>) = if (receiptHasCents) list.filter { hasTwoDecimals(it.first) } else list
        fun scan(words: List<String>): Double? {
            var found: Double? = null
            lines.forEachIndexed { i, l ->
                val lc = l.lowercase()
                if (words.none { lc.contains(it) } || NOT_TOTAL.any { lc.contains(it) } || looksLikeCardLine(l)) return@forEachIndexed
                val next = lines.getOrNull(i + 1)?.takeUnless { looksLikeCardLine(it) || LABEL_ONLY.containsMatchIn(it) }
                val here = pick(usable(amountsIn(l))) ?: next?.let { pick(usable(amountsIn(it))) }
                // 5.13.2: a later "total" can't be smaller than the bill -- that's the tip sitting under it.
                if (here != null && here > 0) found = maxOf(found ?: 0.0, here)
            }
            return found
        }
        val base = scan(STRONG) ?: scan(WEAK)
        if (base != null) return withTip(lines, base)
        // No keyword match at all: fall back to the largest amount with cents anywhere on the receipt. A
        // masked card number has no decimals (so it's already excluded here), and a legitimate no-keyword
        // "VISA 45.00"-style line is still a valid source in this last-resort scan. Tip-guide lines
        // ("20%-39.60") are percentages of the bill, never the bill itself.
        return pick(lines.filterNot { TIP_GUIDE.containsMatchIn(it) }.flatMap { amountsIn(it) }.filter { hasTwoDecimals(it.first) })
    }

    /**
     * 5.13.2 (King Louie, a Luchini Speakeasy check: $50.94 + $15.00 tip = $65.94 came in as $15.00). On a check with a
     * gratuity/tip line the total is the bill plus the tip: when three amounts on it add up (bill + tip = total) the
     * largest one is used, wherever the phone put them; else a tip written on the gratuity line is added to the bill.
     */
    private fun withTip(lines: List<String>, base: Double): Double {
        if (lines.none { Regex("""(?i)\b(gratuity|tip)\b""").containsMatchIn(it) }) return base
        val money = lines.filterNot { TIP_GUIDE.containsMatchIn(it) || looksLikeCardLine(it) }
            .flatMap { amountsIn(it) }.filter { hasTwoDecimals(it.first) }.map { it.second }
        fun near(a: Double, b: Double) = kotlin.math.abs(a - b) < 0.005
        val sums = money.indices.flatMap { i -> money.indices.filter { it != i }.mapNotNull { j ->
            val bill = money[i]; val tip = money[j]
            if (tip >= bill) return@mapNotNull null
            money.withIndex().firstOrNull { (k, v) -> k != i && k != j && near(v, bill + tip) }?.value
        } }
        sums.maxOrNull()?.takeIf { it >= base }?.let { return it }
        val tip = lines.firstOrNull { Regex("""(?i)^\s*(gratuity|tip)\b""").containsMatchIn(it) }
            ?.let { pick(amountsIn(it).filter { a -> hasTwoDecimals(a.first) }) }
        // On a tip check nothing is bigger than the total: if "total" matched only the tip (read in columns, the
        // printed bill can sit far from its label), the bill is the largest amount on it.
        val bill = maxOf(base, money.maxOrNull() ?: base)
        return if (tip != null && tip < bill) bill + tip else bill
    }

    /** A label on its own ("Room number:", "Check #") -- the number after it isn't money. */
    private val LABEL_ONLY = Regex("""(?i)^(check|chk|table|room|guest|order|ticket|invoice|receipt|phone|tel|server|cashier)\b""")
    private val TIP_GUIDE = Regex("""\d{1,2}\s?%""")

    // ---------------------------------------------------------------- currency

    fun detectCurrency(text: String): String {
        val t = text.uppercase()
        fun has(vararg k: String) = k.any { t.contains(it) }
        return when {
            has("NT$", "TWD", "NTD") -> "TWD"
            has("PHP", "₱", "PESO") -> "PHP"
            has("JPY", "¥", "円", "YEN") -> "JPY"
            has("CNY", "RMB", "人民币") -> "CNY"
            has("KRW", "₩") -> "KRW"
            has("EUR", "€") -> "EUR"
            has("GBP", "£") -> "GBP"
            has("THB", "฿") -> "THB"
            has("SGD", "S$") -> "SGD"
            has("HKD", "HK$") -> "HKD"
            has("USD", "$") -> "USD"
            else -> ""
        }
    }

    // ---------------------------------------------------------------- date

    private val MONTHS = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")
    private fun monthOf(name: String): Int? = MONTHS.indexOf(name.lowercase().take(3)).takeIf { it >= 0 }?.plus(1)
    private fun ymd(y: Int, m: Int, d: Int): LocalDate? = runCatching { LocalDate.of(if (y < 100) 2000 + y else y, m, d) }.getOrNull()

    fun date(text: String, currency: String): LocalDate? {
        Regex("""\b(\d{4})[-/.](\d{1,2})[-/.](\d{1,2})\b""").findAll(text).forEach { m ->
            ymd(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt())?.let { return it }
        }
        Regex("""\b(\d{1,2})[-/.](\d{1,2})[-/.](\d{2,4})\b""").findAll(text).forEach { m ->
            val a = m.groupValues[1].toInt(); val b = m.groupValues[2].toInt(); val y = m.groupValues[3].toInt()
            val monthFirst = when { a > 12 -> false; b > 12 -> true; else -> currency == "USD" || currency == "" }
            (if (monthFirst) ymd(y, a, b) else ymd(y, b, a))?.let { return it }
        }
        Regex("""\b([A-Za-z]{3,9})\.?\s+(\d{1,2})(?:st|nd|rd|th)?,?\s+(\d{4})\b""").findAll(text).forEach { m ->
            monthOf(m.groupValues[1])?.let { mo -> ymd(m.groupValues[3].toInt(), mo, m.groupValues[2].toInt())?.let { return it } }
        }
        Regex("""\b(\d{1,2})\s+([A-Za-z]{3,9})\.?,?\s+(\d{4})\b""").findAll(text).forEach { m ->
            monthOf(m.groupValues[2])?.let { mo -> ymd(m.groupValues[3].toInt(), mo, m.groupValues[1].toInt())?.let { return it } }
        }
        return null
    }

    // ---------------------------------------------------------------- merchant + category

    private val SKIP = Regex("""(?i)(receipt|invoice|\btel\b|phone|www\.|http|@|\bdate\b|order|table|server|cashier|welcome|thank|tin[:\s]|vat reg)""")

    fun merchant(lines: List<String>): String {
        val line = lines.take(8).firstOrNull { l ->
            val letters = l.count { it.isLetter() }
            letters >= 3 && letters * 2 >= l.length && !SKIP.containsMatchIn(l)
        } ?: return ""
        val t = line.take(60).trim()
        return if (t.any { it.isLowerCase() }) t else t.lowercase().split(' ').joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }
    }

    private val CATEGORY_WORDS = listOf(
        "Lodging" to listOf("hotel", "resort", "hostel", "lodge", "inn ", "guest house", "homestay", "airbnb", "room charge"),
        "Transport" to listOf("taxi", "grab", "uber", "bolt", "ferry", "train", "railway", "metro", "bus ", "fuel", "gasoline", "petrol", "parking", "toll", "airline", "airways", "airport", "car rental", "tricycle"),
        "Food" to listOf("restaurant", "cafe", "café", "coffee", "bar ", "grill", "kitchen", "bakery", "pizza", "burger", "dining", "bistro", "eatery", "noodle", "ramen", "sushi", "tea", "jollibee", "mcdonald", "starbucks", "food", "dine-in", "dine in", "menu"),
        "Activity" to listOf("tour", "admission", "entrance", "museum", "national park", "spa", "massage", "ticket", "excursion", "snorkel", "diving"),
        "Shopping" to listOf("mart", "mall", "store", "shop", "supermarket", "market", "7-eleven", "pharmacy", "drugstore", "boutique", "souvenir"),
    )

    /** 5.13.1: a check with a table number and a tip line is a meal, even at a hotel (it was filed as Lodging). */
    private val RESTAURANT_CHECK = listOf("table", "gratuity", "tip", "server", "guests", "covers")

    fun category(text: String): String {
        val t = " " + text.lowercase() + " "
        if (RESTAURANT_CHECK.count { t.contains(it) } >= 2) return "Food"
        return CATEGORY_WORDS.firstOrNull { (_, words) -> words.any { t.contains(it) } }?.first ?: "Other"
    }
}
