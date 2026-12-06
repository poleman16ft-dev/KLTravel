package com.kl.travel.planner

import com.kl.travel.planner.core.Draft
import com.kl.travel.planner.core.EmailParsers
import com.kl.travel.planner.core.SameShow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 3.6.2: King Louie's real "Vegas Thanksgiving 2026" confirmations (text as the app reads it from Outlook),
 *  which the generic reader missed or got wrong in 3.6.1. */
class VegasEmailsTest {
    private fun events(name: String) = EmailParsers.parse(Fixtures.load(name)).drafts.map { (it as Draft.Event).row }

    @Test fun frontierGivesBothFlightsWithTheirOwnDatesAndTimes() {
        val r = EmailParsers.parse(Fixtures.load("frontier_yfdh9p.txt"))
        assertEquals("Frontier", r.parser)
        val (out, back) = r.drafts.map { (it as Draft.Event).row }
        assertEquals(listOf("2026-11-26", "12:00 PM", "1:12 PM", "F91051", "Frontier F91051 - DFW > LAS", "Dallas/Ft. Worth (DFW)", "YFDH9P", "1089.92"),
            listOf(out.date, out.startTime, out.endTime, out.flightNo, out.title, out.location, out.confirmation, out.cost))
        assertEquals(listOf("2026-11-28", "2:50 PM", "7:49 PM", "F93978", "Frontier F93978 - LAS > DFW", "Las Vegas (LAS)", "YFDH9P", ""),
            listOf(back.date, back.startTime, back.endTime, back.flightNo, back.title, back.location, back.confirmation, back.cost))
        assertTrue(back.notes, back.notes.contains("Return flight") && back.notes.contains("Passengers: Luis Oliver, Sabrina Bajnauth"))
        assertEquals(2, r.drafts.size)   // the repeated "Outbound Trip" heading doesn't double anything
    }

    @Test fun frontierSecondBookingHasItsOwnReturnFlight() {
        val back = events("frontier_wcrjky.txt")[1]
        assertEquals(listOf("2026-11-28", "12:55 AM", "5:35 AM", "F91650", "WCRJKY"), listOf(back.date, back.startTime, back.endTime, back.flightNo, back.confirmation))
    }

    @Test fun chaseTravelHotel() {
        val r = EmailParsers.parse(Fixtures.load("chase_mgm.txt"))
        assertEquals("Chase Travel", r.parser)
        val h = (r.drafts.single() as Draft.Lodging).row
        assertEquals(listOf("MGM Grand Hotel & Casino", "3799 Las Vegas Blvd S Las Vegas NV 89109", "2026-11-26", "3:00 PM", "2026-11-28", "11:00 AM", "8NJM4HMP3B", "429.48", "Hotel"),
            listOf(h.name, h.address, h.checkInDate, h.checkInTime, h.checkOutDate, h.checkOutTime, h.confirmation, h.cost, h.type))
        assertEquals("Studio King, 1 King bed; 2 nights, 2 guests; Chase Travel trip ID 1031279189", h.notes)
    }

    @Test fun sevenRoomsDinnersFromTheRealEmails() {
        val ws = events("sevenrooms_wicked_spoon.txt").single()
        assertEquals(listOf("2026-11-27", "12:00 PM", "Lunch — Wicked Spoon (Table for 2)", "3708 Las Vegas Boulevard South, Las Vegas, NV 89109", "166.9", "Name: Luis Oliver; Phone (702) 698-7870"),
            listOf(ws.date, ws.startTime, ws.title, ws.address, ws.cost, ws.notes))
        val lu = events("sevenrooms_luchini.txt").single()
        assertEquals(listOf("2026-11-26", "7:00 PM", "Dinner — Luchini (Table for 2)", "3799 South Las Vegas Boulevard, Las Vegas, NV 89109", ""),
            listOf(lu.date, lu.startTime, lu.title, lu.address, lu.cost))
    }

    @Test fun theConcertFromEveryEmailBecomesOneShow() {
        val ready = events("stubhub_ready_order.txt").single()
        assertEquals(listOf("2026-11-27", "7:00 PM", "Event", "Criss Angel (2 tickets)", "Criss Angel Theater at Planet Hollywood Resort & Casino", "658045017", "341.62", "Section 202 Row A"),
            listOf(ready.date, ready.startTime, ready.type, ready.title, ready.location, ready.confirmation, ready.cost, ready.seat))
        val thanks = events("stubhub_thanks.txt").single()
        assertEquals(listOf("2026-11-27", "7:00 PM", "Criss Angel (2 tickets)", "Section 202 Row A"), listOf(thanks.date, thanks.startTime, thanks.title, thanks.seat))
        val here = events("stubhub_here.txt").single()
        assertEquals(listOf("2026-11-27", "7:00 PM", "Criss Angel"), listOf(here.date, here.startTime, here.title))
        val tm = events("ticketmaster_transfer.txt").single()
        assertEquals(listOf("2026-11-27", "7:00 PM", "Alice Cooper & Criss Angel: WELCOME TO OUR NIGHTMARE", "Criss Angel Theater at Planet Hollywood, Las Vegas, NV", "Section 202 Row A Seats 4-5"),
            listOf(tm.date, tm.startTime, tm.title, tm.location, tm.seat))
        assertEquals("Account email, not tickets", EmailParsers.parse(Fixtures.load("ticketmaster_password.txt")).skipReason)

        val all = listOf("stubhub_ready_order.txt", "stubhub_thanks.txt", "stubhub_here.txt", "ticketmaster_transfer.txt")
            .flatMap { EmailParsers.parse(Fixtures.load(it)).drafts }
        val show = (SameShow.merge(all).single() as Draft.Event).row
        assertEquals(listOf("Alice Cooper & Criss Angel: WELCOME TO OUR NIGHTMARE", "658045017", "341.62", "Section 202 Row A Seats 4-5", "Criss Angel Theater at Planet Hollywood Resort & Casino"),
            listOf(show.title, show.confirmation, show.cost, show.seat, show.location))
    }

