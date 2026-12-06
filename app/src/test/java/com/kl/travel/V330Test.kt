package com.kl.travel

import com.kl.travel.data.CrashLog
import com.kl.travel.data.ItemKind
import com.kl.travel.data.SyncBadge
import com.kl.travel.data.TripItem
import com.kl.travel.data.TripSummary
import com.kl.travel.planner.core.EditMatch
import com.kl.travel.planner.core.Schema
import com.kl.travel.ui.DocBlock
import com.kl.travel.ui.SimpleDoc
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZonedDateTime

class V330Test {
    private fun item(title: String, date: LocalDate, start: LocalDateTime? = null, location: String = "", notes: String = "",
                     flight: String = "", confirmation: String = "", kind: ItemKind = ItemKind.EVENT) = TripItem(
        id = title, kind = kind, type = "Activity", title = title, location = location, address = "", date = date,
        start = start, end = null, flight = flight, confirmation = confirmation, phone = "", cost = null, transport = "", notes = notes,
    )

    // ---- share trip plan
    @Test fun tripSummaryGroupsByDayInTimeOrder() {
        val d1 = LocalDate.of(2027, 3, 1); val d2 = LocalDate.of(2027, 3, 2)
        val text = TripSummary.text("Japan 2027", listOf(
            item("Dinner", d1, d1.atTime(19, 0), location = "Nobu", notes = "Bring gift"),
            item("Breakfast", d1, d1.atTime(8, 0)),
            item("JL5 - JFK > HND", d2, d2.atTime(13, 25), flight = "JL5", confirmation = "ABC123", kind = ItemKind.FLIGHT),
        ))
        val lines = text.lines()
        assertEquals("Japan 2027", lines[0])
        assertTrue(text.indexOf("Breakfast") < text.indexOf("Dinner"))
        assertTrue(text.contains("Mon, Mar 1, 2027"))
        assertTrue(text.contains("7:00 PM  Dinner"))
        assertTrue(text.contains("Nobu"))
        assertTrue(text.contains("Note: Bring gift"))
        assertTrue(text.contains("Conf. ABC123"))
        assertFalse("flight # already in the title", text.contains("Flight JL5"))
        assertTrue(text.trimEnd().endsWith("Sent from KL Travel"))
        assertFalse(TripSummary.text("T", listOf(item("x", d1, notes = "secret")), includeNotes = false).contains("secret"))
    }

    // ---- offline badge
    @Test fun syncBadge() {
        val now = LocalDateTime.of(2027, 3, 1, 12, 0)
        assertNull(SyncBadge.text(now.minusHours(1), now, online = true))
        assertEquals("Last synced 13h ago · tap sync to refresh", SyncBadge.text(now.minusHours(13), now, online = true))
        assertEquals("Offline · showing what was synced 2d ago", SyncBadge.text(now.minusDays(2), now, online = false))
        assertEquals("Offline · not synced yet", SyncBadge.text(null, now, online = false))
        assertEquals("just now", SyncBadge.ago(java.time.Duration.ofSeconds(20)))
        assertEquals("45m ago", SyncBadge.ago(java.time.Duration.ofMinutes(45)))
    }

    // ---- crash reports
    @Test fun crashReportHasVersionAndTrace() {
        val r = CrashLog.format("3.3.0", "main", IllegalStateException("boom"), ZonedDateTime.parse("2027-03-01T12:00:00-06:00"))
        assertTrue(r.startsWith("KL Travel crash report"))
        assertTrue(r.contains("App: v3.3.0"))
        assertTrue(r.contains("Thread: main"))
        assertTrue(r.contains("IllegalStateException: boom"))
    }

    // ---- privacy policy
    @Test fun bundledPrivacyPolicyParsesAndCoversTheEssentials() {
        val md = File("src/main/assets/PRIVACY.md").readText()
        val blocks = SimpleDoc.parse(md)
        assertEquals("KL Travel privacy policy", (blocks.first() as DocBlock.Heading).text)
        val rows = blocks.filterIsInstance<DocBlock.Row>()
        assertTrue(rows.size >= 10)
        assertTrue(rows.any { it.title == "Ads (free version)" })
        assertTrue(rows.first().lines.first().startsWith("Sent to: "))
        listOf("AdMob", "consent", "About > Privacy choices (ads)", "Crash reports", "children", "Anthropic").forEach {
            assertTrue("policy should mention $it", md.contains(it, ignoreCase = true))
        }
    }

    // ---- edit matching
    @Test fun editMatchFindsRowsDespiteSheetFormatting() {
        val rows = listOf(
            Schema.EVENT_HEADERS,
            List(15) { "" },
            listOf("3/1/2027", "7:00 PM", "", "Meal", "Dinner at Nobu") + List(10) { "" },
        )
        assertEquals(3, EditMatch.find(rows, EditMatch.eventKey("2027-03-01", "19:00", "dinner at nobu ")))
        // 3.9.1: a different start time still finds the only row with that date + title (see EditMatchFallbackTest)
        assertEquals(3, EditMatch.find(rows, EditMatch.eventKey("2027-03-01", "18:00", "Dinner at Nobu")))
        assertNull(EditMatch.find(rows, EditMatch.eventKey("2027-03-02", "19:00", "Dinner at Nobu")))
        // The header row itself never matches
        assertNull(EditMatch.find(listOf(Schema.EVENT_HEADERS), EditMatch.eventKey("Date", "", "Title")))
        val lodging = listOf(Schema.LODGING_HEADERS, listOf("Hotel X", "", "Sep 25, 2026", "", "9/26/2026"))
        assertEquals(2, EditMatch.find(lodging, EditMatch.lodgingKey("hotel x", "2026-09-25")))
    }

    @Test fun cellsRoundTripThroughTheForm() {
        val e = EditMatch.eventFromCells(listOf("3/1/2027", "7:00 PM", "", "Meal", "Dinner", "Nobu", "", "", "", "$1,200.50", "", "note"))
        assertEquals("1200.50", e.cost); assertEquals("note", e.notes); assertEquals("", e.cabin)
        val l = EditMatch.lodgingFromCells(listOf("Camp", "", "9/25/2026", "", "9/26/2026", "", "", "", "", "", "", ""))
        assertEquals("Hotel", l.type)  // blank Type falls back to the form's default
    }
}
