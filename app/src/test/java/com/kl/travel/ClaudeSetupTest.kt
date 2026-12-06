package com.kl.travel

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import com.kl.travel.data.LoungeProgram
import com.kl.travel.data.Prefs
import com.kl.travel.data.SetupLink
import com.kl.travel.ui.CLAUDE_SETUP_PROMPT
import com.kl.travel.ui.KLTheme
import com.kl.travel.ui.SetupLinkDialog
import com.kl.travel.ui.TEMPLATE_COPY_URL
import com.kl.travel.ui.TravelViewModel
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.net.URLEncoder

/** 5.3.0: "Set up with Claude" has Claude do the setup itself and hand back one kltravel://setup link. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class ClaudeSetupTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val maps = "AIzaSyA1b2C3d4E5f6G7h8I9j0KlMnOpQrStUvW" // 39 chars, made up
    private val flight = "0123456789abcdef0123456789abcdef0123456789abcdef50"
    private val sheet = "https://docs.google.com/spreadsheets/d/1AbCdEfGhIjKlMnOpQrStUvWxYz0123456789/edit"
    private fun e(s: String) = URLEncoder.encode(s, "UTF-8")
    private val link get() = "kltravel://setup?maps=$maps&flight=aerodatabox&flightKey=$flight&currency=usd&lounges=PRIORITY_PASS,AMEX" +
        "&trip=${e("Tokyo & Kyoto")}&sheet=${e(sheet)}"

    @Test fun aWholeLinkIsReadEvenInsideClaudesReply() {
        val reply = "All done! Tap this on your phone:\n\n[Set up KL Travel]($link)\n\n```\n$link\n```"
        val p = SetupLink.parse(reply)!!
        assertEquals(maps, p.mapsKey); assertEquals("aerodatabox", p.flightProvider); assertEquals(flight, p.flightKey)
        assertEquals("USD", p.currency); assertEquals(setOf(LoungeProgram.PRIORITY_PASS, LoungeProgram.AMEX), p.lounges)
        assertEquals("Tokyo & Kyoto", p.tripName); assertEquals(sheet, p.sheetUrl); assertTrue(p.skipped.isEmpty())
        val shown = p.lines().joinToString("\n")
        assertFalse("keys are masked", shown.contains(maps) || shown.contains(flight))
        assertTrue(shown.contains("••••${maps.takeLast(4)}"))
    }

    @Test fun badValuesAreLeftOutAndListed() {
        val p = SetupLink.parse("kltravel://setup?maps=notakey&flight=flightradar&currency=dollars&lounges=AMEX,GOLDCARD,BUSINESS_TICKET&sheet=https://example.com/x&trip=X")!!
        assertNull(p.mapsKey); assertNull(p.currency); assertNull(p.sheetUrl); assertNull(p.tripName)
        assertEquals(setOf(LoungeProgram.AMEX), p.lounges)
        assertEquals(6, p.skipped.size)
        assertNull(SetupLink.parse("just some text, no link"))
        assertTrue(SetupLink.parse("kltravel://setup?nothing=1")!!.isEmpty)
    }

    @Test fun thePromptAsksClaudeToDoTheWorkAndHandBackTheLink() {
        for (s in listOf("do every step", "yourself", "Routes API", "Maps JavaScript API", "Places API (New)", "kltravel://setup?maps=",
            "Paste setup from Claude", TEMPLATE_COPY_URL, "PRIORITY_PASS", "CAPITAL_ONE", "AIRLINE_STATUS", "signing in")) assertTrue(s, CLAUDE_SETUP_PROMPT.contains(s))
        assertFalse("old API name", CLAUDE_SETUP_PROMPT.contains("Maps SDK for Android"))
        // 5.3.2: questions are tappable choices, not buried in a paragraph.
        for (s in listOf("never bury a question in a paragraph", "tappable-options tool", "Choices: Yes / No", "Let me pick several",
            "\"Make one for me\" / \"I already have one\"", "\"Done\" button")) assertTrue(s, CLAUDE_SETUP_PROMPT.contains(s))
        assertFalse("old one-paragraph question list", CLAUDE_SETUP_PROMPT.contains("in one short message"))
        // Every lounge code Claude is told about is one the app understands.
        SetupLink.LOUNGE_CODES.forEach { assertTrue(it.name, CLAUDE_SETUP_PROMPT.contains(it.name)) }
        assertFalse("not a saved setting", CLAUDE_SETUP_PROMPT.contains("BUSINESS_TICKET"))
    }

    @Test fun theAppOpensSetupLinks() {
        val m = File("src/main/AndroidManifest.xml").readText()
        assertTrue(m.contains("android:scheme=\"kltravel\"") && m.contains("android:host=\"setup\""))
    }

    private fun freshVm(): TravelViewModel {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        ctx.getSharedPreferences("kltravel", Context.MODE_PRIVATE).edit().clear().commit()
        return ViewModelProvider(rule.activity)[TravelViewModel::class.java]
    }

    @Test fun pastingTheReplyAndTappingUseItSetsEverythingAndFinishesSetup() {
        val vm = freshVm()
        vm.showSetup = true
        val noSheet = link.substringBefore("&trip=") // no sheet here so the test stays offline; a sheet adds the trip
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("x", "Here you go: $noSheet"))
        assertTrue(vm.receiveSetup((ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).primaryClip!!.getItemAt(0).text.toString()))
        rule.setContent { KLTheme { SetupLinkDialog(vm) } }
        rule.onNodeWithTag("setupLink").assertExists()
        rule.onNodeWithText("Default currency: USD", substring = true).assertExists()
        rule.onNodeWithTag("setupLink_use").performClick(); rule.waitForIdle()
        val p = Prefs(ctx)
        assertEquals(maps, p.mapsKey); assertEquals("aerodatabox", p.flightProvider); assertEquals(flight, p.flightKey)
        assertEquals("USD", p.fxDefaultTo); assertTrue(p.loungePrograms.containsAll(setOf(LoungeProgram.PRIORITY_PASS, LoungeProgram.AMEX)))
        assertTrue(p.setupDone); assertFalse(vm.showSetup); assertNull(vm.pendingSetup)
        assertTrue(vm.syncMessage!!.startsWith("Set up from Claude"))
        rule.onNodeWithTag("setupLink").assertDoesNotExist()
    }

    @Test fun pastingSomethingElseSaysSoAndChangesNothing() {
        val vm = freshVm()
        assertFalse(vm.receiveSetup("hello")); assertFalse(vm.receiveSetup(null))
        assertNull(vm.pendingSetup); assertTrue(vm.syncMessage!!.contains("No KL Travel setup link"))
    }
}
