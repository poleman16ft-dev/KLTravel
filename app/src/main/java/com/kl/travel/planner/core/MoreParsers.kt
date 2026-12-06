package com.kl.travel.planner.core

/*
 * 3.6.2: readers written from King Louie's own "Vegas Thanksgiving 2026" confirmations (Frontier, Chase Travel,
 * StubHub, Ticketmaster), which the generic reader either missed or got wrong (the return flight took the
 * outbound date; the hotel name came from the subject). All of them work on TextClean.clean() text: one trimmed,
 * non-blank line per cell/paragraph, with "|" also starting a new line.
 */

private fun String.grab(re: Regex, group: Int = 1): String? = re.find(this)?.groupValues?.getOrNull(group)?.trim()?.takeIf { it.isNotEmpty() }
private fun money(s: String?): String = s?.replace(",", "")?.replace("$", "")?.trim().orEmpty()

/** Frontier Airlines booking confirmations: "Outbound Trip: 11/26/2026" / "Return Trip: 11/28/2026" sections,
 *  each with one or more "Flight #1051 / Departs DFW 12 PM Dallas/Ft. Worth / Arrives LAS 1:12 PM Las Vegas". */
object FrontierParser {
    private val SECTION = Regex("""(?i)(Outbound|Return)\s+Trip:\s*(\d{1,2}/\d{1,2}/\d{2,4})""")
    private val FLIGHT = Regex(
        """(?is)Flight\s*#\s*(\d{1,4})\s+Departs\s+([A-Z]{3})\s+(\d{1,2}(?::\d{2})?\s*[AP]M)\s+(.+?)\s+Arrives\s+([A-Z]{3})\s+(\d{1,2}(?::\d{2})?\s*[AP]M)\s+([^\n]+)"""
    )

    fun parse(m: EmailMessage): ParseResult {
        if (Regex("(?i)cancel").containsMatchIn(m.subject)) return ParseResult.skipped("Frontier", "Cancellation email")
        val t = TextClean.clean(m.body)
        val sections = SECTION.findAll(t).toList()
        if (sections.isEmpty()) return GenericParser.parse(m)
        val conf = t.grab(Regex("""(?i)Confirmation\s+Code\s*:?\s*([A-Z0-9]{6})""")) ?: m.subject.grab(Regex("""\b([A-Z0-9]{6})\b""")).orEmpty()
        val passengers = t.grab(Regex("""(?is)Passenger Details\s+(.+?)\s+Total Cost"""))?.lines()?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
        val total = money(t.grab(Regex("""(?i)\nTotal\s*\$?([\d,]+\.\d{2})""")))
        val drafts = mutableListOf<Draft>()
        sections.forEachIndexed { i, sec ->
            val end = sections.getOrNull(i + 1)?.range?.first ?: t.length
            val block = t.substring(sec.range.last + 1, end)
            FLIGHT.findAll(block).forEach { f ->
                val (no, from, dep, fromCity, to, arr, toCity) = f.destructured
                val first = drafts.isEmpty()
                val notes = listOfNotNull(
                    "${sec.groupValues[1].replaceFirstChar { it.uppercase() }} flight",
                    passengers.takeIf { it.isNotEmpty() }?.let { "Passengers: ${it.joinToString(", ")}" },
                    if (first && total.isNotEmpty()) "Cost is the booking total (all flights and passengers)" else null,
                ).joinToString("; ")
                val row = EventRow(
                    date = sec.groupValues[2],
                    startTime = dep,
                    endTime = arr,
                    type = "Flight",
                    title = "Frontier F9$no - $from > $to",
                    location = "${fromCity.trim()} ($from)",
                    flightNo = "F9$no",
                    confirmation = conf,
                    cost = if (first) total else "",
                    notes = notes,
                ).normalized(m.date)
                // The email repeats parts of the itinerary for phone and desktop layouts: one row per flight and date.
                if (drafts.none { (it as Draft.Event).row.flightNo == row.flightNo && it.row.date == row.date })
                    drafts += Draft.Event(row, m.id, "Frontier confirmation", emptyList())
            }
        }
        return if (drafts.isEmpty()) GenericParser.parse(m) else ParseResult(drafts, "Frontier")
    }
}

/** Chase Travel (chasetravel.com) hotel itineraries: "Stay confirmation: 8NJM4HMP3B-", the hotel name, then
 *  "Check-in: Thu, Nov 26, 2026, 03:00 pm" / "Check-out: ...", the street address and the stay price. */
