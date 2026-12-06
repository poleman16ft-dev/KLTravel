package com.kl.travel

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import com.kl.travel.data.Budget
import com.kl.travel.data.EventEntity
import com.kl.travel.data.HotelEntity
import com.kl.travel.data.Prefs
import com.kl.travel.data.SheetParser
import com.kl.travel.data.TripShare
import com.kl.travel.net.CurrencyClient
import com.kl.travel.planner.core.EditMatch
import com.kl.travel.planner.core.EventRow
import com.kl.travel.planner.core.LodgingRow
import com.kl.travel.planner.core.Money
import com.kl.travel.planner.core.Schema
import com.kl.travel.planner.net.HttpResult
import com.kl.travel.planner.net.SheetClient
import com.kl.travel.planner.FakeTransport
import com.kl.travel.planner.ui.CostFields
import com.kl.travel.ui.KLTheme
import com.kl.travel.ui.TravelViewModel
import kotlinx.coroutines.runBlocking
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

/**
 * 5.11.0 (King Louie: "When putting in the cost of something have an option to select currency. Also have a default
 * currency for when showing cost ... a rickshaw ride that is 25000 yen but I want to see it auto converted to USD" --
 * "If I have to pay at the time of the event show today's rate. If I already paid show at the time").
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class CurrencyCostTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun vm(): TravelViewModel {
        val vm = ViewModelProvider(rule.activity)[TravelViewModel::class.java]
        vm.changeShowCurrency("USD")
        return vm
    }

    @Test fun moneyCodesSymbolsAndFormatting() {
        assertEquals("JPY", Money.code("jpy")); assertEquals("JPY", Money.code("¥")); assertEquals("JPY", Money.code("yen"))
        assertEquals("PHP", Money.code("₱")); assertEquals("", Money.code(" "))
        assertEquals("JPY", Money.detect("20,000 JPY")); assertEquals("JPY", Money.detect("¥25,000")); assertEquals("PHP", Money.detect("PHP 3,400"))
        assertEquals("TWD", Money.detect("NT$500")); assertEquals("USD", Money.detect("$45")); assertEquals("", Money.detect("45"))
        assertEquals("¥25,000", Money.format(25000.0, "JPY")); assertEquals("$166.12", Money.format(166.12, "USD"))
        assertEquals("₱3,400.00", Money.format(3400.0, "PHP"))
        assertEquals("¥25,000 (≈ $166.25)", Money.display(25000.0, "JPY", "USD", 0.00665))
        assertEquals("same currency: one amount", "$45.00", Money.display(45.0, "USD", "USD", 1.0))
        assertEquals("blank = the show currency", "$45.00", Money.display(45.0, "", "USD", null))
        assertEquals("rate not known yet: its own currency only", "¥25,000", Money.display(25000.0, "JPY", "USD", null))
        assertEquals(listOf("Currency \"ZZZ\" isn't a currency code (like USD, JPY, PHP)"), Money.problems("ZZZ", ""))
        assertEquals(listOf("Paid date not recognized: \"yesterday\""), Money.problems("", "yesterday"))
    }

    @Test fun plannerRowsWriteCurrencyAndPaidAndReadThemBack() {
        val e = EventRow(date = "Feb 24, 2027", type = "Tour", title = "Rickshaw ride", cost = "25,000", currency = "yen", paid = "Nov 19, 2026")
            .normalized(LocalDate.of(2026, 11, 22))
        assertEquals("JPY", e.currency); assertEquals("2026-11-19", e.paid); assertEquals("25000", e.cost)
        assertTrue(e.problems().isEmpty())
        val cells = e.toCells()
        assertEquals(Schema.EVENT_HEADERS.size, cells.size)
        assertEquals("JPY", cells[Schema.EVENT_HEADERS.indexOf("Currency")]); assertEquals("2026-11-19", cells[Schema.EVENT_HEADERS.indexOf("Paid")])
        assertEquals(e, EditMatch.eventFromCells(cells))
        val l = LodgingRow(name = "Hotel", checkInDate = "2027-02-23", checkOutDate = "2027-02-25", cost = "40000", currency = "JPY").normalized()
        assertEquals(Schema.LODGING_HEADERS.size, l.toCells().size)
        assertEquals(l, EditMatch.lodgingFromCells(l.toCells()))
        assertEquals(listOf("Currency", "Paid", "Status"), Schema.EVENT_HEADERS.takeLast(3))
        assertEquals(listOf("Currency", "Paid"), Schema.LODGING_HEADERS.takeLast(2))
    }

    @Test fun anOlderEventsTabGetsCurrencyAndPaidColumnsBeforeAppending() {
        fun ok(s: String) = HttpResult(200, s)
        fun rowsJson(rows: List<List<String>>) = """{"sheets":[{"data":[{"rowData":[""" +
            rows.joinToString(",") { r -> "{\"values\":[" + r.joinToString(",") { "{\"formattedValue\":${JSONObject.quote(it)}}" } + "]}" } + "]}]}]}"
        val t = FakeTransport(
            ok("""{"properties":{"title":"Trip"},"sheets":[{"properties":{"title":"Events"}},{"properties":{"title":"Lodging"}}]}"""),
            ok(rowsJson(listOf(SheetClient.EVENT_HEADERS_V1))),   // 15 columns, before 5.11.0
            ok("{}"),                                              // P1:Q1 "Currency", "Paid"
            ok("""{"updates":{"updatedRange":"Events!A2:Q2"}}"""),
        )
        val row = EventRow(date = "2027-02-24", type = "Tour", title = "Rickshaw ride", cost = "25000", currency = "JPY").toCells()
        val r = SheetClient(t) { "tok" }.append("SHEET1", "Events", listOf(row))
        assertEquals(1, r.appended)
        val hdr = t.requests[2]
        assertEquals("PUT", hdr.method); assertTrue(hdr.url, hdr.url.contains("P1%3AR1") || hdr.url.contains("P1:R1"))  // 5.12.0: + Status
        val vals = JSONObject(hdr.body!!).getJSONArray("values").getJSONArray(0)
        assertEquals("Currency", vals.getString(0)); assertEquals("Paid", vals.getString(1))
    }

    @Test fun kLTravelReadsTheColumnsOrACurrencyWrittenInTheCostCell() {
        val w = mutableListOf<String>()
        val ev = SheetParser.parseEvents(listOf(
            Schema.EVENT_HEADERS,
            listOf("2027-02-24", "", "", "Tour", "Rickshaw ride", "", "", "", "", "25000", "", "", "", "", "", "JPY", "2026-11-19"),
            listOf("2027-02-24", "", "", "Tour", "Old row", "", "", "", "", "¥3,000"),
            listOf("2027-02-25", "", "", "Meal", "Dinner", "", "", "", "", "45"),
        ), w)
        assertEquals(Triple("JPY", "2026-11-19", 25000.0), Triple(ev[0].currency, ev[0].paid, ev[0].cost))
        assertEquals("¥ in the cost cell", "JPY", ev[1].currency); assertEquals(3000.0, ev[1].cost!!, 0.0)
        assertEquals("no currency: the show currency", "", ev[2].currency)
        // Shared trips keep them.
        val back = TripShare.decode(TripShare.encode("T", "", ev, emptyList(), "1")).events
        assertEquals(listOf("JPY", "JPY", ""), back.map { it.currency }); assertEquals("2026-11-19", back[0].paid)
    }

    @Test fun unpaidUsesTodaysRatePaidUsesThatDaysRate() {
        val vm = vm()
        vm.setFxForTest(mapOf("JPY>USD" to 0.0066, "JPY>USD@2026-11-19" to 0.0063))
        assertEquals("¥25,000 (≈ $165.00)", vm.costText(25000.0, "JPY", ""))
        assertEquals("¥25,000 (≈ $157.50)", vm.costText(25000.0, "JPY", "2026-11-19"))
        assertEquals("a day with no rate yet: just yen", "¥25,000", vm.costText(25000.0, "JPY", "2026-11-01"))
        assertEquals("$45.00", vm.costText(45.0, "", ""))
        assertEquals(165.0, vm.costInUsd(25000.0, "JPY", "")!!, 1e-9)
        // Budget totals are in USD; a cost with no rate yet is left out rather than added as dollars.
        val events = listOf(
            EventEntity("a", "2027-02-24", null, null, "Tour", "Rickshaw", "", "", "", "", 25000.0, "", "", currency = "JPY"),
            EventEntity("b", "2027-02-24", null, null, "Meal", "Dinner", "", "", "", "", 45.0, "", ""),
            EventEntity("c", "2027-02-24", null, null, "Tour", "Boat", "", "", "", "", 1000.0, "", "", currency = "KRW"),
        )
        val by = Budget.plannedByCategory(events, emptyList()) { a, c, p -> vm.costInUsd(a, c, p) }
        assertEquals(165.0, by["Activity"]!!, 1e-9); assertEquals(45.0, by["Food"]!!, 1e-9)
    }

    @Test fun showCostsInAnotherCurrency() {
        val vm = vm()
        vm.changeShowCurrency("PHP")
        assertEquals("PHP", Prefs(vm.getApplication()).showCurrency)
        vm.setFxForTest(mapOf("JPY>PHP" to 0.38, "USD>PHP" to 58.0))
        assertEquals("¥25,000 (≈ ₱9,500.00)", vm.costText(25000.0, "JPY", ""))
        assertEquals("a cost with no currency is now in pesos", "₱500.00", vm.costText(500.0, "", ""))
        vm.changeShowCurrency("nope"); assertEquals("PHP", vm.showCurrency)
        vm.changeShowCurrency("USD")
    }

    @Test fun pastRatesAreSavedForGoodAndUsedOffline() = runBlocking {
        val prefs = Prefs(rule.activity.application)
        prefs.putStr("fxOn_JPY_USD_2026-11-19", "0.0063")
        val r = CurrencyClient.rateOn(prefs, "JPY", "USD", "2026-11-19").getOrThrow()
        assertEquals(0.0063, r.rate, 1e-12); assertEquals("2026-11-19", r.date)
        assertEquals(1.0, CurrencyClient.rateOn(prefs, "USD", "USD", "2026-11-19").getOrThrow().rate, 0.0)
    }

    @Test fun theFormHasCurrencyAndAlreadyPaid() {
        var got = Triple("", "", "")
        rule.setContent { KLTheme { var s by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(Triple("25000", "", "")) }
            CostFields(s.first, s.second, s.third, "USD") { c, cur, p -> s = Triple(c, cur, p); got = s } } }
        rule.onNodeWithTag("cost_currency").assertExists()
        rule.onNodeWithText("USD").assertExists().performClick()
        rule.onNodeWithText("JPY").performClick()
        assertEquals("JPY", got.second)
        rule.onNodeWithText("Already paid? (not paid = pay at the event, shown at today's rate)").assertExists()
        rule.onNodeWithTag("cost_paid").performClick()
        assertEquals(LocalDate.now().toString(), got.third)
        rule.onNodeWithText("Paid on").assertExists()
    }
}

/** 5.11.0 (King Louie, before the build: "Expenses too"). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class ExpensesInShowCurrencyTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun expensesShowBothWhenShowCurrencyIsNotUsd() {
        val vm = ViewModelProvider(rule.activity)[TravelViewModel::class.java]
        vm.changeShowCurrency("USD")
        assertEquals("$166.00", vm.usdText(166.0))
        vm.changeShowCurrency("PHP")
        vm.setFxForTest(mapOf("USD>PHP" to 58.0))
        assertEquals("$166.00 (≈ ₱9,628.00)", vm.usdText(166.0))
        rule.setContent { KLTheme { com.kl.travel.ui.ExpensesScreen(vm, androidx.compose.foundation.layout.PaddingValues()) } }
        rule.waitForIdle()
        rule.onAllNodesWithText("$0.00 (≈ ₱0.00)", substring = true).onFirst().assertExists()
        vm.changeShowCurrency("USD")
    }
}

/** 5.11.1 (King Louie's rickshaw showed "$25,000.00": the edit wrote JPY into column P of an Events tab with no
 *  "Currency" heading, so KL Travel never saw it). */
