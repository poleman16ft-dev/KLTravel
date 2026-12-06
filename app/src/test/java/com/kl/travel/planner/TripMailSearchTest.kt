package com.kl.travel.planner

import androidx.test.core.app.ApplicationProvider
import com.kl.travel.planner.core.Draft
import com.kl.travel.planner.core.EventRow
import com.kl.travel.planner.core.LodgingRow
import com.kl.travel.planner.data.Store
import com.kl.travel.planner.net.TripMailSearch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class TripMailSearchTest {
    private fun ev(date: String) = Draft.Event(EventRow(date = date, title = "e$date"), "m", "src")
    private fun stay(inn: String, out: String) = Draft.Lodging(LodgingRow(name = "h$inn", checkInDate = inn, checkOutDate = out), "m", "src")

    @Test fun keepsOnlyBookingsInsideTheTrip() {
        val drafts = listOf(ev("2027-03-01"), ev("2027-03-10"), ev("2027-02-28"), ev(""), stay("2027-02-27", "2027-03-02"), stay("2027-03-11", "2027-03-12"))
        val (kept, out) = TripMailSearch.keepTripDates(drafts, "2027-03-01", "2027-03-10")
        assertEquals(2, out)
        assertEquals(listOf("e2027-03-01", "e2027-03-10", "e"), kept.filterIsInstance<Draft.Event>().map { it.row.title })
        assertEquals(listOf("h2027-02-27"), kept.filterIsInstance<Draft.Lodging>().map { it.row.name })   // overlapping stay counts
        assertEquals(drafts to 0, TripMailSearch.keepTripDates(drafts, "", ""))                       // no trip dates: keep all
    }

    @Test fun roundTripsAndIsRememberedPerTrip() {
        val s = TripMailSearch("acc1", "AAMk=", "Travel/Lisbon 2027", "Memmo", everyEmail = false)
        assertEquals(s, TripMailSearch.decode(s.encode()))
        assertNull(TripMailSearch.decode("not json")); assertNull(TripMailSearch.decode(null))
        val store = Store(ApplicationProvider.getApplicationContext())
        store.setTripMailSearch("sheetA", s)
        assertEquals(s, Store(ApplicationProvider.getApplicationContext()).tripMailSearch("sheetA"))
        assertNull(store.tripMailSearch("sheetB"))
    }

    @Test fun keywordMatchesSubjectSenderOrText() {
        assertTrue(TripMailSearch.matches("", "a", "b", "c"))
        assertTrue(TripMailSearch.matches("lisbon", "x@y.com", "Trip to LISBON", ""))
        assertTrue(TripMailSearch.matches("memmo", "res@memmohotels.com", "", ""))
        assertFalse(TripMailSearch.matches("porto", "x", "Lisbon", "tram"))
    }
}
