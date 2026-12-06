package com.kl.travel.data

import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatterBuilder
import java.util.Locale

/** Pure parsing of the Events / Lodging (formerly Hotels) tabs (no Android dependencies, unit-tested). */
object SheetParser {
    private class Table(rows: List<List<String>>) {
        val header: Map<String, Int>
        val data: List<List<String>>
        init {
            val h = rows.firstOrNull().orEmpty()
            header = h.mapIndexed { i, s -> s.lowercase(Locale.US).filter { c -> c.isLetterOrDigit() || c == '#' } to i }.toMap()
            data = rows.drop(1)
        }
        fun has(vararg names: String) = names.any { header.containsKey(it) }
        fun get(row: List<String>, vararg names: String): String {
            for (n in names) header[n]?.let { i -> if (i < row.size) return row[i].trim() }
            return ""
        }
    }

    /**
     * [approxRows] marks rows fetched via the gviz fallback: gviz drops blank spacer rows and
     * re-numbers what's left, so a "row N" in a warning raised from that data is only an
     * approximation of the sheet's real row -- it's labeled as such rather than stated as fact.
     */
    fun parseEvents(rows: List<List<String>>, warnings: MutableList<String>, approxRows: Boolean = false): List<EventEntity> {
        val t = Table(rows)
        if (!t.has("date") || !t.has("title")) {
            error("Events tab not found or headers changed (need Date and Title columns).")
        }
        val out = mutableListOf<EventEntity>()
        val seen = HashSet<String>()
        t.data.forEachIndexed { idx, r ->
            val title = t.get(r, "title")
            val dateStr = t.get(r, "date")
            if (title.isBlank() && dateStr.isBlank()) return@forEachIndexed
            val date = parseDate(dateStr)
            if (date == null) { warnings += "Events row ${idx + 2}${approxNote(approxRows)} skipped: bad date \"$dateStr\""; return@forEachIndexed }
            val start = parseTime(t.get(r, "starttime", "time"))
            val end = parseTime(t.get(r, "endtime"))
            val flight = t.get(r, "flight#", "flight", "flightnumber").replace(" ", "").uppercase(Locale.US)
            var id = "e" + Integer.toHexString("$date|$start|$title".hashCode())
            var n = 1
            while (!seen.add(id)) id = id.substringBefore('_') + "_" + n++
            out += EventEntity(
                id = id, date = date.toString(), startTime = start?.toString(), endTime = end?.toString(),
                type = t.get(r, "type").ifBlank { if (flight.isNotBlank()) "Flight" else "Event" },
                title = title.ifBlank { "(untitled)" }, location = t.get(r, "location"),
                address = t.get(r, "address"), flight = flight,
                confirmation = t.get(r, "confirmation#", "confirmation"),
                cost = parseMoney(t.get(r, "cost")), transport = t.get(r, "transport"), notes = t.get(r, "notes"),
                currency = currencyOf(t.get(r, "currency").ifBlank { if (t.has("currency")) "" else r.getOrElse(15) { "" } }, t.get(r, "cost")),
                paid = parseDate(t.get(r, "paid", "paidon", "datepaid").ifBlank { if (t.has("paid")) "" else r.getOrElse(16) { "" } })?.toString().orEmpty(),
                status = t.get(r, "status").trim().let { if (it.equals("skipped", true) || it.equals("didn't do", true) || it.equals("did not do", true)) "Skipped" else "" },
                seat = t.get(r, "seat", "seats", "seatnumber", "seatno"),
                aircraft = t.get(r, "aircraft", "plane", "planetype", "aircrafttype"),
                cabin = t.get(r, "cabin", "class", "cabinclass", "travelclass"),
            )
        }
        return out
    }

