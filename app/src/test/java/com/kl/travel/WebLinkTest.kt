package com.kl.travel

import android.content.Context
import android.content.Intent
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import com.kl.travel.data.WebLink
import com.kl.travel.net.LinkAccess
import com.kl.travel.ui.KLTheme
import com.kl.travel.ui.ShareTripDialog
import com.kl.travel.ui.TravelViewModel
import com.kl.travel.ui.WEB_NOT_SHOWN
import org.junit.Assert.*
import org.junit.Assume
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.TimeUnit

/** 5.4.0: "a web version that can be shared from the app for those that don't have the app". */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class WebLinkTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val ctx get() = ApplicationProvider.getApplicationContext<Context>()
    private val id = "1AbCdEfGhIjKlMnOpQrStUvWxYz0123456789"
    private lateinit var vm: TravelViewModel

    @Before fun fresh() {
        ctx.getSharedPreferences("kltravel", Context.MODE_PRIVATE).edit().clear().commit()
        vm = ViewModelProvider(rule.activity)[TravelViewModel::class.java]
        vm.prefs.trips().forEach { vm.prefs.deleteTrip(it.id) }
    }

    @Test fun linkHasTheSheetTripAndSender() {
        assertEquals("https://poleman16ft-dev.github.io/KLTravel/?s=$id&t=Vegas%20%26%20Friends&f=Luis%20O.",
            WebLink.url(id, "Vegas & Friends", "Luis O."))
        assertEquals("https://poleman16ft-dev.github.io/KLTravel/?s=$id", WebLink.url(id, " ", ""))
        assertNull(WebLink.url(null, "Vegas")); assertNull(WebLink.url("short", "Vegas")); assertNull(WebLink.url("../../x/aaaaaaaaaaaaaaaaaaaaaa", "Vegas"))
        val m = WebLink.message(WebLink.url(id, "Vegas")!!, "Vegas", "Luis")
        assertTrue(m.startsWith("Luis shared Vegas with you.")); assertTrue(m.contains("no app needed")); assertTrue(m.endsWith("?s=$id&t=Vegas"))
    }

    /** The page the link opens is in the project, and it's the one built for this link format. */
    @Test fun thePageIsInTheProject() {
        val page = File("../web/index.html").readText()
        for (s in listOf("params.get(\"s\")", "params.get(\"t\")", "params.get(\"f\")", "gviz/tq", "\"Events\"", "\"Lodging\"", "\"Hotels\"",
            "Anyone with the link", "com.kl.travel")) assertTrue(s, page.contains(s))
        assertFalse("costs are never shown", Regex("""txt\(o, \["cost""").containsMatchIn(page))
        assertTrue(page.contains(WebLink.BASE.removePrefix("https://").removeSuffix("/")))
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()
    private fun openWeb(public: Boolean?) {
        vm.selectTrip(vm.prefs.addTrip("Vegas", "https://docs.google.com/spreadsheets/d/$id/edit").id)
        vm.prefs.shareName = "Luis"
        vm.linkDrive = { null }; vm.linkRead = { public }
        rule.setContent { KLTheme { ShareTripDialog(vm, emptyList()) } }
        rule.runOnIdle { vm.openShareDialog(web = true) }
        repeat(200) { idle(); if (vm.shareState != null) return@repeat; Thread.sleep(10) }
        rule.waitForIdle()
    }

    @Test fun webLinkIsSentWhenTheSheetIsReadableByLink() {
        openWeb(public = true)
        rule.onNodeWithText("Web link for Vegas").assertExists()
        rule.onNodeWithText("• Costs").assertExists()
        assertTrue(WEB_NOT_SHOWN.contains("Costs"))
        rule.onNodeWithTag("share_send").assertIsEnabled().assertTextEquals("Share web link").performClick()
        var started: Intent? = null
        repeat(100) { idle(); started = started ?: shadowOf(rule.activity).nextStartedActivity; if (started != null) return@repeat; Thread.sleep(10) }
        val send = started!!.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)!!
        assertEquals("text/plain", send.type)
        val text = send.getStringExtra(Intent.EXTRA_TEXT)!!
        assertTrue(text, text.contains("https://poleman16ft-dev.github.io/KLTravel/?s=$id&t=Vegas&f=Luis"))
        assertTrue(text.startsWith("Luis shared Vegas"))
        assertFalse(vm.shareDialog)
    }

    @Test fun webLinkCantBeSentWhenTheSheetIsPrivate() {
        openWeb(public = false)
        rule.onNodeWithText("Your sheet isn't shared by link, so the web page can't show it yet.").assertExists()
        rule.onNodeWithTag("share_send").assertIsNotEnabled()
    }

    @Test fun offlineCheckStillLetsYouSendIt() {
        openWeb(public = null)
        rule.onNodeWithTag("share_send").assertIsEnabled().assertTextEquals("Share anyway")
    }

    @Test fun theAppShareMessageCarriesTheWebLinkForPeopleWithoutTheApp() {
        vm.selectTrip(vm.prefs.addTrip("Vegas", "https://docs.google.com/spreadsheets/d/$id/edit").id)
        vm.linkDrive = { null }; vm.linkRead = { true }
        rule.setContent { KLTheme { ShareTripDialog(vm, emptyList()) } }
        rule.runOnIdle { vm.openShareDialog() }
        repeat(200) { idle(); if (vm.shareState != null) return@repeat; Thread.sleep(10) }
        rule.onNodeWithTag("share_send").performClick()
        var started: Intent? = null
        repeat(300) { idle(); started = started ?: shadowOf(rule.activity).nextStartedActivity; if (started != null && !vm.shareDialog) return@repeat; Thread.sleep(10) }
        val text = started!!.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)!!.getStringExtra(Intent.EXTRA_TEXT)!!
        assertTrue(text, text.contains("No KL Travel? See it in any browser"))
        assertTrue(text.contains("poleman16ft-dev.github.io/KLTravel/?s=$id"))
    }

    /** Runs the page's own browser tests (web/test/page.test.js) when Node and Playwright are installed. */
    @Test fun thePageWorksInABrowser() {
        val node = listOf("/usr/bin/node", "/usr/local/bin/node").firstOrNull { File(it).canExecute() }
        Assume.assumeTrue("node not installed", node != null)
        val dir = File("build/web-test").apply { mkdirs() }
        val p = ProcessBuilder(node, "../web/test/page.test.js", dir.absolutePath).redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader().readText()
        assertTrue("timed out", p.waitFor(3, TimeUnit.MINUTES))
        Assume.assumeFalse("playwright not installed", out.contains("Cannot find module 'playwright'"))
        assertEquals(out, 0, p.exitValue())
        assertTrue(out, out.contains("PASS plan looks like the app") && out.contains("PASS tapping a flight opens its detail") && !out.contains("FAIL"))
    }
}
