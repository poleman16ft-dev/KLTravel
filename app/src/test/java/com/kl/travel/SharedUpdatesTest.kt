package com.kl.travel

import android.app.NotificationManager
import android.content.Context
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import com.kl.travel.data.*
import com.kl.travel.net.LinkAccess
import com.kl.travel.ui.*
import com.kl.travel.work.Notifier
import com.kl.travel.work.syncAndNotify
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration
import java.time.LocalDateTime

/** 4.0.0: shared trips update reliably -- sheet-by-link check before sharing, banner, re-sync on resume, notification. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class SharedUpdatesTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private lateinit var vm: TravelViewModel
    private val ctx get() = ApplicationProvider.getApplicationContext<Context>()
    private val sheet = "https://docs.google.com/spreadsheets/d/1AbCdEfGhIjKlMnOpQrStUvWxYz0123456789/edit"

    @Before fun fresh() {
        ctx.getSharedPreferences("kltravel", Context.MODE_PRIVATE).edit().clear().commit()
        vm = ViewModelProvider(rule.activity)[TravelViewModel::class.java]
        vm.prefs.trips().forEach { vm.prefs.deleteTrip(it.id) }
        vm.prefs.shareName = ""
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()
    private fun waitFor(cond: () -> Boolean) { repeat(200) { idle(); if (cond()) return; Thread.sleep(10) }; idle() }

    // ---- 1. sender: unreadable-sheet warning ----

    @Test fun checkUsesDriveWhenSignedInElseReadsLikeTheReceiver() = runBlocking {
        val pub = LinkAccess.Drive({ true }, {}); val priv = LinkAccess.Drive({ false }, {})
        val broken = LinkAccess.Drive({ error("403") }, {})
        assertEquals(LinkAccess.State.PUBLIC, LinkAccess.check("id", pub) { false })
        assertEquals(LinkAccess.State.NOT_PUBLIC, LinkAccess.check("id", priv) { true })
        assertEquals(LinkAccess.State.PUBLIC, LinkAccess.check("id", broken) { true })      // Drive can't tell -> read it
        assertEquals(LinkAccess.State.NOT_PUBLIC, LinkAccess.check("id", null) { false })
        assertEquals(LinkAccess.State.UNKNOWN, LinkAccess.check("id", null) { null })
        assertEquals(LinkAccess.State.NO_SHEET, LinkAccess.check(null, pub) { true })
    }

    @Test fun unreadableSheetIsWarnedAboutAndCanBeFixedWithOneTap() {
        vm.addTrip("Vegas", sheet)
        var shared = false; var shareCalls = 0
        vm.linkDrive = { LinkAccess.Drive({ shared }, { shareCalls++; shared = true }) }
        vm.linkRead = { false }
        rule.setContent { KLTheme { ShareTripDialog(vm, emptyList()) } }
        rule.runOnIdle { vm.openShareDialog() }
        waitFor { vm.shareState != null }
        assertEquals(LinkAccess.State.NOT_PUBLIC, vm.shareState)
        rule.onNodeWithTag("share_warning").assertExists()
        rule.onNodeWithText("never updates", substring = true).assertExists()
        rule.onNodeWithText("Share anyway (won't update)").assertExists()
        rule.onNodeWithTag("not_shared").performScrollTo()
        rule.onNodeWithText("Your Maps and flight API keys", substring = true).assertExists()
        rule.onNodeWithTag("make_viewable").performScrollTo().performClick()
        waitFor { vm.shareState == LinkAccess.State.PUBLIC }
        assertEquals(1, shareCalls)
        rule.onNodeWithTag("share_ok").assertExists()
        rule.onNodeWithText("Share").assertIsEnabled()
    }

    @Test fun notSignedInShowsTheStepsInsteadOfTheButton() {
        vm.addTrip("Vegas", sheet)
        vm.linkDrive = { null }; vm.linkRead = { false }
        rule.setContent { KLTheme { ShareTripDialog(vm, emptyList()) } }
        rule.runOnIdle { vm.openShareDialog() }
        waitFor { vm.shareState != null }
        rule.onNodeWithTag("make_viewable").assertDoesNotExist()
        rule.onNodeWithText("Anyone with the link > Viewer", substring = true).assertExists()
    }

    // ---- 2. receiver: banner ----

    @Test fun bannerSaysNotGettingUpdatesAndWhenItLastUpdated() {
        val now = LocalDateTime.of(2026, 11, 6, 17, 0)
        val at = now.withHour(16).withMinute(31).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        var retried = 0
        rule.setContent { KLTheme { SharedTripBanner(SharedStatus.Info("Luis", at, cantRead = true), now) { retried++ } } }
        rule.onNodeWithText("Not getting updates – ask Luis to share the sheet by link").assertExists()
        rule.onNodeWithText("Last updated from Luis: today 4:31 PM").assertExists()
        rule.onNodeWithText("Try again").performClick()
        assertEquals(1, retried)
    }

    @Test fun okBannerAndStatusRecordedFromSyncs() {
        val t = vm.prefs.addTrip("Vegas", sheet); vm.prefs.setShared(t.id, true); SharedStatus.setFrom(vm.prefs, t.id, "Luis")
        SharedStatus.record(vm.prefs, t.id, Result.failure(IllegalStateException("Google returned a web page")))
        assertTrue(SharedStatus.info(vm.prefs, t.id)!!.cantRead)
        SharedStatus.record(vm.prefs, t.id, Result.success(SyncResult(3, 1, emptyList(), changed = false)))
        assertFalse(SharedStatus.cantRead(vm.prefs, t.id))
        SharedStatus.record(vm.prefs, t.id, Result.failure(java.net.UnknownHostException()))     // offline isn't "can't read"
        assertFalse(SharedStatus.cantRead(vm.prefs, t.id))
        rule.setContent { KLTheme { SharedTripBanner(SharedStatus.info(vm.prefs, t.id)!!, LocalDateTime.now()) {} } }
        rule.onNodeWithText("Shared by Luis · checks every 3 min").assertExists()
        rule.onNodeWithText("Last updated from Luis: not yet").assertExists()
    }

    // ---- 3. faster updates ----

    @Test fun resumeResyncsEverySharedTripAndKeepsCheckingWhileOpen() {
        val mine = vm.prefs.addTrip("Mine", sheet.replace("1AbC", "9ZzZ"))
        val a = vm.prefs.addTrip("Vegas", sheet); vm.prefs.setShared(a.id, true)
        val b = vm.prefs.addTrip("Tokyo", sheet.replace("1AbC", "2XyZ")); vm.prefs.setShared(b.id, true)
        vm.selectTrip(mine.id)
        val calls = mutableListOf<Long>()
        vm.syncer = { id -> calls += id; Result.success(SyncResult(1, 0, emptyList(), changed = id == b.id)) }
        vm.pollMs = 60_000
        idle(); calls.clear()
        vm.onAppResumed()
        waitFor { calls.containsAll(listOf(a.id, b.id)) }
        assertTrue(calls.toString(), calls.containsAll(listOf(a.id, b.id)))
        assertEquals("Tokyo was updated by the person who shared it.", vm.syncMessage)
        calls.clear()
        vm.onAppResumed()                              // a quick switch away and back doesn't re-download
        idle()
        assertFalse(calls.contains(a.id))
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(61))     // still open: checked again
        waitFor { calls.contains(a.id) }
        assertTrue(calls.containsAll(listOf(a.id, b.id)))
        vm.onAppPaused(); calls.clear()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(5))      // in the background the worker takes over
        assertTrue(calls.isEmpty())
    }

    @Test fun backgroundSyncNotifiesOnlyWhenASharedTripChanged() = runBlocking {
        shadowOf(ctx as android.app.Application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        Notifier.createChannels(ctx)
        val a = vm.prefs.addTrip("Vegas", sheet); vm.prefs.setShared(a.id, true); SharedStatus.setFrom(vm.prefs, a.id, "Luis")
        val b = vm.prefs.addTrip("Tokyo", sheet); vm.prefs.setShared(b.id, true)
        val mine = vm.prefs.addTrip("Mine", sheet)
        val notified = syncAndNotify(ctx, vm.prefs, listOf(a.id, b.id, mine.id)) { id ->
            Result.success(SyncResult(1, 0, emptyList(), changed = id != b.id))
        }
        assertEquals(listOf(a.id), notified)
        val nm = shadowOf(ctx.getSystemService(NotificationManager::class.java))
        val n = nm.allNotifications.single()
        assertEquals("Vegas was updated", n.extras.getString(android.app.Notification.EXTRA_TITLE))
        assertTrue(n.extras.getCharSequence(android.app.Notification.EXTRA_TEXT).toString().startsWith("Luis changed the trip"))
    }

    // ---- 4. what goes with the trip ----

    @Test fun senderNameAndTravelModesGoWithTheTrip() {
        val e = EventEntity("t4_e1", "2027-02-25", "09:20", null, "Flight", "PR431", "NRT", "Narita", "PR431", "", null, "Flight", "")
        val json = TripShare.encode("Vegas", "", listOf(e), emptyList(), "4.0.0", "Luis", mapOf("t4_e1" to "TRANSIT", "t4_h1_out" to "BOGUS"))
        val p = TripShare.decode(json)
        assertEquals("Luis", p.from); assertEquals(mapOf("e1" to "TRANSIT"), p.modes)
        vm.receiveShared(json); vm.acceptShared()
        waitFor { vm.prefs.activeTrip()?.name == "Vegas" }
        val id = vm.prefs.activeTripId
        assertEquals("Luis", SharedStatus.from(vm.prefs, id))
        assertEquals("TRANSIT", vm.prefs.savedMode(Trips.scopedId(id, "e1")))
        assertTrue(NOT_SHARED_ITEMS.any { it.contains("API keys") } && NOT_SHARED_ITEMS.any { it.contains("Expenses") })
    }
}

/** 4.1.2: tapping Share really sends the trip (it used to fail with "Couldn't make the shared trip."). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class ShareSendTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun shareButtonSendsTheTripFileAndCloses() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        ctx.getSharedPreferences("kltravel", Context.MODE_PRIVATE).edit().clear().commit()
        val vm = ViewModelProvider(rule.activity)[TravelViewModel::class.java]
        vm.prefs.trips().forEach { vm.prefs.deleteTrip(it.id) }
        val t = vm.prefs.addTrip("phillippines 2027", "https://docs.google.com/spreadsheets/d/1zURVKfqUmzo3wixcF29AQOeUOtnI5vDJ0zBBNGIgrh0/edit")
        vm.selectTrip(t.id)
        runBlocking {
            TravelDb.get(ctx).dao().replaceAll(t.id, listOf(EventEntity(Trips.scopedId(t.id, "e1"), "2027-02-21", "23:05", null, "Flight",
                "EVA BR49 — DFW → TPE", "Dallas/Fort Worth (DFW)", "DFW Airport", "BR49", "DQZUUS", null, "Flight", "Business", tripId = t.id)), emptyList())
        }
        vm.linkDrive = { null }; vm.linkRead = { true }
        rule.setContent { KLTheme { ShareTripDialog(vm, emptyList()) } }
        rule.runOnIdle { vm.openShareDialog() }
        repeat(200) { shadowOf(Looper.getMainLooper()).idle(); if (vm.shareState != null) return@repeat; Thread.sleep(10) }
        rule.onNodeWithTag("share_send").performClick()
        var started: android.content.Intent? = null
        repeat(300) {
            shadowOf(Looper.getMainLooper()).idle()
            started = started ?: shadowOf(rule.activity).nextStartedActivity
            if (started != null && !vm.shareDialog) return@repeat
            Thread.sleep(10)
        }
        assertNotNull("the share sheet opened", started)
        assertEquals(android.content.Intent.ACTION_CHOOSER, started!!.action)
        val send = started!!.getParcelableExtra(android.content.Intent.EXTRA_INTENT, android.content.Intent::class.java)!!
        val uri = send.getParcelableExtra(android.content.Intent.EXTRA_STREAM, android.net.Uri::class.java)!!
        val f = java.io.File(java.io.File(ctx.cacheDir, "shared"), uri.lastPathSegment!!)
        val p = TripShare.decode(f.readText())
        assertEquals("phillippines 2027", p.name)
        assertTrue(p.events.any { it.title == "EVA BR49 — DFW → TPE" && it.flight == "BR49" })
        assertFalse(vm.shareDialog)
        assertNull(vm.syncMessage)
    }
}