object ChaseTravelParser {
    private val CHECK = Regex("""(?is)Check-(in|out):\s*(?:[A-Za-z]{3},\s*)?([A-Za-z]{3,9}\s+\d{1,2},\s*\d{4})(?:,\s*(\d{1,2}:\d{2}\s*[ap]m))?""")

    fun parse(m: EmailMessage): ParseResult {
        if (Regex("(?i)cancel").containsMatchIn(m.subject)) return ParseResult.skipped("Chase Travel", "Cancellation email")
        val t = TextClean.clean(m.body)
        val confMatch = Regex("""(?i)Stay confirmation:\s*([A-Z0-9][A-Z0-9-]*)""").find(t) ?: return GenericParser.parse(m)
        val conf = confMatch.groupValues[1].trimEnd('-')
        val lines = t.substring(confMatch.range.last + 1).lines().map { it.trim() }.filter { it.isNotEmpty() }
        val name = lines.firstOrNull() ?: return GenericParser.parse(m)
        val room = lines.getOrNull(1)?.takeIf { !it.startsWith("Check", true) }
        val checks = CHECK.findAll(t).associate { it.groupValues[1].lowercase() to (it.groupValues[2] to it.groupValues[3]) }
        val inn = checks["in"]; val out = checks["out"]
        if (inn == null || out == null) return GenericParser.parse(m)
        val address = t.lines().firstOrNull { Regex("""^\d+ .+ [A-Z]{2} \d{5}(-\d{4})?( US| USA)?$""").matches(it.trim()) }
            ?.trim()?.removeSuffix(" USA")?.removeSuffix(" US").orEmpty()
        val cost = money(t.grab(Regex("""(?is)\nStay\s+\$([\d,]+\.\d{2})""")))
        val guests = t.grab(Regex("""(?i)(\d+\s+nights?,\s*\d+\s+guests?)"""))
        val tripId = t.grab(Regex("""(?i)Trip ID:?\s*#?\s*(\d+)"""))
        val notes = listOfNotNull(room, guests, tripId?.let { "Chase Travel trip ID $it" }).joinToString("; ")
        val row = LodgingRow(
            name = name, address = address,
            checkInDate = inn.first, checkInTime = inn.second,
            checkOutDate = out.first, checkOutTime = out.second,
            confirmation = conf, cost = cost, notes = notes, type = "Hotel",
        ).normalized(m.date)
        return ParseResult(listOf(Draft.Lodging(row, m.id, "Chase Travel itinerary", emptyList())), "Chase Travel")
    }
}

/** StubHub orders ("Thanks for your order", "Your tickets are ready"): event name, "Friday, November 27, 2026 -
 *  07:00 PM" (or "| 19:00"), venue, "Order #658045017", quantity, section and row. Every StubHub email about one
 *  order gives the same row, so the Inbox shows it once. */
object StubHubParser {
    private val WHEN = Regex("""(?im)^([A-Za-z]+day,\s+[A-Za-z]+\s+\d{1,2},\s+\d{4})\s*(?:-\s*(\d{1,2}:\d{2}\s*[AP]M))?$""")

