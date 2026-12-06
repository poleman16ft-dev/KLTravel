package com.kl.travel

import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.kl.travel.ui.KLTheme
import com.kl.travel.ui.KeyInputField
import com.kl.travel.ui.SavedKeyRow
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Once a Settings key section has a saved key, it collapses to a compact "key added" row (SavedKeyRow)
 * instead of showing the raw input field, with a "Re-add key" click target to bring the field back. This
 * is the exact pattern SettingsScreen's Google Maps key and Flight updates sections both use: a boolean
 * seeded from whether a key already exists (so a previously-saved key stays collapsed across visits, not
 * just within one session), flipped back to false by a successful save.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class SavedKeyRowTest {
    @get:Rule val rule = createEmptyComposeRule()
    private var scenario: ActivityScenario<ComponentActivity>? = null
    @After fun closeActivity() { scenario?.close(); scenario = null }

    @Before fun register() {
        val ctx = ApplicationProvider.getApplicationContext<android.app.Application>()
        shadowOf(ctx.packageManager).addActivityIfNotPresent(ComponentName(ctx, ComponentActivity::class.java))
    }

    private fun ComponentActivity.setColumnContent(content: @Composable () -> Unit) {
        setContent { KLTheme { Column { content() } } }
    }

    @Composable
    private fun FakeKeySection(initiallySaved: String) {
        var value by remember { mutableStateOf(initiallySaved) }
        var editing by rememberSaveable { mutableStateOf(initiallySaved.isBlank()) }
        if (editing) {
            KeyInputField("Maps API key", value, { value = it }, onValidKey = { value = it; editing = false })
        } else {
            SavedKeyRow("Maps key added.", onReAdd = { editing = true })
        }
    }

    @Test fun aSectionWithNoSavedKeyStartsExpanded() {
        scenario = ActivityScenario.launch(ComponentActivity::class.java)
        scenario!!.onActivity { a -> a.setColumnContent { FakeKeySection("") } }
        rule.waitForIdle()
        rule.onNodeWithText("Maps API key").assertIsDisplayed()
        rule.onNodeWithText("Maps key added.").assertDoesNotExist()
    }

    @Test fun aSectionWithAnAlreadySavedKeyStartsCollapsed() {
        scenario = ActivityScenario.launch(ComponentActivity::class.java)
        scenario!!.onActivity { a -> a.setColumnContent { FakeKeySection("AIzaAlreadySavedKeyThatIsLongEnough1234") } }
        rule.waitForIdle()
        rule.onNodeWithText("Maps key added.").assertIsDisplayed()
        rule.onNodeWithText("Maps API key").assertDoesNotExist()
    }

    @Test fun tappingReAddKeyRevealsTheField() {
        scenario = ActivityScenario.launch(ComponentActivity::class.java)
        scenario!!.onActivity { a -> a.setColumnContent { FakeKeySection("AIzaAlreadySavedKeyThatIsLongEnough1234") } }
        rule.waitForIdle()
        rule.onNodeWithText("Re-add key").performTouchInput { click() }
        rule.waitForIdle()
        rule.onNodeWithText("Maps API key").assertIsDisplayed()
        rule.onNodeWithText("Maps key added.").assertDoesNotExist()
    }

    @Test fun savingANewKeyCollapsesTheSectionAgain() {
        scenario = ActivityScenario.launch(ComponentActivity::class.java)
        scenario!!.onActivity { a -> a.setColumnContent { FakeKeySection("") } }
        rule.waitForIdle()
        rule.onNodeWithText("Maps key added.").assertDoesNotExist()

        rule.onNodeWithText("Maps API key").performTextInput("AIzaSyDthisisatestkeywithenoughcharacters123")
        rule.waitForIdle()
        rule.onNodeWithText("Maps key added.").assertIsDisplayed()
        rule.onNodeWithText("Maps API key").assertDoesNotExist()
    }
}
