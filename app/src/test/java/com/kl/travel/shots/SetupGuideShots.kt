package com.kl.travel.shots

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.kl.travel.data.Prefs
import com.kl.travel.planner.net.EmailAccount
import com.kl.travel.planner.ui.AppViewModel
import com.kl.travel.planner.ui.PlannerPage
import com.kl.travel.planner.ui.PlannerPageContent
import com.kl.travel.ui.KLTheme
import com.kl.travel.ui.SetupWizard
import com.kl.travel.ui.TravelViewModel
import org.junit.Assume
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * The screenshots in the setup guide (assets/setup_guide, 3.8.0), made from the real screens so they always match the
 * app. Skipped unless -Pshots=DIR is given. Turn the PNGs into the WebP assets with tools/setup_guide_assets.py.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w360dp-h720dp-night-xhdpi")
class SetupGuideShots {
    companion object {
        @JvmStatic @BeforeClass fun onlyWhenCapturing() {
            Assume.assumeTrue((System.getProperty("shots") ?: System.getenv("KL_SHOTS")) != null)
        }
    }

    // Robolectric doesn't always honour an assumption in @BeforeClass, so check before every test as well.
    @org.junit.Before fun onlyWhenCapturingEach() {
        Assume.assumeTrue((System.getProperty("shots") ?: System.getenv("KL_SHOTS")) != null)
    }

    private fun dir() = File(System.getProperty("shots") ?: System.getenv("KL_SHOTS")!!).also { it.mkdirs() }

    private fun capture(name: String, content: @androidx.compose.runtime.Composable (TravelViewModel, AppViewModel) -> Unit) {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        Prefs(app).setupIntroSeen = true          // the pop-up isn't part of these screenshots
        shadowOf(app.packageManager).addActivityIfNotPresent(android.content.ComponentName(app, ComponentActivity::class.java))
        ActivityScenario.launch(ComponentActivity::class.java).use { sc ->
            sc.onActivity { a ->
                val f = ViewModelProvider.AndroidViewModelFactory.getInstance(app)
                val vm = ViewModelProvider(a, f)[TravelViewModel::class.java]
                val planner = ViewModelProvider(a, f)[AppViewModel::class.java]
                planner.accounts = listOf(
                    EmailAccount("o1", "Outlook", "outlook", "", 993, "you@outlook.com", "", oauth = true, refreshToken = "x"),
                    EmailAccount("g1", "Gmail (app password)", "gmailapp", "imap.gmail.com", 993, "you@gmail.com", "app-password"),
                )
                a.setContent { KLTheme { Surface(Modifier.fillMaxSize()) { content(vm, planner) } } }
            }
            repeat(30) { shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100)); Thread.sleep(30) }
            sc.onActivity { a ->
                val v = a.window.decorView
                val bmp = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
                v.draw(android.graphics.Canvas(bmp))
                File(dir(), "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
        }
    }

    @Test fun wizardSteps() {
        capture("01_welcome") { vm, _ -> SetupWizard(vm, 0) }
        listOf("04_flight" to 2, "05_lounges" to 3, "06_alerts" to 4, "07_sheet" to 5, "08_done" to 6).forEach { (n, s) ->
            capture(n) { vm, _ -> SetupWizard(vm, s) }
        }
    }

    /** The Maps key step is long: one tall shot, cut into its top ("make it") and bottom ("paste it") halves. */
    @Config(qualifiers = "w360dp-h1500dp-night-xhdpi")
    @Test fun mapsStepTall() { capture("02_maps_tall") { vm, _ -> SetupWizard(vm, 1) } }

    @Config(qualifiers = "w360dp-h1200dp-night-xhdpi")
    @Test fun plannerScreens() {
        capture("09_planner_tall") { _, p -> PlannerPageContent(p, PlannerPage.SETTINGS, PaddingValues()) {} }
        capture("10_import_tall") { _, p -> PlannerPageContent(p, PlannerPage.INBOX, PaddingValues()) {} }
    }
}