    fun parse(m: EmailMessage): ParseResult {
        if (Regex("(?i)cancel|refund|listing|sold|payout").containsMatchIn(m.subject)) return ParseResult.skipped("StubHub", "Not a ticket purchase")
        val t = TextClean.clean(m.body)
        val order = t.grab(Regex("""(?i)Order\s*#\s*(\d{5,})""")) ?: return ParseResult.skipped("StubHub", "No order number")
        val lines = t.lines()
        val w = WHEN.find(t) ?: return ParseResult.skipped("StubHub", "No event date")
        val idx = lines.indexOfFirst { it.trim() == w.value.trim() }
        // Time: on the same line ("- 07:00 PM") or the next one ("19:00 (Event time subject to change)").
        val time = Normalize.time(w.groupValues[2].ifEmpty { lines.getOrNull(idx + 1)?.grab(Regex("""^(\d{1,2}:\d{2}(?:\s*[AP]M)?)""", RegexOption.IGNORE_CASE)) })
        val afterDate = lines.drop(idx + 1).filterNot { Regex("""^\d{1,2}:\d{2}""").containsMatchIn(it) }
        val beforeDate = lines.getOrNull(idx - 1).orEmpty()
        // Event name: the line before the date ("Criss Angel"), or after it when the date comes first.
        val name = if (beforeDate.isNotBlank() && !Regex("""(?i)order|confirmed|ready|tickets""").containsMatchIn(beforeDate)) beforeDate
            else afterDate.firstOrNull().orEmpty()
        val venue = afterDate.firstOrNull { it != name }.orEmpty()
        val qty = t.grab(Regex("""(?i)(?:Qty\s+(\d+)|(\d+)\s+Ticket\(s\))""")) ?: t.grab(Regex("""(?i)(\d+)\s+Ticket\(s\)"""))
        val section = t.grab(Regex("""(?i:Section):?\s+([A-Z0-9]{1,4})\b"""))
        val rowNo = t.grab(Regex("""\b(?i:Row):?\s+([A-Z0-9]{1,3})\b"""))
        val cost = money(t.grab(Regex("""(?i)Ticket\(s\)\s*\$([\d,]+\.\d{2})""")))
        // No commas or slashes: the Seat column splits on those (it's built for "Luis 12A / Ana 12B").
        val seat = listOfNotNull(section?.let { "Section $it" }, rowNo?.let { "Row $it" }).joinToString(" ")
        val row = EventRow(
            date = w.groupValues[1], startTime = time ?: "", type = "Event",
            title = name.ifBlank { "Event" } + (qty?.let { " ($it tickets)" } ?: ""),
            location = venue.substringBefore(" - Complex").trim(), confirmation = order, cost = cost,
            notes = "StubHub order $order; tickets are accepted in Ticketmaster", seat = seat,
        ).normalized(m.date)
        return ParseResult(listOf(Draft.Event(row, m.id, "StubHub order", if (time == null) listOf("Could not find the event time") else emptyList())), "StubHub")
    }
}

/** Ticketmaster ticket transfers and orders: show name, "Fri, Nov 27 @ 7:00 PM", venue and seats. Account
 *  emails (password changes, sign-ins) are skipped. */
object TicketmasterParser {
    private val WHEN = Regex("""(?im)^(?:[A-Za-z]{3},\s*)?([A-Za-z]{3,9}\s+\d{1,2}(?:,\s*\d{4})?)\s*@\s*(\d{1,2}:\d{2}\s*[AP]M)$""")

    fun parse(m: EmailMessage): ParseResult {
        if (Regex("(?i)password|sign.?in|account|verify|cancel").containsMatchIn(m.subject)) return ParseResult.skipped("Ticketmaster", "Account email, not tickets")
        val t = TextClean.clean(m.body)
        val w = WHEN.find(t) ?: return GenericParser.parse(m)
        val lines = t.lines()
        val idx = lines.indexOfFirst { it.trim() == w.value.trim() }
        val name = lines.getOrNull(idx - 1).orEmpty()
        val venue = lines.getOrNull(idx + 1).orEmpty().takeIf { !it.startsWith("Section", true) }.orEmpty()
        val seats = lines.drop(idx + 1).filter { it.startsWith("Section", true) }
        val seat = if (seats.isEmpty()) "" else {
            val first = Regex("""(?i)Section\s+(\S+),\s*Row\s+(\S+),\s*Seat\s+(\S+)""")
            val parsed = seats.mapNotNull { first.find(it)?.destructured }
            if (parsed.isNotEmpty() && parsed.all { it.component1() == parsed[0].component1() && it.component2() == parsed[0].component2() }) {
                val nums = parsed.map { it.component3() }.sortedBy { it.toIntOrNull() ?: 0 }
                val ints = nums.mapNotNull { it.toIntOrNull() }
                val list = if (ints.size == nums.size && ints.size > 1 && ints.last() - ints.first() == ints.size - 1) "${ints.first()}-${ints.last()}" else nums.joinToString(" ")
                "Section ${parsed[0].component1()} Row ${parsed[0].component2()} Seat${if (nums.size > 1) "s" else ""} $list"
            } else seats.joinToString(" / ")
        }
        val transfer = Regex("(?i)transfer").containsMatchIn(m.subject + "\n" + t.take(400))
        val row = EventRow(
            date = w.groupValues[1], startTime = w.groupValues[2], type = "Event",
            title = name.ifBlank { m.subject }, location = venue, seat = seat,
            notes = if (transfer) "Ticket transfer: accept it in the Ticketmaster app" else "Ticketmaster",
        ).normalized(m.date)
        return ParseResult(listOf(Draft.Event(row, m.id, "Ticketmaster", emptyList())), "Ticketmaster")
    }
}

