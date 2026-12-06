package com.kl.travel

import android.content.Context
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.kl.travel.ui.DevMode
import com.kl.travel.ui.KLTheme
import com.kl.travel.ui.PRIVACY_URL
import com.kl.travel.ui.PrivacyScreen
import org.junit.After
import org.junit.Assert.*
import org.junit.Assume
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.util.zip.ZipFile

/** 5.2.1 public launch: nothing test- or developer-only is reachable in what users install. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class LaunchCleanupTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    @After fun reset() = DevMode.resetForTests()

    /** The release builds' code (Play bundle and the "small" APK): "Clear sheet" and its testing text must not be in it.
     *  R8 drops the debug-only branch because BuildConfig.DEBUG is a constant false there. */
    @Test fun clearSheetIsNotInTheReleaseBuilds() {
        val builds = listOf(File("build/outputs/apk/small/app-small.apk"), File("build/outputs/bundle/release/app-release.aab")).filter { it.exists() }
        Assume.assumeTrue("release builds not built yet", builds.isNotEmpty())
        for (b in builds) ZipFile(b).use { z ->
            val dex = z.entries().toList().filter { it.name.endsWith(".dex") }
            assertTrue("${b.name} has code", dex.isNotEmpty())
            val text = dex.joinToString("") { e -> String(z.getInputStream(e).readBytes(), Charsets.ISO_8859_1) }
            assertFalse("${b.name} still has the Clear sheet button", text.contains("Clear sheet"))
            assertFalse("${b.name} still has the testing text", text.contains("For testing: empties"))
            assertTrue("sanity: real UI text is there", text.contains("Fix sheet"))
            assertFalse("${b.name} has a Google test ad ID", text.contains("ca-app-pub-3940256099942544"))
        }
    }

    @Test fun developerOptionsAreOffInReleaseAndNeedSevenTaps() {
        DevMode.resetForTests(false)
        repeat(DevMode.TAPS - 1) { assertNull(DevMode.tap()) }
        assertFalse(DevMode.on)
        assertNotNull(DevMode.tap()); assertTrue(DevMode.on)
    }

    @Test fun diagnosticsAndShareEmailsAreHiddenWithoutDeveloperOptions() {
        DevMode.resetForTests(false)
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        ctx.getSharedPreferences("kltravel", Context.MODE_PRIVATE).edit().clear().commit()
        val planner = androidx.lifecycle.ViewModelProvider(rule.activity)[com.kl.travel.planner.ui.AppViewModel::class.java]
        rule.setContent { KLTheme { com.kl.travel.planner.ui.SettingsScreen(planner) } }
        repeat(20) { shadowOf(Looper.getMainLooper()).idle() }
        rule.onNodeWithText("Copy debug log").assertDoesNotExist()
        rule.onNodeWithText("Diagnostics", substring = true).assertDoesNotExist()
        repeat(DevMode.TAPS) { rule.onNodeWithTag("planner_version").performScrollTo().performClick() }
        rule.waitForIdle()
        rule.onNodeWithText("Copy debug log").performScrollTo().assertExists()
    }

    @Test fun privacyLinkIsThePlayListingsAddress() {
        assertEquals("https://docs.google.com/document/d/1EozB3tt7Guf0vmt-UWbGubyLjYcoQooX7PCqRBbjSIw/view", PRIVACY_URL)
        rule.setContent { KLTheme { PrivacyScreen(PaddingValues()) {} } }
        rule.onNodeWithTag("privacy_online").performClick()
        assertEquals(PRIVACY_URL, shadowOf(rule.activity).nextStartedActivity.dataString)
    }
}
