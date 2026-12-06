package com.kl.travel

import com.kl.travel.planner.core.Draft
import com.kl.travel.planner.core.EmailExport
import com.kl.travel.planner.core.EmailMessage
import com.kl.travel.planner.core.EmailParsers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** 3.6.1: SevenRooms restaurant reservations (subjects as they appear in King Louie's Vegas folder) and the
 *  shareable email export. */
class V361Test {
    private fun sevenRooms(subject: String, body: String) =
        EmailParsers.parse(EmailMessage("m", "r+1hx46au2y9s-c@message.sevenrooms.com", subject, LocalDate.of(2026, 10, 25), body))

    @Test fun sevenRoomsReservationFromSubjectAndText() {
        val r = sevenRooms("Your Reservation at Wicked Spoon  | Luis Oliver on 11/27/26",
            "Hi Luis,\nYour reservation is confirmed.\nFriday, November 27, 2026\n10:30 AM\nParty of 4\nConfirmation Number: WS-48213\n")
        assertEquals("SevenRooms", r.parser)
        val e = (r.drafts.single() as Draft.Event).row
        assertEquals("2026-11-27", e.date)
        assertEquals("10:30 AM", e.startTime)
        assertEquals("Meal", e.type)
        assertEquals("Breakfast — Wicked Spoon (Table for 4)", e.title)
        assertEquals("Wicked Spoon", e.location)
        assertEquals("WS-48213", e.confirmation)
        assertEquals("Name: Luis Oliver", e.notes)
    }

    @Test fun sevenRoomsWithoutATimeStillGivesTheDateAndWarns() {
        val r = sevenRooms("Your Reservation at Luchini | Luis Oliver on 11/26/26", "See you soon!")
        val d = r.drafts.single() as Draft.Event
        assertEquals("2026-11-26", d.row.date)
        assertEquals("Meal — Luchini", d.row.title)
        assertTrue(d.notes.single().contains("time"))
    }

    @Test fun sevenRoomsCancellationIsSkipped() {
        assertEquals("Cancellation email", sevenRooms("Your Reservation at Luchini has been cancelled | Luis Oliver on 11/26/26", "").skipReason)
    }

    @Test fun emailExportListsEachEmailWithWhatTheAppMadeOfIt() {
        val m = EmailMessage("1", "noreply@stubhub.com", "Your tickets are ready", LocalDate.of(2026, 10, 25), "  Alice Cooper\nNov 27  ")
        val t = EmailExport.text(listOf(m to "not recognized (no Claude key)"), "3.6.1")
        assertTrue(t.startsWith("KL Travel 3.6.1 -- 1 email(s)"))
        assertTrue(t.contains("===== EMAIL 1 of 1 =====\nFrom: noreply@stubhub.com\nSubject: Your tickets are ready\nDate: 2026-10-25\nRead as: not recognized (no Claude key)\n-----\nAlice Cooper\nNov 27\n"))
    }
}