/** Several emails about one show (a StubHub order, "tickets ready", the Ticketmaster transfer) become one row:
 *  events of type Event on the same date and start time are merged, keeping the longest title and filling each
 *  blank field from the others. Nobody is at two shows at the exact same time. */
object SameShow {
    private val PARKING_TITLE = Regex("^(Park car|Pick up car) — ")
    fun merge(drafts: List<Draft>): List<Draft> {
        val out = mutableListOf<Draft>()
        val byKey = LinkedHashMap<String, Int>()
        for (d in drafts) {
            val e = (d as? Draft.Event)?.row
            // Shows: same date and time. Parking (3.6.4: the booking email and its payment receipt): same date, time
            // and title.
            val show = e != null && e.type.equals("Event", true)
            val parking = e != null && e.type.equals("Transport", true) && PARKING_TITLE.containsMatchIn(e.title)
            if (e == null || !(show || parking) || e.date.isBlank() || e.startTime.isBlank()) { out += d; continue }
            val key = if (show) "${e.date}|${e.startTime}" else "${e.date}|${e.startTime}|${e.title.lowercase()}"
            val at = byKey[key]
            if (at == null) { byKey[key] = out.size; out += d; continue }
            val prev = out[at] as Draft.Event
            val a = prev.row
            fun pick(x: String, y: String) = x.ifBlank { y }
            out[at] = prev.copy(row = a.copy(
                title = if (e.title.length > a.title.length) e.title else a.title,
                location = if (e.location.length > a.location.length) e.location else a.location,
                address = pick(a.address, e.address), confirmation = pick(a.confirmation, e.confirmation),
                cost = pick(a.cost, e.cost), seat = if (e.seat.length > a.seat.length) e.seat else a.seat,
                notes = listOf(a.notes, e.notes).filter { it.isNotBlank() }.distinct().joinToString("; "),
            ), notes = (prev.notes + d.notes).distinct())
        }
        return out
    }
}

/** 3.6.4: airport and event parking reservations (King Louie's "DFW Airport Parking by Ausby" booking and its
 *  Stripe receipt). One row when you drop the car off and one when you pick it up, so both show on the
 *  Timeline. Reads "Dates: 2026-11-26 to 2026-11-28" + "Times: 09:30:00 - 19:00:00", or a single
 *  "11/26/26 9:30 AM to 11/28/26 7:00 PM"; the lot from "Parking Location" or "(Lot name)"; the street address,
 *  confirmation number, total and phone. */
object ParkingParser {
    private val DATES = Regex("""(?i)Dates?:\s*(\S+)\s+(?:to|-)\s+(\S+)""")
    private val TIMES = Regex("""(?i)Times?:\s*(\d{1,2}:\d{2}(?::\d{2})?(?:\s*[AP]M)?)\s*(?:to|-)\s*(\d{1,2}:\d{2}(?::\d{2})?(?:\s*[AP]M)?)""")
    private val SPAN = Regex("""(?i)(\d{1,2}/\d{1,2}/\d{2,4})\s+(\d{1,2}:\d{2}\s*[AP]M)\s+to\s+(\d{1,2}/\d{1,2}/\d{2,4})\s+(\d{1,2}:\d{2}\s*[AP]M)""")

