package com.kl.travel

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.kl.travel.data.*
import com.kl.travel.ui.TravelViewModel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** 3.9.0: sharing a whole trip with someone else who has KL Travel, and getting the sender's updates. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class TripShareTest {
    private val ev = EventEntity("t3_e1a", "2026-12-04", "08:15", "10:40", "Flight", "AA 1234 DFW-LAS", "DFW", "DFW Airport",
        "AA1234", "ABC123", 166.9, "", "Window, bring snacks", seat = "12A", aircraft = "A321", cabin = "Main", tripId = 3)
    private val dinner = EventEntity("t3_e2b", "2026-12-04", "19:30", null, "Dinner", "Dinner at Carbone", "Carbone", "3770 Las Vegas Blvd S",
        "", "R-778", null, "Uber", "", tripId = 3)
    private val hotel = HotelEntity("t3_h9", "Aria", "3730 Las Vegas Blvd S", "2026-12-04", "15:00", "2026-12-07", "11:00",
        "HX55", "702-590-7111", 612.5, "King bed", tripId = 3, website = "https://aria.mgmresorts.com")
    private val sheet = "https://docs.google.com/spreadsheets/d/1AbCdEfGhIjKlMnOpQrStUvWxYz0123456789/edit"

    @Test fun everyDetailSurvivesTheTrip() {
        val p = TripShare.decode(TripShare.encode("Vegas", sheet, listOf(ev, dinner), listOf(hotel), "3.9.0"))
        assertEquals("Vegas", p.name); assertEquals(sheet, p.sheetUrl)
        assertEquals(listOf(ev.copy(id = "e1a", tripId = 1L), dinner.copy(id = "e2b", tripId = 1L)), p.events)
        assertEquals(listOf(hotel.copy(id = "h9", tripId = 1L)), p.hotels)
        assertEquals("2 events, 1 stay", p.summary)
    }

    @Test fun otherFilesAreRefusedWithAClearMessage() {
        val bad = runCatching { TripShare.decode("""{"app":"KLTravel","format":1}""") }.exceptionOrNull()
        assertEquals("That isn't a shared KL Travel trip.", bad?.message)
        assertEquals("That isn't a shared KL Travel trip.", runCatching { TripShare.decode("hello") }.exceptionOrNull()?.message)
        val newer = TripShare.encode("X", "", listOf(ev), emptyList(), "9").replace("\"format\": 1", "\"format\": 99")
        assertTrue(runCatching { TripShare.decode(newer) }.exceptionOrNull()!!.message!!.contains("newer"))
        val empty = TripShare.encode("X", "", emptyList(), emptyList(), "9")
        assertEquals("That shared trip is empty.", runCatching { TripShare.decode(empty) }.exceptionOrNull()?.message)
    }

    @Test fun fileNameAndIdsAreSafe() {
        assertEquals("Alfredos Wedding.kltrip", TripShare.fileName("Alfredo's Wedding"))
        assertEquals("Trip.kltrip", TripShare.fileName("???"))
        assertEquals("e1a", TripShare.rawId("t12_e1a")); assertEquals("e1a", TripShare.rawId("e1a"))
    }

    @Test fun onlyRealChangesCountAsAnUpdate() {
        assertFalse(Trips.changed(listOf(ev, dinner), listOf(dinner, ev), listOf(hotel), listOf(hotel)))
        assertTrue(Trips.changed(listOf(ev), listOf(ev.copy(startTime = "09:00")), listOf(hotel), listOf(hotel)))
        assertTrue(Trips.changed(listOf(ev), listOf(ev), listOf(hotel), emptyList()))
    }

    private fun freshVm(): Pair<TravelViewModel, ActivityScenario<ComponentActivity>> {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        ctx.getSharedPreferences("kltravel", Context.MODE_PRIVATE).edit().clear().commit()
        shadowOf(ctx.packageManager).addActivityIfNotPresent(android.content.ComponentName(ctx, ComponentActivity::class.java))
        val sc = ActivityScenario.launch(ComponentActivity::class.java)
        lateinit var vm: TravelViewModel
        sc.onActivity { vm = ViewModelProvider(it)[TravelViewModel::class.java] }
        Prefs(ctx).trips().forEach { Prefs(ctx).deleteTrip(it.id) }
        return vm to sc
    }

    @Before fun clean() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        runBlocking { (1L..5L).forEach { TravelDb.get(ctx).dao().deleteTrip(it) } }
    }

    @Test fun someoneWithNoSetupGetsTheWholeTripAndItIsMarkedForUpdates() {
        val (vm, sc) = freshVm()
        sc.use {
            vm.showSetup = true
            // No sheet link here so the test doesn't go online; a real share carries it.
            vm.receiveShared(TripShare.encode("Vegas", "", listOf(ev, dinner), listOf(hotel), "3.9.0"))
            assertEquals("Vegas", vm.pendingShare?.name)
            assertNull(vm.pendingShareExisting)
            vm.acceptShared()
            val dao = TravelDb.get(ApplicationProvider.getApplicationContext()).dao()
            var rows = 0
            repeat(100) { shadowOf(android.os.Looper.getMainLooper()).idle(); rows = runBlocking { dao.eventsOnce(vm.prefs.activeTripId).size }; if (rows == 2 && !vm.showSetup) return@repeat; Thread.sleep(20) }
            val id = vm.prefs.activeTripId
            assertEquals("Vegas", vm.prefs.activeTrip()?.name)
            assertEquals(2, rows)
            assertEquals(listOf("Carbone", "DFW").sorted(), runBlocking { dao.eventsOnce(id) }.map { it.location }.sorted())
            assertEquals("HX55", runBlocking { dao.hotelsOnce(id) }.single().confirmation)
            assertTrue(vm.prefs.isShared(id))
            assertFalse(vm.showSetup)                  // they land on the trip, not on setup
            assertNull(vm.pendingShare)
            assertTrue(vm.syncMessage!!.startsWith("Added Vegas: 2 events, 1 stay"))
        }
    }

    @Test fun aTripYouAlreadyHaveIsUpdatedNotCopiedAndBadFilesSaySo() {
        val (vm, sc) = freshVm()
        sc.use {
            val mine = vm.prefs.addTrip("My Vegas", sheet)
            vm.receiveShared(TripShare.encode("Vegas", sheet.replace("/edit", "/edit#gid=0"), listOf(ev), emptyList(), "3.9.0"))
            assertEquals(mine.id, vm.pendingShareExisting?.id)
            vm.pendingShare = null
            vm.receiveShared("not a trip")
            assertNull(vm.pendingShare)
            assertEquals("That isn't a shared KL Travel trip.", vm.syncMessage)
            vm.prefs.setShared(mine.id, true); assertTrue(vm.prefs.isShared(mine.id))
            vm.prefs.deleteTrip(mine.id); assertFalse(vm.prefs.isShared(mine.id))
        }
    }
}

