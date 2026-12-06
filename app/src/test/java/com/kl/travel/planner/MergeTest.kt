package com.kl.travel.planner

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.kl.travel.data.Prefs
import com.kl.travel.planner.core.Links
import com.kl.travel.planner.data.Store
import com.kl.travel.planner.data.Trip
import com.kl.travel.planner.net.Providers
import com.kl.travel.planner.ui.AppViewModel
import com.kl.travel.planner.ui.TripHost
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val ID_A = "1AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"
private const val ID_B = "1BBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBB"
private fun url(id: String) = "https://docs.google.com/spreadsheets/d/$id/edit"

/** The Travel + Planner merge: one shared trip list, and the Yahoo provider hidden. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class MergeTest {
    private lateinit var ctx: Context
    private lateinit var travel: Prefs
    private lateinit var store: Store

    @Before fun setUp() {
        ctx = ApplicationProvider.getApplicationContext()
        listOf("kltravel", "kl_trip_entry", "kl_trip_entry_secure", "kl_trip_entry_secure_fallback").forEach {
            ctx.getSharedPreferences(it, Context.MODE_PRIVATE).edit().clear().commit()
        }
        travel = Prefs(ctx)
        store = Store(ctx)
        // Prefs.trips() on a fresh install writes an empty list; make sure we start from exactly that.
        travel.trips().forEach { travel.deleteTrip(it.id) }
    }

    // ---- shared trip list ----------------------------------------------------------------------------

    @Test fun plannerSeesTheTripsTravelAlreadyHas() {
        travel.addTrip("Philippines 2027", url(ID_A))
        travel.addTrip("Alfredo's Wedding", url(ID_B))
        val trips = store.trips()
        assertEquals(listOf("Philippines 2027", "Alfredo's Wedding"), trips.map { it.name })
        assertEquals(listOf(ID_A, ID_B), trips.map { it.sheetId })
        assertEquals(url(ID_A), trips[0].url)
    }

    @Test fun aTravelTripWithoutARealSheetLinkIsNotOfferedForWriting() {
        travel.addTrip("No link yet", "")
        travel.addTrip("Not a sheet", "https://example.com/hello")
        travel.addTrip("Real one", url(ID_A))
        assertEquals(listOf("Real one"), store.trips().map { it.name })
    }

    @Test fun activeTripFollowsTravelsActiveTripAndSwitchesIt() {
        val a = travel.addTrip("A", url(ID_A))
        val b = travel.addTrip("B", url(ID_B))
        travel.activeTripId = a.id
        assertEquals(ID_A, store.activeTripId)
        store.activeTripId = ID_B
        assertEquals(b.id, travel.activeTripId)
        assertEquals(ID_B, store.activeTripId)
        store.activeTripId = "not-a-trip" // unknown ids change nothing
        assertEquals(ID_B, store.activeTripId)
    }

    @Test fun noTripsMeansNoActiveTrip() {
        assertEquals("", store.activeTripId)
        assertTrue(store.trips().isEmpty())
    }

    @Test fun datesAreKeptByPlannerWhileMembershipStaysWithTravel() {
        travel.addTrip("Japan 2027", url(ID_A))
        store.saveTrips(listOf(Trip("Japan 2027", ID_A, url(ID_A), "2027-03-09", "2027-03-20")))
        val t = store.trips().single()
        assertEquals("2027-03-09", t.startDate)
        assertEquals("2027-03-20", t.endDate)
        // saveTrips must never add or drop trips in Travel's list
        store.saveTrips(emptyList())
        assertEquals(1, travel.trips().size)
        assertEquals("", store.trips().single().startDate)
    }

    @Test fun headlessAddAndRemoveGoThroughTravelsList() {
        store.addTravelTrip("Created here", url(ID_A))
        assertEquals(listOf("Created here"), travel.trips().map { it.name })
        assertEquals(ID_A, store.activeTripId) // a trip just added is the active one
        store.removeTravelTrip(ID_A)
        assertTrue(travel.trips().isEmpty())
    }

    @Test fun flightKeyFallsBackToTravelsKeyAndOwnKeyWins() {
        assertEquals("", store.flightKey)
        travel.flightKey = "TRAVEL-KEY"
        assertEquals("TRAVEL-KEY", store.flightKey)
        store.flightKey = "PLANNER-KEY"
        assertEquals("PLANNER-KEY", store.flightKey)
    }

    // ---- TripHost: Travel's own screens stay in step ---------------------------------------------------

    /** Stands in for the app's real host (which asks Travel's view model): records the call and, like the
     *  real one, makes Travel actually switch trips. */
    private inner class RecordingHost : TripHost {
        val calls = mutableListOf<String>()
        override fun addTrip(name: String, sheetUrl: String) { calls += "add:$name"; travel.activeTripId = travel.addTrip(name, sheetUrl).id }
        override fun deleteTrip(sheetId: String) {
            calls += "delete:$sheetId"
            travel.trips().firstOrNull { Links.sheetId(it.sheetUrl) == sheetId }?.let { travel.deleteTrip(it.id) }
        }
        override fun selectTrip(sheetId: String) {
            calls += "select:$sheetId"
            travel.trips().firstOrNull { Links.sheetId(it.sheetUrl) == sheetId }?.let { travel.activeTripId = it.id }
        }
    }

    private fun plannerVm(): AppViewModel = AppViewModel(ctx as android.app.Application)

    @Test fun switchingTripsInPlannerGoesThroughTravel() {
        val a = travel.addTrip("A", url(ID_A))
        travel.addTrip("B", url(ID_B))
        travel.activeTripId = a.id
        val vm = plannerVm()
        val host = RecordingHost().also { vm.tripHost = it }
        vm.selectTrip(ID_B)
        assertEquals(listOf("select:$ID_B"), host.calls)
        assertEquals(ID_B, vm.activeTripId)
        host.calls.clear()
        vm.selectTrip(ID_B) // already active in Travel: nothing to tell it
        assertTrue(host.calls.isEmpty())
    }

    @Test fun removingATripInPlannerAsksTravelToDeleteIt() {
        travel.addTrip("A", url(ID_A))
        val vm = plannerVm()
        val host = RecordingHost().also { vm.tripHost = it }
        vm.removeTrip(ID_A)
        assertEquals(listOf("delete:$ID_A"), host.calls)
        assertTrue(vm.trips.isEmpty())
        assertTrue(travel.trips().isEmpty())
    }

    @Test fun plannerPicksUpTripsAddedOrSwitchedOnTheTravelSide() {
        val vm = plannerVm()
        assertTrue(vm.trips.isEmpty())
        val a = travel.addTrip("A", url(ID_A))
        val b = travel.addTrip("B", url(ID_B))
        travel.activeTripId = b.id
        vm.refreshTripsFromTravel()
        assertEquals(listOf("A", "B"), vm.trips.map { it.name })
        assertEquals(ID_B, vm.activeTripId)
        travel.activeTripId = a.id
        vm.refreshTripsFromTravel()
        assertEquals(ID_A, vm.activeTripId)
    }

    // ---- email providers -------------------------------------------------------------------------------

    @Test fun yahooIsHiddenFromTheOfferedProvidersButStillKnown() {
        assertFalse(Providers.VISIBLE.any { it.key == "yahoo" })
        assertTrue(Providers.PRESETS.any { it.key == "yahoo" })              // preset kept so saved accounts still resolve
        assertEquals("Yahoo Mail", Providers.byKey("yahoo").label)
        assertEquals(setOf("yahoo", "icloud", "aol", "zoho", "gmx", "gmail"), Providers.HIDDEN)
        listOf("gmailapp", "outlook", "custom").forEach { key ->
            assertTrue("$key should still be offered", Providers.VISIBLE.any { it.key == key })
        }
        assertEquals(Providers.PRESETS.size - 6, Providers.VISIBLE.size)
        listOf("icloud", "aol", "zoho", "gmx").forEach { assertTrue(Providers.PRESETS.any { p -> p.key == it }) } // still resolvable for saved accounts
    }

    @Test fun sheetIdsAreParsedTheSameWayForBothApps() {
        assertEquals(ID_A, Links.sheetId(url(ID_A)))
        assertEquals(null, Links.sheetId("https://example.com/x"))
    }

    @org.junit.Test fun gmailAppPasswordIsOfferedForEveryoneAndIsPlainImap() {
        val p = com.kl.travel.planner.net.Providers.VISIBLE.firstOrNull { it.key == "gmailapp" }
        org.junit.Assert.assertNotNull(p)
        org.junit.Assert.assertEquals("imap.gmail.com", p!!.host)
        org.junit.Assert.assertEquals(993, p.port)
        org.junit.Assert.assertTrue(com.kl.travel.planner.net.Providers.VISIBLE.none { it.key == "gmail" })   // one-tap is hidden (3.1.5)
    }

    @org.junit.Test fun gmailOneTapIsHiddenButStillResolvesForSavedAccounts() {
        org.junit.Assert.assertTrue(com.kl.travel.planner.net.Providers.VISIBLE.none { it.key == "gmail" })
        org.junit.Assert.assertEquals("gmail", com.kl.travel.planner.net.Providers.byKey("gmail").key)
        org.junit.Assert.assertEquals("gmailapp", com.kl.travel.planner.net.Providers.VISIBLE.first().key) // app-password Gmail is the default
    }

    @org.junit.Test fun adStatusReportsLastResult() {
        com.kl.travel.ui.AdStatus.set("Banner failed: No fill (code 3)")
        org.junit.Assert.assertEquals("Banner failed: No fill (code 3)", com.kl.travel.ui.AdStatus.text.value)
    }
}
