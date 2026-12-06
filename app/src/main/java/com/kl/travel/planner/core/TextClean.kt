package com.kl.travel.planner.core

/** Makes email bodies readable for the regex parsers: no tracking URLs, entities decoded, one fact per line. */
object TextClean {
    private val ENTITIES = mapOf(
        "&zwnj;" to "", "&zwj;" to "", "&nbsp;" to " ", "&amp;" to "&", "&lt;" to "<", "&gt;" to ">",
        "&quot;" to "\"", "&#39;" to "'", "&apos;" to "'", "&rsquo;" to "'", "&lsquo;" to "'",
        "&ndash;" to "-", "&mdash;" to "—", "&hellip;" to "…", "&bull;" to "•"
    )

    fun clean(raw: String): String {
        var s = raw
        for ((k, v) in ENTITIES) s = s.replace(k, v)
        s = s.replace(Regex("&#(\\d+);")) { m ->
            val code = m.groupValues[1].toIntOrNull()
            if (code == null || code == 8204 || code == 8203 || code == 8202) "" else String(Character.toChars(code))
        }
        s = s.replace("‌", "").replace("​", "").replace(" ", "").replace(" ", " ")
        s = s.replace(Regex("""\[\]\(\s*https?://[^)\s]*\)?"""), " ")
        s = s.replace(Regex("""https?://\S+"""), " ")
        s = s.replace(Regex("""mailto:\S+"""), " ")
        s = s.replace("|", "\n")
        return s.lines()
            .map { it.replace(Regex("""[ \t]+"""), " ").trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n")
    }

    /** Very small HTML-to-text for messages that only have an HTML part. */
    fun htmlToText(html: String): String {
        var s = html
        s = s.replace(Regex("(?is)<(script|style|head)[^>]*>.*?</\\1>"), " ")
        s = s.replace(Regex("(?i)<br\\s*/?>|</p>|</div>|</tr>|</li>|</h\\d>|</td>|</th>"), "\n")
        s = s.replace(Regex("(?s)<[^>]+>"), " ")
        return s
    }
}
