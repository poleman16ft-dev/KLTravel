package com.kl.travel.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.kl.travel.data.SetupLink

/**
 * 5.5.2 (King Louie: "when the user selects Claude to help with the setup if they have not properly set up Claude yet
 * they get an error. If this error happens give additional instructions on how to properly set claude up").
 *
 * KL Travel can't see inside Claude, so it asks when you come back: "Did Claude open with your setup?" -- and
 * "I got an error" opens step-by-step help (get the Claude app, sign in or make a free account, then try again or
 * paste the prompt that's already copied). If you come back with Claude's setup link already copied, that's used
 * straight away instead. If nothing on the phone can open Claude at all, the help shows at once.
 */
object ClaudeSetupHelp {
    const val CLAUDE_PACKAGE = "com.anthropic.claude"
    const val PLAY_URL = "https://play.google.com/store/apps/details?id=$CLAUDE_PACKAGE"
    const val WEB_URL = "https://claude.ai/new"
    /** Coming back later than this isn't "coming back from Claude" any more. */
    const val ASK_WITHIN_MS = 2 * 60 * 60 * 1000L
    private const val PREF = "claudeSetupLaunchedAt"

    /** Set by tests and by [launch] failing: show the help right away. */
    var showHelpNow by mutableStateOf(false)

    fun markLaunched(ctx: Context, now: Long = System.currentTimeMillis()) = sp(ctx).edit().putLong(PREF, now).apply()
    fun clear(ctx: Context) = sp(ctx).edit().remove(PREF).apply()
    fun launchedAt(ctx: Context) = sp(ctx).getLong(PREF, 0L)
    /** True when the person tapped "Set up with Claude" recently and hasn't told us how it went. */
    fun pending(ctx: Context, now: Long = System.currentTimeMillis()) = launchedAt(ctx).let { it > 0 && now - it in 0..ASK_WITHIN_MS }
    private fun sp(ctx: Context) = ctx.getSharedPreferences("kltravel", Context.MODE_PRIVATE)

    fun isClaudeAppInstalled(ctx: Context) = runCatching { ctx.packageManager.getPackageInfo(CLAUDE_PACKAGE, 0); true }.getOrDefault(false)

