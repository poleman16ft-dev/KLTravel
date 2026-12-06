package com.kl.travel

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.Surface
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.kl.travel.ui.KLTheme
import com.kl.travel.ui.MoreMenu
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 3.7.0: the More tab in three groups, each entry opening the right screen. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w360dp-h900dp-night-xhdpi")
class MoreMenuTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun threeGroupsAndEveryEntryOpensItsScreen() {
        var picked = -1
        rule.setContent { KLTheme { Surface { MoreMenu(PaddingValues()) { picked = it } } } }
        listOf("On the trip", "Plan & import", "Settings").forEach { rule.onNodeWithText(it).performScrollTo().assertIsDisplayed() }
        val expected = mapOf("Tools" to 2, "Packing list" to 8, "Expenses" to 1, "Email import" to 5, "Add to trip" to 4,
            "Create & fix trips" to 6, "Travel settings" to 3, "Planner settings" to 7)
        expected.forEach { (title, id) ->
            rule.onNodeWithText(title).performScrollTo().performClick()
            assertEquals(title, id, picked)
        }
        System.getProperty("shots")?.let { dir ->
            val v = rule.activity.window.decorView
            val bmp = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
            v.draw(android.graphics.Canvas(bmp))
            java.io.File(dir, "more_menu.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }
}
