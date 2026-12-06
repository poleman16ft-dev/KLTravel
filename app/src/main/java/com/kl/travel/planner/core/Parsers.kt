package com.kl.travel.planner.core

import java.time.LocalDate

object Airlines {
    val NAMES = mapOf(
        "WN" to "Southwest", "AA" to "American", "DL" to "Delta", "UA" to "United", "B6" to "JetBlue",
        "AS" to "Alaska", "NK" to "Spirit", "F9" to "Frontier", "G4" to "Allegiant", "HA" to "Hawaiian",
        "SY" to "Sun Country", "AC" to "Air Canada", "WS" to "WestJet", "5J" to "Cebu Pacific",
        "DG" to "Cebgo", "PR" to "Philippine Airlines", "BR" to "EVA", "CI" to "China Airlines",
        "JL" to "Japan Airlines", "NH" to "ANA", "KE" to "Korean Air", "OZ" to "Asiana",
        "SQ" to "Singapore", "CX" to "Cathay Pacific", "QF" to "Qantas", "BA" to "British Airways",
        "LH" to "Lufthansa", "AF" to "Air France", "KL" to "KLM", "EK" to "Emirates", "QR" to "Qatar",
        "TK" to "Turkish", "EY" to "Etihad", "VS" to "Virgin Atlantic", "IB" to "Iberia", "LX" to "Swiss",
        "AY" to "Finnair", "FR" to "Ryanair", "U2" to "easyJet", "VY" to "Vueling", "AM" to "Aeromexico"
    )
    val DOMAINS = mapOf(
        "southwest.com" to "WN", "aa.com" to "AA", "delta.com" to "DL", "united.com" to "UA",
        "jetblue.com" to "B6", "alaskaair.com" to "AS", "spirit.com" to "NK", "flyfrontier.com" to "F9",
        "allegiantair.com" to "G4", "hawaiianairlines.com" to "HA", "aircanada.com" to "AC",
        "westjet.com" to "WS", "cebupacificair.com" to "5J", "mycebupacific.com" to "5J",
        "philippineairlines.com" to "PR", "evaair.com" to "BR", "singaporeair.com" to "SQ"
    )

    fun name(code: String): String = NAMES[code.uppercase()] ?: code.uppercase()
    fun codeFromSender(from: String): String? {
        val f = from.lowercase()
        return DOMAINS.entries.firstOrNull { f.contains(it.key) }?.value
    }
}

private fun String.firstGroup(re: Regex): String? = re.find(this)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }

/** IHG (Holiday Inn, Holiday Inn Express, Hotel Indigo, Crowne Plaza...) reservation confirmations. */
object IhgParser {
    fun parse(m: EmailMessage): ParseResult {
        val name = m.subject.firstGroup(Regex("""(?i)reservation at (.+?) is confirmed"""))
            ?: return ParseResult.skipped("IHG", "Not a booking confirmation")
        val t = TextClean.clean(m.body)
        val conf = t.firstGroup(Regex("""Confirmation\s*#\s*([A-Z0-9]+)"""))
            ?: m.subject.firstGroup(Regex("""#(\d{6,})""")) ?: ""
        val addr = t.firstGroup(Regex("""Address:\s*\n(.+?)\nFront Desk:""", RegexOption.DOT_MATCHES_ALL))
            ?.replace("\n", " ")
            ?.replace(Regex("""\b([A-Z]{2})(\d{5})\b"""), "$1 $2")
            ?.replace(Regex("""\s+United States$"""), "")
            ?.replace(Regex(""",\s*,"""), ",")
            ?.replace(Regex("""\s+"""), " ")?.trim() ?: ""
        val phone = t.firstGroup(Regex("""Front Desk:\s*\ntel:(\+?\d+)""")) ?: ""
        val dates = Regex("""(\d{1,2} [A-Z][a-z]{2} \d{4})\s*-\s*(\d{1,2} [A-Z][a-z]{2} \d{4})""").find(t)
        val times = Regex("""(?i)Check in\s+(\d{1,2}:\d{2}\s*[ap]m)\s*/\s*Check out\s+(\d{1,2}:\d{2}\s*[ap]m)""").find(t)
        val cost = t.firstGroup(Regex("""Total charges\s+([\d,]+\.\d{2})"""))
        val rate = t.firstGroup(Regex("""\nRate\n(.+?)\n"""))
        val room = t.firstGroup(Regex("""Room details\n(.+?)\n"""))
        val rooms = t.firstGroup(Regex("""Reservation\s+(\d+ Rooms?)"""))
        val adults = t.firstGroup(Regex("""(\d+ Adults?)"""))
        val primary = t.firstGroup(Regex("""\n(.+?), Primary"""))
        val notes = listOfNotNull(
            rate?.let { "$it rate" }, room,
            listOfNotNull(rooms, adults).joinToString(", ").ifEmpty { null },
            primary?.let { "$it primary" }
        ).joinToString("; ")

        val warn = mutableListOf<String>()
        if (dates == null) warn += "Could not find stay dates"
        val row = LodgingRow(
            name = name,
            address = addr,
            checkInDate = dates?.groupValues?.get(1) ?: "",
            checkInTime = times?.groupValues?.get(1) ?: "",
            checkOutDate = dates?.groupValues?.get(2) ?: "",
            checkOutTime = times?.groupValues?.get(2) ?: "",
            confirmation = conf,
            phone = phone,
            cost = cost ?: "",
            notes = notes
        ).normalized(m.date)
        return ParseResult(listOf(Draft.Lodging(row, m.id, "IHG confirmation", warn)), "IHG")
    }
}

/** OpenTable reservation confirmations. */
object OpenTableParser {
    fun parse(m: EmailMessage): ParseResult {
        if (Regex("(?i)cancel").containsMatchIn(m.subject)) return ParseResult.skipped("OpenTable", "Cancellation email")
        val name = m.subject.firstGroup(Regex("""(?i)reservation confirmation for (.+)$"""))
            ?: return ParseResult.skipped("OpenTable", "Not a booking confirmation")
        val t = TextClean.clean(m.body)
        val table = Regex("""Table for (\d+) on ([A-Za-z]+, [A-Za-z]+ \d{1,2}, \d{4}) at (\d{1,2}:\d{2}\s*[ap]m)""", RegexOption.IGNORE_CASE).find(t)
        val conf = t.firstGroup(Regex("""Confirmation #:\s*(\w+)""")) ?: ""
        val who = t.firstGroup(Regex("""\nName:\s*(.+)"""))
        val phone = t.firstGroup(Regex("""\nPhone:\s*(.+)"""))
        val addr = t.lines().firstOrNull { Regex("""^\d+ .+ [A-Z]{2} \d{5}(-\d{4})?$""").matches(it) } ?: ""

        val warn = mutableListOf<String>()
        if (table == null) warn += "Could not find the reservation date/time"
        val time = Normalize.time(table?.groupValues?.get(3))
        val meal = mealFor(time)
        val party = table?.groupValues?.get(1)
        val title = buildString {
            append(meal).append(" — ").append(name)
            if (party != null) append(" (Table for ").append(party).append(")")
        }
        // The source line already says "OpenTable confirmation", so notes only add what isn't in another column.
        val notes = listOfNotNull(
            who?.let { "Name: $it" },
            phone?.let { "Phone $it" }
        ).joinToString("; ")
        val row = EventRow(
            date = table?.groupValues?.get(2) ?: "",
            startTime = time ?: "",
            type = "Meal",
            title = title,
            location = name,
            address = addr,
            confirmation = conf,
            notes = notes
        ).normalized(m.date)
        return ParseResult(listOf(Draft.Event(row, m.id, "OpenTable confirmation", warn)), "OpenTable")
    }

