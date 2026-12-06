package com.kl.travel.planner.core

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate

/** Turns messy user / email text into the exact formats KL Travel reads. */
object Normalize {
    private val MONTHS = mapOf(
        "jan" to 1, "feb" to 2, "mar" to 3, "apr" to 4, "may" to 5, "jun" to 6,
        "jul" to 7, "aug" to 8, "sep" to 9, "sept" to 9, "oct" to 10, "nov" to 11, "dec" to 12
    )
    private const val MON = "(jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|june?|july?|aug(?:ust)?|sept?(?:ember)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?)"
    private const val WEEKDAY = "(?:mon|tue|tues|wed|thu|thur|thurs|fri|sat|sun)[a-z]*\\.?,?\\s*"

    private val ISO = Regex("""(\d{4})-(\d{1,2})-(\d{1,2})""")
    private val US_FULL = Regex("""(\d{1,2})/(\d{1,2})/(\d{2,4})""")
    private val US_SHORT = Regex("""(\d{1,2})/(\d{1,2})(?!\d|/)""")
    private val MON_FIRST = Regex("""$MON\.?\s+(\d{1,2})(?!\d)(?:st|nd|rd|th)?(?:,?\s+(\d{4}))?""", RegexOption.IGNORE_CASE)
    private val DAY_FIRST = Regex("""(\d{1,2})(?:st|nd|rd|th)?\s+$MON\.?(?:,?\s+(\d{4}))?""", RegexOption.IGNORE_CASE)
    private val WEEKDAY_PREFIX = Regex("^$WEEKDAY", RegexOption.IGNORE_CASE)

    private fun monthNum(s: String): Int = MONTHS[s.lowercase().take(4).let { if (it == "sept") "sept" else it.take(3) }] ?: 0

    private fun build(y: Int, m: Int, d: Int): LocalDate? = try {
        LocalDate.of(y, m, d)
    } catch (e: Exception) {
        null
    }

    /** A date with no year is assumed to be the next occurrence on or after (ref - 30 days). */
    private fun inferYear(m: Int, d: Int, ref: LocalDate): LocalDate? {
        val thisYear = build(ref.year, m, d) ?: return null
        return if (thisYear.isBefore(ref.minusDays(30))) build(ref.year + 1, m, d) else thisYear
    }

    /** Returns yyyy-MM-dd or null when the text is not a date. */
    /** 5-digit day numbers only (1927-2173), so an ordinary number is never mistaken for a date. */
    private val SHEETS_SERIAL = Regex("^[1-9]\\d{4}(\\.0+)?$")

    fun date(raw: String?, ref: LocalDate = LocalDate.now()): String? {
        if (raw.isNullOrBlank()) return null
        val s = raw.trim().replace(WEEKDAY_PREFIX, "")
        // A Google Sheets day number (days since 1899-12-30), as a sheet without a date format shows a date.
        if (SHEETS_SERIAL.matches(s)) return LocalDate.of(1899, 12, 30).plusDays(s.substringBefore('.').toLong()).toString()
        ISO.find(s)?.let { m ->
            return build(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt())?.toString()
        }
        US_FULL.find(s)?.let { m ->
            var y = m.groupValues[3].toInt()
            if (m.groupValues[3].length == 2) y += 2000
            return build(y, m.groupValues[1].toInt(), m.groupValues[2].toInt())?.toString()
        }
        MON_FIRST.find(s)?.let { m ->
            val mo = monthNum(m.groupValues[1])
            val d = m.groupValues[2].toInt()
            val y = m.groupValues[3]
            return (if (y.isNotEmpty()) build(y.toInt(), mo, d) else inferYear(mo, d, ref))?.toString()
        }
        DAY_FIRST.find(s)?.let { m ->
            val d = m.groupValues[1].toInt()
            val mo = monthNum(m.groupValues[2])
            val y = m.groupValues[3]
            return (if (y.isNotEmpty()) build(y.toInt(), mo, d) else inferYear(mo, d, ref))?.toString()
        }
        US_SHORT.find(s)?.let { m ->
            return inferYear(m.groupValues[1].toInt(), m.groupValues[2].toInt(), ref)?.toString()
        }
        return null
    }

    /** 12-hour times, with or without a space before am/pm and with or without the colon (3.7.1, King Louie typed
     *  "815am" and "815 am"): "8:15 AM", "8:15am", "815am", "815 am", "0815 am", "8.15pm", "1230pm", "8 pm", "8pm",
     *  "8:15:00 PM", "8:15 a.m.", "8p". Not preceded by another digit, and not followed by a letter, so "2026 at"
     *  or a flight number is never read as a time. */
    private val TIME_12 = Regex("""(?<![\d:.])(\d{1,2})(?:[:.]?(\d{2})(?::\d{2})?)?\s*([ap])\.?\s*(?:m\.?)?(?![a-z])""", RegexOption.IGNORE_CASE)
    private val TIME_24 = Regex("""(\d{1,2}):(\d{2})""")
    /** Bare military notation with no colon and no am/pm -- "1400", "0930", "930" (a leading zero can be
     *  dropped on the hour, same as how people actually write it, but the string must be ONLY digits: a
     *  bare "430" elsewhere in a longer string, e.g. a confirmation number, must never be mistaken for a
     *  time, which is why this only matches when the whole trimmed field is 3-4 digits and nothing else. */
    private val TIME_MIL = Regex("""^\d{3,4}$""")

