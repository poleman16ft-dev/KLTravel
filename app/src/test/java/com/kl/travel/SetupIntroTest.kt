package com.kl.travel

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import com.kl.travel.ui.GUIDE_PAGES
import com.kl.travel.ui.KLTheme
import com.kl.travel.ui.LocalSplashShowing
import com.kl.travel.ui.SETUP_INTRO_TAG
import com.kl.travel.ui.SETUP_LOGO_TAG
import com.kl.travel.ui.SetupGuide
import com.kl.travel.ui.SetupWizard
import com.kl.travel.ui.TravelViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 3.8.0: the first-run "setup is optional" pop-up, and the step-by-step guide with screenshots. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class SetupIntroTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private lateinit var vm: TravelViewModel

    @Before fun fresh() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        ctx.getSharedPreferences("kltravel", Context.MODE_PRIVATE).edit().clear().commit()
        vm = ViewModelProvider(rule.activity)[TravelViewModel::class.java]
        // A queued write from an earlier test can land after clear() (Robolectric), so reset the flag for real.
        vm.prefs.setupIntroSeen = false
    }

    /** 5.16.0: the new KL Travel logo sits at the top of the welcome step, like the iPhone app. */
    @Test fun welcomeStepShowsTheLogo() {
        vm.prefs.setupIntroSeen = true
        vm.showSetup = true
        rule.setContent { KLTheme { SetupWizard(vm) } }
        rule.onNodeWithTag(SETUP_LOGO_TAG).assertIsDisplayed()
    }

    @Test fun popUpExplainsSetupIsOptionalAndOpensTheGuide() {
        vm.showSetup = true
        rule.setContent { KLTheme { SetupWizard(vm) } }
        rule.onNodeWithText("Setup is optional").assertIsDisplayed()
        rule.onNodeWithText("Maps, routes", substring = true).assertIsDisplayed()
        rule.onNodeWithText("Show me step by step").performScrollTo().performClick()
        rule.waitForIdle()
        assertTrue(vm.showGuide)
        assertTrue(vm.prefs.setupIntroSeen)
        rule.onNodeWithTag(SETUP_INTRO_TAG).assertDoesNotExist()
    }

    @Test fun skippingFromThePopUpEndsSetupAndItIsShownOnlyOnce() {
        vm.showSetup = true
        rule.setContent { KLTheme { SetupWizard(vm) } }
        rule.onNodeWithText("Skip setup for now").performScrollTo().performClick()
        rule.waitForIdle()
        assertFalse(vm.showSetup)
        assertTrue(vm.prefs.setupIntroSeen)
    }

    @Test fun popUpWaitsForTheLogoToFinish() {
        rule.setContent { KLTheme { CompositionLocalProvider(LocalSplashShowing provides true) { SetupWizard(vm) } } }
        rule.onNodeWithTag(SETUP_INTRO_TAG).assertDoesNotExist()
        assertFalse(vm.prefs.setupIntroSeen)
    }

    @Test fun guideHasAScreenshotForEveryStepAndEndsWithStartSetup() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        GUIDE_PAGES.forEach { p ->
            val bmp = ctx.assets.open("setup_guide/${p.image}.webp").use { android.graphics.BitmapFactory.decodeStream(it) }
            assertNotNull("missing screenshot ${p.image}", bmp)
            assertTrue(p.title, p.steps.isNotEmpty())
        }
        var started = false; var closed = false
        rule.setContent { KLTheme { SetupGuide(onClose = { closed = true }, onStartSetup = { started = true }) } }
        rule.onNodeWithText("Step 1 of ${GUIDE_PAGES.size}").assertIsDisplayed()
        repeat(GUIDE_PAGES.size - 1) { rule.onNodeWithText("Next").performClick(); rule.waitForIdle() }
        rule.onNodeWithText("Step ${GUIDE_PAGES.size} of ${GUIDE_PAGES.size}").assertIsDisplayed()
        rule.onNodeWithText("Start setup").performClick()
        assertTrue(started)
        rule.onNodeWithContentDescriptionClose()
        assertTrue(closed)
        assertEquals(10, GUIDE_PAGES.size)
    }

    private fun androidx.compose.ui.test.junit4.AndroidComposeTestRule<*, *>.onNodeWithContentDescriptionClose() =
        onNode(androidx.compose.ui.test.hasContentDescription("Close the guide")).performClick()
}
