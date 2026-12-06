package com.kl.travel.planner

import com.kl.travel.planner.core.CostFill
import com.kl.travel.planner.core.Draft
import com.kl.travel.planner.core.EmailMessage
import com.kl.travel.planner.core.EmailParsers
import com.kl.travel.planner.core.EventRow
import com.kl.travel.planner.core.Fallback
import com.kl.travel.planner.core.Money
import com.kl.travel.planner.net.HttpResult
import com.kl.travel.planner.net.SheetClient
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

/** 5.11.2 (King Louie: "Didn't pick up cost when auto making the activity" -- the ResReserve Ginza Steak dinner). */
class CostFromEmailTest {
    private fun msg(body: String, subject: String = "【ResReserve】ご予約確定のお知らせ / Reservation confirmed", from: String = "no-reply@res-reserve.com") =
        EmailMessage("r1", from, subject, LocalDate.of(2026, 11, 11), body)

    @Test fun findsTheTotal() {
        assertEquals("32560" to "JPY", Money.findTotal("A5 Kuroge Wagyu Sirloin course ¥16,280/pp (¥32,560 total) + ¥300 seating charge"))
        assertEquals("32560" to "JPY", Money.findTotal("Course: ¥16,280 x 2\n合計：¥32,560"))
        assertEquals("20000" to "JPY", Money.findTotal("Total amount: 20,000 JPY"))
        assertEquals("218" to "USD", Money.findTotal("Order total: $218.00"))
        assertEquals("3400" to "PHP", Money.findTotal("Grand total PHP 3,400.00"))
        assertEquals("the only amount", "45.50" to "EUR", Money.findTotal("Your ticket costs €45.50."))
        assertNull("two prices and no total: not a guess", Money.findTotal("Adults ¥2,000, children ¥1,000"))
        assertNull(Money.findTotal("Table for 2 at 8:00 PM"))
        assertEquals("\"¥\"#,##0", Money.sheetPattern("JPY")); assertEquals("\"₱\"#,##0.00", Money.sheetPattern("PHP"))
    }

    @Test fun aRestaurantEmailWithNoReaderGetsItsTotalAndCurrency() {
        val d = Fallback.draft(msg("Ginza Steak Shibuya\nFeb 23, 2027 20:00\n2 guests\nA5 Kuroge Wagyu course ¥16,280 x 2\nTotal: ¥32,560"))
        val filled = CostFill.fill(listOf(d), msg("Ginza Steak Shibuya\nFeb 23, 2027 20:00\n2 guests\nA5 Kuroge Wagyu course ¥16,280 x 2\nTotal: ¥32,560"))
        val row = (filled.single() as Draft.Event).row
        assertEquals("32560", row.cost); assertEquals("JPY", row.currency)
    }

    @Test fun aCostAlreadyReadIsKept() {
        val e = Draft.Event(EventRow(date = "2027-02-24", title = "Tour", cost = "25000", currency = "JPY"), "x", "Email", emptyList())
        val out = CostFill.fill(listOf(e), msg("Total: ¥99,999")).single() as Draft.Event
        assertEquals("25000", out.row.cost)
    }

    @Test fun theLabelledReaderStillWorksAndRulesFromKnownSendersAreUnchanged() {
        val r = EmailParsers.parse(EmailMessage("u1", "info@urkt.in", "Your reservation has been confirmed (Reservation ID: 5939341)", LocalDate.of(2026, 11, 19),
            "Reservation ID：5939341\nDate：February 24, 2027\nStart time：09:00\nTotal amount：20,000 JPY\nPayment：Pay on-site"))
        val e = (r.drafts.single() as Draft.Event).row
        assertEquals("20000", e.cost); assertEquals("JPY", e.currency)
    }

    @Test fun aYenCostGetsAYenFormatInTheSheet() {
        fun ok(s: String) = HttpResult(200, s)
        fun rowsJson(rows: List<List<String>>) = """{"sheets":[{"data":[{"rowData":[""" +
            rows.joinToString(",") { r -> "{\"values\":[" + r.joinToString(",") { "{\"formattedValue\":${JSONObject.quote(it)}}" } + "]}" } + "]}]}]}"
        val t = FakeTransport(
            ok("""{"properties":{"title":"Trip"},"sheets":[{"properties":{"title":"Events","sheetId":42}}]}"""),
            ok(rowsJson(listOf(SheetClient.EVENT_HEADERS))),
            ok("""{"updates":{"updatedRange":"Events!A6:Q6"}}"""),
            ok("{}"), ok("{}"),
        )
        val row = EventRow(date = "2027-02-23", type = "Meal", title = "Ginza Steak", cost = "36146", currency = "JPY").toCells()
        SheetClient(t) { "tok" }.append("SHEET1", "Events", listOf(row))
        val fmt = t.requests.map { it.body.orEmpty() }.firstOrNull { "CURRENCY" in it }
        assertNotNull("a currency format was sent", fmt)
        assertTrue(fmt!!, fmt.contains("¥") && fmt.contains("\"startRowIndex\":5") && fmt.contains("\"startColumnIndex\":9"))
    }
}
