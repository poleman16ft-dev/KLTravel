package com.kl.travel.planner.net

/** How hard an email scan looks. [sinceDays] null = no date limit; [maxMessages] caps the travel-looking
 *  emails kept; [scanLimit] caps how many of the newest messages are examined to find them (IMAP and
 *  Outlook have to look at messages to know whether they look like travel; Gmail filters server-side).
 *  [entire] = "search the entire account regardless": no date limit, every folder (IMAP) or every
 *  message (Outlook/Gmail), never Deleted Items / Trash (3.6.3). Only [ENTIRE_MAX] travel-looking emails are
 *  kept even then, so one scan can't hand thousands of messages to the parser or to Claude. */
data class SearchDepth(val sinceDays: Int?, val maxMessages: Int, val scanLimit: Int, val entire: Boolean = false) {
    companion object {
        val DAY_CHOICES = listOf(30, 120, 365, 1095)
        val MAX_CHOICES = listOf(60, 150, 300)
        const val DEFAULT_DAYS = 120
        const val DEFAULT_MAX = 60
        const val ENTIRE_MAX = 1000

        fun of(days: Int, max: Int) = SearchDepth(days, max, max * 10)
        val DEFAULT = of(DEFAULT_DAYS, DEFAULT_MAX)
        val ENTIRE = SearchDepth(null, ENTIRE_MAX, Int.MAX_VALUE, entire = true)

        fun daysLabel(d: Int) = when (d) { 30 -> "30 days"; 120 -> "4 months"; 365 -> "1 year"; 1095 -> "3 years"; else -> "$d days" }
    }
}
