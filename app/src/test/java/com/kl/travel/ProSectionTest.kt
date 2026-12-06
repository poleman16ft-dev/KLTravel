package com.kl.travel

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.Surface
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import com.kl.travel.data.Prefs
import com.kl.travel.ui.KLTheme
import com.kl.travel.ui.MoreMenu
import com.kl.travel.ui.ProScreen
import com.kl.travel.ui.SettingsScreen
import com.kl.travel.ui.TravelViewModel
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 5.7.0 (King Louie: "Make the pro its own section in more"). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w360dp-h900dp")
class ProSectionTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun vm(pro: Boolean): TravelViewModel {
        val ctx = rule.activity.application
        ctx.getSharedPreferences("kltravel", Context.MODE_PRIVATE).edit().clear().commit()
        Prefs(ctx).isProCached = pro
        val vm = ViewModelProvider(rule.activity)[TravelViewModel::class.java]
        // Robolectric's ViewModel factory can keep an earlier test's Application, so set the Pro state directly.
        val f = vm.proManager.javaClass.getDeclaredField("_isPro").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST") (f.get(vm.proManager) as kotlinx.coroutines.flow.MutableStateFlow<Boolean>).value = pro
        return vm
    }

    @Test fun moreHasItsOwnProSectionThatOpensThePage() {
        var picked = -1
        rule.setContent { KLTheme { Surface { MoreMenu(PaddingValues()) { picked = it } } } }
        // The section heading and its one entry.
        rule.onAllNodesWithText("KL Travel Pro").assertCountEquals(2)
        rule.onNodeWithText("Remove ads, restore your purchase or use a code").performScrollTo().assertIsDisplayed().performClick()
        assertEquals(10, picked)
        rule.onNodeWithText("Trips, maps, alerts and flights").assertExists()
        rule.onNodeWithText("Trips, maps, alerts, flights and Pro").assertDoesNotExist()
    }

    @Test fun proScreenHasBuyRestoreAndCode() {
        val vm = vm(pro = false)
        rule.setContent { KLTheme { ProScreen(vm, PaddingValues()) } }
        rule.onNodeWithTag("pro_screen").assertExists()
        rule.onNodeWithText("Go Pro -- \$5").assertExists()
        rule.onNodeWithText("Restore purchase").assertExists()
        rule.onNodeWithText("Giveaway code").assertExists()
        rule.onNodeWithText("What Pro gives you").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("New phone or reinstalled?").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Each code works once", substring = true).performScrollTo().assertIsDisplayed()
    }

    @Test fun travelSettingsNoLongerHasPro() {
        val vm = vm(pro = false)
        rule.setContent { KLTheme { SettingsScreen(vm, PaddingValues()) } }
        rule.onNodeWithText("Go Pro -- \$5").assertDoesNotExist()
        rule.onNodeWithText("Restore purchase").assertDoesNotExist()
        rule.onNodeWithText("Adding trip entries").performScrollTo().assertExists()
    }

    @Test fun proScreenWhenProIsActive() {
        val vm = vm(pro = true)
        rule.setContent { KLTheme { ProScreen(vm, PaddingValues()) } }
        rule.onNodeWithText("✓ Pro active -- no ads.").assertExists()
        rule.onNodeWithText("Go Pro -- \$5").assertDoesNotExist()
        rule.onNodeWithText("New phone or reinstalled?").performScrollTo().assertIsDisplayed()
    }
}