    fun parse(m: EmailMessage): ParseResult {
        if (Regex("(?i)cancel|refund").containsMatchIn(m.subject)) return ParseResult.skipped("Parking", "Cancellation email")
        val t = TextClean.clean(m.body)
        val lines = t.lines()
        var inDate: String; var inTime: String; var outDate: String; var outTime: String
        val span = SPAN.find(t)
        val dates = DATES.find(t); val times = TIMES.find(t)
        when {
            dates != null && times != null -> { inDate = dates.groupValues[1]; outDate = dates.groupValues[2]; inTime = times.groupValues[1]; outTime = times.groupValues[2] }
            span != null -> { inDate = span.groupValues[1]; inTime = span.groupValues[2]; outDate = span.groupValues[3]; outTime = span.groupValues[4] }
            else -> return GenericParser.parse(m)
        }
        val locIdx = lines.indexOfFirst { it.equals("Parking Location", true) }
        val lot = (if (locIdx >= 0) lines.getOrNull(locIdx + 1) else null)
            ?: t.grab(Regex("""(?i)Parking\s*\(([^)]+)\)"""))
            ?: m.subject.grab(Regex("""(?i)(?:from|at)\s+(.+?)(?:\s+receipt|\s*\[|$)""")) ?: "Parking"
        val streetIdx = lines.indexOfFirst { Regex("""^\d+ [A-Za-z].*""").matches(it) && !Regex("""(?i)hours?|minutes?""").containsMatchIn(it) }
        val address = if (streetIdx < 0) "" else listOfNotNull(lines[streetIdx],
            lines.getOrNull(streetIdx + 1)?.takeIf { Regex("""[A-Z]{2} \d{5}""").containsMatchIn(it) }).joinToString(", ")
        val conf = t.grab(Regex("""(?i)Confirmation\s*(?:Number|No\.?|#|Code)?\s*[:#]\s*([A-Z0-9-]{5,})""")).orEmpty()
        val cost = money(t.grab(Regex("""(?i)(?:Total|Amount paid)\s*:?\s*\$([\d,]+\.\d{2})""")))
        val phone = Regex("""\(?\d{3}\)?[ -]\d{3}-\d{4}""").find(t)?.value?.let { Normalize.phone(it) }
        val shuttle = lines.firstOrNull { Regex("(?i)^•?\\s*On-Demand Shuttle").containsMatchIn(it) }
        val inN = Normalize.date(inDate, m.date).orEmpty(); val outN = Normalize.date(outDate, m.date).orEmpty()
        val inT = Normalize.time(inTime).orEmpty(); val outT = Normalize.time(outTime).orEmpty()
        val common = listOfNotNull(phone?.let { "Lot phone $it" }, shuttle?.removePrefix("•")?.trim())
        val drop = EventRow(date = inN, startTime = inT, type = "Transport", title = "Park car — $lot", location = lot, address = address,
            confirmation = conf, cost = cost, transport = "Parking",
            notes = (listOf("Parked until ${listOf(outN, outT).filter { it.isNotBlank() }.joinToString(" ")}") + common).joinToString("; ")).normalized(m.date)
        val pick = EventRow(date = outN, startTime = outT, type = "Transport", title = "Pick up car — $lot", location = lot, address = address,
            confirmation = conf, transport = "Parking", notes = common.joinToString("; ")).normalized(m.date)
        return ParseResult(listOf(Draft.Event(drop, m.id, "Parking reservation", emptyList()), Draft.Event(pick, m.id, "Parking reservation", emptyList())), "Parking")
    }
}

/** 3.6.5: Rover.com pet-sitting bookings ("Your stay is booked": "Bella and Rocky's booking with Juliana has been
 *  confirmed", "Date(s): Nov 26, 2026 - Nov 28, 2026", "You paid: $196.47"). Rover's chat and request emails
 *  are skipped: only a confirmed booking is a trip entry. */
object RoverParser {
    fun parse(m: EmailMessage): ParseResult {
        val t = TextClean.clean(m.body)
        if (Regex("(?i)cancel").containsMatchIn(m.subject)) return ParseResult.skipped("Rover", "Cancellation email")
        val confirmed = Regex("""(?i)(.+?)'s booking with (.+?) has been confirmed""").find(t)
            ?: return ParseResult.skipped("Rover", "Rover message or request, not a confirmed booking")
        val dates = Regex("""(?i)Date\(?s?\)?:\s*([A-Za-z]{3,9}\s+\d{1,2},\s*\d{4})(?:\s*-\s*([A-Za-z]{3,9}\s+\d{1,2},\s*\d{4}))?""").find(t)
            ?: return ParseResult.skipped("Rover", "No booking dates")
        val pets = confirmed.groupValues[1].trim()
        val sitter = confirmed.groupValues[2].trim()
        val service = t.grab(Regex("""(?i)Service:\s*(.+)""")) ?: "Pet sitting"
        val paid = money(t.grab(Regex("""(?i)You paid:\s*\$([\d,]+\.\d{2})""")))
        val end = dates.groupValues[2].takeIf { it.isNotBlank() }?.let { Normalize.date(it, m.date) }
        val row = EventRow(
            date = dates.groupValues[1], type = "Other",
            title = "$service — $pets with $sitter",
            cost = paid,
            notes = listOfNotNull(end?.let { "Until $it" }, "Rover booking (sitter: $sitter)").joinToString("; "),
        ).normalized(m.date)
        return ParseResult(listOf(Draft.Event(row, m.id, "Rover booking", emptyList())), "Rover")
    }
}

