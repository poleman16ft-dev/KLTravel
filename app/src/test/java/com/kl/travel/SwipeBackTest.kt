package com.kl.travel

import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.kl.travel.ui.swipeBack
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

private const val TAG = "swipe-target"

/**
 * A screen pushed on top of the main tabs (a detail screen, a Settings-style menu screen, a document viewer)
 * closes on a left OR right swipe, the same as its back button/gesture -- so you don't have to reach for the
 * back arrow to leave it. The main tabs keep their own swipe-between-tabs pager untouched (not covered here).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class SwipeBackTest {
    @get:Rule val rule = createEmptyComposeRule()
    private var scenario: ActivityScenario<ComponentActivity>? = null
    @After fun closeActivity() { scenario?.close(); scenario = null }

    @Before fun register() {
        val ctx = ApplicationProvider.getApplicationContext<android.app.Application>()
        shadowOf(ctx.packageManager).addActivityIfNotPresent(ComponentName(ctx, ComponentActivity::class.java))
    }

    private fun launch(enabled: Boolean = true, onBack: () -> Unit) {
        scenario = ActivityScenario.launch(ComponentActivity::class.java)
        scenario!!.onActivity { a ->
            a.setContent {
                Box(Modifier.testTag(TAG).size(300.dp).swipeBack(enabled = enabled, onBack = onBack))
            }
        }
        rule.waitForIdle()
    }

    @Test fun swipingLeftGoesBack() {
        var backCount = 0
        launch { backCount++ }
        rule.onNodeWithTag(TAG).performTouchInput { swipeLeft() }
        rule.waitForIdle()
        assertEquals(1, backCount)
    }

    @Test fun swipingRightAlsoGoesBack() {
        var backCount = 0
        launch { backCount++ }
        rule.onNodeWithTag(TAG).performTouchInput { swipeRight() }
        rule.waitForIdle()
        assertEquals(1, backCount)
    }

    @Test fun disabledMeansNoSwipeBack() {
        var backCount = 0
        launch(enabled = false) { backCount++ }
        rule.onNodeWithTag(TAG).performTouchInput { swipeLeft() }
        rule.waitForIdle()
        assertEquals(0, backCount)
    }

    @Test fun aShortDragBelowTheThresholdDoesNotGoBack() {
        var backCount = 0
        launch { backCount++ }
        // A small, deliberate drag (a scroll nudge, a stray touch) shouldn't be mistaken for "leave this screen".
        rule.onNodeWithTag(TAG).performTouchInput { swipeLeft(startX = 150f, endX = 130f) }
        rule.waitForIdle()
        assertEquals(0, backCount)
    }
}
