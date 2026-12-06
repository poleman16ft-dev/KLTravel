package com.kl.travel

import android.app.NotificationManager
import android.content.Context
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import com.kl.travel.data.*
import com.kl.travel.net.GroupException
import com.kl.travel.net.GroupStore
import com.kl.travel.net.MyLocation
import com.kl.travel.ui.*
import com.kl.travel.work.Notifier
import com.kl.travel.work.checkGroup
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

/** An in-memory Group tab shared by several "phones". */
class FakeGroupStore : GroupStore {
    val rows = mutableListOf<GroupMember>()
    var failWith: Throwable? = null
    val pings = mutableListOf<Pair<String, String>>()       // target email -> from
    val added = mutableListOf<String>()
    override suspend fun read(sheetId: String) = rows.mapIndexed { i, m -> m.copy(row = i + 2) }
    override suspend fun save(sheetId: String, m: GroupMember) {
        failWith?.let { throw it }
        val i = rows.indexOfFirst { it.key == m.key }
        // Like the real sheet: your save doesn't touch the ping columns.
        if (i >= 0) rows[i] = m.copy(pingFrom = rows[i].pingFrom, pingAt = rows[i].pingAt, lowBatteryAt = m.lowBatteryAt ?: rows[i].lowBatteryAt)
        else rows += m
    }
    override suspend fun ping(sheetId: String, target: GroupMember, from: String, at: Instant) {
        failWith?.let { throw it }
        val i = rows.indexOfFirst { it.key == target.key }
        rows[i] = rows[i].copy(pingFrom = from, pingAt = at); pings += target.key to from
    }
    override suspend fun addPerson(sheetId: String, email: String) { failWith?.let { throw it }; added += email }
    val batterySaves = mutableListOf<Pair<String, Int>>()
    override suspend fun saveBattery(sheetId: String, email: String, level: Int, at: Instant): Boolean {
        failWith?.let { throw it }
        val i = rows.indexOfFirst { it.key == email.trim().lowercase() }
        if (i < 0) return false
        rows[i] = rows[i].copy(battery = level, batteryAt = at); batterySaves += email to level
        return true
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class GroupTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val ctx get() = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var prefs: Prefs
    private var clock = Instant.parse("2027-02-23T08:00:00Z")

    @Before fun fresh() {
        ctx.getSharedPreferences("kltravel", Context.MODE_PRIVATE).edit().clear().commit()
        prefs = Prefs(ctx)
    }

    private fun phone(store: GroupStore, email: String, name: String, fix: MyLocation.Fix? = MyLocation.Fix(35.6, 139.7, 12), battery: Int = 80) =
        GroupController(CoroutineScope(Dispatchers.Unconfined), prefs, store, { email to name }, { fix }, { battery }, { "SHEET" },
            owner = { "Luis" }, now = { clock })

    // ---- the Group tab ----

    @Test fun rowsRoundTripAndColumnsAreFoundByHeader() {
        val m = GroupMember("Sabrina", "sabrina@gmail.com", GroupMethod.TRIP_SHEET, "", 35.658034, 139.701636, 9, 41,
            Instant.parse("2027-02-23T08:00:00Z"), "Luis", Instant.parse("2027-02-23T08:05:00Z"), null)
        val parsed = Group.parse(listOf(Group.HEADER, Group.row(m))).single()
        assertEquals(m.copy(row = 2), parsed)
        val shuffled = listOf(listOf("Email", "Name", "Latitude", "Longitude", "Method"), listOf("a@x.com", "Ann", "1.5", "2.5", "Through the trip sheet"))
        Group.parse(shuffled).single().let { assertEquals("Ann", it.name); assertEquals(1.5, it.lat); assertEquals(GroupMethod.TRIP_SHEET, it.method) }
        assertEquals(GroupMethod.GOOGLE_MAPS, GroupMethod.parse(""))          // "otherwise default to 5"
        assertTrue(Group.isMapsLink("https://maps.app.goo.gl/AbC123")); assertFalse(Group.isMapsLink("https://evil.example/maps"))
        assertEquals("5 min ago", Group.ageText(clock.minusSeconds(300), clock))
        assertEquals("35.658034,139.701636", Group.dest(m))
    }

    // ---- ping and answer ----

    @Test fun lookingAtTheMapPingsEveryoneSharingThroughTheSheetAndTheirOpenAppAnswers() = runBlocking {
        val store = FakeGroupStore()
        val luis = phone(store, "luis@gmail.com", "Luis")
        val sabrina = phone(store, "sabrina@gmail.com", "Sabrina", MyLocation.Fix(35.66, 139.70, 8))
        val maps = phone(store, "ana@gmail.com", "Ana")
        sabrina.method = GroupMethod.TRIP_SHEET
        prefs.putLong("groupOn_SHEET", 1)
        assertTrue(sabrina.send("SHEET", low = false))
        val sabrinaFirst = store.rows.first { it.key == "sabrina@gmail.com" }.updated
        maps.method = GroupMethod.GOOGLE_MAPS; maps.mapsLink = "https://maps.app.goo.gl/Ana1"
        assertTrue(maps.send("SHEET", low = false))
        assertNull(store.rows.first { it.key == "ana@gmail.com" }.lat)         // Google Maps shows where Ana is
        luis.method = GroupMethod.TRIP_SHEET
        clock = clock.plusSeconds(600)
        luis.openScreen(); luis.closeScreen()
        assertEquals(listOf("sabrina@gmail.com" to "Luis"), store.pings)       // only trip-sheet people, not Ana, not himself
        assertTrue(Group.needsAnswer(store.read("SHEET").first { it.key == "sabrina@gmail.com" }))
        clock = clock.plusSeconds(30)
        sabrina.answerIfAsked()                                                  // her app is open
        val s = store.read("SHEET").first { it.key == "sabrina@gmail.com" }
        assertTrue(s.updated!!.isAfter(sabrinaFirst)); assertFalse(Group.needsAnswer(s))
        luis.openScreen(); luis.closeScreen()                                    // looking again right away doesn't re-ping
        assertEquals(1, store.pings.size)
    }

    @Test fun turningOffRemovesYourSpot() {
        val store = FakeGroupStore()
        val p = phone(store, "sabrina@gmail.com", "Sabrina"); p.method = GroupMethod.TRIP_SHEET
        p.setSharing(true)
        assertNotNull(store.rows.single().lat)
        p.setSharing(false)
        assertNull(store.rows.single().lat); assertNull(store.rows.single().lng)
        assertFalse(p.isOn())
    }

    @Test fun googleMapsIsTheDefaultAndNeedsTheSharingLink() {
        val store = FakeGroupStore()
        val p = phone(store, "luis@gmail.com", "Luis")
        assertEquals(GroupMethod.GOOGLE_MAPS, p.method)
        p.setSharing(true)
        assertTrue(store.rows.isEmpty()); assertTrue(p.message!!.contains("Google Maps location-sharing link"))
        p.mapsLink = "https://maps.app.goo.gl/Luis1"; p.shareNow()
        assertEquals("https://maps.app.goo.gl/Luis1", store.rows.single().mapsLink)
    }

    @Test fun noEditAccessSaysWhoToAsk() {
        val store = FakeGroupStore().apply { failWith = GroupException(GroupException.NO_EDIT) }
        val p = phone(store, "sabrina@gmail.com", "Sabrina"); p.method = GroupMethod.TRIP_SHEET
        p.setSharing(true)
        assertEquals("You can't write to this trip's sheet yet. Ask Luis to add sabrina@gmail.com (Group > Add someone).", p.message)
    }

    // ---- 5% battery ----

    @Test fun atFivePercentYourSpotIsSentOnceUntilCharged() {
        val store = FakeGroupStore()
        val p = phone(store, "luis@gmail.com", "Luis", battery = 5)
        p.mapsLink = "https://maps.app.goo.gl/Luis1"
        prefs.putLong("groupOn_SHEET", 1)
        p.onBattery(6); assertTrue(store.rows.isEmpty())
        p.onBattery(5)
        val r = store.rows.single()
        assertEquals(clock, r.lowBatteryAt); assertEquals(5, r.battery); assertNotNull(r.lat)    // even Google Maps people send a spot
        store.rows.clear()
        p.onBattery(4); assertTrue(store.rows.isEmpty())                   // once
        p.onBattery(60); p.onBattery(5); assertEquals(1, store.rows.size)  // again after charging
        prefs.putLong("groupOn_SHEET", 0); store.rows.clear(); p.onBattery(60); p.onBattery(5)
        assertTrue("not on the group map: nothing sent", store.rows.isEmpty())
    }

    // ---- app closed: notifications ----

    @Test fun backgroundCheckNotifiesOnceForAPingAndOnceForSomeonesDeadPhone() = runBlocking {
        shadowOf(ctx as android.app.Application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        Notifier.createChannels(ctx)
        val store = FakeGroupStore()
        store.rows += GroupMember("Sabrina", "sabrina@gmail.com", GroupMethod.TRIP_SHEET, updated = clock.minusSeconds(900),
            pingFrom = "Luis", pingAt = clock)
        store.rows += GroupMember("Ana", "ana@gmail.com", lat = 35.0, lng = 139.0, battery = 5, updated = clock, lowBatteryAt = clock)
        prefs.putLong("groupOn_SHEET", 1)
        assertEquals(listOf("Luis wants your location", "Ana's phone is almost dead"), checkGroup(ctx, prefs, store, "SHEET", "sabrina@gmail.com"))
        assertEquals(emptyList<String>(), checkGroup(ctx, prefs, store, "SHEET", "sabrina@gmail.com"))
        val nm = shadowOf(ctx.getSystemService(NotificationManager::class.java))
        assertEquals(2, nm.allNotifications.size)
        val tap = shadowOf(nm.allNotifications.first().contentIntent).savedIntent
        assertEquals("group", tap.getStringExtra(Notifier.EXTRA_SCREEN))
    }

    // ---- the Group screen ----

    @Test fun groupScreenShowsEveryoneWithRouteAndPing() {
        val vm = ViewModelProvider(rule.activity)[TravelViewModel::class.java]
        vm.prefs.trips().forEach { vm.prefs.deleteTrip(it.id) }
        vm.selectTrip(vm.prefs.addTrip("Tokyo", "https://docs.google.com/spreadsheets/d/1AbCdEfGhIjKlMnOpQrStUvWxYz0123456789/edit").id)
        val store = FakeGroupStore()
        store.rows += GroupMember("Luis", "luis@gmail.com", GroupMethod.TRIP_SHEET, lat = 35.62, lng = 139.74, updated = Instant.now())
        store.rows += GroupMember("Sabrina", "sabrina@gmail.com", GroupMethod.TRIP_SHEET, lat = 35.658034, lng = 139.701636, battery = 5,
            updated = Instant.now().minusSeconds(300), lowBatteryAt = Instant.now().minusSeconds(300))
        store.rows += GroupMember("Ana", "ana@gmail.com", GroupMethod.GOOGLE_MAPS, mapsLink = "https://maps.app.goo.gl/Ana1", updated = Instant.now())
        vm.group.store = store
        vm.group.me = { "luis@gmail.com" to "Luis" }
        rule.setContent { KLTheme { GroupScreen(vm, PaddingValues(), onPlannerSettings = {}) } }
        repeat(100) { shadowOf(Looper.getMainLooper()).idle(); if (vm.group.members.size == 3) return@repeat; Thread.sleep(10) }
        rule.onNodeWithText("Everyone in this group").assertExists()
        rule.onNodeWithText("Luis (you)").assertExists()
        rule.onNodeWithText("Sabrina").assertExists()
        rule.onNodeWithText("Phone almost dead", substring = true).assertExists()
        rule.onNodeWithText("Shares with Google Maps").assertExists()
        assertTrue("opening the screen pinged Sabrina", store.pings.contains("sabrina@gmail.com" to "Luis"))
        rule.onNodeWithTag("route_sabrina@gmail.com").performScrollTo().performClick()
        val nav = shadowOf(rule.activity).nextStartedActivity
        assertTrue(nav.dataString, nav.dataString!!.contains("35.658034%2C139.701636") || nav.dataString!!.contains("35.658034,139.701636"))
        rule.onNodeWithTag("maps_ana@gmail.com").performScrollTo().performClick()
        assertEquals("https://maps.app.goo.gl/Ana1", shadowOf(rule.activity).nextStartedActivity.dataString)
        rule.onNodeWithTag("route_ana@gmail.com").assertDoesNotExist()        // no spot to route to; Google Maps has it
        rule.onNodeWithTag("ping_ana@gmail.com").assertDoesNotExist()
        rule.onNodeWithTag("ping_sabrina@gmail.com").performScrollTo().performClick()
        repeat(50) { shadowOf(Looper.getMainLooper()).idle() }
        assertEquals(2, store.pings.count { it.first == "sabrina@gmail.com" })
        vm.group.closeScreen()
    }
}
