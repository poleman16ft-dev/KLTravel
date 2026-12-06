package com.kl.travel

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.kl.travel.data.Prefs
import com.kl.travel.ui.KLTheme
import com.kl.travel.ui.MoreMenu
import com.kl.travel.ui.ThemeMode
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 5.13.0 (King Louie: "Have an option to show the app in dark mode" -- Match phone / Light / Dark, top of More). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w360dp-h900dp-notnight")
class DarkModeOptionTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val ctx: Context get() = rule.activity.application

    @Before fun fresh() { ctx.getSharedPreferences("kltravel", Context.MODE_PRIVATE).edit().clear().commit(); ThemeMode.mode = ThemeMode.PHONE }
    @After fun reset() { ThemeMode.mode = ThemeMode.PHONE }

    @Test fun defaultIsMatchPhoneAndOddValuesFallBack() {
        assertEquals("phone", Prefs(ctx).themeMode)
        Prefs(ctx).themeMode = "purple"; assertEquals("phone", Prefs(ctx).themeMode)
        Prefs(ctx).themeMode = "dark"; assertEquals("dark", Prefs(ctx).themeMode)
    }

    @Test fun appearanceIsAtTheTopOfMoreAndSwitchesTheColors() {
        var bg = Color.Unspecified
        rule.setContent { KLTheme { bg = MaterialTheme.colorScheme.background; Surface { MoreMenu(PaddingValues()) {} } } }
        // Section sits above the first More group.
        val appearanceTop = rule.onNodeWithText("Appearance").fetchSemanticsNode().boundsInRoot.top
        val firstGroupTop = rule.onNodeWithText("On the trip").fetchSemanticsNode().boundsInRoot.top
        assertTrue("Appearance comes before the first group", appearanceTop < firstGroupTop)
        assertTrue(appearanceTop > rule.onNodeWithText("More").fetchSemanticsNode().boundsInRoot.top)
        rule.onNodeWithTag("theme_phone").assertIsSelected()
        val light = bg
        assertTrue("phone is light here, so light colors", light.luminanceish() > 0.5f)

        rule.onNodeWithTag("theme_dark").performClick(); rule.waitForIdle()
        assertEquals("dark", ThemeMode.mode)
        assertEquals("dark", Prefs(ctx).themeMode)
        rule.onNodeWithTag("theme_dark").assertIsSelected()
        assertTrue("dark colors", bg.luminanceish() < 0.2f)

        rule.onNodeWithTag("theme_light").performClick(); rule.waitForIdle()
        assertEquals("light", Prefs(ctx).themeMode)
        assertEquals(light, bg)
    }

    @Test @Config(qualifiers = "w360dp-h900dp-night") fun lightWinsEvenWhenThePhoneIsDark() {
        var bg = Color.Unspecified
        rule.setContent { KLTheme { bg = MaterialTheme.colorScheme.background } }
        assertTrue("phone is dark: follows it", bg.luminanceish() < 0.2f)
        ThemeMode.mode = ThemeMode.LIGHT; rule.waitForIdle()
        assertTrue("forced light", bg.luminanceish() > 0.5f)
    }

    private fun Color.luminanceish() = (red + green + blue) / 3f
}