    fun mealFor(time: String?): String {
        val m = time?.let { Regex("""(\d{1,2}):(\d{2}) ([AP])M""").find(it) } ?: return "Meal"
        var h = m.groupValues[1].toInt() % 12
        if (m.groupValues[3] == "P") h += 12
        return when {
            h < 11 -> "Breakfast"
            h < 15 -> "Lunch"
            else -> "Dinner"
        }
    }
}

/** Expedia itinerary emails. Only hotel stays are turned into rows. */
object ExpediaParser {
    fun parse(m: EmailMessage): ParseResult {
        if (Regex("(?i)cancel").containsMatchIn(m.subject)) return ParseResult.skipped("Expedia", "Cancellation email")
        if (!m.subject.startsWith("Expedia travel confirmation", true)) return ParseResult.skipped("Expedia", "Not a booking confirmation")
        val t = TextClean.clean(m.body)
        val lines = t.lines()
        if (!t.contains("hotel is confirmed", true)) {
            return ParseResult.skipped("Expedia", "Expedia flight/car/package confirmation: add it by hand or use the AI fallback")
        }
        val itineraryIdx = lines.indexOfFirst { it.startsWith("Expedia itinerary:") }
        val name = if (itineraryIdx > 0) lines[itineraryIdx - 1] else ""
        val conf = t.firstGroup(Regex("""Expedia itinerary:\s*(\d+)""")) ?: ""
        val travelerIdx = lines.indexOfFirst { it.startsWith("Traveler Details") }
        val checkInIdx = lines.indexOfFirst { it.equals("Check-in", true) }
        val addr = if (travelerIdx >= 0 && checkInIdx > travelerIdx) {
            lines.subList(travelerIdx + 1, checkInIdx).filterNot { Regex("""^(Adults?|Children|Child|Infants?),? ?\d+$""").matches(it) }.joinToString(", ")
        } else ""
        val dates = Regex("""Check-in\nCheck-out\n([A-Za-z]{3}, [A-Za-z]{3} \d{1,2})\n([A-Za-z]{3}, [A-Za-z]{3} \d{1,2})""").find(t)
        val inTime = t.firstGroup(Regex("""(?i)Check-in time starts at (\d{1,2}:\d{2}\s*[ap]m)"""))
        val outTime = t.firstGroup(Regex("""(?i)Check-in time starts at .+\n(\d{1,2}:\d{2}\s*[ap]m)"""))
        val cost = t.firstGroup(Regex("""\nTotal\n\$?([\d,]+\.\d{2})"""))
        val tel = t.firstGroup(Regex("""Tel:\s*(\+?[\d ()\-]+)"""))
        val adults = t.firstGroup(Regex("""Adults?,\s*(\d+)"""))
        val roomIdx = lines.indexOfFirst { Regex("""^You booked \d+ rooms?\.$""", RegexOption.IGNORE_CASE).matches(it) }
        val roomLines = if (roomIdx >= 0) lines.drop(roomIdx + 1).takeWhile { !it.startsWith("Change or cancel") }.take(3) else emptyList()
        val rooms = t.firstGroup(Regex("""You booked (\d+ rooms?)\.""", RegexOption.IGNORE_CASE))
        val cancel = t.firstGroup(Regex("""(Free cancellation until .+?\(property local time\))"""))
        val reservedFor = t.firstGroup(Regex("""Reserved for (.+?)\."""))
        val notes = (roomLines + listOfNotNull(
            listOfNotNull(rooms, adults?.let { "$it adults" }).joinToString(", ").ifEmpty { null },
            cancel, reservedFor?.let { "Reserved for $it" }
        )).joinToString("; ")

        val warn = mutableListOf<String>()
        if (name.isBlank()) warn += "Could not find the hotel name"
        if (dates == null) warn += "Could not find stay dates"
        val row = LodgingRow(
            name = name,
            address = addr,
            checkInDate = dates?.groupValues?.get(1) ?: "",
            checkInTime = inTime ?: "",
            checkOutDate = dates?.groupValues?.get(2) ?: "",
            checkOutTime = outTime ?: "",
            confirmation = conf,
            phone = tel?.let { if (it.startsWith("+")) it else "+$it" } ?: "",
            cost = cost ?: "",
            notes = notes
        ).normalized(m.date)
        return ParseResult(listOf(Draft.Lodging(row, m.id, "Expedia confirmation", warn)), "Expedia")
    }
}

