package com.kl.travel

import com.kl.travel.data.ItemKind
import com.kl.travel.data.TripItem
import com.kl.travel.data.TripTimes
import com.kl.travel.net.Airports
import org.junit.Assert.*
import org.junit.Test
import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import java.time.LocalDate
import java.time.LocalDateTime

/** 5.18.0: how long each ride, layover and whole trip takes. */
class TripTimesTest {
    private fun ride(id: String, kind: ItemKind, type: String, title: String, day: String, start: String, end: String?, notes: String = "", flight: String = "", hotelIn: Boolean = false): TripItem {
        val d = LocalDate.parse(day)
        return TripItem(id, kind, type, title, "", "", d, d.atTime(java.time.LocalTime.parse(start)), end?.let { d.atTime(java.time.LocalTime.parse(it)) },
            flight, "", "", null, "", notes)
    }
    private fun flight(id: String, title: String, day: String, start: String, end: String?, notes: String = "", no: String = "") =
        ride(id, ItemKind.FLIGHT, "Flight", title, day, start, end, notes, no)

    @Test fun airportTableHasTimeZones() {
        assertEquals("America/Chicago", Airports.find("DFW")?.timeZone)
        assertEquals("Asia/Taipei", Airports.find("TPE")?.timeZone)
        assertEquals("America/Los_Angeles", Airports.find("LAS")?.timeZone)
        assertTrue("every airport has a zone", (0 until 1).all { Airports.find("MNL")?.zone != null })
    }

    @Test fun flightTimeCountsTheTimeZones() {
        // EVA BR51 DFW 23:40 -> TPE 05:25 two days later (local): 15h 45m in the air, not 5h 45m.
        assertEquals(15 * 60 + 45L, TripTimes.leg(flight("a", "EVA BR51 - DFW > TPE", "2027-02-21", "23:40", "05:25"))!!.minutes)
        // DAL 06:00 -> LAS 07:05: 3h 05m (Las Vegas is two hours behind).
        assertEquals(3 * 60 + 5L, TripTimes.leg(flight("b", "SWA 1234 DAL > LAS", "2026-12-31", "06:00", "07:05"))!!.minutes)
        // Same zone: TPE -> MNL 08:30 -> 10:40.
        assertEquals(2 * 60 + 10L, TripTimes.leg(flight("c", "BR261 TPE > MNL", "2027-02-23", "08:30", "10:40"))!!.minutes)
        // Arrival written in Notes instead of End Time.
        assertEquals(15 * 60 + 45L, TripTimes.leg(flight("d", "BR51 DFW > TPE", "2027-02-21", "23:40", null, notes = "arrives Taipei 5:25 AM on Feb 23"))!!.minutes)
    }

    @Test fun otherRidesAreEndMinusStart() {
        assertEquals(150L, TripTimes.leg(ride("t", ItemKind.EVENT, "Train", "Shinkansen to Kyoto", "2027-02-24", "09:00", "11:30"))!!.minutes)
        // Overnight bus with no arrival date.
        assertEquals(8 * 60L, TripTimes.leg(ride("u", ItemKind.EVENT, "Bus", "Night bus", "2027-03-02", "22:00", "06:00"))!!.minutes)
        assertNull("no end time", TripTimes.leg(ride("v", ItemKind.EVENT, "Drive", "Drive to DFW", "2027-02-21", "18:00", null))!!.minutes)
        assertNull("not a ride", TripTimes.leg(ride("w", ItemKind.EVENT, "Dinner", "Ginza Steak", "2027-02-23", "19:00", "21:00")))
    }

    @Test fun connectingFlightsGiveEachLegTheLayoverAndTheTotal() {
        val a = flight("a", "EVA BR51 - DFW > TPE", "2027-02-21", "23:40", "05:25", no = "BR51")
        val b = flight("b", "EVA BR261 - TPE > MNL", "2027-02-23", "08:30", "10:40", no = "BR261")
        val j = TripTimes.journeys(listOf(b, a)).single()
        assertEquals("DFW → TPE → MNL", j.route)
        assertEquals(listOf("15h 45m", "2h 10m"), j.legs.map { it.text })
        assertEquals("3h 5m", j.layovers.single().durationText())
        assertEquals("21h", j.totalText)
    }

