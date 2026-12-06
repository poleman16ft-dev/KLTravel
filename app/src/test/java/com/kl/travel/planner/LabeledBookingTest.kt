package com.kl.travel.planner

import com.kl.travel.planner.core.Draft
import com.kl.travel.planner.core.EmailMessage
import com.kl.travel.planner.core.EmailParsers
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

/** 5.10.0 (King Louie, an Asakusa tour booked through urkt.in: "Information from this email was not gathered right").
 *  The email below follows his screenshot; the phone number and home address are made up. */
class LabeledBookingTest {
    private val asakusa = """
        Dear Luis Oliver

        <Reservation information>
        Reservation ID：5939341
        Name：Luis Oliver
        Phone number：(+1) 5550100000
        Email address：traveler@example.com
        Date：February 24, 2027
        Reservation courses：[60 minutes] Enjoy the history and culture of Asakusa! Very popular downtown tour plan!
        Start time：09:00
        Total：2
        Total amount：20,000 JPY
        Detail of fee：
        1 car (2 passengers)：20,000 JPY × 1
        Payment：Pay on-site
        Address：12345 100 Example Ln
        Note：

        <Notice>
        Cancellation Policy
        According to the following cancellation policy, charges may apply for last-minute cancellations.
    """.trimIndent()

    private fun parse(body: String, subject: String = "Your reservation has been confirmed (Reservation ID: 5939341)", from: String = "info@urkt.in") =
        EmailParsers.parse(EmailMessage("u1", from, subject, LocalDate.of(2026, 11, 19), body))

    @Test fun asakusaTourIsReadFromItsLabelledLines() {
        val r = parse(asakusa)
        assertFalse(r.unrecognized); assertEquals("Labelled", r.parser)
        val e = (r.drafts.single() as Draft.Event).row
        assertEquals("2027-02-24", e.date)
        assertEquals("9:00 AM", e.startTime)
        assertEquals("ends 60 minutes later", "10:00 AM", e.endTime)
        assertEquals("Tour", e.type)
        assertEquals("Enjoy the history and culture of Asakusa! Very popular downtown tour plan!", e.title)
        assertEquals("5939341", e.confirmation)
        assertEquals("20000", e.cost)
        assertTrue(e.notes, e.notes.contains("2 people"))
        assertEquals("5.11.0: yen, and not paid yet (Pay on-site)", "JPY", e.currency); assertEquals("", e.paid)
        assertTrue(e.notes.contains("Payment: Pay on-site")); assertTrue(e.notes.contains("From info@urkt.in"))
        assertEquals("the customer's own address isn't used as the tour's place", "", e.location)
        assertFalse("the email's own date (Nov 19) isn't used", e.date.startsWith("2026"))
    }

    @Test fun plainColonsAndAMeetingPointWork() {
        val body = """
            Booking number: AB12345
            Tour date: March 3, 2027
            Tour: Intramuros walking tour (2 hours)
            Meeting time: 2:30 PM
            Meeting point: Fort Santiago gate
            Number of guests: 2
            Total price: PHP 3,400
        """.trimIndent()
        val e = (parse(body, subject = "Booking confirmed", from = "bookings@smalltours.ph").drafts.single() as Draft.Event).row
        assertEquals("2027-03-03", e.date); assertEquals("2:30 PM", e.startTime); assertEquals("4:30 PM", e.endTime)
        assertEquals("Intramuros walking tour (2 hours)", e.title); assertEquals("Fort Santiago gate", e.location)
        assertEquals("AB12345", e.confirmation); assertEquals("3400", e.cost); assertTrue(e.notes.contains("2 people")); assertEquals("PHP", e.currency)
    }

    @Test fun ordinaryEmailsAndCancellationsAreLeftAlone() {
        assertTrue("no booking ID and date: not a booking", parse("Name: Luis\nDate: February 24, 2027\nThanks for signing up!", "Welcome").unrecognized)
        assertTrue(parse("Reservation ID: 5939341\nHello there", "Hi").unrecognized)
        val cancel = parse(asakusa, subject = "Your reservation has been cancelled (Reservation ID: 5939341)")
        assertEquals("Cancellation email", cancel.skipReason); assertTrue(cancel.drafts.isEmpty())
    }

    @Test fun knownSendersStillUseTheirOwnReader() {
        // A sender with its own reader (OpenTable) is not changed by this one.
        val r = parse("Reservation ID: 12345678\nDate: March 5, 2027", subject = "Your reservation", from = "member_services@opentable.com")
        assertNotEquals("Labelled", r.parser)
    }
}