class CurrencyHeadingFixTest {
    private fun ok(s: String) = HttpResult(200, s)
    private fun rowsJson(rows: List<List<String>>) = """{"sheets":[{"data":[{"rowData":[""" +
        rows.joinToString(",") { r -> "{\"values\":[" + r.joinToString(",") { "{\"formattedValue\":${JSONObject.quote(it)}}" } + "]}" } + "]}]}]}"

    @Test fun editingARowAddsTheHeadingsFirst() {
        val t = FakeTransport(ok(rowsJson(listOf(SheetClient.EVENT_HEADERS_V1))), ok("{}"), ok("{}"))
        val cells = EventRow(date = "2027-02-24", type = "Tour", title = "Tokyo rickshaw", cost = "25000", currency = "JPY").toCells()
        SheetClient(t) { "tok" }.writeRow("SHEET1", "Events", "Events", 7, cells)
        val puts = t.requests.filter { it.method == "PUT" }
        assertEquals(2, puts.size)
        val hdr = JSONObject(puts[0].body!!).getJSONArray("values").getJSONArray(0)
        assertEquals("Currency", hdr.getString(0)); assertEquals("Paid", hdr.getString(1))
        assertTrue(puts[1].url, puts[1].url.contains("A7"))
    }

    @Test fun anEditOnATabThatAlreadyHasThemDoesNotRewriteHeadings() {
        val t = FakeTransport(ok(rowsJson(listOf(Schema.EVENT_HEADERS))), ok("{}"))
        SheetClient(t) { "tok" }.writeRow("SHEET1", "Events", "Events", 7, EventRow(date = "2027-02-24", title = "x").toCells())
        assertEquals(1, t.requests.count { it.method == "PUT" })
    }

