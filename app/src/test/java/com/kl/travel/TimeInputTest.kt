package com.kl.travel

import com.kl.travel.data.SheetParser
import com.kl.travel.planner.core.EventRow
import com.kl.travel.planner.core.Normalize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalTime

/** 3.7.1: King Louie typed "815am" and "815 am" and the app didn't recognize them. Every way of writing a time
 *  -- am/pm with or without a space, with or without the colon, and 24-hour (military) time -- now works. */
class TimeInputTest {
    private val cases = mapOf(
        "815am" to "8:15 AM", "815 am" to "8:15 AM", "815AM" to "8:15 AM", "8:15am" to "8:15 AM", "8:15 am" to "8:15 AM",
        "0815am" to "8:15 AM", "8.15pm" to "8:15 PM", "1230pm" to "12:30 PM", "1230 am" to "12:30 AM", "12pm" to "12:00 PM",
        "8 pm" to "8:00 PM", "8pm" to "8:00 PM", "8p" to "8:00 PM", "8:15 a.m." to "8:15 AM", "8:15:00 PM" to "8:15 PM",
        "0815" to "8:15 AM", "815" to "8:15 AM", "1715" to "5:15 PM", "17:15" to "5:15 PM", "0000" to "12:00 AM", "23:59" to "11:59 PM",
        "noon" to "12:00 PM", "midnight" to "12:00 AM", " 7:05 PM " to "7:05 PM",
    )

    @Test fun everyWayOfWritingATime() {
        cases.forEach { (typed, want) -> assertEquals(typed, want, Normalize.time(typed)) }
    }

    @Test fun nonsenseIsStillRejected() {
        listOf("1315pm", "2460", "99", "abc", "8:75 am").forEach { assertNull(it, Normalize.time(it)) }
        assertNull(Normalize.time("Flight 2026 at the gate"))
    }

    @Test fun theFormAcceptsThemWithNoProblem() {
        val row = EventRow(date = "2026-11-26", startTime = "815am", endTime = "1715", title = "Test", type = "Activity").normalized()
        assertEquals("8:15 AM", row.startTime); assertEquals("5:15 PM", row.endTime)
        assertTrue(row.problems().toString(), row.problems().none { it.contains("time") })
    }

    @Test fun travelSyncReadsThemToo() {
        assertEquals(LocalTime.of(8, 15), SheetParser.parseTime("815am"))
        assertEquals(LocalTime.of(8, 15), SheetParser.parseTime("815 am"))
        assertEquals(LocalTime.of(17, 15), SheetParser.parseTime("1715"))
        assertEquals(LocalTime.of(20, 15), SheetParser.parseTime("8:15 PM"))
    }
}