    fun openPlayStore(ctx: Context) = open(ctx, Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$CLAUDE_PACKAGE")))
        || open(ctx, Intent(Intent.ACTION_VIEW, Uri.parse(PLAY_URL)))

    /** claude.ai in the browser (not the app): for when the app is the thing that errors. */
    fun openInBrowser(ctx: Context): Boolean = ctx.openInBrowser(WEB_URL)

    private fun open(ctx: Context, i: Intent) =
        try { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true } catch (_: ActivityNotFoundException) { false } catch (_: SecurityException) { false }

    /** The numbered help, also used by tests. */
    val STEPS = listOf(
        "Get Claude. Tap \"Get the Claude app\" below (it's free), or use \"Use Claude in the browser\" instead.",
        "Open Claude and sign in. No account yet? Tap \"Continue with Google\" (quickest) or sign up with your email, " +
            "and finish any email or phone check it asks for. The free plan is enough.",
        "Make sure you're on Claude's chat screen (where you can type a message). If it shows a welcome or a plan " +
            "screen first, go through it or tap the X.",
        "Come back here and tap \"Try again\". Claude opens with your setup steps.",
        "Chat box empty, or Claude says something went wrong? Your setup steps are already copied: start a new chat, " +
            "press and hold the message box, tap Paste, then send.",
        "Still stuck? Use Claude on a computer (claude.ai, best with Claude in Chrome so it can do the steps for you). " +
            "Tap \"Copy the prompt\" and send it to yourself, or use \"Copy the prompt to use on a computer\" in setup.",
    )
}

/**
 * 5.5.2 (King Louie: "Step One is a dead end"): setup links open in the web browser, never in another app. On a phone
 * with the Google Cloud app installed, console.cloud.google.com links open that app, which can't accept the terms,
 * create a project or set up billing -- a dead end for a new user. The default browser is asked for by package.
 */
fun Context.openInBrowser(url: String): Boolean {
    val view = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    val browser = packageManager.resolveActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")), android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)
        ?.activityInfo?.packageName?.takeIf { it != "android" }
    fun go(i: Intent) = try { startActivity(i); true } catch (_: ActivityNotFoundException) { false } catch (_: SecurityException) { false }
    return (browser != null && go(Intent(view).setPackage(browser))) || go(view)
}

/** Opens Claude with the setup prompt, and remembers it so KL Travel can check in when you come back. */
fun Context.setUpWithClaude(prompt: String) {
    copyText("Setup prompt", prompt, toast = false)
    ClaudeSetupHelp.markLaunched(this)
    val ok = try {
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://claude.ai/new?q=" + java.net.URLEncoder.encode(prompt, "UTF-8")))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true
    } catch (_: ActivityNotFoundException) { false }
    if (ok) toast("Opening Claude with your setup steps. If the chat box is empty, paste -- it's already copied.")
    else { ClaudeSetupHelp.clear(this); ClaudeSetupHelp.showHelpNow = true }   // nothing could open Claude: help at once
}

/** Shown from KLRoot (setup wizard and the main app alike). */
@Composable
internal fun ClaudeSetupReturn(vm: TravelViewModel) {
    val ctx = LocalContext.current
    var ask by remember { mutableStateOf(false) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME && ClaudeSetupHelp.pending(ctx)) {
                // Came back with Claude's finished setup link copied? Use it -- no need to ask.
                val clip = runCatching { ctx.pasteText() }.getOrNull()
                if (clip != null && SetupLink.find(clip) != null) { ClaudeSetupHelp.clear(ctx); vm.receiveSetup(clip) } else ask = true
            }
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    if (ask && !ClaudeSetupHelp.showHelpNow) {
        AlertDialog(
            onDismissRequest = { ask = false },
            modifier = Modifier.testTag("claude_return"),
            title = { Text("Did Claude open with your setup?") },
            text = { Text("If Claude showed an error, a sign-in screen, or an empty chat, tap \"I got an error\" for help getting Claude ready.") },
            confirmButton = {
                TextButton(onClick = { ask = false; ClaudeSetupHelp.clear(ctx) }, modifier = Modifier.testTag("claude_return_ok")) { Text("Yes, it's working") }
            },
            dismissButton = {
                TextButton(onClick = { ask = false; ClaudeSetupHelp.showHelpNow = true }, modifier = Modifier.testTag("claude_return_error")) { Text("I got an error") }
            },
        )
    }
    if (ClaudeSetupHelp.showHelpNow) ClaudeSetupHelpDialog(onClose = { ClaudeSetupHelp.showHelpNow = false; ClaudeSetupHelp.clear(ctx) })
}

@Composable
internal fun ClaudeSetupHelpDialog(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val installed = remember { ClaudeSetupHelp.isClaudeAppInstalled(ctx) }
    AlertDialog(
        onDismissRequest = onClose,
        modifier = Modifier.testTag("claude_help"),
        title = { Text("Get Claude ready") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(if (installed) "You have the Claude app. The error usually means you're not signed in yet."
                    else "The Claude app isn't on this phone yet. That's the usual reason for the error.",
                    style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, modifier = Modifier.testTag("claude_help_why"))
                ClaudeSetupHelp.STEPS.forEachIndexed { i, s ->
                    Row { Text("${i + 1}.", Modifier.width(22.dp), fontWeight = FontWeight.Bold); Text(s, style = MaterialTheme.typography.bodyMedium) }
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (!installed) Button(onClick = { ClaudeSetupHelp.openPlayStore(ctx) }, Modifier.fillMaxWidth().testTag("claude_help_install")) { Text("Get the Claude app") }
                    OutlinedButton(onClick = { ClaudeSetupHelp.openInBrowser(ctx) }, Modifier.fillMaxWidth().testTag("claude_help_browser")) { Text("Use Claude in the browser") }
                    OutlinedButton(onClick = { ctx.copyText("Setup prompt", CLAUDE_SETUP_PROMPT) }, Modifier.fillMaxWidth().testTag("claude_help_copy")) { Text("Copy the prompt") }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onClose(); ctx.setUpWithClaude(CLAUDE_SETUP_PROMPT) }, modifier = Modifier.testTag("claude_help_retry")) { Text("Try again") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Close") } },
    )
}
