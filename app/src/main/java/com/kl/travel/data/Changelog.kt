package com.kl.travel.data

/** One "## <title> - <date>" section of CHANGELOG.md: an App or Template release, with its bullet lines. */
data class ChangelogEntry(val title: String, val date: String, val lines: List<String>)

/**
 * Parses the bundled CHANGELOG.md (assets/CHANGELOG.md, a copy of the project's own, kept in sync by
 * ChangelogAssetTest) so Settings > About > What's new can show the real release history on the phone --
 * no network, no separate maintenance of the text in two places beyond that one guarded copy.
 */
object Changelog {
    fun parse(text: String): List<ChangelogEntry> {
        val entries = mutableListOf<ChangelogEntry>()
        var title = ""; var date = ""; var lines = mutableListOf<String>()
        fun flush() { if (title.isNotEmpty()) entries += ChangelogEntry(title, date, lines) }
        for (raw in text.lines()) {
            val line = raw.trimEnd()
            when {
                line.startsWith("## ") -> {
                    flush()
                    val rest = line.removePrefix("## ")
                    val parts = rest.split(" - ", limit = 2)
                    title = parts[0].trim(); date = parts.getOrNull(1)?.trim() ?: ""
                    lines = mutableListOf()
                }
                title.isNotEmpty() && line.startsWith("- ") -> lines += line.removePrefix("- ").trim()
            }
        }
        flush()
        return entries
    }
}