/** 3.6.5: when a trip's folder is read in full, an email no reader knows still becomes a row: its subject
 *  (without "Fwd:"/"Re:") as the title and the first date in its text (the email's own date if none), typed
 *  Other and flagged so it gets checked. */
object Fallback {
    fun draft(m: EmailMessage): Draft {
        val title = m.subject.replace(Regex("""(?i)^\s*((fwd?|fw|re)\s*:\s*)+"""), "").trim().ifBlank { "Email from ${m.from}" }
        val t = TextClean.clean(m.body)
        val date = Normalize.findDate(t, m.date) ?: m.date.toString()
        val row = EventRow(date = date, type = "Other", title = title, notes = "From ${m.from}").normalized(m.date)
        return Draft.Event(row, m.id, "Email (not read automatically)",
            listOf("The app couldn't read this email: check the date and details, or untick it"))
    }
}

/**
 * 5.10.0 (King Louie, an urkt.in Asakusa tour: "Information from this email was not gathered right"). Many small
 * booking sites (tours, cars, classes, restaurants) send a plain list of "Label: value" lines -- often with Japanese
 * full-width colons ("Date：February 24, 2027"). No sender-specific reader knew urkt.in, so the email fell back to its
 * subject and the date, time, ID and price were lost. This reads those labelled lines for any sender.
 */
object LabeledBookingParser {
    private val LINE = Regex("""^([A-Za-z][A-Za-z0-9 /&'.-]{1,40}?)\s*[:：]\s*(.*)$""")

    /** label (lowercase, single spaces) -> value; a value on the next line is used when the label's own is empty. */
    fun fields(text: String): Map<String, String> {
        val lines = text.lines().map { it.trim() }
        val out = LinkedHashMap<String, String>()
        lines.forEachIndexed { i, l ->
            val m = LINE.find(l) ?: return@forEachIndexed
            val key = m.groupValues[1].lowercase().replace(Regex("\\s+"), " ").trim()
            var v = m.groupValues[2].trim()
            if (v.isEmpty()) v = lines.getOrNull(i + 1)?.takeUnless { LINE.containsMatchIn(it) }.orEmpty()
            if (key !in out && v.isNotEmpty()) out[key] = v
        }
        return out
    }

    private fun Map<String, String>.first(vararg keys: String) = keys.firstNotNullOfOrNull { this[it]?.takeIf { v -> v.isNotBlank() } }

    private val ID_KEYS = arrayOf("reservation id", "reservation number", "reservation no", "reservation no.", "reservation code",
        "booking id", "booking number", "booking no", "booking no.", "booking reference", "booking code", "confirmation number",
        "confirmation no", "confirmation no.", "confirmation code", "confirmation", "order number", "order id", "reference number", "voucher number")
    private val DATE_KEYS = arrayOf("date", "tour date", "activity date", "reservation date", "visit date", "date of visit", "date of use",
        "service date", "usage date", "experience date", "event date", "pickup date", "pick-up date")
    private val TIME_KEYS = arrayOf("start time", "time", "starting time", "meeting time", "pickup time", "pick-up time", "departure time", "check-in time")
    private val END_KEYS = arrayOf("end time", "finish time", "ending time")
    private val TITLE_KEYS = arrayOf("reservation courses", "reservation course", "course", "courses", "plan", "tour", "tour name", "activity",
        "product", "product name", "experience", "package", "service", "menu", "item", "event", "class")
    private val COST_KEYS = arrayOf("total amount", "total price", "grand total", "amount", "price", "total", "fee", "total fee", "payment amount")
    private val PEOPLE_KEYS = arrayOf("number of people", "number of guests", "guests", "participants", "people", "pax", "party size", "total", "persons")
    private val PLACE_KEYS = arrayOf("meeting point", "meeting place", "meeting location", "pickup location", "pick-up location", "venue", "location", "place")

    /** The email's own day when it says the booking is already paid; "" when it's paid later (on-site, on arrival). */
    fun paidDay(text: String, emailDay: java.time.LocalDate): String = when {
        Regex("""(?i)pay(?:ment)?\s*(?:on[- ]?site|at the (?:venue|door|counter|hotel|property)|on arrival|later|in cash on)|pay on the day|unpaid|not (?:yet )?paid""").containsMatchIn(text) -> ""
        Regex("""(?i)\b(paid|charged|payment (?:received|completed|successful|confirmed)|amount paid|total paid)\b""").containsMatchIn(text) -> emailDay.toString()
        else -> ""
    }