/** The "Add <trip>?" pop-up someone sees after tapping a shared trip. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class SharedTripDialogTest {
    @get:org.junit.Rule val rule = androidx.compose.ui.test.junit4.createAndroidComposeRule<ComponentActivity>()

    @Test fun popUpSaysWhatTheyGetAndNotNowCloses() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        ctx.getSharedPreferences("kltravel", Context.MODE_PRIVATE).edit().clear().commit()
        val vm = ViewModelProvider(rule.activity)[TravelViewModel::class.java]
        val e = EventEntity("e1", "2026-12-04", "19:30", null, "Dinner", "Dinner", "Carbone", "", "", "", null, "", "")
        vm.receiveShared(TripShare.encode("Vegas", "https://docs.google.com/spreadsheets/d/1AbCdEfGhIjKlMnOpQrStUvWxYz0123456789/edit", listOf(e), emptyList(), "3.9.0"))
        rule.setContent { com.kl.travel.ui.KLTheme { com.kl.travel.ui.SharedTripDialog(vm) } }
        rule.onNodeWithText("Add Vegas?").assertExists()
        rule.onNodeWithText("your copy updates too", substring = true).assertExists()
        rule.onNodeWithText("Not now").performClick()
        rule.waitForIdle()
        assertNull(vm.pendingShare)
        rule.onNodeWithText("Add Vegas?").assertDoesNotExist()
    }
}