/** Cebu Pacific / Cebgo itinerary receipts. */
object CebuParser {
    private val SEGMENT = Regex(
        """(?m)^([A-Z]{3})-([A-Z]{3})\n([A-Z0-9]{2}\d{2,4})\n(\d{1,2} [A-Za-z]{3} \d{4}) DEPARTURE\n(\d{1,2}:\d{2}[ap]m) (.+)\n(\d{1,2} [A-Za-z]{3} \d{4}) ARRIVAL\n(\d{1,2}:\d{2}[ap]m) (.+)"""
    )

    fun parse(m: EmailMessage): ParseResult {
        if (!m.subject.contains("Itinerary Receipt", true) && !m.subject.contains("booking", true)) {
            return ParseResult.skipped("Cebu Pacific", "Not a booking confirmation")
        }
        val t = TextClean.clean(m.body)
        val segments = SEGMENT.findAll(t).toList()
        if (segments.isEmpty()) return ParseResult.unknown()
        val conf = t.firstGroup(Regex("""BOOKING REFERENCE NO\.?\n([A-Z0-9]{5,8})""")) ?: ""
        val totalText = Regex("""([A-Z]{3}) ([\d,]+\.\d{2})""").find(t.substringAfter("Payment Details", ""))?.let { "${it.groupValues[1]} ${it.groupValues[2]}" }
        val guestSection = t.substringAfter("Guest Details", "")
        val pax = Regex("""(?m)^(MR|MS|MRS|MISS|MSTR|MX)\s+(\S+)\s+(.+)$""").findAll(guestSection).toList()
        val seatsByPax = pax.mapIndexed { i, p ->
            val end = if (i + 1 < pax.size) pax[i + 1].range.first else guestSection.length
            val chunk = guestSection.substring(p.range.first, end)
            val first = p.groupValues[2].replaceFirstChar { it.uppercase() }
            first to Regex("""Seat\s*(\d{1,2}[A-K])""").findAll(chunk).map { it.groupValues[1] }.toList()
        }
        val operated = t.firstGroup(Regex("""Flight operated by:\s*(.+)"""))

        val drafts = segments.mapIndexed { i, s ->
            val from = s.groupValues[1]
            val to = s.groupValues[2]
            val flight = s.groupValues[3]
            val depDate = s.groupValues[4]
            val depTime = s.groupValues[5]
            val depName = s.groupValues[6]
            val arrTime = s.groupValues[8]
            val seats = seatsByPax.mapNotNull { (n, list) -> list.getOrNull(i)?.let { "$n $it" } }
            val airportName = depName.substringAfterLast(" - ").trim()
            val code = flight.take(2)
            // 5.11.2: the amount actually charged, in its own currency, on the booking's first flight; already paid.
            val warn = mutableListOf<String>()
            // The confirmation number already has its own column, so don't repeat it here.
            val note = listOfNotNull(
                if (i == 0 && totalText != null) "Total $totalText for the whole booking" else null,
                operated?.let { "Operated by $it" }
            ).joinToString("; ")
            val row = EventRow(
                date = depDate,
                startTime = depTime,
                endTime = arrTime,
                type = "Flight",
                title = "${Airlines.name(code)} $flight - $from > $to",
                location = "$airportName ($from)",
                address = airportName,
                flightNo = flight,
                confirmation = conf,
                notes = note,
                seat = seats.joinToString(" / "),
                cabin = "Economy",
                cost = if (i == 0) totalText?.substringAfter(' ')?.replace(",", "").orEmpty() else "",
                currency = if (i == 0) totalText?.substringBefore(' ').orEmpty() else "",
                paid = if (i == 0 && totalText != null) m.date.toString() else "",
            ).normalized(m.date)
            Draft.Event(row, m.id, "Cebu Pacific itinerary", warn)
        }
        return ParseResult(drafts, "Cebu Pacific")
    }
}

