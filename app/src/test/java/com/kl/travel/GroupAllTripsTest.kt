package com.kl.travel

import android.content.Context
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.DpRect
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import com.kl.travel.data.*
import com.kl.travel.net.GroupStore
import com.kl.travel.net.MyLocation
import com.kl.travel.ui.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Instant

/** One Group tab per trip sheet. */
class SheetsFake : GroupStore {
    val sheets = mutableMapOf<String, FakeGroupStore>()
    fun of(id: String) = sheets.getOrPut(id) { FakeGroupStore() }
    override suspend fun read(sheetId: String) = of(sheetId).read(sheetId)
    override suspend fun save(sheetId: String, m: GroupMember) = of(sheetId).save(sheetId, m)
    override suspend fun ping(sheetId: String, target: GroupMember, from: String, at: Instant) = of(sheetId).ping(sheetId, target, from, at)
    override suspend fun addPerson(sheetId: String, email: String) = of(sheetId).addPerson(sheetId, email)
    override suspend fun saveBattery(sheetId: String, email: String, level: Int, at: Instant) = of(sheetId).saveBattery(sheetId, email, level, at)
}

/** 5.2.0: "Share with all my trips", and the Group button no longer sits on top of Share. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class GroupAllTripsTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val ctx get() = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var prefs: Prefs
    private val clock = Instant.parse("2027-02-23T08:00:00Z")

    @Before fun fresh() {
        ctx.getSharedPreferences("kltravel", Context.MODE_PRIVATE).edit().clear().commit()
        prefs = Prefs(ctx)
    }

    private fun phone(store: GroupStore, email: String = "luis@gmail.com", name: String = "Luis") =
        GroupController(CoroutineScope(Dispatchers.Unconfined), prefs, store, { email to name }, { MyLocation.Fix(36.1, -115.17, 10) }, { 80 },
            { "VEGAS" }, allSheetIds = { listOf("VEGAS", "TOKYO", "MANILA") }, now = { clock }).also { it.method = GroupMethod.TRIP_SHEET }

    @Test fun oneSwitchPutsYouOnEveryTripsGroupMapAndOffAgain() {
        val store = SheetsFake(); val p = phone(store)
        assertFalse(p.allTrips); assertFalse(p.isOn("TOKYO"))
        p.setSharing(true)                                            // this trip by its own switch
        p.setAllTrips(true)
        assertTrue(p.allTrips)
        listOf("VEGAS", "TOKYO", "MANILA").forEach { assertTrue(it, p.isOn(it)); assertNotNull(it, store.of(it).rows.single().lat) }
        assertEquals("You're on the group map of all 3 of your trips.", p.message)
        p.setAllTrips(false)
        assertNull(store.of("TOKYO").rows.single().lat); assertNull(store.of("MANILA").rows.single().lat)
        assertNotNull("this trip keeps its own switch", store.of("VEGAS").rows.single().lat)
        assertTrue(p.isOn("VEGAS")); assertFalse(p.isOn("TOKYO"))
    }

    @Test fun pingsOnAnyTripAreAnsweredAndFivePercentGoesToEveryTripOnce() = runBlocking {
        val store = SheetsFake(); val p = phone(store)
        p.setAllTrips(true)
        store.ping("MANILA", store.read("MANILA").single(), "Sabrina", clock.plusSeconds(60))
        val before = store.of("MANILA").rows.single().updated
        val later = phone(store).also { }                           // same phone a little later
        GroupController(CoroutineScope(Dispatchers.Unconfined), prefs, store, { "luis@gmail.com" to "Luis" }, { MyLocation.Fix(36.1, -115.17, 10) },
            { 80 }, { "VEGAS" }, allSheetIds = { listOf("VEGAS", "TOKYO", "MANILA") }, now = { clock.plusSeconds(120) }).answerIfAsked()
        assertTrue(store.of("MANILA").rows.single().updated!!.isAfter(before))
        assertFalse(Group.needsAnswer(store.of("MANILA").rows.single()))
        later.onBattery(5)
        listOf("VEGAS", "TOKYO", "MANILA").forEach { assertEquals(it, clock, store.of(it).rows.single().lowBatteryAt) }
        store.sheets.values.forEach { it.rows.clear() }
        later.onBattery(4)
        assertTrue("once per trip until charged", store.sheets.values.all { it.rows.isEmpty() })
    }

    @Test fun backgroundFivePercentReachesEveryTripWithAllTripsOn() = runBlocking {
        val store = SheetsFake()
        LastFix.save(prefs, MyLocation.Fix(36.1, -115.17, 10), clock.minusSeconds(600))
        prefs.putLong("groupAllTrips", 1)
        for (id in listOf("VEGAS", "TOKYO")) assertEquals("sent last spot", lowBatteryInBackground(prefs, store, id, "luis@gmail.com" to "Luis", 5, clock))
        assertEquals("already sent", lowBatteryInBackground(prefs, store, "TOKYO", "luis@gmail.com" to "Luis", 5, clock))
        assertTrue(groupOn(prefs, "ANY")); prefs.putLong("groupAllTrips", 0); assertFalse(groupOn(prefs, "ANY"))
    }

    @Test fun groupScreenHasTheAllTripsSwitch() {
        val vm = ViewModelProvider(rule.activity)[TravelViewModel::class.java]
        vm.prefs.trips().forEach { vm.prefs.deleteTrip(it.id) }
        vm.selectTrip(vm.prefs.addTrip("Vegas", "https://docs.google.com/spreadsheets/d/1AbCdEfGhIjKlMnOpQrStUvWxYz0123456789/edit").id)
        vm.prefs.addTrip("Tokyo", "https://docs.google.com/spreadsheets/d/2XyZdEfGhIjKlMnOpQrStUvWxYz0123456789/edit")
        val store = SheetsFake(); vm.group.store = store; vm.group.me = { "luis@gmail.com" to "Luis" }
        vm.group.locate = { MyLocation.Fix(36.1, -115.17, 10) }; vm.group.method = GroupMethod.TRIP_SHEET
        shadowOf(ctx as android.app.Application).grantPermissions(android.Manifest.permission.ACCESS_FINE_LOCATION)
        rule.setContent { KLTheme { GroupScreen(vm, PaddingValues(), onPlannerSettings = {}) } }
        repeat(30) { shadowOf(Looper.getMainLooper()).idle() }
        rule.onNodeWithTag("group_all").performClick()
        repeat(100) { shadowOf(Looper.getMainLooper()).idle(); if (store.sheets.size == 2 && store.sheets.values.all { it.rows.isNotEmpty() }) return@repeat; Thread.sleep(10) }
        assertTrue(vm.group.allTrips)
        assertEquals(2, store.sheets.count { it.value.rows.isNotEmpty() })
        vm.group.closeScreen()
    }

    @Test fun groupAndShareButtonsSitSideBySide() {
        val vm = ViewModelProvider(rule.activity)[TravelViewModel::class.java]
        vm.prefs.trips().forEach { vm.prefs.deleteTrip(it.id) }
        val t = vm.prefs.addTrip("Las Vegas Thanksgiving", "")
        vm.selectTrip(t.id)
        runBlocking {
            TravelDb.get(ctx).dao().replaceAll(t.id, listOf(EventEntity(Trips.scopedId(t.id, "e1"), "2026-11-26", "12:00", null, "Flight",
                "Frontier F91051 - DFW > LAS", "DFW", "", "F91051", "", null, "Transit", "", tripId = t.id)), emptyList())
        }
        var opened = 0
        rule.setContent { KLTheme { TimelineScreen(vm, PaddingValues(), onOpenSettings = {}, onOpenGroup = { opened++ }) } }
        repeat(100) { shadowOf(Looper.getMainLooper()).idle(); if (vm.items.value.isNotEmpty()) return@repeat; Thread.sleep(10) }
        rule.waitForIdle()
        val g = rule.onNodeWithTag("open_group").getBoundsInRoot()
        val s = rule.onNodeWithTag("share_trip").getBoundsInRoot()
        fun overlap(a: DpRect, b: DpRect) = a.left < b.right && b.left < a.right && a.top < b.bottom && b.top < a.bottom
        assertFalse("Group $g and Share $s must not overlap", overlap(g, s))
        rule.onNodeWithTag("open_group").performClick()
        assertEquals(1, opened)
        rule.onNodeWithTag("share_trip").performClick()
        rule.onNodeWithTag("share_app").assertExists()
    }

    // ---- 5.2.0: the number on Share, and everyone shared with shows on the Group screen ----

    @Test fun countIsEveryoneWithAccessPlusTheGroupNotCountingYou() {
        assertEquals(3, com.kl.travel.net.LinkAccess.count(listOf("luis@gmail.com", "sabrina@gmail.com", "ana@gmail.com"),
            listOf("Sabrina@Gmail.com", "joe@gmail.com", "luis@gmail.com"), "luis@gmail.com"))
        assertEquals(1, com.kl.travel.net.LinkAccess.count(null, listOf("joe@gmail.com"), "luis@gmail.com"))
        assertNull(com.kl.travel.net.LinkAccess.count(null, emptyList(), "luis@gmail.com"))
        assertEquals(0, com.kl.travel.net.LinkAccess.count(listOf("luis@gmail.com"), emptyList(), "LUIS@gmail.com"))
    }

    @Test fun shareButtonShowsHowManyPeople() {
        val vm = ViewModelProvider(rule.activity)[TravelViewModel::class.java]
        vm.prefs.trips().forEach { vm.prefs.deleteTrip(it.id) }
        val t = vm.prefs.addTrip("Las Vegas Thanksgiving", "https://docs.google.com/spreadsheets/d/1AbCdEfGhIjKlMnOpQrStUvWxYz0123456789/edit")
        vm.shareCounter = { 3 }
        vm.selectTrip(t.id)
        runBlocking {
            TravelDb.get(ctx).dao().replaceAll(t.id, listOf(EventEntity(Trips.scopedId(t.id, "e1"), "2026-11-26", "12:00", null, "Flight",
                "Frontier F91051 - DFW > LAS", "DFW", "", "F91051", "", null, "Transit", "", tripId = t.id)), emptyList())
        }
        rule.setContent { KLTheme { TimelineScreen(vm, PaddingValues(), onOpenSettings = {}) } }
        repeat(100) { shadowOf(Looper.getMainLooper()).idle(); if (vm.items.value.isNotEmpty() && vm.shareCount == 3) return@repeat; Thread.sleep(10) }
        assertEquals(3, vm.shareCount)
        rule.onNodeWithTag("share_count", useUnmergedTree = true).assertExists()
        rule.onNodeWithText("3", useUnmergedTree = true).assertExists()
        // 5.13.3: the number is on the Group (people) button, not on Share.
        rule.onNode(hasTestTag("share_count") and hasAnyAncestor(hasTestTag("open_group")), useUnmergedTree = true).assertExists()
        rule.onNode(hasTestTag("share_count") and hasAnyAncestor(hasTestTag("share_trip")), useUnmergedTree = true).assertDoesNotExist()
        assertEquals(3L, vm.prefs.getLong("shareCount_1AbCdEfGhIjKlMnOpQrStUvWxYz0123456789"))   // shows at once next time
        vm.shareCounter = { 0 }; vm.refreshShareCount()
        repeat(50) { shadowOf(Looper.getMainLooper()).idle() }
        rule.onNodeWithTag("share_count", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test fun groupScreenListsEveryoneSharedWithEvenBeforeTheyJoin() {
        val vm = ViewModelProvider(rule.activity)[TravelViewModel::class.java]
        vm.prefs.trips().forEach { vm.prefs.deleteTrip(it.id) }
        vm.selectTrip(vm.prefs.addTrip("Vegas", "https://docs.google.com/spreadsheets/d/1AbCdEfGhIjKlMnOpQrStUvWxYz0123456789/edit").id)
        val store = SheetsFake()
        store.of("1AbCdEfGhIjKlMnOpQrStUvWxYz0123456789").rows += GroupMember("Sabrina", "sabrina@gmail.com", GroupMethod.TRIP_SHEET,
            lat = 36.1, lng = -115.17, updated = Instant.now())
        vm.group.store = store; vm.group.me = { "luis@gmail.com" to "Luis" }
        vm.group.peopleWithAccess = { listOf("luis@gmail.com", "Sabrina@gmail.com", "joe.smith@gmail.com") }
        rule.setContent { KLTheme { GroupScreen(vm, PaddingValues(), onPlannerSettings = {}) } }
        repeat(100) { shadowOf(Looper.getMainLooper()).idle(); if (vm.group.sharedOnly.isNotEmpty()) return@repeat; Thread.sleep(10) }
        assertEquals(listOf("joe.smith@gmail.com"), vm.group.sharedOnly)      // not you, not Sabrina (already on the map)
        rule.onNodeWithTag("member_sabrina@gmail.com").assertExists()
        rule.onNodeWithTag("shared_joe.smith@gmail.com").assertExists()
        rule.onNodeWithText("Shared with · not on the group map yet").assertExists()
        rule.onNodeWithTag("route_joe.smith@gmail.com").assertDoesNotExist()
        vm.group.closeScreen()
    }

    @Test fun mapsLinkStepsCoverUntilYouTurnThisOff() {
        assertTrue(MAPS_LINK_STEPS.contains("Until you turn this off"))
        assertTrue(MAPS_LINK_STEPS.contains("text it to yourself"))
        assertTrue(MAPS_LINK_STEPS.contains("Copy to clipboard"))
        val vm = ViewModelProvider(rule.activity)[TravelViewModel::class.java]
        vm.prefs.trips().forEach { vm.prefs.deleteTrip(it.id) }
        vm.selectTrip(vm.prefs.addTrip("Vegas", "https://docs.google.com/spreadsheets/d/1AbCdEfGhIjKlMnOpQrStUvWxYz0123456789/edit").id)
        vm.group.store = SheetsFake(); vm.group.me = { "luis@gmail.com" to "Luis" }; vm.group.method = GroupMethod.GOOGLE_MAPS
        rule.setContent { KLTheme { GroupScreen(vm, PaddingValues(), onPlannerSettings = {}) } }
        repeat(30) { shadowOf(Looper.getMainLooper()).idle() }
        rule.onNodeWithTag("maps_steps").assertExists()
        rule.onNodeWithText("text it to yourself", substring = true).assertExists()
        vm.group.closeScreen()
    }
}
