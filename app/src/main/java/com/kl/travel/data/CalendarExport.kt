package com.kl.travel.data

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZonedDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/**
 * Trip entries as calendar events. Times in the sheet are the local time where the event happens, so they are
 * written as "floating" times (no time zone): a 7:00 PM dinner in Tokyo shows at 7:00 PM, the way a printed
 * itinerary reads. Entries with no start time become all-day events.
 */
object CalendarExport {
    private val DT = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss")
    private val D = DateTimeFormatter.ofPattern("yyyyMMdd")

    data class Event(val title: String, val start: LocalDateTime?, val end: LocalDateTime?, val date: LocalDate,
                     val location: String, val description: String)

    fun event(i: TripItem): Event {
        val start = i.start
        // No end time: flights and transport get 1 hour, everything else 1 hour too, so it shows as a block.
        val end = i.end?.takeIf { start == null || it.isAfter(start) } ?: start?.plusHours(1)
        val desc = listOfNotNull(
            i.flight.takeIf { it.isNotBlank() }?.let { "Flight $it" },
            i.seat.takeIf { it.isNotBlank() }?.let { "Seat $it" },
            i.confirmation.takeIf { it.isNotBlank() }?.let { "Confirmation $it" },
            i.phone.takeIf { it.isNotBlank() }?.let { "Phone $it" },
            i.notes.takeIf { it.isNotBlank() },
        ).joinToString("\n")
        return Event(i.title, start, end, i.date, i.address.ifBlank { i.location }, desc)
    }

    /** A whole trip as an .ics file (RFC 5545). */
    fun ics(tripName: String, items: List<TripItem>, now: ZonedDateTime = ZonedDateTime.now(ZoneOffset.UTC)): String {
        val stamp = now.withZoneSameInstant(ZoneOffset.UTC).format(DT) + "Z"
        val sb = StringBuilder()
        fun line(s: String) { sb.append(fold(s)).append("\r\n") }
        line("BEGIN:VCALENDAR"); line("VERSION:2.0"); line("PRODID:-//KL Ventures//KL Travel//EN")
        line("CALSCALE:GREGORIAN"); line("X-WR-CALNAME:${esc(tripName.ifBlank { "Trip" })}")
        items.sortedBy { it.sortKey }.forEach { i ->
            val e = event(i)
            line("BEGIN:VEVENT")
            line("UID:${i.id}@kltravel")
            line("DTSTAMP:$stamp")
            if (e.start != null) {
                line("DTSTART:${e.start.format(DT)}")
                line("DTEND:${(e.end ?: e.start.plusHours(1)).format(DT)}")
            } else {
                line("DTSTART;VALUE=DATE:${e.date.format(D)}")
                line("DTEND;VALUE=DATE:${e.date.plusDays(1).format(D)}")
            }
            line("SUMMARY:${esc(e.title)}")
            if (e.location.isNotBlank()) line("LOCATION:${esc(e.location)}")
            if (e.description.isNotBlank()) line("DESCRIPTION:${esc(e.description)}")
            line("END:VEVENT")
        }
        line("END:VCALENDAR")
        return sb.toString()
    }

    internal fun esc(s: String) = s.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,").replace("\r", "").replace("\n", "\\n")

    /** Lines longer than 75 octets are folded with CRLF + space, as RFC 5545 requires. */
    internal fun fold(s: String): String {
        val bytes = s.toByteArray(Charsets.UTF_8)
        if (bytes.size <= 75) return s
        val out = StringBuilder(); var count = 0
        for (ch in s) {
            val n = ch.toString().toByteArray(Charsets.UTF_8).size
            if (count + n > 75) { out.append("\r\n "); count = 1 }
            out.append(ch); count += n
        }
        return out.toString()
    }
}
