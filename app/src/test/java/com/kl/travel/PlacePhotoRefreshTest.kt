package com.kl.travel

import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.kl.travel.data.GoogleApi
import com.kl.travel.data.GoogleUsage
import com.kl.travel.data.Prefs
import com.kl.travel.net.MapsKey
import com.kl.travel.ui.KLTheme
import com.kl.travel.ui.PlacePhoto
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Saving a Maps key (Settings, first-run setup, or clearing it) should retry any PlacePhoto that's already
 * on screen waiting for one -- no need to leave the screen and come back, per MapsKey.version.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class PlacePhotoRefreshTest {
    @get:Rule val rule = createEmptyComposeRule()
    private var scenario: ActivityScenario<ComponentActivity>? = null
    @After fun closeActivity() { scenario?.close(); scenario = null }

    @Before fun register() {
        val ctx = ApplicationProvider.getApplicationContext<android.app.Application>()
        shadowOf(ctx.packageManager).addActivityIfNotPresent(ComponentName(ctx, ComponentActivity::class.java))
    }

    @Test fun savingAMapsKeyRetriesAnAlreadyMountedPhoto() {
        val ctx = ApplicationProvider.getApplicationContext<android.app.Application>()
        val p = Prefs(ctx)
        p.mapsKey = ""
        // Cap Places at 0 so any real attempt fails immediately and locally -- this test needs no network,
        // just proof that an attempt was (or wasn't) made from the "limit reached" text it produces.
        GoogleUsage.setCap(p, GoogleApi.PLACES, 0)

        scenario = ActivityScenario.launch(ComponentActivity::class.java)
        scenario!!.onActivity { a -> a.setContent { KLTheme { PlacePhoto("Nobu Malibu", "3835 Cross Creek Rd") } } }
        rule.waitForIdle()
        rule.onNodeWithText("limit reached", substring = true).assertDoesNotExist()   // no key yet: no attempt made

        p.mapsKey = "AIzaSyFAKEFAKEFAKEFAKEFAKEFAKEFAKE12345"
        MapsKey.keyChanged()
        // The retry runs on Dispatchers.IO, a real thread the Compose clock doesn't drive, so poll for it
        // instead of a fixed clock advance (which was flaky: sometimes not enough real wall-clock time
        // had passed for that background thread to finish and post its result back).
        rule.waitUntil(timeoutMillis = 5_000) {
            rule.onAllNodesWithText("limit reached", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("limit reached", substring = true).assertIsDisplayed()    // key added: retried right here
    }
}
