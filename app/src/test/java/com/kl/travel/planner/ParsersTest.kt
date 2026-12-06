package com.kl.travel.planner

import com.kl.travel.planner.core.Draft
import com.kl.travel.planner.core.EmailParsers
import com.kl.travel.planner.core.LodgingRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ParsersTest {
    private fun lodging(name: String): LodgingRow {
        val r = EmailParsers.parse(Fixtures.load(name))
        assertEquals(1, r.drafts.size)
        return (r.drafts[0] as Draft.Lodging).row
    }

    @Test fun ihgHotelIndigoMatchesTheRowAlreadyInTheWeddingSheet() {
        val row = lodging("ihg_hotel_indigo.txt")
        assertEquals("Hotel Indigo Dallas Downtown", row.name)
        assertEquals("1933 Main Street, Dallas, TX 75201", row.address)
        assertEquals("2026-09-25", row.checkInDate)
        assertEquals("3:00 PM", row.checkInTime)
        assertEquals("2026-09-26", row.checkOutDate)
        assertEquals("12:00 PM", row.checkOutTime)
        assertEquals("61770838", row.confirmation)
        assertEquals("+1 214-741-7700", row.phone)
        assertEquals("0", row.cost)
        assertEquals("Anniversary Free Night Flex rate; 1 King Bed Standard; 1 Room, 2 Adults; Luis Oliver primary", row.notes)
        assertEquals("Hotel", row.type)
        assertTrue(row.problems().isEmpty())
    }

    @Test fun ihgMarketingIsSkipped() {
        val r = EmailParsers.parse(Fixtures.load("ihg_marketing.txt"))
        assertTrue(r.drafts.isEmpty())
        assertNotNull(r.skipReason)
        assertTrue(!r.unrecognized)
    }

    @Test fun openTableReservationMatchesTheRowInTheWeddingSheetStyle() {
        val r = EmailParsers.parse(Fixtures.load("opentable_copper_creek.txt"))
        assertEquals(1, r.drafts.size)
        val row = (r.drafts[0] as Draft.Event).row
        assertEquals("2026-08-28", row.date)
        assertEquals("7:30 PM", row.startTime)
        assertEquals("Meal", row.type)
        assertEquals("Dinner — Copper Creek Fine Texas Dining (Table for 4)", row.title)
        assertEquals("Copper Creek Fine Texas Dining", row.location)
        assertEquals("4401 Loop 322 Abilene, TX 79602", row.address)
        assertEquals("246983", row.confirmation)
        assertEquals("Name: luis oliver; Phone (325) 692-4424", row.notes) // the source line already says "OpenTable confirmation"
        assertTrue(row.problems().isEmpty())
    }

    @Test fun openTableCancellationIsSkipped() {
        val r = EmailParsers.parse(Fixtures.load("opentable_cancellation.txt"))
        assertTrue(r.drafts.isEmpty())
        assertEquals("Cancellation email", r.skipReason)
    }

    @Test fun mealNamesFollowTheTime() {
        assertEquals("Breakfast", com.kl.travel.planner.core.OpenTableParser.mealFor("8:00 AM"))
        assertEquals("Lunch", com.kl.travel.planner.core.OpenTableParser.mealFor("12:30 PM"))
        assertEquals("Lunch", com.kl.travel.planner.core.OpenTableParser.mealFor("2:59 PM"))
        assertEquals("Dinner", com.kl.travel.planner.core.OpenTableParser.mealFor("3:00 PM"))
        assertEquals("Dinner", com.kl.travel.planner.core.OpenTableParser.mealFor("7:30 PM"))
        assertEquals("Meal", com.kl.travel.planner.core.OpenTableParser.mealFor(null))
    }

    @Test fun expediaHotel() {
        val row = lodging("expedia_sweet_home.txt")
        assertEquals("Sweet Home Boutique Hotel", row.name)
        assertEquals("Corner J. Borja & Remolador Street, Tagbilaran, Bohol, 6300 Philippines", row.address)
        assertEquals("2027-03-09", row.checkInDate)
        assertEquals("2:00 PM", row.checkInTime)
        assertEquals("2027-03-12", row.checkOutDate)
        assertEquals("12:00 PM", row.checkOutTime)
        assertEquals("73546751899457", row.confirmation)
        assertEquals("227.28", row.cost)
        assertEquals("+63 (8) 5017363", row.phone)
        assertTrue(row.notes.contains("Business Suite"))
        assertTrue(row.notes.contains("Free Breakfast"))
        assertTrue(row.notes.contains("1 room, 2 adults"))
        assertTrue(row.notes.contains("Reserved for luis oliver"))
        assertEquals("Hotel", row.type)
        assertTrue(row.problems().isEmpty())
    }

    @Test fun expediaNonHotelIsNotGuessed() {
        val r = EmailParsers.parse(Fixtures.load("expedia_flight_other.txt"))
        assertTrue(r.drafts.isEmpty())
        assertNotNull(r.skipReason)
    }

    @Test fun cebuFlightWithTwoTravellers() {
        val r = EmailParsers.parse(Fixtures.load("cebu_ojhwvm.txt"))
        assertEquals(1, r.drafts.size)
        val row = (r.drafts[0] as Draft.Event).row
        assertEquals("2027-03-09", row.date)
        assertEquals("1:35 PM", row.startTime)
        assertEquals("3:20 PM", row.endTime)
        assertEquals("Flight", row.type)
        assertEquals("Cebgo DG6887 - ENI > TAG", row.title)
        assertEquals("El Nido Airport (ENI)", row.location)
        assertEquals("DG6887", row.flightNo)
        assertEquals("OJHWVM", row.confirmation)
        assertEquals("Luis 2A / Sabrina 2B", row.seat)
        assertEquals("Economy", row.cabin)
        // 5.11.2: the amount charged, in pesos, paid (it was charged on booking).
        assertEquals("19430.64", row.cost); assertEquals("PHP", row.currency); assertTrue(row.paid.isNotBlank())
        assertTrue(row.notes.contains("PHP 19,430.64"))
        assertFalse(row.notes.contains(row.confirmation)) // confirmation # already has its own column
        assertTrue(row.problems().isEmpty())
    }

    @Test fun cebuConnectingFlightsGetOneRowEachWithTheirOwnSeat() {
        val r = EmailParsers.parse(Fixtures.load("cebu_two_segments.txt"))
        assertEquals(2, r.drafts.size)
        val a = (r.drafts[0] as Draft.Event).row
        val b = (r.drafts[1] as Draft.Event).row
        assertEquals("5J561", a.flightNo)
        assertEquals("Sam 12C", a.seat)
        assertEquals("DG6811", b.flightNo)
        assertEquals("Sam 3D", b.seat)
        assertEquals("Cebu Pacific 5J561 - MNL > CEB", a.title)
        assertEquals("2026-11-01", b.date)
    }

    @Test fun genericFlightFindsTheBasics() {
        val r = EmailParsers.parse(Fixtures.load("generic_southwest.txt"))
        assertEquals(1, r.drafts.size)
        val d = r.drafts[0] as Draft.Event
        assertEquals("WN1934", d.row.flightNo)
        assertEquals("X7K2QP", d.row.confirmation)
        assertEquals("2026-09-25", d.row.date)
        assertEquals("4:25 PM", d.row.startTime)
        assertEquals("5:50 PM", d.row.endTime)
        assertTrue(d.row.title.contains("CMH > DAL"))
        assertTrue("generic results must warn about low confidence", d.notes.isNotEmpty())
    }

    @Test fun genericHotelFindsTheBasics() {
        val r = EmailParsers.parse(Fixtures.load("generic_marriott.txt"))
        assertEquals(1, r.drafts.size)
        val row = (r.drafts[0] as Draft.Lodging).row
        assertEquals("Courtyard Dallas Downtown", row.name)
        assertEquals("2026-09-25", row.checkInDate)
        assertEquals("4:00 PM", row.checkInTime)
        assertEquals("2026-09-26", row.checkOutDate)
        assertEquals("11:00 AM", row.checkOutTime)
        assertEquals("88812345", row.confirmation)
        assertEquals("Hotel", row.type)
    }

    @Test fun genericLodgingGuessesAirbnbFromTheSender() {
        val row = lodging("generic_airbnb.txt")
        assertEquals("Casa del Sol", row.name)
        assertEquals("HMXQ7RST", row.confirmation)
        assertEquals("Airbnb", row.type)
    }

    @Test fun genericLodgingGuessesCampgroundFromTheBody() {
        val row = lodging("generic_campground.txt")
        assertEquals("Pinewood Campground", row.name)
        assertEquals("Campground", row.type)
    }

    @Test fun unrelatedMailIsUnrecognizedSoTheAiFallbackCanTry() {
        val r = EmailParsers.parse(Fixtures.load("generic_unknown.txt"))
        assertTrue(r.drafts.isEmpty())
        assertTrue(r.unrecognized)
        assertNull(r.skipReason)
    }

    @Test fun keysDistinguishRowsButMatchTheSameRow() {
        val a = EmailParsers.parse(Fixtures.load("cebu_two_segments.txt")).drafts
        assertTrue(a[0].key() != a[1].key())
        assertEquals(a[0].key(), EmailParsers.parse(Fixtures.load("cebu_two_segments.txt")).drafts[0].key())
    }
}
