package com.kl.travel.planner

import com.kl.travel.planner.core.EventRow
import com.kl.travel.planner.core.Links
import com.kl.travel.planner.core.LodgingRow
import com.kl.travel.planner.core.Schema
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ModelsTest {
    private val ref = LocalDate.of(2026, 9, 21)

    @Test fun cellCountsMatchTheTemplate() {
        assertEquals(Schema.EVENT_HEADERS.size, EventRow().toCells().size)
        assertEquals(Schema.LODGING_HEADERS.size, LodgingRow().toCells().size)
        assertEquals("5.11.0: + Currency, Paid; 5.12.0: + Status", 18, Schema.EVENT_HEADERS.size)
        assertEquals(14, Schema.LODGING_HEADERS.size)
    }

    @Test fun eventCellsAreInTemplateOrder() {
        val row = EventRow(
            date = "2026-09-25", startTime = "4:25 PM", endTime = "5:50 PM", type = "Flight", title = "T", location = "L", address = "A",
            flightNo = "WN1934", confirmation = "C", cost = "1", transport = "Drive", notes = "N", seat = "S", aircraft = "AC", cabin = "First"
        )
        val idx = Schema.EVENT_HEADERS.withIndex().associate { it.value to it.index }
        val cells = row.toCells()
        assertEquals("2026-09-25", cells[idx["Date"]!!])
        assertEquals("4:25 PM", cells[idx["Start Time"]!!])
        assertEquals("Flight", cells[idx["Type"]!!])
        assertEquals("WN1934", cells[idx["Flight #"]!!])
        assertEquals("C", cells[idx["Confirmation #"]!!])
        assertEquals("1", cells[idx["Cost"]!!])
        assertEquals("Drive", cells[idx["Transport"]!!])
        assertEquals("N", cells[idx["Notes"]!!])
        assertEquals("S", cells[idx["Seat"]!!])
        assertEquals("AC", cells[idx["Aircraft"]!!])
        assertEquals("First", cells[idx["Cabin"]!!])
    }

    @Test fun lodgingCellsAreInTemplateOrder() {
        val row = LodgingRow("Name", "Addr", "2026-09-25", "3:00 PM", "2026-09-26", "12:00 PM", "CONF", "+1 214-741-7700", "118.09", "note", "https://example.com", "Airbnb")
        val idx = Schema.LODGING_HEADERS.withIndex().associate { it.value to it.index }
        val cells = row.toCells()
        assertEquals("Name", cells[idx["Lodging Name"]!!])
        assertEquals("2026-09-25", cells[idx["Check-In Date"]!!])
        assertEquals("12:00 PM", cells[idx["Check-Out Time"]!!])
        assertEquals("CONF", cells[idx["Confirmation #"]!!])
        assertEquals("+1 214-741-7700", cells[idx["Phone"]!!])
        assertEquals("118.09", cells[idx["Cost"]!!])
        assertEquals("https://example.com", cells[idx["Website"]!!])
        assertEquals("Airbnb", cells[idx["Type"]!!])
    }

    @Test fun eventNormalizationCleansUserInput() {
        val n = EventRow(
            date = "9/25/2026", startTime = "4:25pm", endTime = "5:50 pm", type = "flight", title = "  Southwest  ",
            flightNo = "wn 1934", cost = "$118.09", seat = "luis 12a, sabrina 12b", cabin = "economy", transport = "drive"
        ).normalized(ref)
        assertEquals("2026-09-25", n.date)
        assertEquals("4:25 PM", n.startTime)
        assertEquals("5:50 PM", n.endTime)
        assertEquals("Flight", n.type)
        assertEquals("Southwest", n.title)
        assertEquals("WN1934", n.flightNo)
        assertEquals("118.09", n.cost)
        assertEquals("luis 12A / sabrina 12B", n.seat)
        assertEquals("Economy", n.cabin)
        assertEquals("Drive", n.transport)
        assertTrue(n.problems().isEmpty())
    }

    @Test fun eventProblems() {
        val p = EventRow(date = "someday", title = "", startTime = "??", cost = "lots", flightNo = "x").normalized(ref).problems()
        assertTrue(p.any { it.startsWith("Date not recognized") })
        assertTrue(p.contains("Title is required"))
        assertTrue(p.any { it.startsWith("Start time") })
        assertTrue(p.contains("Cost must be a number"))
        assertTrue(p.any { it.startsWith("Flight #") })
        assertTrue(EventRow(title = "x").normalized(ref).problems().contains("Date is required"))
    }

    @Test fun flightNumberImpliesFlightType() {
        assertEquals("Flight", EventRow(type = "", flightNo = "AA1348", date = "2026-09-27", title = "x").normalized(ref).type)
    }

    @Test fun lodgingProblems() {
        val ok = LodgingRow(name = "H", checkInDate = "9/25/2026", checkOutDate = "9/26/2026").normalized(ref)
        assertTrue(ok.problems().isEmpty())
        val bad = LodgingRow(name = "H", checkInDate = "9/26/2026", checkOutDate = "9/25/2026").normalized(ref)
        assertTrue(bad.problems().contains("Check-out is before check-in"))
        assertTrue(LodgingRow().problems().contains("Lodging name is required"))
    }

    @Test fun lodgingTypeDefaultsToHotelAndCanonicalizes() {
        assertEquals("Hotel", LodgingRow().normalized(ref).type)
        assertEquals("Campground", LodgingRow(type = "campground").normalized(ref).type)
        assertEquals("RV Park", LodgingRow(type = "rv park").normalized(ref).type)
    }

    @Test fun links() {
        assertEquals("1MJ4WKVJwA5wH8YEtU49SzjKEl8cdId8kQz94jEKgKLo",
            Links.sheetId("https://docs.google.com/spreadsheets/d/1MJ4WKVJwA5wH8YEtU49SzjKEl8cdId8kQz94jEKgKLo/edit?gid=0#gid=0"))
        assertEquals("1MJ4WKVJwA5wH8YEtU49SzjKEl8cdId8kQz94jEKgKLo", Links.sheetId("1MJ4WKVJwA5wH8YEtU49SzjKEl8cdId8kQz94jEKgKLo"))
        assertEquals(null, Links.sheetId("https://example.com"))
        assertEquals("https://www.google.com/travel/flights?q=Flights+from+CMH+to+DAL+on+2026-09-25",
            Links.flightsSearch("Southwest WN1934 - CMH > DAL", "2026-09-25"))
        assertEquals("https://www.google.com/travel/search?q=Hotels+in+Dallas+2026-09-25+to+2026-09-26",
            Links.hotelsSearch("Hotel", "Dallas", "2026-09-25", "2026-09-26"))
        assertEquals("https://www.google.com/travel/search?q=Campgrounds+in+Dallas+2026-09-25+to+2026-09-26",
            Links.hotelsSearch("Campground", "Dallas", "2026-09-25", "2026-09-26"))
    }

    /** v1.7.60: "Manage booking" -- a saved Website always wins (even over a recognized chain, same rule
     *  the template's own help text documents), then a recognized chain's own page, then a plain search. */
    @Test fun manageBookingUrlPriority() {
        assertEquals("https://example.com/my-stay", Links.manageBookingUrl("Hotel Indigo Dallas", "example.com/my-stay"))
        assertEquals("https://www.marriott.com/reservation/lookupReservation.mi", Links.manageBookingUrl("Dallas Marriott Downtown", ""))
        assertEquals("https://www.hilton.com/en/book/reservation/find/", Links.manageBookingUrl("Hampton Inn Dallas", ""))
        assertEquals("https://www.google.com/search?q=Luis%27s+Casa+official+website", Links.manageBookingUrl("Luis's Casa", ""))
        // An independent property whose name happens to contain a too-generic brand substring isn't misread.
        assertEquals("https://www.google.com/search?q=Solaire+Resort+%26+Casino+official+website",
            Links.manageBookingUrl("Solaire Resort & Casino", ""))
    }
}

class SearchDepthTest {
    @org.junit.Test fun presetsAndEntireDepth() {
        val d = com.kl.travel.planner.net.SearchDepth.of(365, 150)
        org.junit.Assert.assertEquals(1500, d.scanLimit)
        org.junit.Assert.assertFalse(d.entire)
        val e = com.kl.travel.planner.net.SearchDepth.ENTIRE
        org.junit.Assert.assertNull(e.sinceDays)
        org.junit.Assert.assertTrue(e.entire)
        org.junit.Assert.assertEquals("3 years", com.kl.travel.planner.net.SearchDepth.daysLabel(1095))
    }
}
