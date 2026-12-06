package com.kl.travel

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.test.*
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import com.kl.travel.data.ItemKind
import com.kl.travel.data.SheetParser
import com.kl.travel.data.TripItem
import com.kl.travel.data.TripShare
import com.kl.travel.planner.FakeTransport
import com.kl.travel.planner.core.EditMatch
import com.kl.travel.planner.core.EventRow
import com.kl.travel.planner.core.Schema
import com.kl.travel.planner.net.HttpResult
import com.kl.travel.planner.net.SheetClient
import com.kl.travel.ui.DetailScreen
import com.kl.travel.ui.DmSans
import com.kl.travel.ui.EntryRow
import com.kl.travel.ui.KLTheme
import com.kl.travel.ui.TravelViewModel
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * 5.12.0 (King Louie: "1 can you force whatever font my phone currently is using to make the app always show that for
 * everyone. 2 the ability to go to an event and click something at the bottom that says something like did not do
 * 3 once an event passes put it in a finished drop-down" -- picked DM Sans; "as the event ends it folds into its own
 * closed row"; Didn't do is saved in the sheet for everyone; folding on Timeline, Transport & Activities, Lodging).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class FinishedAndSkipTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun item(title: String = "Park car — DFW Airport Parking North", start: LocalDateTime? = LocalDateTime.of(2026, 11, 26, 9, 30),
                     end: LocalDateTime? = null, status: String = "") = TripItem(
        id = "e1", kind = ItemKind.EVENT, type = "Activity", title = title, location = "DFW Airport Parking North",
        address = "8605 N Freeport Pkwy, Irving, TX", date = LocalDate.of(2026, 11, 26), start = start, end = end, flight = "",
        confirmation = "", phone = "", cost = null, transport = "Drive", notes = "", status = status)

    private fun vm() = ViewModelProvider(rule.activity)[TravelViewModel::class.java]

    @Test fun anEventIsOverAtItsEndOrAnHourAfterItStartsOrAtTheEndOfTheDay() {
        assertEquals(LocalDateTime.of(2026, 11, 26, 11, 0), item(end = LocalDateTime.of(2026, 11, 26, 11, 0)).endKey)
        assertEquals(LocalDateTime.of(2026, 11, 26, 10, 30), item().endKey)
        assertEquals(LocalDateTime.of(2026, 11, 26, 23, 59), item(start = null).endKey)
        assertEquals("an end before the start is ignored", LocalDateTime.of(2026, 11, 26, 10, 30), item(end = LocalDateTime.of(2026, 11, 26, 8, 0)).endKey)
        assertTrue(item(status = "Skipped").skipped); assertFalse(item().skipped)
    }

    @Test fun aFinishedEventFoldsIntoOneClosedRowAndOpensBackUp() {
        val vm = vm()
        rule.setContent { KLTheme { Column { EntryRow(vm, item(), past = true) {} } } }
        rule.onNodeWithTag("finished_e1").assertExists()
        rule.onNodeWithText("Finished").assertExists()
        rule.onNodeWithText("Drive", substring = true, useUnmergedTree = true).assertDoesNotExist()
        rule.onNodeWithTag("finished_e1").performClick()
        rule.onNodeWithText("Drive", substring = true, useUnmergedTree = true).assertExists()
        rule.onNodeWithTag("fold_e1").performClick()
        rule.onNodeWithTag("finished_e1").assertExists()
    }

    @Test fun anUpcomingEventIsNotFolded() {
        val vm = vm()
        rule.setContent { KLTheme { Column { EntryRow(vm, item(), past = false) {} } } }
        rule.onNodeWithTag("finished_e1").assertDoesNotExist()
        rule.onNodeWithText("Drive", substring = true, useUnmergedTree = true).assertExists()
    }

    @Test fun skippedEventsSayDidntDoBothFoldedAndOpen() {
        val vm = vm()
        rule.setContent { KLTheme { Column { EntryRow(vm, item(status = "Skipped").copy(id = "s1"), past = true) {}; EntryRow(vm, item(status = "Skipped").copy(id = "s2", title = "Upcoming skipped"), past = false) {} } } }
        rule.onNodeWithTag("finished_s1").assertExists()
        rule.onAllNodesWithText("Didn't do").assertCountEquals(2)
        rule.onNodeWithTag("didnt_do_tag", useUnmergedTree = true).assertExists()
    }

    @Test fun theDetailScreenHasDidntDoItAndUndo() {
        val vm = vm()
        val calls = mutableListOf<Pair<EditMatch.Key, String>>()
        var shown by androidx.compose.runtime.mutableStateOf(item())
        rule.setContent { KLTheme { DetailScreen(vm, shown, onBack = {}, onStatus = { k, s -> calls += k to s }) } }
        rule.onNodeWithTag("didnt_do").performScrollTo().assertIsDisplayed().performClick()
        assertEquals("Skipped", calls.single().second)
        assertEquals(EditMatch.eventKey("2026-11-26", "09:30", "Park car — DFW Airport Parking North"), calls.single().first)
        shown = item(status = "Skipped")
        rule.waitForIdle()
        rule.onNodeWithTag("didnt_do_banner").performScrollTo().assertIsDisplayed()
        rule.onNodeWithTag("didnt_do_undo").performClick()
        assertEquals("", calls.last().second)
    }

    @Test fun statusIsReadFromTheSheetAndShared() {
        val ev = SheetParser.parseEvents(listOf(
            Schema.EVENT_HEADERS,
            listOf("2026-11-26", "9:30 AM", "", "Activity", "Park car", "", "", "", "", "", "", "", "", "", "", "", "", "Skipped"),
            listOf("2026-11-26", "7:00 PM", "", "Meal", "Dinner"),
        ), mutableListOf())
        assertEquals(listOf("Skipped", ""), ev.map { it.status })
        assertEquals(listOf("Skipped", ""), TripShare.decode(TripShare.encode("T", "", ev, emptyList(), "1")).events.map { it.status })
        val row = EventRow(date = "2026-11-26", title = "Park car", status = "Skipped")
        assertEquals("Skipped", row.toCells()[Schema.EVENT_HEADERS.indexOf("Status")])
        assertEquals(row, EditMatch.eventFromCells(row.toCells()))
    }

    @Test fun didntDoItWritesTheStatusCellAfterAddingTheHeading() {
        fun ok(s: String) = HttpResult(200, s)
        fun rowsJson(rows: List<List<String>>) = """{"sheets":[{"data":[{"rowData":[""" +
            rows.joinToString(",") { r -> "{\"values\":[" + r.joinToString(",") { "{\"formattedValue\":${JSONObject.quote(it)}}" } + "]}" } + "]}]}]}"
        val oldHeader = Schema.EVENT_HEADERS.dropLast(1)   // a 5.11 tab: Currency and Paid, no Status yet
        val parkCar = listOf("2026-11-26", "9:30 AM", "", "Activity", "Park car — DFW Airport Parking North")
        val t = FakeTransport(
            ok("""{"properties":{"title":"Trip"},"sheets":[{"properties":{"title":"Events","sheetId":5}}]}"""),
            ok(rowsJson(listOf(oldHeader, listOf("2026-11-26", "8:15 AM", "", "Activity", "Pet sitting"), parkCar))),
            ok("{}"), ok("{}"),
        )
        val key = EditMatch.eventKey("2026-11-26", "09:30", "Park car — DFW Airport Parking North")
        assertTrue(SheetClient(t) { "tok" }.setEventStatus("SHEET1", key, "Skipped"))
        val puts = t.requests.filter { it.method == "PUT" }
        assertEquals(2, puts.size)
        assertEquals("Status", JSONObject(puts[0].body!!).getJSONArray("values").getJSONArray(0).getString(0))
        assertTrue(puts[1].url, puts[1].url.contains("R3"))
        assertEquals("Skipped", JSONObject(puts[1].body!!).getJSONArray("values").getJSONArray(0).getString(0))
    }

    @Test fun everyTextStyleUsesDmSans() {
        var families = emptyList<Any?>()
        rule.setContent { KLTheme { val t = MaterialTheme.typography
            families = listOf(t.displayLarge, t.headlineSmall, t.titleLarge, t.titleMedium, t.bodyLarge, t.bodyMedium, t.bodySmall, t.labelLarge, t.labelSmall).map { it.fontFamily }
            Text("Dinner — Luchini (Table for 2)") } }
        rule.onNodeWithText("Dinner — Luchini (Table for 2)").assertExists()
        assertTrue(families.isNotEmpty()); assertTrue(families.all { it == DmSans })
    }
}
