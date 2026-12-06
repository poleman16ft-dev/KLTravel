package com.kl.travel.planner.core

/**
 * Finds the sheet row an entry opened in KL Travel came from, so "Edit" can rewrite that exact row.
 * Travel only knows the parsed values, not row numbers, so rows are matched on what identifies an entry:
 * Events by date + start time + title, Lodging by name + check-in date. Dates and times are compared after
 * normalizing, because the sheet shows "3/1/2027" or "7:00 PM" while Travel holds 2027-03-01 / 19:00.
 */
object EditMatch {
    data class Key(val tab: String, val a: String, val b: String, val c: String)

    /** Titles compare with any run of spaces or line breaks as one space ("Meiji Jingu⏎明治神宮"). */
    private fun cleanTitle(t: String) = t.trim().lowercase().replace(Regex("\\s+"), " ")

    fun eventKey(date: String, startTime: String, title: String) =
        Key(Schema.TAB_EVENTS, Normalize.date(date) ?: date.trim(), Normalize.time(startTime) ?: "", cleanTitle(title))

    fun lodgingKey(name: String, checkInDate: String) =
        Key(Schema.TAB_LODGING, name.trim().lowercase(), Normalize.date(checkInDate) ?: checkInDate.trim(), "")

    fun keyOf(tab: String, row: List<String>): Key =
        if (tab == Schema.TAB_EVENTS) eventKey(row.getOrElse(0) { "" }, row.getOrElse(1) { "" }, row.getOrElse(4) { "" })
        else lodgingKey(row.getOrElse(0) { "" }, row.getOrElse(2) { "" })

    /** 1-based sheet row number of the first data row matching [key] ([rows] includes the header row), or null. */
    fun find(rows: List<List<String>>, key: Key): Int? {
        rows.forEachIndexed { i, r -> if (i > 0 && r.any { it.isNotBlank() } && keyOf(key.tab, r) == key) return i + 1 }
        // 3.9.1: the start time in the app can differ from the sheet's (typed in after the last sync, or a time
        // stored as text that came through blank, which shows "All day"). Fall back to date + title when exactly
        // one row has them, so Edit still opens the right row.
        if (key.tab == Schema.TAB_EVENTS) {
            val same = rows.withIndex().filter { (i, r) -> i > 0 && r.any { it.isNotBlank() } &&
                keyOf(key.tab, r).let { k -> k.a == key.a && k.c == key.c } }
            if (same.size == 1) return same.single().index + 1
        }
        return null
    }

    fun eventFromCells(c: List<String>) = EventRow(
        date = c.g(0), startTime = c.g(1), endTime = c.g(2), type = c.g(3), title = c.g(4), location = c.g(5),
        address = c.g(6), flightNo = c.g(7), confirmation = c.g(8), cost = c.g(9).replace("$", "").replace(",", ""),
        transport = c.g(10), notes = c.g(11), seat = c.g(12), aircraft = c.g(13), cabin = c.g(14),
        currency = c.g(15), paid = c.g(16), status = c.g(17),
    )

    fun lodgingFromCells(c: List<String>) = LodgingRow(
        name = c.g(0), address = c.g(1), checkInDate = c.g(2), checkInTime = c.g(3), checkOutDate = c.g(4),
        checkOutTime = c.g(5), confirmation = c.g(6), phone = c.g(7), cost = c.g(8).replace("$", "").replace(",", ""),
        notes = c.g(9), website = c.g(10), type = c.g(11).ifBlank { "Hotel" }, currency = c.g(12), paid = c.g(13),
    )

    private fun List<String>.g(i: Int) = getOrElse(i) { "" }.trim()
}