    fun parse(m: EmailMessage): ParseResult {
        val t = TextClean.clean(m.body)
        val f = fields(t)
        val id = f.first(*ID_KEYS)?.let { Regex("""[A-Za-z0-9-]{4,}""").find(it)?.value }
        val date = f.first(*DATE_KEYS)?.let { Normalize.findDate(it, m.date) ?: Normalize.date(it, m.date) }
        // Needs a booking ID and a date in labelled lines, so ordinary emails aren't mistaken for bookings.
        if (id == null || date == null) return ParseResult.unknown()

        val start = f.first(*TIME_KEYS)?.let { Normalize.time(it) }.orEmpty()
        val rawTitle = f.first(*TITLE_KEYS)
        val minutes = rawTitle?.let { Regex("""(?i)(\d{1,3})\s*(?:minutes|mins?)\b""").find(it)?.groupValues?.get(1)?.toIntOrNull() }
            ?: rawTitle?.let { Regex("""(?i)(\d{1,2})\s*(?:hours?|hrs?)\b""").find(it)?.groupValues?.get(1)?.toIntOrNull()?.times(60) }
        val end = f.first(*END_KEYS)?.let { Normalize.time(it) } ?: run {
            if (start.isEmpty() || minutes == null) "" else runCatching {
                val st = java.time.LocalTime.parse(start, java.time.format.DateTimeFormatter.ofPattern("h:mm a", java.util.Locale.US))
                st.plusMinutes(minutes.toLong()).format(java.time.format.DateTimeFormatter.ofPattern("h:mm a", java.util.Locale.US))
            }.getOrDefault("")
        }
        val title = (rawTitle?.replace(Regex("""^\s*\[[^\]]*]\s*"""), "")?.trim()?.takeIf { it.length >= 3 }
            ?: m.subject.replace(Regex("""(?i)^\s*((fwd?|fw|re)\s*:\s*)+"""), "")
                .replace(Regex("""(?i)\s*\((?:reservation|booking|confirmation)[^)]*\)"""), "").trim()).take(120)
        // A price needs money in it ("20,000 JPY", "$45"), so "Total: 2" (people) isn't read as a cost.
        val money = Regex("""(?i)([$€£¥₱]|\b(?:usd|jpy|php|eur|gbp|twd|krw|yen|peso)\b)""")
        val costRaw = COST_KEYS.asSequence().mapNotNull { f[it] }.firstOrNull { money.containsMatchIn(it) && it.any(Char::isDigit) }
        val people = PEOPLE_KEYS.asSequence().mapNotNull { f[it] }.firstOrNull { Regex("""^\d{1,3}(?:\s*(?:people|persons?|guests?|adults?|pax))?$""", RegexOption.IGNORE_CASE).matches(it) }
            ?.let { Regex("""\d+""").find(it)!!.value }
        // "Address" next to Name / Phone / Email is the customer's own address, not where the tour is.
        val customerBlock = listOf("name", "phone number", "email address", "email").any { it in f }
        val place = f.first(*PLACE_KEYS) ?: f["address"]?.takeUnless { customerBlock }
        val notes = listOfNotNull(
            people?.let { "$it people" },
            f["payment"]?.let { "Payment: $it" },
            f["note"]?.takeIf { it.length > 1 }?.let { "Note: $it" },
            "From ${m.from}",
        ).joinToString(" · ")
        val type = when {
            Regex("""(?i)\b(tour|sightseeing|guide|course)\b""").containsMatchIn(title + " " + t.take(400)) -> "Tour"
            Regex("""(?i)\b(dinner|lunch|breakfast|restaurant|table)\b""").containsMatchIn(title) -> "Meal"
            else -> "Activity"
        }
        val row = EventRow(date = date, startTime = start, endTime = end, type = type, title = title,
            location = place.orEmpty(), confirmation = id, cost = costRaw.orEmpty(), notes = notes,
            // 5.11.0: its currency, and paid (the email's day) unless it says pay later / on-site.
            currency = Money.detect(costRaw), paid = paidDay(f["payment"].orEmpty() + " " + t, m.date)).normalized(m.date)
        return ParseResult(listOf(Draft.Event(row, m.id, "Email (rule-based)", listOf("Read from the email's labelled lines: check before saving"))), "Labelled")
    }
}