    @Test fun differentShowsAreNotMerged() {
        val a = events("stubhub_here.txt")
        val b = events("sevenrooms_luchini.txt")
        assertEquals(2, SameShow.merge((a + b).map { Draft.Event(it, "x", "s") }).size)
    }

    /** 3.6.4: the DFW airport parking booking and its Stripe receipt: drop-off and pick-up rows, once each. */
    @Test fun airportParkingDropOffAndPickUp() {
        val (drop, pick) = events("parking_ausby.txt")
        assertEquals(listOf("2026-11-26", "9:30 AM", "Transport", "Park car — DFW Airport Parking North - Irving", "8605 N Freeport Pkwy, Irving, TX 75063", "AUS2026102423586788", "20.07", "Parking"),
            listOf(drop.date, drop.startTime, drop.type, drop.title, drop.address, drop.confirmation, drop.cost, drop.transport))
        assertTrue(drop.notes, drop.notes.startsWith("Parked until 2026-11-28 7:00 PM; Lot phone +1 214-494-1744; On-Demand Shuttle (10am - 9:30pm)"))
        assertEquals(listOf("2026-11-28", "7:00 PM", "Pick up car — DFW Airport Parking North - Irving", ""), listOf(pick.date, pick.startTime, pick.title, pick.cost))

        val receipt = EmailParsers.parse(Fixtures.load("parking_stripe_receipt.txt"))
        assertEquals("Parking", receipt.parser)
        val (rDrop, rPick) = receipt.drafts.map { (it as Draft.Event).row }
        assertEquals(listOf("2026-11-26", "9:30 AM", "Park car — DFW Airport Parking North - Irving", "20.07"), listOf(rDrop.date, rDrop.startTime, rDrop.title, rDrop.cost))
        assertEquals(listOf("2026-11-28", "7:00 PM"), listOf(rPick.date, rPick.startTime))

        val merged = SameShow.merge(EmailParsers.parse(Fixtures.load("parking_ausby.txt")).drafts + receipt.drafts).map { (it as Draft.Event).row }
        assertEquals(2, merged.size)
        assertEquals("AUS2026102423586788", merged[0].confirmation)
        assertEquals("8605 N Freeport Pkwy, Irving, TX 75063", merged[0].address)
    }

    /** 3.6.5: the Rover dog-sitting booking (in the Gmail inbox). Requests and chats aren't bookings. */
    @Test fun roverDogSitting() {
        val r = EmailParsers.parse(Fixtures.load("rover_booked.txt"))
        assertEquals("Rover", r.parser)
        val e = (r.drafts.single() as Draft.Event).row
        assertEquals(listOf("2026-11-26", "Other", "Pet sitting — Bella and Rocky with Juliana", "196.47", "Until 2026-11-28; Rover booking (sitter: Juliana)"),
            listOf(e.date, e.type, e.title, e.cost, e.notes))
        assertTrue(com.kl.travel.planner.net.ImapClient.looksLikeTravel("rover@e.rover.com", "Your stay is booked. Refer a friend and get \$20 for your next one"))
        assertEquals("Rover message or request, not a confirmed booking", EmailParsers.parse(Fixtures.load("rover_request.txt")).skipReason)
    }

    /** 3.6.5: reading a whole trip folder, an email no reader knows still becomes a row to check. */
    @Test fun unknownEmailBecomesARowToCheck() {
        val m = com.kl.travel.planner.core.EmailMessage("x", "host@example.com", "Fwd: Pool cabana for Friday", java.time.LocalDate.of(2026, 10, 25),
            "Hi Luis, your cabana is set for Friday, Nov 27, 2026 at 11 AM.")
        val d = com.kl.travel.planner.core.Fallback.draft(m) as Draft.Event
        assertEquals(listOf("2026-11-27", "Other", "Pool cabana for Friday", "From host@example.com"), listOf(d.row.date, d.row.type, d.row.title, d.row.notes))
        assertTrue(d.notes.single().contains("check"))
    }
}
