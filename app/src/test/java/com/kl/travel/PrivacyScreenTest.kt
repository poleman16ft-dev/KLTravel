package com.kl.travel

import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.kl.travel.ui.KLTheme
import com.kl.travel.ui.PrivacyScreen
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class PrivacyScreenTest {
    @get:Rule val rule = createEmptyComposeRule()
    private var scenario: ActivityScenario<ComponentActivity>? = null
    @After fun close() { scenario?.close(); scenario = null }
    @Before fun register() {
        val ctx = ApplicationProvider.getApplicationContext<android.app.Application>()
        shadowOf(ctx.packageManager).addActivityIfNotPresent(ComponentName(ctx, ComponentActivity::class.java))
    }

    @Test fun showsTheBundledPolicyAndCloses() {
        var closed = false
        scenario = ActivityScenario.launch(ComponentActivity::class.java)
        scenario!!.onActivity { a -> a.setContent { KLTheme { PrivacyScreen(PaddingValues()) { closed = true } } } }
        rule.waitForIdle()
        rule.onNodeWithText("KL Travel privacy policy").assertIsDisplayed()
        rule.onNodeWithText("Ads (free version)").performScrollTo().assertIsDisplayed()
        rule.onNodeWithContentDescriptionBack()
        assertTrue(closed)
    }

    private fun androidx.compose.ui.test.junit4.ComposeTestRule.onNodeWithContentDescriptionBack() {
        onNode(androidx.compose.ui.test.hasContentDescription("Back")).performClick()
        waitForIdle()
    }
}
