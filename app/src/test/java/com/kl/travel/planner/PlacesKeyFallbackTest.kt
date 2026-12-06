package com.kl.travel.planner

import android.content.Context
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import com.kl.travel.data.Prefs
import com.kl.travel.planner.data.Store
import com.kl.travel.planner.net.HttpResult
import com.kl.travel.planner.ui.AppViewModel
import com.kl.travel.planner.ui.PlannerPage
import com.kl.travel.planner.ui.PlannerPageContent
import com.kl.travel.ui.KLTheme
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * 5.5.1 (King Louie: "im having trouble with my google places api key" -- the Planner said "Add a Google Places API
 * key in Planner settings first" although KL Travel already had his Google Maps key, which covers Places API (New)).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class PlacesKeyFallbackTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val travelKey = "AIzaSyTRAVELkey0000000000000000000000000"
    private val plannerKey = "AIzaSyPLANNERkey000000000000000000000000"
    private lateinit var vm: AppViewModel

    @Before fun fresh() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        listOf("kl_trip_entry", "kl_trip_entry_secure", "kl_trip_entry_secure_fallback", "kltravel").forEach {
            ctx.getSharedPreferences(it, Context.MODE_PRIVATE).edit().clear().commit()
        }
        vm = ViewModelProvider(rule.activity)[AppViewModel::class.java]
        vm.resetKeyVerificationForTest()
        vm.savePlacesKey("")
    }

    private fun app() = vm.getApplication<android.app.Application>()
    private fun idle() { repeat(50) { shadowOf(Looper.getMainLooper()).idle(); rule.waitForIdle(); Thread.sleep(5) } }
    private val placeReply = HttpResult(200, """{"places":[{"displayName":{"text":"Portillo's"},"formattedAddress":"2101 W Airport Fwy, Irving, TX 75062, USA","nationalPhoneNumber":"(972) 555-0100"}]}""")

    @Test fun storeUsesKlTravelsMapsKeyUnlessAPlannerKeyWasTyped() {
        val store = Store(app()); val prefs = Prefs(app())
        prefs.mapsKey = ""; store.placesKey = ""
        assertEquals("", store.placesKeyToUse())
        prefs.mapsKey = travelKey
        assertEquals(travelKey, store.placesKeyToUse())
        assertEquals("the Planner's own box stays empty", "", store.placesKey)
        store.placesKey = plannerKey
        assertEquals("a key typed for the Planner wins", plannerKey, store.placesKeyToUse())
    }

    @Test fun findAddressFromNameWorksWithJustTheKlTravelKey() {
        Prefs(app()).mapsKey = travelKey
        val net = FakeTransport(placeReply)
        vm.transport = net
        vm.event = vm.event.copy(title = "portillo's dfw")
        vm.findPlaceForEvent()
        idle()
        val req = net.requests.single { it.url.contains("places:searchText") }
        assertEquals(travelKey, req.headers["X-Goog-Api-Key"])
        assertEquals("2101 W Airport Fwy, Irving, TX 75062", vm.event.address)
        assertNotEquals("Add a Google Places API key in Planner settings first", vm.snack)
    }

    @Test fun withNoKeyAnywhereItSaysWhereToAddIt() {
        Prefs(app()).mapsKey = ""
        val net = FakeTransport(placeReply)
        vm.transport = net
        vm.event = vm.event.copy(title = "portillo's dfw")
        vm.findPlaceForEvent()
        idle()
        assertTrue(net.requests.isEmpty())
        assertTrue(vm.snack.orEmpty(), vm.snack.orEmpty().contains("Google Maps key in Travel settings"))
    }

    @Test fun settingsSaysTheTravelKeyIsUsedInsteadOfShowingAnEmptyBox() {
        Prefs(app()).mapsKey = travelKey
        rule.setContent { KLTheme { PlannerPageContent(vm, PlannerPage.SETTINGS, PaddingValues()) {} } }
        idle()
        rule.onNodeWithTag("places_uses_travel_key").performScrollTo().assertExists()
        rule.onNodeWithText("✓ Place lookups use your KL Travel Google Maps key").assertExists()
        rule.onNodeWithText("Google Places API key").assertDoesNotExist()
        rule.onNodeWithText("Use a different key").performClick()
        idle()
        rule.onNodeWithText("Google Places API key").assertExists()
        rule.onNodeWithText("Optional: leave empty to use your KL Travel Google Maps key.").assertExists()
    }
}
