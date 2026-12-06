package com.kl.travel.planner

import com.kl.travel.planner.core.Normalize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class NormalizeTest {
    private val ref = LocalDate.of(2026, 9, 21)

    @Test fun dates() {
        assertEquals("2026-09-25", Normalize.date("2026-09-25", ref))
        assertEquals("2027-03-05", Normalize.date("3/5/2027", ref))
        assertEquals("2026-09-25", Normalize.date("9/25/26", ref))
        assertEquals("2026-09-25", Normalize.date("Sep 25, 2026", ref))
        assertEquals("2026-09-25", Normalize.date("September 25, 2026", ref))
        assertEquals("2026-09-25", Normalize.date("Friday, September 25, 2026", ref))
        assertEquals("2026-09-25", Normalize.date("25 Sep 2026", ref))
        assertEquals("2026-09-25", Normalize.date("Fri, Sep 25", ref))
        assertEquals("2026-09-26", Normalize.date("9/26", ref))
        assertEquals("2026-08-28", Normalize.date("Friday, August 28, 2026", ref))
        assertEquals("2026-06-01", Normalize.date("1st June 2026", ref))
        assertEquals("2026-09-08", Normalize.date("Sept 8, 2026", ref))
    }

    @Test fun datesWithoutYearRollToNextYearWhenPast() {
        assertEquals("2027-03-09", Normalize.date("Tue, Mar 9", LocalDate.of(2026, 9, 17)))
        assertEquals("2026-09-25", Normalize.date("Sep 25", LocalDate.of(2026, 9, 17)))
        // within 30 days back counts as this year (email about a stay that just started)
        assertEquals("2026-09-01", Normalize.date("Sep 1", LocalDate.of(2026, 9, 21)))
    }

    @Test fun badDates() {
        assertNull(Normalize.date("", ref))
        assertNull(Normalize.date("soon", ref))
        assertNull(Normalize.date("2026-13-40", ref))
        assertNull(Normalize.date("Feb 30, 2026", ref))
    }

    @Test fun times() {
        assertEquals("4:25 PM", Normalize.time("4:25 PM"))
        assertEquals("4:25 PM", Normalize.time("4:25pm"))
        assertEquals("4:25 PM", Normalize.time("16:25"))
        assertEquals("1:45 PM", Normalize.time("13:45"))
        assertEquals("7:00 AM", Normalize.time("7 am"))
        assertEquals("12:00 AM", Normalize.time("00:00"))
        assertEquals("12:30 PM", Normalize.time("12:30 p.m."))
        assertEquals("12:00 PM", Normalize.time("noon"))
        assertEquals("3:00 PM", Normalize.time("3:00 pm"))
        assertNull(Normalize.time("25:99"))
        assertNull(Normalize.time("later"))
        assertNull(Normalize.time("13:00 PM"))
    }

    @Test fun militaryTimeNoColon() {
        assertEquals("2:00 PM", Normalize.time("1400"))
        assertEquals("9:30 AM", Normalize.time("0930"))
        assertEquals("9:30 AM", Normalize.time("930"))
        assertEquals("12:00 AM", Normalize.time("0000"))
        assertEquals("12:15 AM", Normalize.time("0015"))
        assertEquals("12:00 PM", Normalize.time("1200"))
        assertEquals("11:59 PM", Normalize.time("2359"))
        assertNull(Normalize.time("2500"))
        assertNull(Normalize.time("1499"))
    }

    @Test fun costs() {
        assertEquals("118.09", Normalize.cost("118.09"))
        assertEquals("420", Normalize.cost("420"))
        assertEquals("1234.5", Normalize.cost("\$1,234.50"))
        assertEquals("0", Normalize.cost("0.00"))
        assertEquals("120.5", Normalize.cost("USD 120.50"))
        assertNull(Normalize.cost("free"))
        assertNull(Normalize.cost(""))
    }

    @Test fun flightNumbers() {
        assertEquals("WN1934", Normalize.flightNo("wn 1934"))
        assertEquals("BR49", Normalize.flightNo("BR-49"))
        assertEquals("5J561", Normalize.flightNo("5J561"))
        assertEquals("AA1348", Normalize.flightNo(" AA1348 "))
        assertNull(Normalize.flightNo("1934"))
        assertNull(Normalize.flightNo("Southwest 1934"))
    }

    @Test fun seats() {
        assertEquals("32A", Normalize.seat("32a"))
        assertEquals("Luis 32A / Sabrina 32B", Normalize.seat("Luis 32a, Sabrina 32b"))
        assertEquals("Luis 32A / Sabrina 32B", Normalize.seat("Luis 32A & Sabrina 32B"))
        assertEquals("Luis 2A / Sabrina 2B", Normalize.seat("Luis 2A and Sabrina 2B"))
        assertEquals("12C / 12D", Normalize.seat("12c; 12d"))
        assertEquals("", Normalize.seat(""))
    }

    @Test fun phones() {
        assertEquals("+1 214-741-7700", Normalize.phone("tel:+12147417700"))
        assertEquals("+1 325-692-4424", Normalize.phone("(325) 692-4424"))
        assertEquals("+1 214-741-7700", Normalize.phone("214-741-7700"))
        assertEquals("+886 2 2311 5151", Normalize.phone("+886 2 2311 5151"))
        assertEquals("+63 (8) 5017363", Normalize.phone("+63 (8) 5017363"))
        assertEquals("", Normalize.phone(""))
    }

    @Test fun findDateInFreeText() {
        assertEquals("2026-09-25", Normalize.findDate("Depart Fri, Sep 25 at 4:25 PM", ref))
        assertEquals("2026-09-25", Normalize.findDate("Check-in: Sep 25, 2026 after 4 PM", ref))
        assertNull(Normalize.findDate("nothing here", ref))
    }
}