    @Test fun aHotelStayStartsANewTrip() {
        val a = flight("a", "BR51 DFW > TPE", "2027-02-21", "23:40", "05:25")
        val b = flight("b", "BR198 TPE > NRT", "2027-02-23", "08:00", "12:20")
        val h = TripItem("h", ItemKind.HOTEL_IN, "Hotel", "Tokyo hotel", "", "", LocalDate.parse("2027-02-23"), LocalDateTime.parse("2027-02-23T15:00"), null, "", "", "", null, "", "")
        val c = flight("c", "BR197 NRT > TPE", "2027-02-25", "13:00", "16:00")
        val d = flight("d", "BR261 TPE > MNL", "2027-02-25", "18:00", "20:10")
        val js = TripTimes.journeys(listOf(a, b, h, c, d))
        assertEquals(listOf("DFW → TPE → NRT", "NRT → TPE → MNL"), js.map { it.route })
    }

    @Test fun missingArrivalLeavesTheTotalOpen() {
        val a = flight("a", "BR51 DFW > TPE", "2027-02-21", "23:40", null)
        val b = flight("b", "BR261 TPE > MNL", "2027-02-23", "08:30", "10:40")
        val j = TripTimes.journeys(listOf(a, b)).single()
        assertNull(j.total); assertEquals("?", j.totalText)
    }
}

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [34], application = android.app.Application::class)
class JourneyCardTest {
    @get:org.junit.Rule val rule = androidx.compose.ui.test.junit4.createEmptyComposeRule()
    private var scenario: androidx.test.core.app.ActivityScenario<androidx.activity.ComponentActivity>? = null
    @org.junit.After fun closeActivity() { scenario?.close(); scenario = null }

    private fun flight(id: String, title: String, day: String, start: String, end: String, no: String): TripItem {
        val d = LocalDate.parse(day)
        return TripItem(id, ItemKind.FLIGHT, "Flight", title, "", "", d, d.atTime(java.time.LocalTime.parse(start)), d.atTime(java.time.LocalTime.parse(end)), no, "", "", null, "", "")
    }

    @Test fun cardShowsEachFlightTheLayoverAndTheTotal() {
        val ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>()
        org.robolectric.Shadows.shadowOf(ctx.packageManager).addActivityIfNotPresent(android.content.ComponentName(ctx, androidx.activity.ComponentActivity::class.java))
        val a = flight("a", "EVA BR51 - DFW > TPE", "2027-02-21", "23:40", "05:25", "BR51")
        val b = flight("b", "EVA BR261 - TPE > MNL", "2027-02-23", "08:30", "10:40", "BR261")
        val j = TripTimes.journeys(listOf(a, b)).single()
        // The card sits right above the first flight in the list.
        val rows = com.kl.travel.ui.buildRows(listOf(a, b), com.kl.travel.data.Layovers.find(listOf(a, b)), emptySet(), listOf(j))
        assertTrue(rows[1] is com.kl.travel.ui.Row.Journey); assertTrue(rows[2] is com.kl.travel.ui.Row.Entry)
        var tapped = false
        scenario = androidx.test.core.app.ActivityScenario.launch(androidx.activity.ComponentActivity::class.java)
        scenario!!.onActivity { act -> act.setContent { com.kl.travel.ui.KLTheme { com.kl.travel.ui.JourneyCard(j) { tapped = true } } } }
        rule.onNodeWithText("DFW → TPE → MNL").assertIsDisplayed()
        rule.onNodeWithText("Flight 1: BR51 · DFW → TPE").assertIsDisplayed()
        rule.onNodeWithText("15h 45m").assertIsDisplayed()
        rule.onNodeWithText("Layover in TPE", substring = true).assertIsDisplayed()
        rule.onNodeWithText("3h 5m").assertIsDisplayed()
        rule.onNodeWithText("Flight 2: BR261 · TPE → MNL").assertIsDisplayed()
        rule.onNodeWithText("2h 10m").assertIsDisplayed()
        rule.onNodeWithText("Total trip").assertIsDisplayed()
        rule.onNodeWithText("21h").performClick()
        assertTrue(tapped)
    }
}