    fun parseHotels(rows: List<List<String>>, warnings: MutableList<String>, approxRows: Boolean = false): List<HotelEntity> {
        val t = Table(rows)
        if (!t.has("lodgingname", "lodging", "hotelname", "name") || !t.has("checkindate")) error("Lodging tab headers not found.")
        val out = mutableListOf<HotelEntity>()
        val seen = HashSet<String>()
        t.data.forEachIndexed { idx, r ->
            val name = t.get(r, "lodgingname", "lodging", "hotelname", "name")
            if (name.isBlank()) return@forEachIndexed
            val inD = parseDate(t.get(r, "checkindate"))
            val outD = parseDate(t.get(r, "checkoutdate"))
            if (inD == null || outD == null) { warnings += "Lodging row ${idx + 2}${approxNote(approxRows)} skipped: bad check-in/out date"; return@forEachIndexed }
            var id = "h" + Integer.toHexString("$name|$inD".hashCode())
            var n = 1
            while (!seen.add(id)) id = id.substringBefore('_') + "_" + n++
            out += HotelEntity(
                id = id, name = name, address = t.get(r, "address"),
                checkInDate = inD.toString(), checkInTime = parseTime(t.get(r, "checkintime"))?.toString(),
                checkOutDate = outD.toString(), checkOutTime = parseTime(t.get(r, "checkouttime"))?.toString(),
                confirmation = t.get(r, "confirmation#", "confirmation"), phone = t.get(r, "phone"),
                cost = parseMoney(t.get(r, "cost")), notes = t.get(r, "notes"),
                currency = currencyOf(t.get(r, "currency").ifBlank { if (t.has("currency")) "" else r.getOrElse(12) { "" } }, t.get(r, "cost")),
                paid = parseDate(t.get(r, "paid", "paidon", "datepaid").ifBlank { if (t.has("paid")) "" else r.getOrElse(13) { "" } })?.toString().orEmpty(),
                website = t.get(r, "website", "url", "link"),
            )
        }
        return out
    }

    private val dateFormats = listOf(
        "yyyy-MM-dd", "M/d/yyyy", "M/d/yy", "MM/dd/yyyy", "MMM d, yyyy", "MMMM d, yyyy",
        "d-MMM-yyyy", "d MMM yyyy", "EEE, MMM d, yyyy", "EEEE, MMMM d, yyyy",
    ).map { DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern(it).toFormatter(Locale.US) }

    private val timeFormats = listOf("h:mm a", "h:mm:ss a", "H:mm", "H:mm:ss", "h a", "ha", "h:mma")
        .map { DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern(it).toFormatter(Locale.US) }

    /** Google Sheets day number: days since 1899-12-30. 5 digits only (1927-2173), with an optional time
     *  fraction ("46352.75"), so an ordinary number is never mistaken for a date. */
    private val SHEETS_SERIAL = Regex("^[1-9]\\d{4}(\\.\\d+)?$")
    private val SHEETS_EPOCH = LocalDate.of(1899, 12, 30)

    fun parseDate(s: String): LocalDate? {
        val v = s.trim()
        if (v.isEmpty()) return null
        // 3.5.2: a sheet whose date column has no date format shows (and exports) a date as its day number,
        // e.g. "46352" for 2026-11-26.
        if (SHEETS_SERIAL.matches(v)) return SHEETS_EPOCH.plusDays(v.substringBefore('.').toLong())
        for (f in dateFormats) try { return LocalDate.parse(v, f) } catch (_: Exception) {}
        return null
    }

    fun parseTime(s: String): LocalTime? {
        val v = s.trim().replace(Regex("(?i)([ap])\\.?m\\.?$"), "$1m")
            .replace(Regex("(?i)(\\d)([ap]m)$"), "$1 $2")
        if (v.isEmpty()) return null
        // A time stored as a fraction of a day ("0.75" = 6:00 PM), as an unformatted time cell shows it.
        Regex("^0?\\.\\d+$").find(v)?.let {
            val minutes = Math.round(v.toDouble() * 24 * 60).toInt()
            if (minutes in 0 until 24 * 60) return LocalTime.of(minutes / 60, minutes % 60)
        }
        for (f in timeFormats) try { return LocalTime.parse(v, f) } catch (_: Exception) {}
        // 3.7.1: anything else people type -- "815am", "815 pm", "1715", "0930" -- the same rules as the Planner's form.
        com.kl.travel.planner.core.Normalize.time(s)?.let { t ->
            try { return LocalTime.parse(t, DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern("h:mm a").toFormatter(Locale.US)) } catch (_: Exception) {}
        }
        return null
    }

    /** 5.11.0: the Currency column, else a currency written in the Cost cell itself ("25000 JPY", "¥25,000").
     *  5.11.1: an older tab with no "Currency" heading yet still has its code in the column right after the last
     *  standard one (Events P, Lodging M) -- it's only used when it really is a currency code. */
    private fun currencyOf(column: String, cost: String): String =
        com.kl.travel.planner.core.Money.code(column).takeIf { com.kl.travel.planner.core.Money.isCode(it) }
            ?: com.kl.travel.planner.core.Money.detect(cost)

    private fun parseMoney(s: String): Double? =
        s.replace(Regex("[^0-9.\\-]"), "").toDoubleOrNull()

    private fun approxNote(approxRows: Boolean) =
        if (approxRows) " (row number approximate -- synced via the fallback export, which renumbers rows)" else ""
}
