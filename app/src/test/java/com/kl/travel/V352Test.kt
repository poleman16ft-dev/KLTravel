package com.kl.travel

import com.kl.travel.data.SheetParser
import com.kl.travel.planner.core.Draft
import com.kl.travel.planner.core.EmailMessage
import com.kl.travel.planner.core.EmailParsers
import com.kl.travel.planner.core.Normalize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

/** 3.5.2: a sheet whose date columns have no date format shows dates as day numbers ("46352"). */
class V352Test {
    @Test fun syncReadsSheetsDayNumbersAsDates() {
        assertEquals(LocalDate.of(2026, 11, 26), SheetParser.parseDate("46352"))
        assertEquals(LocalDate.of(2026, 11, 26), SheetParser.parseDate("46352.75"))
        assertEquals(LocalTime.of(18, 0), SheetParser.parseTime("0.75"))
        assertEquals(LocalTime.of(6, 5), SheetParser.parseTime(".2534722"))
        assertNull(SheetParser.parseDate("123"))      // not a 5-digit day number
        assertNull(SheetParser.parseDate("1234567"))
    }

    @Test fun eventsAndLodgingWithDayNumbersSync() {
        val warnings = mutableListOf<String>()
        val events = SheetParser.parseEvents(listOf(
            listOf("Date", "Start Time", "End Time", "Type", "Title"),
            listOf("46352", "6:00 AM", "", "Flight", "Frontier F91051"),
        ), warnings)
        assertEquals("2026-11-26", events.single().date)
        val hotels = SheetParser.parseHotels(listOf(
            listOf("Lodging Name", "Address", "Check-In Date", "Check-In Time", "Check-Out Date"),
            listOf("MGM Grand", "", "46352", "3:00 PM", "46356"),
        ), warnings)
        assertEquals("2026-11-30", hotels.single().checkOutDate)
        assertTrue(warnings.toString(), warnings.isEmpty())
    }

    @Test fun plannerReadsDayNumbersToo() {
        assertEquals("2026-11-26", Normalize.date("46352"))
        assertEquals("2026-11-26", Normalize.date("2026-11-26"))
    }

    @Test fun forwardedAirlineEmailStillFindsTheFlight() {
        val body = """
            ---------- Forwarded message ---------
            From: Frontier Airlines <noreply@flyfrontier.com>
            Subject: Your trip confirmation
            Confirmation code: ABC123
            Thu, Nov 26, 2026
            Flight 1051  Denver (DEN) 6:00 AM  ->  Las Vegas (LAS) 7:15 AM
        """.trimIndent()
        val r = EmailParsers.parse(EmailMessage("m1", "luis_o_98@hotmail.com", "Fwd: Your trip confirmation", LocalDate.of(2026, 10, 1), body))
        val d = r.drafts.single() as Draft.Event
        assertEquals("F91051", d.row.flightNo)
        assertEquals("2026-11-26", d.row.date)
        assertEquals("ABC123", d.row.confirmation)
    }
}
