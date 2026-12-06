package com.kl.travel

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.kl.travel.net.MapsKey
import com.kl.travel.ui.KLTheme
import com.kl.travel.ui.KeyInputField
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

private const val A_WELL_FORMED_KEY = "AIzaSyDthisisatestkeywithenoughcharacters123"

/** The "found a key on your clipboard" suggestion on the Maps/flight key fields (Settings, first-run guide). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class KeyInputFieldTest {
    @get:Rule val rule = createEmptyComposeRule()
    private var scenario: ActivityScenario<ComponentActivity>? = null
    @After fun closeActivity() { scenario?.close(); scenario = null }

    @Before fun register() {
        val ctx = ApplicationProvider.getApplicationContext<android.app.Application>()
        shadowOf(ctx.packageManager).addActivityIfNotPresent(ComponentName(ctx, ComponentActivity::class.java))
    }

    private fun setClipboard(ctx: Context, text: String) {
        (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("key", text))
    }

    // KeyInputField is always used inside a Column in the real app (a Section's Column, or SetupWizard's Column).
    // Wrapping it here too matters: without a layout parent, its sibling composables (the suggestion Card and the
    // OutlinedTextField) get placed on top of each other, and the field on top swallows touch input meant for the
    // suggestion's buttons underneath.
    private fun ComponentActivity.setKeyInputFieldContent(content: @Composable () -> Unit) {
        setContent { KLTheme { Column { content() } } }
    }

    @Test fun offersAWellFormedKeyFoundOnTheClipboard() {
        scenario = ActivityScenario.launch(ComponentActivity::class.java)
        var value = ""
        scenario!!.onActivity { a ->
            setClipboard(a, A_WELL_FORMED_KEY)
            a.setKeyInputFieldContent { KeyInputField("Maps API key", value, { value = it }, looksLikeAKey = MapsKey::isWellFormed) }
        }
        rule.waitForIdle()
        rule.onNodeWithText("Found a key on your clipboard. Use it?").assertIsDisplayed()

        rule.onNodeWithText("Use it").performTouchInput { click() }
        rule.mainClock.advanceTimeBy(1000)
        rule.waitForIdle()
        assertEquals(A_WELL_FORMED_KEY, value)
        // taking the suggestion dismisses the card
        rule.onNodeWithText("Found a key on your clipboard. Use it?").assertDoesNotExist()
    }

    @Test fun saysNothingWhenTheClipboardDoesNotLookLikeAKey() {
        scenario = ActivityScenario.launch(ComponentActivity::class.java)
        scenario!!.onActivity { a ->
            setClipboard(a, "short")
            a.setKeyInputFieldContent { KeyInputField("Maps API key", "", {}, looksLikeAKey = MapsKey::isWellFormed) }
        }
        rule.waitForIdle()
        rule.onNodeWithText("Found a key on your clipboard. Use it?").assertDoesNotExist()
    }

    @Test fun neverOffersOnceTheFieldAlreadyHasAValue() {
        scenario = ActivityScenario.launch(ComponentActivity::class.java)
        scenario!!.onActivity { a ->
            setClipboard(a, A_WELL_FORMED_KEY)
            a.setKeyInputFieldContent { KeyInputField("Maps API key", "AIzaAlreadySavedKeyThatIsLongEnough1234", {}, looksLikeAKey = MapsKey::isWellFormed) }
        }
        rule.waitForIdle()
        rule.onNodeWithText("Found a key on your clipboard. Use it?").assertDoesNotExist()
    }

    @Test fun sayingNoDismissesTheSameSuggestion() {
        scenario = ActivityScenario.launch(ComponentActivity::class.java)
        scenario!!.onActivity { a ->
            setClipboard(a, A_WELL_FORMED_KEY)
            a.setKeyInputFieldContent { KeyInputField("Maps API key", "", {}, looksLikeAKey = MapsKey::isWellFormed) }
        }
        rule.waitForIdle()
        rule.onNodeWithText("Found a key on your clipboard. Use it?").assertIsDisplayed()
        rule.onNodeWithText("No").performTouchInput { click() }
        rule.mainClock.advanceTimeBy(1000)
        rule.waitForIdle()
        rule.onNodeWithText("Found a key on your clipboard. Use it?").assertDoesNotExist()
    }

    @Test fun typingAWellFormedKeyAutoSavesItWithoutASeparateSaveTap() {
        scenario = ActivityScenario.launch(ComponentActivity::class.java)
        var saved: String? = null
        var saveCount = 0
        scenario!!.onActivity { a ->
            a.setKeyInputFieldContent {
                var value by remember { mutableStateOf("") }
                KeyInputField("Maps API key", value, { value = it }, looksLikeAKey = MapsKey::isWellFormed,
                    onValidKey = { saved = it; saveCount++ })
            }
        }
        rule.waitForIdle()
        rule.onNodeWithText("Maps API key").performTextInput(A_WELL_FORMED_KEY)
        rule.waitForIdle()
        assertEquals(A_WELL_FORMED_KEY, saved)
        assertEquals(1, saveCount)   // not re-saved on every subsequent recomposition
    }

    @Test fun aFieldThatNeverLooksLikeAKeyIsNeverAutoSaved() {
        scenario = ActivityScenario.launch(ComponentActivity::class.java)
        var saved: String? = null
        scenario!!.onActivity { a ->
            a.setKeyInputFieldContent {
                var value by remember { mutableStateOf("") }
                KeyInputField("Maps API key", value, { value = it }, looksLikeAKey = MapsKey::isWellFormed, onValidKey = { saved = it })
            }
        }
        rule.waitForIdle()
        rule.onNodeWithText("Maps API key").performTextInput("short")
        rule.waitForIdle()
        assertEquals(null, saved)
    }

    @Test fun anAlreadySavedValueIsNotReAutoSavedJustFromOpeningTheScreen() {
        scenario = ActivityScenario.launch(ComponentActivity::class.java)
        var saveCount = 0
        scenario!!.onActivity { a ->
            a.setKeyInputFieldContent {
                KeyInputField("Maps API key", A_WELL_FORMED_KEY, {}, looksLikeAKey = MapsKey::isWellFormed, onValidKey = { saveCount++ })
            }
        }
        rule.waitForIdle()
        assertEquals(0, saveCount)
    }
}