    @Test fun kLTravelReadsJpyFromTheUnlabelledColumn() {
        val ev = SheetParser.parseEvents(listOf(
            SheetClient.EVENT_HEADERS_V1,
            listOf("2027-02-24", "9:00 AM", "10:00 AM", "Tour", "Tokyo rickshaw", "", "", "", "5939341", "25000", "Transit", "From info@urkt.in", "", "", "", "JPY"),
            listOf("2027-02-24", "", "", "Tour", "Other", "", "", "", "", "45", "", "", "", "", "", "not a code"),
        ), mutableListOf())
        assertEquals("JPY", ev[0].currency); assertEquals("", ev[1].currency)
    }
}

/** 5.11.1 (King Louie: "doesn't show price in the activities tab"): the Activities list uses the same row as the
 *  timeline, so a Tour with a cost shows it there too, converted. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class ActivitiesPriceTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun aTourOnTheActivitiesListShowsItsPriceConverted() {
        val vm = ViewModelProvider(rule.activity)[TravelViewModel::class.java]
        vm.changeShowCurrency("USD"); vm.prefs.cardShowCost = true
        vm.setFxForTest(mapOf("JPY>USD" to 0.0066))
        val rickshaw = com.kl.travel.data.TripItem(id = "r", kind = com.kl.travel.data.ItemKind.EVENT, type = "Tour", title = "Tokyo rickshaw",
            location = "Tokyo Asakusa Rickshaw Tours", address = "", date = LocalDate.of(2027, 2, 24), start = null, end = null, flight = "",
            confirmation = "5939341", phone = "", cost = 25000.0, transport = "Transit", notes = "", currency = "JPY")
        assertTrue(com.kl.travel.data.Categories.isActivity(rickshaw))
        rule.setContent { KLTheme { com.kl.travel.ui.EntryRow(vm, rickshaw, past = false) {} } }
        rule.onNodeWithText("¥25,000 (≈ $165.00)").assertExists()
    }
}
