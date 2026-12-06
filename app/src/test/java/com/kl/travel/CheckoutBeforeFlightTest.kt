package com.kl.travel

import com.kl.travel.data.*
import com.kl.travel.net.OriginResolver
import com.kl.travel.net.Place
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDateTime

/** 3.9.1: on a check-out-and-fly day, check-out moves before the flight to "leave the hotel by" the right time. */
class CheckoutBeforeFlightTest {
    private fun flight(date: String, time: String, no: String = "PR431") = EventEntity("f$date$time", date, time, null, "Flight",
        "PAL $no — NRT → MNL", "Tokyo Narita (NRT)", "Narita International Airport, Japan", no, "C2PWL6", null, "Flight", "")
    private fun hotel(outDate: String, outTime: String?) = HotelEntity("h1", "The Strings by InterContinental Tokyo",
        "2-16-1 Konan, Minato-ku, Tokyo", "2027-02-23", "15:00", outDate, outTime, "86582339", "+81 3-5783-1111", 981.38, "Classic Room")
    private fun out(items: List<TripItem>) = items.first { it.kind == ItemKind.HOTEL_OUT }

    @Test fun leaveTimeIsFlightMinusTwoHoursMinusTravelByTheChosenWay() {
        val transit75 = { _: TripItem, _: TripItem -> TripBuilder.Travel(75 * 60, "Transit") }
        val items = TripBuilder.build(listOf(flight("2027-02-25", "09:20")), listOf(hotel("2027-02-25", "12:00")), 120, transit75)
        val day = items.filter { it.date.toString() == "2027-02-25" }
        assertEquals(listOf(ItemKind.HOTEL_OUT, ItemKind.FLIGHT), day.map { it.kind })
        val o = day.first()
        assertEquals(LocalDateTime.of(2027, 2, 25, 6, 5), o.start)          // 9:20 - 2 h - 1 h 15 min
        assertEquals("Check out & leave: The Strings by InterContinental Tokyo", o.title)
        assertTrue(o.notes, o.notes.startsWith("Leave the hotel by 6:05 AM for your 9:20 AM flight PR431: 1 h 15 min by transit + 2 h at the airport. The hotel's check-out time is 12:00 PM."))
        assertTrue(o.notes.endsWith("Classic Room"))
    }

    @Test fun atLeastTwoHoursAtTheAirportEvenIfTheSettingIsLower() {
        val drive50 = { _: TripItem, _: TripItem -> TripBuilder.Travel(50 * 60, "Drive") }
        assertEquals(LocalDateTime.of(2027, 2, 25, 6, 30),
            out(TripBuilder.build(listOf(flight("2027-02-25", "09:20")), listOf(hotel("2027-02-25", "12:00")), 60, drive50)).start)
        assertEquals(LocalDateTime.of(2027, 2, 25, 5, 30),       // a 3-hour airport setting is kept
            out(TripBuilder.build(listOf(flight("2027-02-25", "09:20")), listOf(hotel("2027-02-25", "12:00")), 180, drive50)).start)
    }

    @Test fun unknownTravelTimeUsesAnHourAndSaysItIsAnEstimate() {
        val o = out(TripBuilder.build(listOf(flight("2027-02-25", "10:00")), listOf(hotel("2027-02-25", null))))
        assertEquals(LocalDateTime.of(2027, 2, 25, 7, 0), o.start)
        assertTrue(o.notes.contains("about 1 h to the airport (estimate)"))
    }

    @Test fun goesBeforeTheFirstMorningFlightAndNeverBeforeMidnight() {
        val two = TripBuilder.build(listOf(flight("2027-02-25", "06:00", "A1"), flight("2027-02-25", "10:30", "A2")), listOf(hotel("2027-02-25", "12:00")))
        assertEquals(LocalDateTime.of(2027, 2, 25, 3, 0), out(two).start)
        val early = TripBuilder.build(listOf(flight("2027-02-25", "01:30")), listOf(hotel("2027-02-25", "11:00")))
        assertEquals(LocalDateTime.of(2027, 2, 25, 0, 0), out(early).start)
    }

    @Test fun laterFlightsAndOtherDaysLeaveCheckOutAlone() {
        val later = out(TripBuilder.build(listOf(flight("2027-02-25", "15:00")), listOf(hotel("2027-02-25", "12:00"))))
        assertEquals(LocalDateTime.of(2027, 2, 25, 12, 0), later.start); assertEquals("Classic Room", later.notes)
        assertTrue(later.title.startsWith("Check out:"))
        val otherDay = TripBuilder.build(listOf(flight("2027-02-24", "09:20")), listOf(hotel("2027-02-25", "12:00")))
        assertEquals(LocalDateTime.of(2027, 2, 25, 12, 0), out(otherDay).start)
        val raw = TripBuilder.build(listOf(flight("2027-02-25", "09:20")), listOf(hotel("2027-02-25", "12:00")), adjustCheckouts = false)
        assertEquals(LocalDateTime.of(2027, 2, 25, 12, 0), out(raw).start)
        assertEquals(1, TripBuilder.checkoutFlightPairs(raw).size)
    }

    @Test fun theFlightStillStartsFromTheHotelAfterCheckOutMoves() {
        val items = TripBuilder.build(listOf(flight("2027-02-25", "09:20")), listOf(hotel("2027-02-25", "12:00")))
        val f = items.first { it.isFlight }
        assertEquals(Place.Address("2-16-1 Konan, Minato-ku, Tokyo"), OriginResolver.previousStop(f, items)?.place)
    }
}
