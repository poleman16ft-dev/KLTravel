package com.kl.travel

import com.kl.travel.planner.core.EditMatch
import org.junit.Assert.*
import org.junit.Test

/** 3.9.1: Edit finds the row even when the app's start time differs from the sheet's (King Louie's Meiji Jingu row). */
class EditMatchFallbackTest {
    private val header = listOf("Date", "Start Time", "End Time", "Type", "Title")
    private val rows = listOf(
        header,
        listOf("2027-02-21", "11:05 PM", "", "Flight", "EVA BR49 — DFW → TPE"),
        listOf("2027-02-23", "3:30 PM", "", "Activity", "Meiji Jingu\n明治神宮"),
        listOf(),
        listOf("2027-02-23", "8:00 PM", "10:00 PM", "Meal", "Dinner — Ginza Steak Shibuya"),
    )

    @Test fun allDayInTheAppStillFindsTheTimedRow() {
        assertEquals(3, EditMatch.find(rows, EditMatch.eventKey("2027-02-23", "", "Meiji Jingu\n明治神宮")))
    }

    @Test fun lineBreaksAndSpacesInTitlesDontMatter() {
        assertEquals(3, EditMatch.find(rows, EditMatch.eventKey("2027-02-23", "15:30", "Meiji Jingu\r\n明治神宮")))
        assertEquals(3, EditMatch.find(rows, EditMatch.eventKey("2/23/2027", "15:30", "  meiji jingu 明治神宮 ")))
    }

    @Test fun exactMatchStillWinsAndTwoLookalikesAreNotGuessed() {
        assertEquals(5, EditMatch.find(rows, EditMatch.eventKey("2027-02-23", "20:00", "Dinner — Ginza Steak Shibuya")))
        val twice = rows + listOf(listOf("2027-02-23", "9:00 PM", "", "Activity", "Meiji Jingu\n明治神宮"))
        assertNull(EditMatch.find(twice, EditMatch.eventKey("2027-02-23", "", "Meiji Jingu 明治神宮")))
        assertNull(EditMatch.find(rows, EditMatch.eventKey("2027-02-24", "", "Meiji Jingu 明治神宮")))
    }
}