    /** Returns "h:mm AM/PM" or null. */
    fun time(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val s = raw.trim()
        if (s.equals("noon", true)) return "12:00 PM"
        if (s.equals("midnight", true)) return "12:00 AM"
        TIME_12.find(s)?.let { m ->
            val h = m.groupValues[1].toInt()
            val min = m.groupValues[2].ifEmpty { "00" }.toInt()
            if (h !in 1..12 || min !in 0..59) return null
            return "$h:${"%02d".format(min)} ${m.groupValues[3].uppercase()}M"
        }
        TIME_24.find(s)?.let { m ->
            val h = m.groupValues[1].toInt()
            val min = m.groupValues[2].toInt()
            if (h !in 0..23 || min !in 0..59) return null
            return military24to12(h, min)
        }
        TIME_MIL.matchEntire(s)?.let {
            val h = s.dropLast(2).toInt()
            val min = s.takeLast(2).toInt()
            if (h !in 0..23 || min !in 0..59) return null
            return military24to12(h, min)
        }
        return null
    }

    private fun military24to12(h: Int, min: Int): String {
        val suffix = if (h >= 12) "PM" else "AM"
        val h12 = when {
            h == 0 -> 12
            h > 12 -> h - 12
            else -> h
        }
        return "$h12:${"%02d".format(min)} $suffix"
    }

    /** Returns a plain number string ("118.09", "420") or null. */
    fun cost(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val m = Regex("""-?\d[\d,]*(?:\.\d+)?""").find(raw) ?: return null
        val n = BigDecimal(m.value.replace(",", "")).setScale(2, RoundingMode.HALF_UP).stripTrailingZeros()
        return n.toPlainString()
    }

    private val FLIGHT = Regex("""^([A-Za-z][A-Za-z0-9]|[0-9][A-Za-z])\s*-?\s*(\d{1,4})$""")

    fun flightNo(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val m = FLIGHT.find(raw.trim()) ?: return null
        return (m.groupValues[1] + m.groupValues[2].trimStart('0').ifEmpty { "0" }).uppercase()
    }

    /** "luis 2a, sabrina 2b" -> "luis 2A / sabrina 2B". */
    fun seat(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        val tokens = raw.split(Regex("""\s*(?:/|;|,|&|\band\b)\s*""", RegexOption.IGNORE_CASE)).map { it.trim() }.filter { it.isNotEmpty() }
        return tokens.joinToString(" / ") { t ->
            val m = Regex("""^(.*?)\s*(\d{1,3}[A-Za-z])$""").find(t)
            if (m == null) t else (m.groupValues[1].trim() + " " + m.groupValues[2].uppercase()).trim()
        }
    }

    /** Formats a phone number for Sheets. US numbers become "+1 214-741-7700"; others keep their digits. */
    fun phone(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        var s = raw.trim().removePrefix("tel:").trim()
        if (s.startsWith("'")) s = s.substring(1)
        val digits = s.filter { it.isDigit() }
        val hasPlus = s.startsWith("+")
        return when {
            digits.length == 10 && !hasPlus -> "+1 ${digits.substring(0, 3)}-${digits.substring(3, 6)}-${digits.substring(6)}"
            digits.length == 11 && digits.startsWith("1") -> "+1 ${digits.substring(1, 4)}-${digits.substring(4, 7)}-${digits.substring(7)}"
            else -> s
        }
    }

    fun canonical(value: String?, options: List<String>): String {
        val v = value?.trim().orEmpty()
        if (v.isEmpty()) return ""
        return options.firstOrNull { it.equals(v, ignoreCase = true) } ?: v
    }

    /** First date-looking thing in free text (used by loose email parsing). */
    fun findDate(text: String, ref: LocalDate = LocalDate.now()): String? {
        val candidates = listOf(
            Regex("""\d{4}-\d{1,2}-\d{1,2}"""),
            Regex("""\d{1,2}/\d{1,2}/\d{2,4}"""),
            Regex("""$MON\.?\s+\d{1,2}(?!\d)(?:st|nd|rd|th)?,?\s+\d{4}""", RegexOption.IGNORE_CASE),
            Regex("""\d{1,2}(?:st|nd|rd|th)?\s+$MON\.?,?\s+\d{4}""", RegexOption.IGNORE_CASE),
            Regex("""$MON\.?\s+\d{1,2}(?!\d)(?:st|nd|rd|th)?""", RegexOption.IGNORE_CASE)
        )
        var best: Pair<Int, String>? = null
        for (re in candidates) {
            val m = re.find(text) ?: continue
            val d = date(m.value, ref) ?: continue
            if (best == null || m.range.first < best.first) best = m.range.first to d
        }
        return best?.second
    }
}
