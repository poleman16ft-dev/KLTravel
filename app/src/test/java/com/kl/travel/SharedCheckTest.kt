package com.kl.travel

import android.content.Context
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import com.kl.travel.data.*
import com.kl.travel.ui.*
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/** 4.1.0: Travel settings > Shared trips -- how often someone else's sheet is checked. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class SharedCheckTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private lateinit var vm: TravelViewModel
    private val sheet = "https://docs.google.com/spreadsheets/d/1AbCdEfGhIjKlMnOpQrStUvWxYz0123456789/edit"

    @Before fun fresh() {
        ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("kltravel", Context.MODE_PRIVATE).edit().clear().commit()
        vm = ViewModelProvider(rule.activity)[TravelViewModel::class.java]
        vm.prefs.trips().forEach { vm.prefs.deleteTrip(it.id) }
        vm.prefs.sharedCheckMin = SharedCheck.DEFAULT_MIN
        vm.prefs.putLong("sharedBgLast", 0L)
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()
    private fun later(min: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(min))

    private fun sharedSetup(): MutableList<Long> {
        val mine = vm.prefs.addTrip("Mine", sheet.replace("1AbC", "9ZzZ"))
        val a = vm.prefs.addTrip("Vegas", sheet); vm.prefs.setShared(a.id, true)
        vm.selectTrip(mine.id)
        val calls = mutableListOf<Long>()
        vm.syncer = { id -> if (id == a.id) calls += id; Result.success(SyncResult(1, 0, emptyList())) }
        idle(); calls.clear()
        return calls
    }

    @Test fun theSevenChoicesDefaultThreeMinutesAndSaved() {
        assertEquals(listOf(3, 15, 30, 60, 360, 720, 1440), SharedCheck.OPTIONS)
        assertEquals(listOf("Every 3 min", "Every 15 min", "Every 30 min", "Every hour", "Every 6 hours", "Every 12 hours", "Once a day"),
            SharedCheck.OPTIONS.map { SharedCheck.label(it) })
        assertEquals(3, vm.prefs.sharedCheckMin)
        rule.setContent { KLTheme { SharedCheckSection(vm) } }
        rule.onNodeWithTag("sharedCheck_3").assertIsSelected()
        rule.onNodeWithTag("sharedCheck_360").performClick()
        assertEquals(360, vm.prefs.sharedCheckMin)
        rule.onNodeWithTag("sharedCheck_360").assertIsSelected()
        rule.onNodeWithText("Every 6 hours, both while the app is open and in the background", substring = true).assertExists()
        rule.onNodeWithTag("sharedCheck_1440").performClick()
        assertEquals(1440, vm.prefs.sharedCheckMin)
        rule.onNodeWithText("Once a day, both while the app is open", substring = true).assertExists()
    }

    @Test fun oddSavedValuesSnapToTheNearestChoice() {
        vm.prefs.sharedCheckMin = 10; assertEquals(15, vm.prefs.sharedCheckMin)
        vm.prefs.sharedCheckMin = 0; assertEquals(3, vm.prefs.sharedCheckMin)
        vm.prefs.sharedCheckMin = 5000; assertEquals(1440, vm.prefs.sharedCheckMin)
    }

    @Test fun fifteenMinutesChecksAtFifteenNotThree() {
        val calls = sharedSetup()
        vm.setSharedCheck(15)
        vm.onAppResumed(); idle()
        assertEquals(1, calls.size)                      // on open
        later(4); assertEquals(1, calls.size)            // not at 3 minutes any more
        later(12); idle(); assertEquals(2, calls.size)   // at 15
        vm.onAppPaused()
    }

    @Test fun onceADayStillChecksWhenTheAppOpens() {
        val calls = sharedSetup()
        vm.setSharedCheck(1440)
        vm.onAppResumed(); idle()
        assertEquals(1, calls.size)
        later(120); assertEquals(1, calls.size)
        vm.onAppPaused()
    }

    @Test fun changingTheSettingWhileOpenTakesEffectRightAway() {
        val calls = sharedSetup()
        vm.setSharedCheck(720)
        vm.onAppResumed(); idle(); calls.clear()
        vm.setSharedCheck(3)
        later(4); idle()
        assertTrue(calls.toString(), calls.size >= 1)
        vm.onAppPaused()
    }

    @Test fun backgroundChecksFollowTheSettingWithAFifteenMinuteFloor() {
        val p = vm.prefs; val t0 = 1_000_000_000L
        p.sharedCheckMin = 3
        assertTrue(SharedCheck.backgroundDue(p, t0)); SharedCheck.markBackground(p, t0)
        assertTrue(SharedCheck.backgroundDue(p, t0 + 15 * 60_000L))       // every worker run (~15 min)
        p.sharedCheckMin = 360
        assertFalse(SharedCheck.backgroundDue(p, t0 + 5 * 60 * 60_000L))
        assertTrue(SharedCheck.backgroundDue(p, t0 + 6 * 60 * 60_000L))
        p.sharedCheckMin = 1440
        assertFalse(SharedCheck.backgroundDue(p, t0 + 23 * 60 * 60_000L))
        assertTrue(SharedCheck.backgroundDue(p, t0 + 24 * 60 * 60_000L))
    }

    @Test fun bannerSaysHowOftenItChecks() {
        rule.setContent { KLTheme { SharedTripBanner(SharedStatus.Info("Luis", 0, false), java.time.LocalDateTime.now(), 720) {} } }
        rule.onNodeWithText("Shared by Luis · checks every 12 hours").assertExists()
    }
}
