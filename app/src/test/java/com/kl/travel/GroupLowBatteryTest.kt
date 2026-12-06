package com.kl.travel

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import com.kl.travel.data.*
import com.kl.travel.net.MyLocation
import com.kl.travel.ui.*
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

/** 5.1.1: no background location. At 5% (app open or closed) the group gets the last spot saved while the app was open. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class GroupLowBatteryTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val ctx get() = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var prefs: Prefs
    private val now = Instant.parse("2027-02-24T10:00:00Z")
    private val me = "luis@gmail.com" to "Luis"

    @Before fun fresh() {
        ctx.getSharedPreferences("kltravel", Context.MODE_PRIVATE).edit().clear().commit()
        prefs = Prefs(ctx)
        prefs.putLong("groupOn_SHEET", 1)
    }

    private fun run(store: FakeGroupStore, level: Int?) = runBlocking { lowBatteryInBackground(prefs, store, "SHEET", me, level, now) }

    @Test fun atFivePercentTheLastSavedSpotGoesOutWithItsTimeOnceUntilCharged() {
        val store = FakeGroupStore()
        val seen = now.minusSeconds(3 * 3600)
        LastFix.save(prefs, MyLocation.Fix(35.62, 139.74, 20), seen)
        assertEquals("battery ok", run(store, 6)); assertTrue(store.rows.isEmpty())
        assertEquals("sent last spot", run(store, 5))
        val r = store.rows.single()
        assertEquals(35.62, r.lat!!, 0.0); assertEquals(139.74, r.lng!!, 0.0)
        assertEquals(seen, r.updated)                  // "last seen" = when the spot was saved, not now
        assertEquals(now, r.lowBatteryAt); assertEquals(5, r.battery); assertEquals("Luis", r.name)
        assertEquals("already sent", run(store, 3))
        assertEquals("battery ok", run(store, 40))     // charged past 10%: armed again
        assertEquals("sent last spot", run(store, 5))
    }

    @Test fun noSavedSpotStillWarnsAndOffTheMapSendsNothing() {
        val store = FakeGroupStore()
        assertEquals("sent without a spot", run(store, 5))
        assertNull(store.rows.single().lat); assertEquals(now, store.rows.single().lowBatteryAt)
        prefs.putLong(lowSentKey("SHEET"), 0); prefs.putLong("groupOn_SHEET", 0); store.rows.clear()
        assertEquals("not on the group map", run(store, 5)); assertTrue(store.rows.isEmpty())
        prefs.putLong("groupOn_SHEET", 1)
        assertEquals("not signed in", runBlocking { lowBatteryInBackground(prefs, store, "SHEET", null, 5, now) })
    }

    @Test fun googleMapsPeopleSendTheirLinkAndLastSpot() {
        val store = FakeGroupStore()
        prefs.putStr("groupMethod", GroupMethod.GOOGLE_MAPS.name); prefs.putStr("groupMapsLink", "https://maps.app.goo.gl/Luis1")
        LastFix.save(prefs, MyLocation.Fix(35.66, 139.70, 8), now.minusSeconds(600))
        run(store, 4)
        val r = store.rows.single()
        assertEquals("https://maps.app.goo.gl/Luis1", r.mapsLink); assertEquals(35.66, r.lat!!, 0.0)
    }

    @Test fun othersAreToldLastSeenWithTheTime() = runBlocking {
        shadowOf(ctx as android.app.Application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        com.kl.travel.work.Notifier.createChannels(ctx)
        val seen = Instant.parse("2027-02-24T22:12:00Z")
        val store = FakeGroupStore()
        store.rows += GroupMember("Sabrina", "sabrina@gmail.com", lat = 35.0, lng = 139.0, battery = 5, updated = seen, lowBatteryAt = seen.plusSeconds(3600))
        com.kl.travel.work.checkGroup(ctx, prefs, store, "SHEET", "luis@gmail.com")
        val n = shadowOf(ctx.getSystemService(android.app.NotificationManager::class.java)).allNotifications.single()
        assertEquals("Sabrina's phone is almost dead", n.extras.getString(android.app.Notification.EXTRA_TITLE))
        val text = n.extras.getCharSequence(android.app.Notification.EXTRA_TEXT).toString()
        assertTrue(text, text.startsWith("Last seen ") && text.contains(Group.clock(seen)) && text.contains("route there"))
        assertEquals("4:12 PM", Group.clock(seen, seen, java.time.ZoneId.of("America/Chicago")))
        assertEquals("Feb 24, 4:12 PM", Group.clock(seen, seen.plusSeconds(86400 * 2), java.time.ZoneId.of("America/Chicago")))
    }

    @Test fun batteryIsReadFromTheSystemBroadcast() {
        @Suppress("DEPRECATION") ctx.sendStickyBroadcast(Intent(Intent.ACTION_BATTERY_CHANGED)
            .putExtra(android.os.BatteryManager.EXTRA_LEVEL, 5).putExtra(android.os.BatteryManager.EXTRA_SCALE, 100))
        assertEquals(5, MyLocation.battery(ctx))
    }

    @Test fun mergedManifestHasNoBackgroundLocation() {
        val info = ctx.packageManager.getPackageInfo(ctx.packageName, PackageManager.GET_PERMISSIONS)
        val perms = info.requestedPermissions!!.toList()
        assertFalse(perms.toString(), perms.contains(android.Manifest.permission.ACCESS_BACKGROUND_LOCATION))
        assertTrue(perms.contains(android.Manifest.permission.ACCESS_FINE_LOCATION))
        // The build's merged manifests (debug and, once built, release) say the same.
        java.io.File("build/intermediates/merged_manifests").walkTopDown().filter { it.name == "AndroidManifest.xml" }
            .forEach { f -> assertFalse(f.path, f.readText().contains("ACCESS_BACKGROUND_LOCATION")) }
    }

    @Test fun groupScreenHasNoBackgroundSwitchOrDisclosure() {
        val vm = ViewModelProvider(rule.activity)[TravelViewModel::class.java]
        vm.prefs.trips().forEach { vm.prefs.deleteTrip(it.id) }
        vm.selectTrip(vm.prefs.addTrip("Tokyo", "https://docs.google.com/spreadsheets/d/1AbCdEfGhIjKlMnOpQrStUvWxYz0123456789/edit").id)
        vm.prefs.putLong("groupOn_${vm.group.sheetId()}", 1)
        vm.group.store = FakeGroupStore(); vm.group.me = { me }
        rule.setContent { KLTheme { GroupScreen(vm, PaddingValues(), onPlannerSettings = {}) } }
        repeat(30) { shadowOf(Looper.getMainLooper()).idle() }
        rule.onNodeWithTag("bg_low").assertDoesNotExist()
        rule.onNodeWithText("even when KL Travel is closed", substring = true).assertDoesNotExist()
        rule.onNodeWithText("Location is only taken while KL Travel is open", substring = true).assertExists()
        vm.group.closeScreen()
    }

    // ---- 5.2.0: turn the 5% alert off, and choose once a day or again after charging ----

    @Test fun theFivePercentAlertCanBeTurnedOff() {
        val store = FakeGroupStore()
        LastFix.save(prefs, MyLocation.Fix(35.62, 139.74, 20), now)
        prefs.putLong("groupLowOff", 1)
        assertEquals("5% alert off", run(store, 5)); assertTrue(store.rows.isEmpty())
        val p = GroupController(kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined), prefs, store, { me },
            { MyLocation.Fix(35.6, 139.7, 5) }, { 5 }, { "SHEET" }, now = { now })
        assertFalse(p.lowAlertOn)
        p.onBattery(5); assertTrue("app open: nothing either", store.rows.isEmpty())
        p.lowAlertOn = true
        assertEquals("sent last spot", run(store, 5))
    }

    @Test fun onceADayMeansChargingDoesNotRetriggerButTomorrowDoes() {
        val store = FakeGroupStore()
        LastFix.save(prefs, MyLocation.Fix(35.62, 139.74, 20), now)
        prefs.putStr("groupLowRepeat", LowAlert.Repeat.ONCE_A_DAY.name)
        assertEquals("sent last spot", run(store, 5))
        assertEquals("battery ok", run(store, 60))                      // charged past 10%...
        assertEquals("already sent", run(store, 5))                     // ...still once that day
        val tomorrow = now.plusSeconds(26 * 3600)
        assertEquals("sent last spot", runBlocking { lowBatteryInBackground(prefs, store, "SHEET", me, 5, tomorrow) })
    }

    @Test fun againAfterChargingIsTheDefault() {
        val store = FakeGroupStore()
        assertEquals(LowAlert.Repeat.AFTER_CHARGE, LowAlert.repeat(prefs))
        run(store, 5); assertEquals("already sent", run(store, 5))
        run(store, 11); assertEquals("sent without a spot", run(store, 5))
    }

    @Test fun groupScreenHasTheFivePercentSettings() {
        val vm = ViewModelProvider(rule.activity)[TravelViewModel::class.java]
        vm.prefs.trips().forEach { vm.prefs.deleteTrip(it.id) }
        vm.selectTrip(vm.prefs.addTrip("Tokyo", "https://docs.google.com/spreadsheets/d/1AbCdEfGhIjKlMnOpQrStUvWxYz0123456789/edit").id)
        vm.group.store = FakeGroupStore(); vm.group.me = { me }
        rule.setContent { KLTheme { GroupScreen(vm, PaddingValues(), onPlannerSettings = {}) } }
        repeat(30) { shadowOf(Looper.getMainLooper()).idle() }
        rule.onNodeWithText("Tell my group when my battery hits 5%").assertExists()
        rule.onNodeWithTag("low_ONCE_A_DAY").performScrollTo().performClick()
        assertEquals(LowAlert.Repeat.ONCE_A_DAY, vm.group.lowAlertRepeat)
        rule.onNodeWithTag("low_ONCE_A_DAY").assertIsSelected()
        rule.onNodeWithTag("low_alert").performScrollTo().performClick()
        assertFalse(vm.group.lowAlertOn)
        rule.onNodeWithTag("low_ONCE_A_DAY").assertDoesNotExist()
        vm.group.closeScreen()
    }
}