/** Best-effort rules for everything else (Southwest, American, Delta, United, Marriott, Hilton, Airbnb...). */
object GenericParser {
    private val CODES = Airlines.NAMES.keys.joinToString("|")
    private val FLIGHT_CODE = Regex("""\b($CODES)\s?(\d{2,4})\b""")
    private val FLIGHT_WORD = Regex("""(?i)\bflight\s*(?:number|no\.?|#)?\s*[:#]?\s*(\d{2,4})\b""")
    private val CONF = Regex("""(?i:confirmation|record locator|booking\s+ref(?:erence)?|reservation|PNR)\s*(?i:number|no\.?|code|#)?\s*[:#]?\s*\n?\s*([A-Z0-9]{5,8})\b""")
    private val NOT_CODES = setOf("NUMBER", "DETAILS", "CONFIRM", "CONFIRMED", "STATUS", "ACCOUNT")
    private val TIME = Regex("""(?i)\b\d{1,2}:\d{2}\s?[ap]\.?m\.?""")

    fun parse(m: EmailMessage): ParseResult {
        if (Regex("(?i)cancel").containsMatchIn(m.subject)) return ParseResult.skipped("Generic", "Cancellation email")
        val t = TextClean.clean(m.body)
        val conf = CONF.findAll(t).map { it.groupValues[1] }
            .firstOrNull { it !in NOT_CODES && (it.any { c -> c.isDigit() } || it.length == 6) } ?: ""

        val hasStay = Regex("(?i)check-?\\s?in").containsMatchIn(t) && Regex("(?i)check-?\\s?out").containsMatchIn(t)
        val stay = if (hasStay) lodging(m, t, conf) else null
        if (stay != null) return ParseResult(listOf(stay), "Generic")

        val flights = flights(m, t, conf)
        if (flights.isNotEmpty()) return ParseResult(flights, "Generic")
        return ParseResult.unknown()
    }

    private fun lodging(m: EmailMessage, t: String, conf: String): Draft? {
        fun windowAfter(label: Regex): String? = label.find(t)?.let { t.substring(it.range.last + 1).take(80) }
        val inW = windowAfter(Regex("""(?i)check-?\s?in(?:\s*date)?\s*[:\-]?""")) ?: return null
        val outW = windowAfter(Regex("""(?i)check-?\s?out(?:\s*date)?\s*[:\-]?""")) ?: return null
        val inDate = Normalize.findDate(inW, m.date) ?: return null
        val outDate = Normalize.findDate(outW, m.date) ?: return null
        val name = listOf(
            Regex("""(?i)(?:reservation|booking|stay)\s+(?:is\s+confirmed\s+)?(?:at|for)\s+(.+?)(?:\s+is\s+confirmed|\.|\s+-\s+|\s+\(|$)"""),
            Regex("""(?i)confirmed:\s*(.+?)(?:\s+-\s+|$)"""),
            Regex("""(?i)^(?:re:\s*)?(?:your\s+)?(.+?)\s+(?:reservation|booking)\s+confirm""")
        ).firstNotNullOfOrNull { m.subject.firstGroup(it) } ?: m.subject.trim()
        val typeGuess = when {
            m.from.contains("airbnb", true) -> "Airbnb"
            m.from.contains("vrbo", true) || m.from.contains("homeaway", true) -> "Vrbo"
            Regex("(?i)campground|camping|RV park|KOA").containsMatchIn(t) -> "Campground"
            Regex("(?i)hostel").containsMatchIn(t) -> "Hostel"
            else -> ""
        }
        val row = LodgingRow(
            name = name,
            checkInDate = inDate,
            checkInTime = TIME.find(inW)?.value ?: "",
            checkOutDate = outDate,
            checkOutTime = TIME.find(outW)?.value ?: "",
            confirmation = conf,
            type = typeGuess.ifEmpty { "Hotel" }
        ).normalized(m.date)
        return Draft.Lodging(row, m.id, "Email (rule-based)", listOf("Low confidence: check every field before saving"))
    }

