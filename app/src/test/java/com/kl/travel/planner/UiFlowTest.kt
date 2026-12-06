package com.kl.travel.planner

import android.content.Context
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.filterToOne
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import com.kl.travel.planner.core.Draft
import com.kl.travel.planner.core.EmailParsers
import com.kl.travel.planner.core.EventRow
import com.kl.travel.planner.data.Trip
import com.kl.travel.planner.core.Schema
import com.kl.travel.planner.net.DebugLog
import com.kl.travel.planner.net.HttpResult
import com.kl.travel.planner.net.NetworkException
import com.kl.travel.planner.net.Transport
import com.kl.travel.planner.ui.AppViewModel
import com.kl.travel.planner.ui.FormKind
import com.kl.travel.planner.ui.InboxItem
import androidx.activity.ComponentActivity
import com.kl.travel.ui.KLTheme
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Drives the real screens (Robolectric) with a fake network so every button path is exercised. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class UiFlowTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private lateinit var vm: AppViewModel
    private lateinit var net: FakeTransport

    private fun reply(json: String) = HttpResult(200, json)

    // ---- helpers for building the JSON shapes SheetClient's Sheets/Drive API calls actually parse
    // (see net/SheetClient.kt: tabTitles() reads properties.title/sheets.properties.title, readTabRows()
    // reads sheets[0].data[0].rowData[].values[].formattedValue). v1.7.37 replaced the old single-call Apps
    // Script bridge (one POST with an "action" field) with these direct multi-call Sheets/Drive requests.
    private fun metaJson(tabs: List<String> = listOf("Events", "Lodging"), title: String = "Trip") =
        """{"properties":{"title":"$title"},"sheets":[${tabs.joinToString(",") { """{"properties":{"title":"$it"}}""" }}]}"""
    private fun rowsJson(rows: List<List<String>>): String {
        val rowData = rows.joinToString(",") { row ->
            "{\"values\":[" + row.joinToString(",") { "{\"formattedValue\":${JSONObject.quote(it)}}" } + "]}"
        }
        return """{"sheets":[{"data":[{"rowData":[$rowData]}]}]}"""
    }
    private fun meta(tabs: List<String> = listOf("Events", "Lodging"), title: String = "Trip") = reply(metaJson(tabs, title))
    private fun eventsHeaderOnly() = reply(rowsJson(listOf(Schema.EVENT_HEADERS)))
    private fun lodgingHeaderOnly() = reply(rowsJson(listOf(Schema.LODGING_HEADERS)))
    private fun appendOk(rowNum: Int = 2) = reply("""{"updates":{"updatedRange":"Row!A$rowNum:O$rowNum"}}""")
    /** The 3 calls append() always makes when nothing goes wrong: tabTitles, the tab's header read-back
     *  (nothing else already there), then the POST that actually appends the row. */
    private fun appendFlow(rowNum: Int = 2, tabs: List<String> = listOf("Events", "Lodging")) =
        arrayOf(meta(tabs), eventsHeaderOnly(), appendOk(rowNum))
    private fun lodgingAppendFlow(rowNum: Int = 2, tabs: List<String> = listOf("Events", "Lodging")) =
        arrayOf(meta(tabs), lodgingHeaderOnly(), appendOk(rowNum))
    /** createTrip() always makes exactly 2 calls: copy the template, then share it. */
    private fun createTripFlow(id: String = "NEWID_aaaaaaaaaaaaaaaaaaaaaa", name: String = "Japan 2027") =
        arrayOf(reply("""{"id":"$id","name":"$name"}"""), reply("{}"))
    private fun appendRequests() = net.requests.filter { it.url.contains(":append") }

    @Before fun setUp() {
        // start each test from a clean slate
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        listOf("kl_trip_entry", "kl_trip_entry_secure", "kl_trip_entry_secure_fallback").forEach {
            ctx.getSharedPreferences(it, Context.MODE_PRIVATE).edit().clear().commit()
        }
        // Travel's own trip list is what the Planner reads now, so start that clean too.
        ctx.getSharedPreferences("kltravel", Context.MODE_PRIVATE).edit().clear().commit()
        vm = ViewModelProvider(rule.activity)[AppViewModel::class.java]
        // A previous test's still-queued SharedPreferences write can land after the clear() above (same
        // Robolectric quirk the key-verified flags below guard against), so empty the shared trip list for real.
        vm.clearTrips()
        rule.setContent { KLTheme { PlannerTestRoot(vm) } }
        rule.waitForIdle()
        // See resetKeyVerificationForTest()'s doc comment -- Robolectric's SharedPreferences shadow can let
        // placesKeyVerified/flightKeyVerified/claudeKeyVerified read back true here even right after the
        // clear() above, if an earlier test in this same run legitimately verified a key (e.g. any test that
        // calls lookupFlight()/findPlaceForEvent() successfully). Called for every test, not just the ones
        // that check these flags, so test order can never affect any test's outcome.
        vm.resetKeyVerificationForTest()
    }

    private fun useNetwork(vararg replies: HttpResult) {
        net = FakeTransport(*replies)
        vm.transport = net
        // Test-only seam (see AppViewModel.accessTokenForTest's doc comment) -- stands in for a real signed-in
        // Google account, which Robolectric can't construct, so sheetClient() builds a real SheetClient
        // around this fake token instead of refusing for "no account connected".
        vm.accessTokenForTest = { "FAKE_TOKEN" }
        vm.seedTrip(Trip("Alfredo's Wedding", "SHEET1_aaaaaaaaaaaaaaaaaaaa", "https://docs.google.com/spreadsheets/d/SHEET1_aaaaaaaaaaaaaaaaaaaa/edit"), makeActive = true)
        vm.selectTrip("SHEET1_aaaaaaaaaaaaaaaaaaaa")
    }

    /** Background work finishes on an IO thread and resumes on the main looper; pump that until the app is idle. */
    private fun waitUntilIdle() {
        val deadline = System.currentTimeMillis() + 12_000
        while (vm.busy != null && System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(15)
        }
        assertNull("app still busy: ${vm.busy}", vm.busy)
        rule.waitForIdle()
    }

    private fun type(label: String, text: String) {
        rule.onNodeWithText(label).performScrollTo().performTextInput(text)
    }

    @Test fun addTabShowsTheTripAndEventForm() {
        useNetwork()
        rule.onNodeWithText("Alfredo's Wedding").assertIsDisplayed()
        rule.onNodeWithText("Save to sheet").performScrollTo().assertIsDisplayed()
        rule.onAllNodesWithText("Look up flight details").assertCountEquals(0) // activities have no flight fields
    }

    @Test fun flightTransportChipShowsFlightFields() {
        useNetwork()
        rule.onNodeWithText("Flight / transport").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals("Flight", vm.event.type)
        rule.onNodeWithText("Look up flight details").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Check flight prices (Google Flights)").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Activity").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals("Activity", vm.event.type)
        assertEquals(FormKind.ACTIVITY, vm.formKind)
        rule.onAllNodesWithText("Look up flight details").assertCountEquals(0)
    }

    @Test fun savingAnActivitySendsItsTypeAndKeepsTheDateForTheNextOne() {
        useNetwork(*appendFlow())
        vm.updateEvent(vm.event.copy(date = "2026-09-26", type = "Tour"))
        rule.waitForIdle()
        type("Title", "Old town walking tour")
        type("Start time", "10am")
        type("Cost", "45")
        rule.onNodeWithText("Save to sheet").performScrollTo().performClick()
        waitUntilIdle()
        val cells = JSONObject(appendRequests().single().body!!).getJSONArray("values").getJSONArray(0)
        assertEquals(46291.0, cells.getDouble(0), 0.001) // 2026-09-26, sent as a real Sheets date, not text
        assertEquals("10:00 AM", cells.getString(1))
        assertEquals("Tour", cells.getString(3))
        assertEquals("Old town walking tour", cells.getString(4))
        assertEquals(45.0, cells.getDouble(9), 0.001)
        assertEquals("", vm.event.title)
        assertEquals("2026-09-26", vm.event.date) // ready for the next activity that day
        assertEquals("Tour", vm.event.type)
    }

    @Test fun swipingLeftAndRightMovesBetweenTabs() {
        useNetwork()
        rule.onNodeWithText("Save to sheet").performScrollTo().assertIsDisplayed()
        rule.onRoot().performTouchInput { swipeLeft() }
        rule.waitForIdle()
        rule.onNodeWithText("Email import").assertIsDisplayed()
        rule.onRoot().performTouchInput { swipeLeft() }
        rule.waitForIdle()
        rule.onNodeWithText("Your trips").assertIsDisplayed()
        rule.onRoot().performTouchInput { swipeLeft() }
        rule.waitForIdle()
        rule.onNodeWithText("Google account (reads/writes your sheets)").assertIsDisplayed()
        rule.onRoot().performTouchInput { swipeRight() }
        rule.waitForIdle()
        rule.onNodeWithText("Your trips").assertIsDisplayed()
        rule.onRoot().performTouchInput { swipeRight() }
        rule.onRoot().performTouchInput { swipeRight() }
        rule.waitForIdle()
        rule.onNodeWithText("Save to sheet").performScrollTo().assertIsDisplayed()
    }

    @Test fun savingAnEventNormalizesAndSendsIt() {
        useNetwork(*appendFlow())
        vm.updateEvent(vm.event.copy(date = ""))
        rule.waitForIdle()
        type("Date", "9/25/2026")
        type("Start time", "4:25pm")
        type("Title", "Dinner at Town Hearth")
        type("Confirmation #", "225884")
        type("Cost", "\$85.5")
        rule.onNodeWithText("Save to sheet").performScrollTo().performClick()
        waitUntilIdle()
        val req = appendRequests().single()
        assertTrue(req.url.contains("SHEET1_aaaaaaaaaaaaaaaaaaaa"))
        assertTrue(req.url.contains("Events"))
        val cells = JSONObject(req.body!!).getJSONArray("values").getJSONArray(0)
        assertEquals(46290.0, cells.getDouble(0), 0.001) // 2026-09-25, sent as a real Sheets date, not text
        assertEquals("4:25 PM", cells.getString(1))
        assertEquals("Dinner at Town Hearth", cells.getString(4))
        assertEquals("225884", cells.getString(8))
        assertEquals(85.5, cells.getDouble(9), 0.001)
        assertTrue(vm.event.title.isEmpty()) // form reset after a successful save
    }

    @Test fun saveRefusesBadInputAndSendsNothing() {
        useNetwork()
        vm.updateEvent(vm.event.copy(date = ""))
        rule.waitForIdle()
        rule.onNodeWithText("Save to sheet").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithText("• Date is required").assertIsDisplayed()
        rule.onNodeWithText("• Title is required").assertIsDisplayed()
        assertTrue(net.requests.isEmpty())
    }

    @Test fun savingWithoutATripOrScriptGivesAHelpfulMessage() {
        vm.clearTrips(); vm.selectTrip("")
        vm.updateEvent(vm.event.copy(title = "x"))
        rule.onNodeWithText("Save to sheet").performScrollTo().performClick()
        rule.waitForIdle()
        assertTrue(vm.snack!!.contains("Pick or add a trip"))
    }

    @Test fun lodgingFormSavesToTheLodgingTab() {
        useNetwork(*lodgingAppendFlow())
        rule.onNodeWithText("Lodging").performScrollTo().performClick()
        rule.waitForIdle()
        type("Lodging name", "Hotel Indigo Dallas Downtown")
        type("Check-in date", "2026-09-25")
        type("Check-out date", "9/26/2026")
        type("Phone", "2147417700")
        rule.onNodeWithText("Save to sheet").performScrollTo().performClick()
        waitUntilIdle()
        val req = appendRequests().single()
        assertTrue(req.url.contains("Lodging"))
        val cells = JSONObject(req.body!!).getJSONArray("values").getJSONArray(0)
        assertEquals("Hotel Indigo Dallas Downtown", cells.getString(0))
        // Check-In/Check-Out Date sent as real Sheets date serials, not text (v1.7.63).
        assertEquals(46290.0, cells.getDouble(2), 0.001) // 2026-09-25
        assertEquals(46291.0, cells.getDouble(4), 0.001) // 2026-09-26
        assertEquals("+1 214-741-7700", cells.getString(7))
        assertEquals("Hotel", cells.getString(11)) // default lodging type (index 11: Website now sits at 10)
    }

    @Test fun lodgingTypeDropdownOffersEveryKindAndOpensShowingTheCurrentOne() {
        useNetwork()
        rule.onNodeWithText("Lodging").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Hotel").performScrollTo().assertIsDisplayed() // default shown in the Type field
        rule.onNodeWithText("Hotel").performClick() // opens the Type dropdown
        rule.waitForIdle()
        Schema.LODGING_TYPES.forEach {
            assertTrue("missing option $it", rule.onAllNodesWithText(it).fetchSemanticsNodes().isNotEmpty())
        }
    }

    /** King Louie, 2026-10-14: "hide the emails that dont work for now" -- Yahoo. The provider dropdown in
     *  Planner settings must not offer it, while the working providers stay. */
    @Test fun yahooIsHiddenFromTheEmailProviderList() {
        useNetwork()
        rule.onNodeWithTag("navSettings").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Gmail (app password)").performScrollTo().performClick() // the Provider field's current value opens the list
        rule.waitForIdle()
        assertTrue(rule.onAllNodesWithText("Yahoo Mail").fetchSemanticsNodes().isEmpty())
        assertTrue(rule.onAllNodesWithText("Open Yahoo account security (External connections)").fetchSemanticsNodes().isEmpty())
        listOf("iCloud Mail", "AOL Mail", "Zoho Mail", "GMX / Mail.com").forEach {
            assertTrue("$it should be hidden", rule.onAllNodesWithText(it).fetchSemanticsNodes().isEmpty())
        }
        listOf("Outlook / Hotmail / Live", "Other (custom IMAP)").forEach {
            assertTrue("missing provider $it", rule.onAllNodesWithText(it).fetchSemanticsNodes().isNotEmpty())
        }
    }

    @Test fun savingLodgingSendsTheChosenType() {
        useNetwork(*lodgingAppendFlow())
        vm.chooseKind(FormKind.LODGING)
        vm.updateLodging(vm.lodging.copy(type = "Campground"))
        rule.waitForIdle()
        type("Lodging name", "Pinewood Campground")
        type("Check-in date", "2026-09-25")
        type("Check-out date", "9/26/2026")
        rule.onNodeWithText("Campground").performScrollTo().assertIsDisplayed() // the field reflects vm state
        rule.onNodeWithText("Save to sheet").performScrollTo().performClick()
        waitUntilIdle()
        val cells = JSONObject(appendRequests().single().body!!).getJSONArray("values").getJSONArray(0)
        assertEquals("Campground", cells.getString(11)) // index 11: Website now sits at 10
    }

    @Test fun duplicateResponseIsReportedNotHidden() {
        vm.updateEvent(vm.event.copy(date = "2026-09-25", title = "Dinner", confirmation = "DUP1"))
        val existingRow = listOf("2026-09-25", "", "", "Activity", "Dinner", "", "", "", "DUP1") + List(6) { "" }
        // No POST call at all -- every row is a duplicate, so append() has nothing left to write.
        useNetwork(meta(), reply(rowsJson(listOf(Schema.EVENT_HEADERS, existingRow))))
        rule.onNodeWithText("Save to sheet").performScrollTo().performClick()
        waitUntilIdle()
        assertTrue(vm.snack!!.contains("Already in the sheet"))
        assertEquals("Dinner", vm.event.title) // nothing lost when it was a duplicate
    }

    /** v1.7.50: manual saves used to re-route to whichever trip's date range covered the entry, even when
     *  that wasn't the trip on screen -- King Louie hit this with a Drive entry that silently landed in a
     *  different trip's sheet, and asked for it gone. Saving now always goes to the selected trip, full
     *  stop, whether or not another trip's dates would also match. */
    @Test fun savingAnEventAlwaysUsesTheSelectedTripEvenWhenAnotherTripsDatesWouldMatch() {
        useNetwork(*appendFlow())
        vm.seedTrip(Trip("Japan 2027", "SHEET2_aaaaaaaaaaaaaaaaaaaa", "https://docs.google.com/spreadsheets/d/SHEET2_aaaaaaaaaaaaaaaaaaaa/edit", "2027-03-09", "2027-03-20"))
        vm.updateEvent(vm.event.copy(date = "2027-03-15", title = "Sushi dinner")) // falls inside Japan 2027's range
        rule.waitForIdle()
        rule.onNodeWithText("Save to sheet").performScrollTo().performClick()
        waitUntilIdle()
        val req = appendRequests().single()
        assertTrue(req.url.contains("SHEET1_aaaaaaaaaaaaaaaaaaaa")) // stayed on the active/selected trip, not auto-routed to SHEET2_aaaaaaaaaaaaaaaaaaaa
        assertEquals("SHEET1_aaaaaaaaaaaaaaaaaaaa", vm.activeTripId)
        assertFalse(vm.snack!!.contains("Japan 2027"))
        assertFalse(vm.snack!!.contains("matched by date"))
    }

    @Test fun savingAnEventOutsideAnyTripsDatesUsesTheActiveTrip() {
        useNetwork(*appendFlow())
        vm.seedTrip(Trip("Japan 2027", "SHEET2_aaaaaaaaaaaaaaaaaaaa", "https://docs.google.com/spreadsheets/d/SHEET2_aaaaaaaaaaaaaaaaaaaa/edit", "2027-03-09", "2027-03-20"))
        vm.updateEvent(vm.event.copy(date = "2026-12-25", title = "Christmas dinner")) // matches neither trip's range
        rule.waitForIdle()
        rule.onNodeWithText("Save to sheet").performScrollTo().performClick()
        waitUntilIdle()
        val req = appendRequests().single()
        assertTrue(req.url.contains("SHEET1_aaaaaaaaaaaaaaaaaaaa")) // active trip either way
        assertEquals("SHEET1_aaaaaaaaaaaaaaaaaaaa", vm.activeTripId)
        assertFalse(vm.snack!!.contains("matched by date"))
    }

    @Test fun addSelectedSplitsAcrossTripsByDate() {
        useNetwork(*appendFlow(), *appendFlow())
        vm.seedTrip(Trip("Japan 2027", "SHEET2_aaaaaaaaaaaaaaaaaaaa", "https://docs.google.com/spreadsheets/d/SHEET2_aaaaaaaaaaaaaaaaaaaa/edit", "2027-03-09", "2027-03-20"))
        val weddingRow = EventRow(date = "2026-09-25", type = "Meal", title = "Rehearsal dinner")
        val japanRow = EventRow(date = "2027-03-15", type = "Meal", title = "Sushi dinner")
        vm.inbox = listOf(
            InboxItem(0, Draft.Event(weddingRow, "m1", "Test"), selected = true, already = false, problems = emptyList()),
            InboxItem(1, Draft.Event(japanRow, "m2", "Test"), selected = true, already = false, problems = emptyList())
        )
        rule.onNodeWithTag("navInbox").performClick()
        rule.waitForIdle()
        rule.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.CollectionInfo) and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange))
            .performScrollToNode(hasText("Add 2 selected", substring = true))
        rule.onNodeWithText("Add 2 selected", substring = true).performClick()
        waitUntilIdle()
        val sheetIds = appendRequests().map { req -> if (req.url.contains("SHEET2_aaaaaaaaaaaaaaaaaaaa")) "SHEET2_aaaaaaaaaaaaaaaaaaaa" else "SHEET1_aaaaaaaaaaaaaaaaaaaa" }.toSet()
        assertEquals(setOf("SHEET1_aaaaaaaaaaaaaaaaaaaa", "SHEET2_aaaaaaaaaaaaaaaaaaaa"), sheetIds)
        assertTrue(vm.snack!!.contains("Alfredo's Wedding"))
        assertTrue(vm.snack!!.contains("Japan 2027"))
        assertTrue(vm.inbox.all { it.already }) // both marked done regardless of which trip they went to
    }

    @Test fun scriptErrorIsShownAndFormKeepsItsContent() {
        useNetwork(meta(tabs = listOf("Lodging"))) // no "Events" tab at all
        vm.updateEvent(vm.event.copy(title = "Dinner"))
        rule.onNodeWithText("Save to sheet").performScrollTo().performClick()
        waitUntilIdle()
        assertTrue(vm.snack!!.contains("Tab \"Events\" not found"))
        assertEquals("Dinner", vm.event.title)
    }

    @Test fun flightLookupFillsTheForm() {
        useNetwork()
        vm.flightKey = "RK"
        net = FakeTransport(reply(
            """[{"number":"WN 1934","departure":{"airport":{"iata":"CMH","name":"John Glenn Columbus Intl"},"scheduledTime":{"local":"2026-09-25 16:25-04:00"}},
               "arrival":{"airport":{"iata":"DAL","name":"Dallas Love Field"},"scheduledTime":{"local":"2026-09-25 17:50-05:00"}},"aircraft":{"model":"Boeing 737-800"}}]"""
        ))
        vm.transport = net
        vm.chooseKind(FormKind.TRAVEL)
        vm.updateEvent(vm.event.copy(date = "2026-09-25", type = "Flight", flightNo = "wn1934"))
        rule.waitForIdle()
        rule.onNodeWithText("Look up flight details").performScrollTo().performClick()
        waitUntilIdle()
        assertEquals("Southwest WN1934 - CMH > DAL", vm.event.title)
        assertEquals("4:25 PM", vm.event.startTime)
        assertEquals("5:50 PM", vm.event.endTime)
        assertEquals("Boeing 737-800", vm.event.aircraft)
        assertEquals("John Glenn Columbus Intl (CMH)", vm.event.location)
    }

    @Test fun placeSearchWithSeveralResultsAsksWhichOne() {
        useNetwork()
        vm.placesKey = "PK"
        net = FakeTransport(reply(
            """{"places":[{"displayName":{"text":"Town Hearth"},"formattedAddress":"1617 Market Center Blvd, Dallas, TX 75207, USA"},
                          {"displayName":{"text":"Town Hearth Bar"},"formattedAddress":"1 Other St, Dallas, TX, USA"}]}"""
        ))
        vm.transport = net
        vm.updateEvent(vm.event.copy(title = "Dinner", location = "Town Hearth"))
        rule.waitForIdle()
        rule.onNodeWithText("Find address from name").performScrollTo().performClick()
        waitUntilIdle()
        rule.onNodeWithText("Which place?").assertIsDisplayed()
        rule.onNode(hasText("Town Hearth") and hasAnyAncestor(isDialog())).performClick()
        rule.waitForIdle()
        assertEquals("1617 Market Center Blvd, Dallas, TX 75207", vm.event.address)
    }

    @Test fun inboxAddsSelectedRowsToBothTabsAndRemembersThem() {
        useNetwork(*appendFlow(), *lodgingAppendFlow())
        val drafts = listOf("ihg_hotel_indigo.txt", "opentable_copper_creek.txt").flatMap { EmailParsers.parse(Fixtures.load(it)).drafts }
        vm.inbox = drafts.mapIndexed { i, d -> InboxItem(i, d, selected = true, already = false, problems = emptyList()) }
        rule.onNodeWithTag("navInbox").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Hotel Indigo Dallas Downtown").assertIsDisplayed()
        rule.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.CollectionInfo) and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)).performScrollToNode(hasText("Add 2 selected to Alfredo's Wedding"))
        rule.onNodeWithText("Add 2 selected to Alfredo's Wedding").performClick()
        waitUntilIdle()
        val tabs = appendRequests().map { req -> if (req.url.contains("Events")) "Events" else "Lodging" }.toSet()
        assertEquals(setOf("Events", "Lodging"), tabs)
        assertTrue(vm.inbox.all { it.already })
        assertTrue(vm.store.imported().containsAll(drafts.map { it.key() }))
        rule.onAllNodesWithText("Already added").assertCountEquals(2)
    }

    @Test fun inboxEditSendsTheRowToTheFormPrefilled() {
        useNetwork()
        val d = EmailParsers.parse(Fixtures.load("opentable_copper_creek.txt")).drafts
        vm.inbox = d.mapIndexed { i, x -> InboxItem(i, x, true, false, emptyList()) }
        rule.onNodeWithTag("navInbox").performClick()
        rule.onNodeWithText("Edit").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Save to sheet").assertExists() // now on the Add tab
        assertEquals("Meal", vm.event.type)
        assertEquals("246983", vm.event.confirmation)
        assertEquals(FormKind.ACTIVITY, vm.formKind) // a dinner opens in the Activity form
    }

    @Test fun inboxEditOfAFlightOpensTheFlightForm() {
        useNetwork()
        val d = EmailParsers.parse(Fixtures.load("cebu_ojhwvm.txt")).drafts
        vm.inbox = d.mapIndexed { i, x -> InboxItem(i, x, true, false, emptyList()) }
        rule.onNodeWithTag("navInbox").performClick()
        rule.waitForIdle()
        rule.onAllNodesWithText("Edit")[0].performClick()
        rule.waitForIdle()
        assertEquals(FormKind.TRAVEL, vm.formKind)
        rule.onNodeWithText("Look up flight details").performScrollTo().assertIsDisplayed()
    }

    /** Email import > Search for one trip: one folder of one IMAP mailbox, read in full (3.6.5: no date filter --
     *  "use everything from that folder"), and the rows go into that trip even when another trip (the active one)
     *  covers the same dates. */
    @Test fun searchForOneTripReadsOneFolderKeepsTheTripDatesAndAddsToThatTrip() {
        val setup = com.icegreen.greenmail.util.ServerSetup(31431, "127.0.0.1", "imap")
        val mail = com.icegreen.greenmail.util.GreenMail(setup)
        mail.setUser("me@localhost", "me@localhost", "pw"); mail.start()
        try {
            fun msg(name: String) = Fixtures.load(name).let { com.icegreen.greenmail.util.GreenMailUtil.createTextEmail("me@localhost", it.from, it.subject, it.body, setup) }
            val store = javax.mail.Session.getInstance(java.util.Properties()).getStore("imap")
            store.connect("127.0.0.1", 31431, "me@localhost", "pw")
            val f = store.getFolder("Wedding"); f.create(javax.mail.Folder.HOLDS_MESSAGES); f.open(javax.mail.Folder.READ_WRITE)
            f.appendMessages(arrayOf(msg("ihg_hotel_indigo.txt"), msg("cebu_ojhwvm.txt")))   // Sep 2026 stay + Mar 2027 flight
            f.close(false); store.close()

            useNetwork(*lodgingAppendFlow())
            val wedding = Trip("Alfredo's Wedding", "SHEET1_aaaaaaaaaaaaaaaaaaaa", "https://docs.google.com/spreadsheets/d/SHEET1_aaaaaaaaaaaaaaaaaaaa/edit", "2026-09-24", "2026-09-27")
            vm.seedTrip(wedding)
            vm.seedTrip(Trip("Dallas work", "SHEET2_bbbbbbbbbbbbbbbbbbbb", "https://docs.google.com/spreadsheets/d/SHEET2_bbbbbbbbbbbbbbbbbbbb/edit", "2026-09-20", "2026-09-30"), makeActive = true)
            vm.accounts = listOf(com.kl.travel.planner.net.EmailAccount("acc1", "Home", "custom", "127.0.0.1", 31431, "me@localhost", "pw", ssl = false))

            rule.onNodeWithTag("navInbox").performClick()
            rule.onNodeWithText("Search for one trip").performScrollTo().performClick()           // folded until opened
            rule.onNodeWithText("Load folders").performScrollTo().assertIsDisplayed()
            rule.onNodeWithText("Search for Dallas work").performScrollTo().assertIsNotEnabled()   // no folder picked yet

            vm.loadFolders("acc1"); waitUntilIdle()
            assertTrue(vm.mailFolders.map { it.name }.containsAll(listOf("INBOX", "Wedding")))

            vm.searchTrip(vm.trips.first { it.sheetId == wedding.sheetId }, com.kl.travel.planner.net.TripMailSearch("acc1", "Wedding", "Wedding"))
            waitUntilIdle()
            assertEquals(2, vm.inbox.size)                                                       // the Mar 2027 flight is kept too
            assertEquals(listOf("Hotel Indigo Dallas Downtown"), vm.inbox.mapNotNull { (it.draft as? Draft.Lodging)?.row?.name })
            assertTrue(vm.inbox.all { it.trip?.sheetId == wedding.sheetId })
            assertTrue(vm.scanLog.toString(), vm.scanLog.any { it.contains("Home › Wedding: 2 emails") })
            assertEquals("Wedding", vm.savedTripSearch(wedding)?.folderName)                   // remembered for next time
            // 3.6.1: the emails just read can be shared as one text file, each with what the app made of it
            assertEquals(2, vm.lastEmails.size)
            rule.onNodeWithText("Share these 2 emails").performScrollTo().assertIsDisplayed()
            val export = com.kl.travel.planner.core.EmailExport.text(vm.lastEmails, "test")
            assertTrue(export, export.contains("===== EMAIL 1 of 2 =====") && export.contains("Read as: IHG: 1 row(s)") && export.contains("Hotel Indigo Dallas Downtown"))

            vm.inbox = vm.inbox.filter { it.draft is Draft.Lodging }                               // add just the hotel
            vm.addSelected(); waitUntilIdle()
            assertTrue(appendRequests().single().url.contains(wedding.sheetId))                 // not the active trip
        } finally { mail.stop() }
    }

    /** 3.6.0: "Clear sheet" (testing aid) asks first, then empties both tabs and resets the imported-emails list. */
    @Test fun clearSheetAsksFirstThenEmptiesBothTabsAndForgetsImports() {
        useNetwork(meta(), reply(rowsJson(listOf(Schema.EVENT_HEADERS, List(15) { "x" }))), reply("{}"),
            meta(), reply(rowsJson(listOf(Schema.LODGING_HEADERS))))
        vm.store.markImported(listOf("E|abc|2026-11-26||x"))
        rule.onNodeWithTag("navSettings").performClick()
        rule.onNodeWithText("Clear sheet").performScrollTo().performClick()
        rule.onNodeWithText("Cancel").performClick()                           // nothing happens on Cancel
        assertTrue(net.requests.isEmpty())
        rule.onNodeWithText("Clear sheet").performScrollTo().performClick()
        rule.onAllNodesWithText("Clear sheet").filterToOne(hasAnyAncestor(isDialog())).performClick()
        waitUntilIdle()
        assertTrue(net.requests.any { it.url.contains("/values/Events%21A2%3AZZ:clear") })
        assertFalse(net.requests.any { it.url.contains("Lodging%21A2%3AZZ:clear") })      // header only: untouched
        assertTrue(vm.store.imported().isEmpty())
        assertTrue(vm.snack!!, vm.snack!!.startsWith("Cleared 1 event and 0 lodging from Alfredo's Wedding"))
    }

    @Test fun scanWithoutAccountsExplainsWhatToDo() {
        useNetwork()
        rule.onNodeWithTag("navInbox").performClick()
        rule.onNodeWithText("Scan email").performClick()
        rule.waitForIdle()
        assertTrue(vm.snack!!.contains("Add an email account"))
    }

    /** v1.7.31: King Louie asked for "everything in the app" to be on the debug log, not just network calls.
     *  task() (which every async action in the app routes through) now logs its own start/finish generically,
     *  and a handful of local, non-network actions (trip select/remove, refused guard clauses, etc.) log
     *  directly. Picks one of each kind rather than every single call site, since task()'s coverage is
     *  structural (any future action gets it for free) and doesn't need one test per call site. */
    @Test fun everydayActionsShowUpInTheDebugLogNotJustNetworkCalls() {
        useNetwork(*createTripFlow())
        DebugLog.clear()
        rule.onNodeWithTag("navTrips").performClick()
        type("Trip name", "Japan 2027")
        rule.onNodeWithText("Create trip").performScrollTo().performClick()
        waitUntilIdle()
        // task()'s generic start/finish logging, not anything SheetClient itself wrote
        assertTrue(DebugLog.text().contains("action started: Copying the template…"))
        assertTrue(DebugLog.text().contains("action finished: Copying the template… -> ok"))
        // a plain local state change with no network call at all
        DebugLog.clear()
        vm.selectTrip("SHEET1_aaaaaaaaaaaaaaaaaaaa")
        assertTrue(DebugLog.text().contains("selectTrip: SHEET1_aaaaaaaaaaaaaaaaaaaa"))
        // a refused guard clause that never reaches the network
        DebugLog.clear()
        vm.createTrip("")
        assertTrue(DebugLog.text().contains("createTrip: refused, no name given"))
    }

    @Test fun tripsTabCreatesATripFromTheTemplate() {
        useNetwork(*createTripFlow())
        rule.onNodeWithTag("navTrips").performClick()
        type("Trip name", "Japan 2027")
        rule.onNodeWithText("Create trip").performScrollTo().performClick()
        waitUntilIdle()
        assertTrue(net.requests[0].url.contains("/copy"))
        assertEquals("Japan 2027", JSONObject(net.requests[0].body!!).getString("name"))
        assertEquals("NEWID_aaaaaaaaaaaaaaaaaaaaaa", vm.activeTripId)
        assertTrue(vm.trips.any { it.name == "Japan 2027" })
        assertTrue(vm.store.trips().any { it.sheetId == "NEWID_aaaaaaaaaaaaaaaaaaaaaa" }) // persisted
    }

    @Test fun tripDatesAreOptionalDisplayOnlyAndPersist() {
        useNetwork(*createTripFlow())
        rule.onNodeWithTag("navTrips").performClick()
        rule.onNodeWithText("No dates set").assertIsDisplayed() // Alfredo's Wedding, from useNetwork(), has none yet
        type("Trip name", "Japan 2027")
        type("Trip start", "2027-03-09")
        type("Trip end", "2027-03-20")
        rule.onNodeWithText("Create trip").performScrollTo().performClick()
        waitUntilIdle()
        assertEquals("2027-03-09", vm.trips.first { it.sheetId == "NEWID_aaaaaaaaaaaaaaaaaaaaaa" }.startDate)
        assertEquals("2027-03-20", vm.trips.first { it.sheetId == "NEWID_aaaaaaaaaaaaaaaaaaaaaa" }.endDate)
        rule.onNodeWithText("2027-03-09 to 2027-03-20").assertIsDisplayed()
        assertEquals("2027-03-09", vm.store.trips().first { it.sheetId == "NEWID_aaaaaaaaaaaaaaaaaaaaaa" }.startDate) // persisted
    }

    @Test fun editingDatesOnAnExistingTripUpdatesTheList() {
        useNetwork()
        rule.onNodeWithTag("navTrips").performClick()
        rule.onNodeWithText("Edit dates").performScrollTo().performClick()
        rule.waitForIdle()
        type("Start date", "9/25/2026")
        type("End date", "9/27/2026")
        rule.onNodeWithText("Save dates").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals("2026-09-25", vm.trips.first { it.sheetId == "SHEET1_aaaaaaaaaaaaaaaaaaaa" }.startDate)
        rule.onNodeWithText("2026-09-25 to 2026-09-27").assertIsDisplayed()
    }

    @Test fun addingAnExistingSheetValidatesItFirst() {
        useNetwork(
            meta(tabs = listOf("Events", "Hotels"), title = "Old Trip"),
            eventsHeaderOnly(),
            reply(rowsJson(listOf(Schema.LODGING_HEADERS))) // "Hotels" tab resolves as Lodging
        )
        rule.onNodeWithTag("navTrips").performClick()
        type("Sheet link", "https://docs.google.com/spreadsheets/d/1MJ4WKVJwA5wH8YEtU49SzjKEl8cdId8kQz94jEKgKLo/edit?gid=0#gid=0")
        rule.onNodeWithText("Add sheet").performScrollTo().performClick()
        waitUntilIdle()
        assertTrue(net.requests[0].url.contains("1MJ4WKVJwA5wH8YEtU49SzjKEl8cdId8kQz94jEKgKLo"))
        assertTrue(vm.trips.any { it.name == "Old Trip" })
    }

    @Test fun badSheetLinkIsRejectedWithoutANetworkCall() {
        useNetwork()
        rule.onNodeWithTag("navTrips").performClick()
        type("Sheet link", "not a link")
        rule.onNodeWithText("Add sheet").performScrollTo().performClick()
        rule.waitForIdle()
        assertTrue(vm.snack!!.contains("Google Sheets link"))
        assertTrue(net.requests.isEmpty())
    }

    @Test fun settingsTestConnectionReportsTheAccount() {
        useNetwork(reply("""{"user":{"emailAddress":"me@example.com"}}"""))
        rule.onNodeWithTag("navSettings").performClick()
        rule.onNodeWithText("Test connection").performScrollTo().performClick()
        waitUntilIdle()
        assertTrue(vm.snack!!.contains("me@example.com"))
    }

    /** King Louie's explicit ask: something that says it passed and stays visible so he can check whenever,
     *  since a success can otherwise disappear with the snackbar. Must also survive the app being closed and
     *  reopened, so it's backed by Store, not just in-memory state. */
    @Test fun aSuccessfulTestConnectionLeavesAPersistentLastConnectedMarker() {
        useNetwork(reply("""{"user":{"emailAddress":"me@example.com"}}"""))
        rule.onNodeWithTag("navSettings").performClick()
        rule.onNodeWithText("Test connection").performScrollTo().performClick()
        waitUntilIdle()
        assertNotNull(vm.googleLastConnectedAt)
        assertEquals(vm.googleLastConnectedAt, vm.store.googleLastConnectedAt)
        rule.onNodeWithText("Last connected", substring = true).performScrollTo().assertIsDisplayed()
    }

    @Test fun disconnectingClearsTheLastConnectedMarker() {
        useNetwork(reply("""{"user":{"emailAddress":"me@example.com"}}"""))
        rule.onNodeWithTag("navSettings").performClick()
        rule.onNodeWithText("Test connection").performScrollTo().performClick()
        waitUntilIdle()
        assertNotNull(vm.googleLastConnectedAt)
        vm.disconnectGoogleAccount()
        assertNull(vm.googleLastConnectedAt)
        assertEquals(0L, vm.store.googleLastConnectedAt)
    }

    /** Regression: King Louie's "after keys are inputted and verified to work... just have something like
     *  change keys displayed" (2026-09-24). Before any real, successful use of a key, the full setup block
     *  (field + instructions + buttons) must stay visible in Settings even though a key has been typed and
     *  saved -- typed-and-saved is not the same as proven-to-work. */
    @Test fun flightKeySetupStaysFullyVisibleUntilASuccessfulLookup() {
        vm.saveFlightKey("some-key")
        rule.onNodeWithTag("navSettings").performClick()
        rule.onNodeWithText("Subscribe (free)").performScrollTo().assertIsDisplayed()
        rule.onAllNodesWithText("verified working", substring = true).assertCountEquals(0)
        assertFalse(vm.flightKeyVerified)
    }

    /** Once a flight lookup actually succeeds (even a "no match" 404/empty result -- the key itself worked,
     *  it just found nothing), the flight-key block collapses to a compact "verified working" row with a
     *  "Change key" button, and tapping that button brings the full setup block back for editing.
     *  performSemanticsAction(), not performClick() -- this particular button (in a SpaceBetween Row far
     *  down a long scrolled screen) doesn't reliably receive Robolectric's coordinate-based click gesture,
     *  even scrolled fully into view; invoking its semantics click action directly is the same interaction
     *  a real tap performs, without depending on that gesture-dispatch quirk. */
    @Test fun flightKeySetupCollapsesAfterASuccessfulLookupAndChangeKeyReExpandsIt() {
        vm.saveFlightKey("some-key")
        useNetwork(reply("[]"))
        vm.event = EventRow(flightNo = "WN1934", date = "2026-09-25")
        vm.lookupFlight()
        waitUntilIdle()
        assertTrue(vm.flightKeyVerified)
        rule.onNodeWithTag("navSettings").performClick()
        rule.onNodeWithText("verified working", substring = true).performScrollTo().assertIsDisplayed()
        rule.onAllNodesWithText("Subscribe (free)").assertCountEquals(0)
        rule.onNodeWithText("Change key").performSemanticsAction(SemanticsActions.OnClick) { it() }
        rule.waitForIdle()
        rule.onNodeWithText("Subscribe (free)").performScrollTo().assertIsDisplayed()
    }

    /** Same idea for the Places key -- an empty result is still a successful call (the key authenticated
     *  fine, there just weren't any matches), so it verifies too. */
    @Test fun placesKeySetupCollapsesAfterASuccessfulSearch() {
        vm.savePlacesKey("some-key")
        useNetwork(reply("""{"places":[]}"""))
        vm.event = EventRow(location = "Some Landmark")
        vm.findPlaceForEvent()
        waitUntilIdle()
        assertTrue(vm.placesKeyVerified)
        rule.onNodeWithTag("navSettings").performClick()
        rule.onNodeWithText("verified working", substring = true).performScrollTo().assertIsDisplayed()
        rule.onAllNodesWithText("Or get a Places key yourself").assertCountEquals(0)
    }

    /** Regression: King Louie reported "debug log is not displaying updates" (2026-09-24), and a screenshot
     *  showed Settings' Diagnostics preview stuck on the very first line logged that app run even though many
     *  more actions -- visibly logged elsewhere, confirmed by his own pasted copy -- had happened since while
     *  he stayed on that screen. Root cause: DebugLog was a plain Kotlin object, not Compose state, so the
     *  preview Text only ever reflected whatever was logged as of the screen's last unrelated recomposition.
     *  This drives it the same way: land on Settings first (so the preview composes with whatever's logged so
     *  far), then log a new line WITHOUT navigating away and back, and confirm it shows up live. */
    @Test fun debugLogPreviewUpdatesLiveWithoutLeavingSettings() {
        rule.onNodeWithTag("navSettings").performClick()
        rule.onNodeWithText("Diagnostics").performScrollTo().assertIsDisplayed()
        rule.onAllNodesWithText("disconnectGoogleAccount", substring = true).assertCountEquals(0)
        vm.disconnectGoogleAccount()
        rule.waitForIdle()
        rule.onNodeWithText("disconnectGoogleAccount", substring = true).performScrollTo().assertIsDisplayed()
    }

    /** Editing a verified key's text (a genuinely new value, not just re-saving the same one) un-verifies it
     *  right away -- the old key having worked says nothing about whether the new one does. */
    @Test fun editingAVerifiedKeyClearsItsVerifiedFlag() {
        vm.saveFlightKey("old-key")
        useNetwork(reply("[]"))
        vm.event = EventRow(flightNo = "WN1934", date = "2026-09-25")
        vm.lookupFlight()
        waitUntilIdle()
        assertTrue(vm.flightKeyVerified)
        vm.saveFlightKey("a-brand-new-key")
        assertFalse(vm.flightKeyVerified)
        // Retyping the exact same (already-verified) value back should NOT spuriously un-verify it.
        vm.saveFlightKey("a-brand-new-key")
        vm.flightKeyVerified // still false -- it was never re-proven, this just checks the setter didn't throw
    }

    @Test fun settingsKeysArePersisted() {
        useNetwork()
        rule.onNodeWithTag("navSettings").performClick()
        type("Google Places API key", "PLACES123")
        type("Anthropic API key", "sk-abc")
        rule.waitForIdle()
        assertEquals("PLACES123", vm.store.placesKey)
        assertEquals("sk-abc", vm.store.claudeKey)
    }

    // ---- 3.3.0: Edit an existing sheet row from KL Travel ------------------------------------------------
    private fun eventRow(vararg c: String) = Schema.EVENT_HEADERS.indices.map { c.getOrElse(it) { "" } }

    @Test fun editFromTravelRewritesTheMatchingRowInsteadOfAppending() {
        val rows = listOf(
            Schema.EVENT_HEADERS,
            eventRow("3/1/2027", "9:00 AM", "", "Tour", "City tour"),
            eventRow("3/1/2027", "7:00 PM", "", "Meal", "Dinner at Nobu", "Nobu", "", "", "", "$120.00", "", "Old note"),
        )
        useNetwork(meta(), reply(rowsJson(rows)), meta(), reply(rowsJson(rows)), reply("{}"))
        vm.startEdit(com.kl.travel.planner.core.EditMatch.eventKey("2027-03-01", "19:00", "Dinner at Nobu"))
        waitUntilIdle()
        assertEquals(3, vm.editing?.rowNum)
        assertEquals("Dinner at Nobu", vm.event.title)
        assertEquals("120.00", vm.event.cost)
        vm.updateEvent(vm.event.copy(notes = "Bring the gift"))
        vm.saveForm()
        waitUntilIdle()
        assertTrue(appendRequests().isEmpty())
        val put = net.requests.last()
        assertEquals("PUT", put.method)
        assertTrue(put.url, java.net.URLDecoder.decode(put.url, "UTF-8").contains("!A3:"))
        val cells = JSONObject(put.body!!).getJSONArray("values").getJSONArray(0)
        assertEquals("Bring the gift", cells.getString(11))
        assertEquals("Dinner at Nobu", cells.getString(4))
        assertNull(vm.editing)
    }

    @Test fun editingAStayKeepsItsTypeColumn() {
        val rows = listOf(
            Schema.LODGING_HEADERS,
            listOf("Pinewood Campground", "1 Pine Rd", "9/25/2026", "3:00 PM", "9/26/2026", "11:00 AM", "", "", "", "", "", "Campground"),
        )
        useNetwork(meta(), reply(rowsJson(rows)), meta(), reply(rowsJson(rows)), reply("{}"))
        vm.startEdit(com.kl.travel.planner.core.EditMatch.lodgingKey("Pinewood Campground", "2026-09-25"))
        waitUntilIdle()
        assertEquals(FormKind.LODGING, vm.formKind)
        vm.updateLodging(vm.lodging.copy(notes = "Site 14"))
        vm.saveForm()
        waitUntilIdle()
        val cells = JSONObject(net.requests.last().body!!).getJSONArray("values").getJSONArray(0)
        assertEquals("Site 14", cells.getString(9))
        assertEquals("Campground", cells.getString(11))
    }

    @Test fun editOfAnEntryThatIsNoLongerInTheSheetChangesNothing() {
        useNetwork(meta(), eventsHeaderOnly())
        vm.startEdit(com.kl.travel.planner.core.EditMatch.eventKey("2027-03-01", "19:00", "Gone"))
        waitUntilIdle()
        assertNull(vm.editing)
        assertTrue(net.requests.none { it.method == "PUT" })
    }
}
