package com.kl.travel

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import com.kl.travel.ui.*
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * 5.5.2, three things King Louie asked for:
 *  - "if they have not properly set up Claude yet they get an error. If this error happens give additional instructions"
 *  - "if they haven't set up an organization yet they can't go any further -- correct instructions for all steps if the
 *    user is brand new"
 *  - "If anywhere in the instructions ask for a credit card ... go into further detail on why the credit card is needed"
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class NewUserSetupTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val ctx get() = ApplicationProvider.getApplicationContext<Context>()

    @Before fun fresh() {
        ctx.getSharedPreferences("kltravel", Context.MODE_PRIVATE).edit().clear().commit()
        ClaudeSetupHelp.showHelpNow = false
    }
    private fun started(): Intent? = shadowOf(rule.activity).nextStartedActivity ?: shadowOf(rule.activity.application).nextStartedActivity
    private fun idle() { repeat(20) { shadowOf(Looper.getMainLooper()).idle(); rule.waitForIdle() } }

    // ---------- brand-new Google Cloud user ----------
    @Test fun googleCloudStepsStartFromNothing() {
        val all = MAPS_KEY_STEPS.joinToString("\n") { it.title + ": " + it.body }
        val first = MAPS_KEY_STEPS[0].body
        assertTrue(first.contains("country") && first.contains("Terms of Service") && first.contains("Agree and continue"))
        assertTrue(first.contains("personal Google account") && first.contains("work or school"))
        val project = MAPS_KEY_STEPS[1]
        assertTrue(project.title.contains("no organization needed"))
        assertTrue(project.body.contains("No organization") && project.body.contains("don't need one"))
        assertEquals("https://console.cloud.google.com/projectcreate", project.links.single().second)
        val billing = MAPS_KEY_STEPS[2]
        assertTrue(billing.body.contains("Link a billing account") && billing.body.contains("Create billing account") && billing.body.contains("Individual"))
        // Order matters: sign in, project, billing, APIs, key, restrict ... paste last.
        assertEquals(listOf("Sign in to Google Cloud", "Create a project (no organization needed)", "Set up billing (first time)", "Enable three APIs",
            "Create the key", "Restrict it", "Stuck?", "Paste it here"), MAPS_KEY_STEPS.map { it.title })
        assertTrue(all.contains("organization policy"))
        // Google's first-time "Welcome" questions (King Louie's screenshots): every required one answered, plus Skip.
        val enable = MAPS_KEY_STEPS.first { it.title == "Enable three APIs" }.body
        for (s in listOf("Skip for now", "Student or hobbyist", "Get directions & trip planning", "Add place details on a map",
            "Full code (customize everything from scratch)", "Android and Web", "Compose", "Submit")) assertTrue(s, enable.contains(s))
        assertTrue(MAPS_KEY_STEPS[0].body.contains("Use the app, tap Not now"))
        assertTrue(CLAUDE_SETUP_PROMPT.contains("industry Student or hobbyist") && CLAUDE_SETUP_PROMPT.contains("framework Compose"))
        assertTrue(all.contains("Places API (New), not the plain Places API"))
        // The step-by-step guide says the same.
        val guide = GUIDE_PAGES.first { it.image == "02_maps_make" }.steps.joinToString("\n")
        for (s in listOf("personal Google account", "Agree and continue", "No organization", "Create billing account")) assertTrue(s, guide.contains(s))
    }

    // ---------- why a card ----------
    @Test fun everyPlaceThatAsksForACardSaysWhy() {
        assertTrue(MAPS_KEY_STEPS[2].body.contains("Why a card when it's free?"))
        val why = CARD_WHY.joinToString(" ")
        for (s in listOf("billing account", "real person", "who pays", "free amount", "Keep Google free", "budget alert", "temporary hold", "Activate full account"))
            assertTrue(s, why.contains(s))
        assertTrue(GUIDE_PAGES.first { it.image == "02_maps_make" }.steps.any { it.startsWith("Why a card when it's free?") })
        assertTrue(CLAUDE_SETUP_PROMPT.contains("Before you ask me for the card, explain"))
        assertTrue(CLAUDE_SETUP_BLURB.contains("Google needs one even for its free amount"))
        // Claude's caps match the app's own "Keep Google free" caps, all under the free monthly amounts.
        assertTrue(CLAUDE_SETUP_PROMPT.contains("Text Search 100 a day") && CLAUDE_SETUP_PROMPT.contains("150 a day") && CLAUDE_SETUP_PROMPT.contains("200 a day"))
        assertFalse(CLAUDE_SETUP_PROMPT.contains("300 a day"))
    }

    @Test fun theWizardShowsTheNewStepsAndTheCardAnswer() {
        val vm = ViewModelProvider(rule.activity)[TravelViewModel::class.java]
        rule.setContent { KLTheme { SetupWizard(vm, initialStep = 1) } }
        idle()
        rule.onNodeWithText("Create a project (no organization needed)", substring = true).performScrollTo().assertExists()
        rule.onNodeWithText("Set up billing (first time)", substring = true).assertExists()
        rule.onNodeWithText("Paste it here", substring = true).assertDoesNotExist()      // the wizard has its own key box
        rule.onNodeWithTag("card_why_toggle").performScrollTo().performClick()
        idle()
        rule.onNodeWithText("temporary hold", substring = true).assertExists()
        rule.onNodeWithText("Activate full account", substring = true).assertExists()
    }

    // ---------- Claude errors ----------
    @Test fun comingBackFromClaudeAsksHowItWentAndErrorOpensTheHelp() {
        val vm = ViewModelProvider(rule.activity)[TravelViewModel::class.java]
        rule.setContent { KLTheme { ClaudeSetupReturn(vm) } }
        ClaudeSetupHelp.markLaunched(ctx)
        // Leave and come back, as when Claude opened and the person returns.
        rule.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        idle()
        rule.onNodeWithText("Did Claude open with your setup?").assertExists()
        rule.onNodeWithTag("claude_return_error").performClick()
        idle()
        rule.onNodeWithTag("claude_help").assertExists()
        rule.onNodeWithText("The Claude app isn't on this phone yet", substring = true).assertExists()
        rule.onNodeWithTag("claude_help_install").assertExists()
        ClaudeSetupHelp.STEPS.forEach { s -> rule.onNodeWithText(s.take(40), substring = true).assertExists() }
        rule.onNodeWithTag("claude_help_install").performScrollTo().performClick()
        idle()
        val play = started()!!
        assertTrue(play.dataString!!.contains("id=com.anthropic.claude"))
        rule.onNodeWithTag("claude_help_retry").performClick()
        idle()
        val again = started()!!
        assertTrue(again.dataString!!.startsWith("https://claude.ai/new?q="))
        assertTrue("checks in again next time", ClaudeSetupHelp.pending(ctx))
    }

    @Test fun yesItsWorkingStopsAsking() {
        val vm = ViewModelProvider(rule.activity)[TravelViewModel::class.java]
        rule.setContent { KLTheme { ClaudeSetupReturn(vm) } }
        ClaudeSetupHelp.markLaunched(ctx)
        rule.activityRule.scenario.moveToState(Lifecycle.State.STARTED); rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED); idle()
        rule.onNodeWithTag("claude_return_ok").performClick(); idle()
        assertFalse(ClaudeSetupHelp.pending(ctx))
        rule.onNodeWithTag("claude_return").assertDoesNotExist()
    }

    @Test fun comingBackWithClaudesSetupLinkCopiedUsesItInsteadOfAsking() {
        val vm = ViewModelProvider(rule.activity)[TravelViewModel::class.java]
        rule.setContent { KLTheme { ClaudeSetupReturn(vm) } }
        ClaudeSetupHelp.markLaunched(ctx)
        (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(
            ClipData.newPlainText("x", "All done! kltravel://setup?currency=USD&lounges=AMEX"))
        rule.activityRule.scenario.moveToState(Lifecycle.State.STARTED); rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED); idle()
        rule.onNodeWithTag("claude_return").assertDoesNotExist()
        assertEquals("USD", vm.pendingSetup?.currency)
        assertFalse(ClaudeSetupHelp.pending(ctx))
    }

    @Test fun oldOrNoLaunchNeverAsks() {
        assertFalse(ClaudeSetupHelp.pending(ctx))
        ClaudeSetupHelp.markLaunched(ctx, now = System.currentTimeMillis() - ClaudeSetupHelp.ASK_WITHIN_MS - 1000)
        assertFalse(ClaudeSetupHelp.pending(ctx))
    }

    @Test fun whenNothingCanOpenClaudeTheHelpShowsAtOnce() {
        shadowOf(rule.activity.application).checkActivities(true)   // no browser, no Claude app
        rule.activity.setUpWithClaude(CLAUDE_SETUP_PROMPT)
        assertTrue(ClaudeSetupHelp.showHelpNow)
        assertFalse(ClaudeSetupHelp.pending(ctx))
        val clip = (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).primaryClip!!.getItemAt(0).text.toString()
        assertEquals("the prompt is still copied for pasting", CLAUDE_SETUP_PROMPT, clip)
    }

    /** "Step One is a dead end": on a phone with the Google Cloud app, console links opened that app, which can't do setup. */
    @Test fun googleCloudLinksOpenInTheBrowserNotTheGoogleCloudApp() {
        val pm = shadowOf(rule.activity.packageManager)
        val ri = android.content.pm.ResolveInfo().apply { activityInfo = android.content.pm.ActivityInfo().apply { packageName = "com.android.chrome"; name = "Main" } }
        pm.addResolveInfoForIntent(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://example.com")), ri)
        assertTrue(rule.activity.openInBrowser("https://console.cloud.google.com"))
        val i = started()!!
        assertEquals("com.android.chrome", i.`package`)
        assertEquals("https://console.cloud.google.com", i.dataString)
        assertTrue(MAPS_KEY_STEPS[0].body.contains("opens in your web browser (not the Google Cloud app"))
        assertTrue(java.io.File("src/main/java/com/kl/travel/ui/SettingsScreen.kt").readText().contains("FilledTonalButton(onClick = { ctx.openInBrowser(url) })"))
    }

    /** 5.5.3: "ask for screen shots when it has questions on what you can see" and "explain what is needed to a new user". */
    @Test fun claudeExplainsForBeginnersAndAsksForScreenshots() {
        val p = CLAUDE_SETUP_PROMPT
        for (s in listOf("Start by explaining it to me as a beginner", "Before any steps", "What we're setting up and why", "What Google Cloud is",
            "What I'll need ready", "personal Google account (Gmail)", "credit or debit card", "15 to 20 minutes", "why we're doing it, before saying how"))
            assertTrue(s, p.contains(s))
        for (s in listOf("ask me for a screenshot instead of guessing", "Power and Volume down", "Windows key + Shift + S", "Cmd + Shift + 4",
            "+ or paperclip", "looks different from what you described", "don't repeat it back"))
            assertTrue(s, p.contains(s))
        // 5.5.3: Claude's helpers first. Desktop app is free for everyone; Claude in Chrome only on paid plans.
        for (s in listOf("Are you on a computer or a phone?", "Which Claude plan do you have?", "https://claude.ai/download",
            "it's free on every plan", "On a computer with a paid plan (Pro, Max, Team or Enterprise)",
            "chromewebstore.google.com/detail/claude/fcoeoabgfenejglbffodgkkbkcdhcgfn", "Add to Chrome", "pin it",
            "On the Free plan: tell me plainly that Claude in Chrome needs a paid plan", "Upgrading is optional; don't push it",
            "On a phone: tell me a computer is easiest", "Copy the prompt to use on a computer"))
            assertTrue(s, p.contains(s))
        assertTrue("helpers before the Google steps", p.indexOf("Get Claude's helpers set up first") < p.indexOf("The steps:"))
        // The beginner explanation comes first, before "How to work" and the steps.
        assertTrue(p.indexOf("Start by explaining") < p.indexOf("How to work") && p.indexOf("Screenshots:") < p.indexOf("The steps:"))
    }
}