    private fun flights(m: EmailMessage, t: String, conf: String): List<Draft> {
        // 3.5.2: a forwarded confirmation (from yourself, or filed by a rule) still names the airline's own
        // address in its quoted "From:" line or footer, e.g. "noreply@flyfrontier.com".
        val senderCode = Airlines.codeFromSender(m.from) ?: Airlines.codeFromSender(t)
        val found = LinkedHashMap<String, Int>() // flight no -> position
        FLIGHT_CODE.findAll(t).forEach { found.putIfAbsent(it.groupValues[1] + it.groupValues[2], it.range.first) }
        if (found.isEmpty() && senderCode != null) {
            FLIGHT_WORD.findAll(t).forEach { found.putIfAbsent(senderCode + it.groupValues[1], it.range.first) }
        }
        return found.entries.take(6).map { (no, pos) ->
            val window = t.substring(maxOf(0, pos - 250), minOf(t.length, pos + 450))
            val airports = Regex("""\(([A-Z]{3})\)""").findAll(window).map { it.groupValues[1] }.distinct().toList()
            val times = TIME.findAll(window).map { it.value }.toList()
            val date = Normalize.findDate(window, m.date) ?: Normalize.findDate(t, m.date) ?: ""
            val code = no.take(2)
            val route = if (airports.size >= 2) " - ${airports[0]} > ${airports[1]}" else ""
            val row = EventRow(
                date = date,
                startTime = times.getOrNull(0) ?: "",
                endTime = times.getOrNull(1) ?: "",
                type = "Flight",
                title = "${Airlines.name(code)} $no$route",
                location = airports.getOrNull(0)?.let { "($it)" } ?: "",
                flightNo = no,
                confirmation = conf
            ).normalized(m.date)
            Draft.Event(row, m.id, "Email (rule-based)", listOf("Low confidence: check date, times and airports"))
        }
    }
}

/** SevenRooms restaurant reservations (Wicked Spoon, Luchini and many Las Vegas / hotel restaurants), 3.6.1.
 *  The subject carries the venue and date ("Your Reservation at Wicked Spoon | Luis Oliver on 11/27/26"); the
 *  time and party size are read from the text when they're there. */
object SevenRoomsParser {
    private val SUBJECT = Regex("""(?i)reservation (?:at|for) (.+?)\s*\|\s*(.+?)\s+on\s+(\d{1,2}/\d{1,2}/\d{2,4})""")
    private val TIME = Regex("""(?i)\b(\d{1,2}:\d{2}\s*[ap]\.?m\.?)""")
    private val PARTY = Regex("""(?i)(?:party of|table for|guests:)\s*(\d{1,2})|(\d{1,2})\s+(?:guests|people|persons|adults)""")
    private val CONF = Regex("""(?i)(?:confirmation|reservation)\s*(?:number|no\.?|#|code)\s*[:#]?\s*([A-Z0-9-]{4,})""")

