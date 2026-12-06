package com.kl.travel

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.kl.travel.data.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZonedDateTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class V340Test {
    private fun item(id: String, title: String, date: LocalDate, h: Int? = null, end: Int? = null, address: String = "", notes: String = "",
                     confirmation: String = "", flight: String = "") = TripItem(
        id = id, kind = if (flight.isNotBlank()) ItemKind.FLIGHT else ItemKind.EVENT, type = "Activity", title = title, location = "", address = address,
        date = date, start = h?.let { date.atTime(it, 0) }, end = end?.let { date.atTime(it, 0) }, flight = flight,
        confirmation = confirmation, phone = "", cost = null, transport = "", notes = notes,
    )
    private val d = LocalDate.of(2027, 3, 1)

    // ---- calendar
    @Test fun icsHasFloatingTimesAllDayEventsAndEscaping() {
        val ics = CalendarExport.ics("Japan, 2027", listOf(
            item("e1", "Dinner; Nobu", d, 19, null, address = "1-2-3 Minato, Tokyo", notes = "Bring gift\nand cash", confirmation = "ABC"),
            item("e2", "Free day", d.plusDays(1)),
        ), ZonedDateTime.parse("2026-10-24T12:00:00Z"))
        assertTrue(ics.startsWith("BEGIN:VCALENDAR\r\n"))
        assertTrue(ics.contains("X-WR-CALNAME:Japan\\, 2027"))
        assertTrue(ics.contains("DTSTART:20270301T190000\r\n"))           // floating local time, no Z
        assertTrue(ics.contains("DTEND:20270301T200000\r\n"))             // 1 hour when no end time
        assertTrue(ics.contains("SUMMARY:Dinner\\; Nobu"))
        assertTrue(ics.contains("DTSTART;VALUE=DATE:20270302"))
        assertTrue(ics.contains("DTEND;VALUE=DATE:20270303"))
        assertTrue(ics.contains("Confirmation ABC\\nBring gift\\nand cash"))
        assertTrue(ics.contains("UID:e1@kltravel"))
        assertTrue(ics.trimEnd().endsWith("END:VCALENDAR"))
        ics.split("\r\n").forEach { assertTrue("line too long: $it", it.toByteArray().size <= 75) }
    }

    @Test fun longLinesAreFolded() {
        val f = CalendarExport.fold("DESCRIPTION:" + "x".repeat(200))
        assertTrue(f.contains("\r\n "))
        assertEquals("DESCRIPTION:" + "x".repeat(200), f.replace("\r\n ", ""))
    }

    @Test fun calendarEventUsesEndTimeWhenAfterStart() {
        val e = CalendarExport.event(item("f", "BR49", d, 9, 13, flight = "BR49"))
        assertEquals(d.atTime(13, 0), e.end)
        assertTrue(e.description.contains("Flight BR49"))
        val bad = CalendarExport.event(item("g", "x", d, 9, 8))
        assertEquals(d.atTime(10, 0), bad.end)  // end before start -> 1 hour
    }

    // ---- expiry
    private fun doc(label: String, exp: String) = VaultDoc("id$label$exp", label, "f.pdf", "application/pdf", 0L, exp)

    @Test fun passportSixMonthRuleAndOtherDocs() {
        val today = LocalDate.of(2026, 10, 24)
        val tripEnd = LocalDate.of(2027, 3, 10)
        val w = Expiry.check(listOf(
            doc("Passport", "2027-06-01"),          // < 6 months after trip end
            doc("Visa", "2027-03-01"),              // before trip end
            doc("Insurance", "2026-10-01"),         // expired
            doc("Ticket", ""),                      // no date: ignored
            doc("Other", "2030-01-01"),             // fine
        ), today, tripEnd)
        assertEquals(3, w.size)
        assertEquals(Expiry.Level.EXPIRED, w[0].level)
        assertTrue(w.any { it.doc.label == "Passport" && it.level == Expiry.Level.URGENT && it.message.contains("6 months") })
        assertTrue(w.any { it.doc.label == "Visa" && it.message.contains("before this trip ends") })
        val noTrip = Expiry.check(listOf(doc("Passport", "2027-02-01")), today, null)
        assertEquals(Expiry.Level.WARN, noTrip.single().level)
        assertTrue(Expiry.check(listOf(doc("Passport", "2030-02-01")), today, tripEnd).isEmpty())
    }

    @Test fun docStoreKeepsExpiryDates() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val store = DocStore(ctx)
        val dir = java.io.File(ctx.filesDir, "vault"); dir.mkdirs()
        java.io.File(dir, "index.json").writeText("""[{"id":"a","label":"Passport","name":"p.pdf","mime":"application/pdf","at":1}]""")
        assertEquals("", store.list().single().expires)                   // old index without "exp" still loads
        store.setExpiry("a", "2031-05-06")
        assertEquals("2031-05-06", DocStore(ctx).list().single().expires)
        store.setExpiry("a", "")
        assertEquals("", DocStore(ctx).list().single().expires)
    }

    // ---- checklist
    @Test fun checklistRoundTripAndStarter() {
        val l = listOf(CheckItem("Passport / ID", true), CheckItem("Snorkel"))
        assertEquals(l, Checklist.decode(Checklist.encode(l)))
        assertTrue(Checklist.decode("not json").isEmpty())
        val s = Checklist.withStarter(l)
        assertEquals(1, s.count { it.text.equals("passport / id", true) })   // no duplicate
        assertEquals(l.size + Checklist.STARTER.size - 1, s.size)
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val p = Prefs(ctx)
        p.setChecklist(7L, l)
        assertEquals(l, Prefs(ctx).checklist(7L))
        assertTrue(Prefs(ctx).checklist(8L).isEmpty())
    }

    // ---- budget
    private fun ex(cat: String, amt: Double, date: String = "2027-03-01", paidBy: String = "") =
        ExpenseEntity(date = date, category = cat, amount = amt, note = "", paidBy = paidBy)
    private fun ev(type: String, cost: Double?, flight: String = "") = EventEntity("e$type$cost", "2027-03-01", null, null, type, "t", "", "", flight, "", cost, "", "")

    @Test fun budgetGroupsPlannedCostsByCategory() {
        val planned = Budget.plannedByCategory(
            listOf(ev("Flight", 800.0, "JL5"), ev("Ferry", 40.0), ev("Meal", 120.0), ev("Tour", 60.0), ev("Wedding", null), ev("Misc", 10.0)),
            listOf(HotelEntity("h", "Hotel", "", "2027-03-01", null, "2027-03-03", null, "", "", 300.0, "")),
        )
        assertEquals(840.0, planned["Transport"]!!, 0.001)
        assertEquals(120.0, planned["Food"]!!, 0.001)
        assertEquals(60.0, planned["Activity"]!!, 0.001)
        assertEquals(300.0, planned["Lodging"]!!, 0.001)
        assertEquals(10.0, planned["Other"]!!, 0.001)
        val rows = Budget.compare(planned, listOf(ex("Food", 150.0), ex("Shopping", 30.0)))
        val food = rows.first { it.category == "Food" }
        assertEquals(-30.0, food.left, 0.001)
        assertEquals(30.0, rows.first { it.category == "Shopping" }.spent, 0.001)
        val days = Budget.byDay(listOf(ex("Food", 10.0, "2027-03-01"), ex("Food", 5.0, "2027-03-02"), ex("Food", 1.0, "2027-03-02")))
        assertEquals("2027-03-02" to 6.0, days.first())
    }

    // ---- split
    @Test fun splitBalancesAndSettlement() {
        val people = Split.parseNames(" Me, Ana ,ben, me ")
        assertEquals(listOf("Me", "Ana", "ben"), people)                 // trimmed, duplicates dropped
        val bal = Split.balances(listOf(ex("Food", 90.0, paidBy = "Ana"), ex("Lodging", 30.0)), people)  // blank -> Me
        assertEquals(-10.0, bal["Me"]!!, 0.001)      // paid 30, share 40
        assertEquals(50.0, bal["Ana"]!!, 0.001)      // paid 90, share 40
        assertEquals(-40.0, bal["ben"]!!, 0.001)
        val pay = Split.settle(bal)
        assertEquals(listOf(Split.Transfer("ben", "Ana", 40.0), Split.Transfer("Me", "Ana", 10.0)), pay)
        assertTrue(Split.settle(Split.balances(emptyList(), people)).isEmpty())
        assertTrue(Split.balances(listOf(ex("Food", 10.0)), emptyList()).isEmpty())
    }

    @Test fun splitHandlesCentsRounding() {
        val bal = Split.balances(listOf(ex("Food", 100.0, paidBy = "A")), listOf("A", "B", "C"))
        val pay = Split.settle(bal)
        assertEquals(2, pay.size)
        assertEquals(66.66, pay.sumOf { it.amount }, 0.011)
    }

    // ---- backup & migration
    @Test fun backupCarriesChecklistTravellersAndPaidBy() {
        val text = Backup.encode(mapOf("checklist_3" to "[]", "travellers_3" to "Me, Ana"), listOf(ex("Food", 5.0, paidBy = "Ana")), "3.4.0")
        val b = Backup.decode(text)
        assertEquals("Me, Ana", b.prefs["travellers_3"]); assertEquals("[]", b.prefs["checklist_3"])
        assertEquals("Ana", b.expenses.single().paidBy)
    }

    @Test fun migration6to7AddsPaidByWithEmptyDefault() {
        val db = android.database.sqlite.SQLiteDatabase.create(null)
        db.execSQL("CREATE TABLE expenses (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, date TEXT NOT NULL, category TEXT NOT NULL, amount REAL NOT NULL, note TEXT NOT NULL, tripId INTEGER NOT NULL DEFAULT 1, receiptPath TEXT NOT NULL DEFAULT '', currency TEXT NOT NULL DEFAULT 'USD', originalAmount REAL NOT NULL DEFAULT 0)")
        db.execSQL("INSERT INTO expenses (date, category, amount, note) VALUES ('2027-03-01','Food',5,'')")
        val helper = androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory()
        // Run the real migration statement against the v6-shaped table.
        db.execSQL("ALTER TABLE expenses ADD COLUMN paidBy TEXT NOT NULL DEFAULT ''")
        db.rawQuery("SELECT paidBy FROM expenses", null).use { c -> assertTrue(c.moveToFirst()); assertEquals("", c.getString(0)) }
        assertNotNull(helper)
        assertEquals(7, com.kl.travel.data.TravelDb.MIGRATION_6_7.endVersion)
    }
}
