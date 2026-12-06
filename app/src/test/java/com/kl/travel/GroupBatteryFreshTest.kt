package com.kl.travel

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Battery2Bar
import androidx.compose.material.icons.filled.BatteryAlert
import androidx.compose.material.icons.filled.BatteryFull
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.core.app.ApplicationProvider
import com.kl.travel.data.Group
import com.kl.travel.data.GroupMember
import com.kl.travel.data.GroupMethod
import com.kl.travel.data.Prefs
import com.kl.travel.net.MyLocation
import com.kl.travel.ui.GroupController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant

/** 5.8.0 (King Louie, looking at "36%" on his Group card: "Icon but how can we make this update better as you can
 *  see my battery is a lot higher"). Picked: show its age, and update while the app is open. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class GroupBatteryFreshTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val ctx get() = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var prefs: Prefs
    private var clock = Instant.parse("2027-02-23T08:00:00Z")
    private val luis = "luis@gmail.com"

    @Before fun fresh() {
        ctx.getSharedPreferences("kltravel", Context.MODE_PRIVATE).edit().clear().commit()
        prefs = Prefs(ctx)
    }

    private fun phone(store: FakeGroupStore, signedIn: Boolean = true) =
        GroupController(CoroutineScope(Dispatchers.Unconfined), prefs, store, { if (signedIn) luis to "Luis" else null },
            { MyLocation.Fix(35.6, 139.7, 12) }, { 80 }, { "SHEET" }, owner = { "Luis" }, now = { clock })

    private fun onMap(store: FakeGroupStore, battery: Int = 36) {
        prefs.putLong("groupOn_SHEET", 1L)
        store.rows += GroupMember("Luis", luis, GroupMethod.GOOGLE_MAPS, "https://maps.app.goo.gl/x", battery = battery,
            updated = clock.minusSeconds(3 * 3600))
    }

    @Test fun openingTheAppSendsYourBatteryThenOnlyEvery10MinAnd5Points() {
        val store = FakeGroupStore(); onMap(store); val g = phone(store)
        g.appOpened(); g.onBattery(88)                                   // app opens: sent
        assertEquals(listOf(luis to 88), store.batterySaves)
        assertEquals(88, store.rows.single().battery); assertEquals(clock, store.rows.single().batteryAt)
        g.onBattery(87)                                                  // tiny change right away: not sent
        clock = clock.plusSeconds(11 * 60); g.onBattery(85)              // 11 min later, only 3 points: not sent
        assertEquals(1, store.batterySaves.size)
        g.onBattery(82)                                                  // 6 points since last: sent
        assertEquals(82, store.rows.single().battery); assertEquals(2, store.batterySaves.size)
        clock = clock.plusSeconds(60); g.onBattery(70)                   // big change but within 10 min: waits
        assertEquals(2, store.batterySaves.size)
        clock = clock.plusSeconds(20 * 60); g.appOpened(); g.onBattery(70)   // reopened later: sent even with no change
        assertEquals(3, store.batterySaves.size)
        g.appOpened(); g.onBattery(70)                                   // reopened again right away: 10-min gap holds
        assertEquals(3, store.batterySaves.size)
    }

    @Test fun nothingIsSentWhenNotOnTheMapOrNotSignedIn() {
        val store = FakeGroupStore()
        phone(store).apply { appOpened(); onBattery(90) }
        assertTrue("not on any group map", store.batterySaves.isEmpty())
        onMap(store)
        phone(store, signedIn = false).apply { appOpened(); onBattery(90) }
        assertTrue("not signed in", store.batterySaves.isEmpty())
        assertEquals(36, store.rows.single().battery)
    }

    @Test fun cardShowsHowOldTheBatteryIs() {
        val old = GroupMember("Luis", luis, battery = 36, updated = clock.minusSeconds(3 * 3600))
        assertEquals("36% · 3 h ago", Group.batteryText(old, clock))
        val fresh = old.copy(battery = 88, batteryAt = clock.minusSeconds(120))
        assertEquals("88% · 2 min ago", Group.batteryText(fresh, clock))
        assertNull(Group.batteryText(old.copy(battery = null), clock))
        // The new column round-trips and older 12-column tabs still read.
        val parsed = Group.parse(listOf(Group.HEADER, Group.row(fresh))).single()
        assertEquals(fresh.batteryAt, parsed.batteryAt)
        val oldTab = listOf(Group.HEADER.dropLast(1), Group.row(old).dropLast(1))
        assertNull(Group.parse(oldTab).single().batteryAt)
        assertEquals("Battery at", Group.HEADER[Group.COL_BATTERY_AT - 1]); assertEquals("Battery %", Group.HEADER[Group.COL_BATTERY - 1])
    }

    @Test fun sendingYourSpotAlsoStampsTheBatteryTime() = kotlinx.coroutines.runBlocking {
        val store = FakeGroupStore(); prefs.putLong("groupOn_SHEET", 1L)
        val g = phone(store); g.method = GroupMethod.TRIP_SHEET
        assertTrue(g.send("SHEET", low = false))
        assertEquals(80, store.rows.single().battery); assertEquals(clock, store.rows.single().batteryAt)
    }

    @Test fun memberCardHasABatteryIconAndAge() {
        val store = FakeGroupStore(); onMap(store, battery = 4)
        store.rows[0] = store.rows[0].copy(batteryAt = clock.minusSeconds(600), lowBatteryAt = clock)
        val vmCtx = rule.activity
        val tvm = androidx.lifecycle.ViewModelProvider(vmCtx)[com.kl.travel.ui.TravelViewModel::class.java]
        tvm.group.store = store; tvm.group.me = { luis to "Luis" }; tvm.group.sheetId = { "SHEET" }; tvm.group.now = { clock }
        tvm.group.refresh()
        rule.setContent { com.kl.travel.ui.KLTheme { com.kl.travel.ui.GroupScreen(tvm, androidx.compose.foundation.layout.PaddingValues()) {} } }
        rule.waitForIdle()
        rule.onNodeWithTag("battery_icon_$luis").assertExists()
        rule.onNodeWithTag("battery_$luis").assertTextEquals("4% · " + Group.ageText(clock.minusSeconds(600)))
        assertEquals(Icons.Filled.BatteryAlert, com.kl.travel.ui.batteryIcon(4))
        assertEquals(Icons.Filled.Battery2Bar, com.kl.travel.ui.batteryIcon(36))
        assertEquals(Icons.Filled.BatteryFull, com.kl.travel.ui.batteryIcon(100))
    }
}