    fun parse(m: EmailMessage): ParseResult {
        if (Regex("(?i)cancel").containsMatchIn(m.subject)) return ParseResult.skipped("SevenRooms", "Cancellation email")
        val s = SUBJECT.find(m.subject) ?: return GenericParser.parse(m)
        val venue = s.groupValues[1].trim()
        val who = s.groupValues[2].trim()
        val t = TextClean.clean(m.body)
        val time = Normalize.time(TIME.find(t)?.groupValues?.get(1))
        val party = PARTY.find(t)?.let { it.groupValues[1].ifEmpty { it.groupValues[2] } }
        val conf = CONF.find(t)?.groupValues?.get(1)?.takeIf { it.any(Char::isDigit) } ?: ""
        // 3.6.2 (from the real Wicked Spoon / Luchini emails): street line, then the city line, often with a
        // "(Level 2, The Chelsea Tower)" note in front; the prepaid total and the venue phone when given.
        val lines = t.lines()
        val street = lines.indexOfFirst { Regex("""^\d+ [A-Za-z].*""").matches(it) && !Regex("""(?i)guests?|ticket""").containsMatchIn(it) }
        val address = if (street < 0) "" else listOfNotNull(lines[street],
            lines.getOrNull(street + 1)?.replace(Regex("""^\(.*?\)\s*"""), "")?.takeIf { Regex("""[A-Z]{2} \d{5}""").containsMatchIn(it) }
        ).joinToString(", ")
        // "Total" on its own line ("sub total" and "tax" come before it in the Transaction Summary).
        val cost = Regex("""(?m)^Total\s*\$([\d,]+\.\d{2})""").find(t)?.groupValues?.get(1)?.replace(",", "") ?: ""
        val phone = Regex("""\(\d{3}\) \d{3}-\d{4}""").find(t)?.value
        val meal = OpenTableParser.mealFor(time)
        val warn = if (time == null) listOf("Could not find the reservation time") else emptyList()
        val row = EventRow(
            date = s.groupValues[3],
            startTime = time ?: "",
            type = "Meal",
            title = "$meal — $venue" + (party?.let { " (Table for $it)" } ?: ""),
            location = venue,
            address = address,
            confirmation = conf,
            cost = cost,
            notes = listOfNotNull("Name: $who", phone?.let { "Phone $it" }).joinToString("; "),
        ).normalized(m.date)
        return ParseResult(listOf(Draft.Event(row, m.id, "SevenRooms confirmation", warn)), "SevenRooms")
    }
}

object EmailParsers {
    fun parse(m: EmailMessage): ParseResult {
        val from = m.from.lowercase()
        return try {
            when {
                "ihg.com" in from -> IhgParser.parse(m)
                "opentable" in from -> OpenTableParser.parse(m)
                "sevenrooms" in from -> SevenRoomsParser.parse(m)
                "flyfrontier" in from -> FrontierParser.parse(m)
                "chasetravel" in from -> ChaseTravelParser.parse(m)
                "stubhub" in from -> StubHubParser.parse(m)
                "ticketmaster" in from -> TicketmasterParser.parse(m)
                "rover.com" in from -> RoverParser.parse(m)
                "parking" in from || Regex("(?i)parking").containsMatchIn(m.subject) -> ParkingParser.parse(m)
                "expedia" in from -> ExpediaParser.parse(m)
                "cebupacific" in from -> CebuParser.parse(m)
                else -> GenericParser.parse(m).let { r ->
                    // 5.10.0: "Label: value" booking emails (tours, cars, classes) from any sender.
                    if (r.unrecognized) LabeledBookingParser.parse(m).takeUnless { it.unrecognized } ?: r else r
                }
            }.let { r -> r.copy(drafts = CostFill.fill(r.drafts, m)) }
        } catch (e: Exception) {
            ParseResult.unknown()
        }
    }
}

/** 5.11.2: a booking that came in with no cost gets the email's total (and its currency), when there's a clear one. */
object CostFill {
    fun fill(drafts: List<Draft>, m: EmailMessage): List<Draft> {
        if (drafts.size != 1) return drafts           // several bookings in one email: one total can't be split up
        val text by lazy { TextClean.clean(m.subject + "\n" + m.body) }
        return drafts.map { d -> when (d) {
            is Draft.Event -> if (d.row.cost.isNotBlank()) d else Money.findTotal(text)?.let { (n, c) ->
                d.copy(row = d.row.copy(cost = n, currency = d.row.currency.ifBlank { c }))
            } ?: d
            is Draft.Lodging -> if (d.row.cost.isNotBlank()) d else Money.findTotal(text)?.let { (n, c) ->
                d.copy(row = d.row.copy(cost = n, currency = d.row.currency.ifBlank { c }))
            } ?: d
            else -> d
        } }
    }
}
