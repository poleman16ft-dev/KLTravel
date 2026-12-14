package com.kl.travel.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.kl.travel.R
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kl.travel.data.LoungeProgram
import com.kl.travel.net.MapsKey
import com.kl.travel.net.OriginResolver

private val STEP_TITLES = listOf("Welcome", "Google Maps key", "Flight updates", "Lounge access", "Alerts and permissions", "Your trip sheet", "All set")

private val LINK_PLAY_CLAUDE = "Install from Play Store" to "https://play.google.com/store/apps/details?id=com.anthropic.claude"
private val LINK_WEB_CLAUDE = "Open claude.ai instead" to "https://claude.ai"

/** Shown on the Welcome step for anyone tapping "Set up with Claude" who doesn't have it yet. */
internal val GET_CLAUDE_STEPS = listOf(
    KeyStep("Get the Claude app (or skip this and use a browser)", "It's free. Tap below, then Install.", listOf(LINK_PLAY_CLAUDE)),
    KeyStep("No app needed? claude.ai works in your phone's browser too", "Same thing, just in a browser tab instead of an app.", listOf(LINK_WEB_CLAUDE)),
    KeyStep("Make a free account", "Sign in with Google, Apple, or your email -- whichever's fastest. Takes under a minute."),
    KeyStep("Come back here and tap \"Set up with Claude\" again", "It'll open the same prompt. Claude does the setup and gives you one link to tap."),
)

/**
 * First-run guide. App setup (Maps key, flight key, lounges, alerts) comes before the trip sheet, since the sheet is
 * the one thing that's specific to a trip rather than the app in general. Every step can be skipped and so can the
 * whole guide (top right). Nothing here is required; everything can be changed later in Settings.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SetupWizard(vm: TravelViewModel, initialStep: Int = 0, planner: com.kl.travel.planner.ui.AppViewModel? = null) {
    val p = vm.prefs
    val ctx = LocalContext.current
    var step by rememberSaveable { mutableIntStateOf(initialStep) }
    // 3.8.0: once, after the logo, say that setup is optional but what skipping it costs, with a way to see the whole
    // setup step by step in screenshots first.
    var introOpen by remember { mutableStateOf(!p.setupIntroSeen) }
    if (introOpen && step == 0 && !LocalSplashShowing.current) {
        SetupIntroDialog(
            onGuide = { p.setupIntroSeen = true; introOpen = false; vm.showGuide = true },
            onSetUp = { p.setupIntroSeen = true; introOpen = false },
            onSkip = { p.setupIntroSeen = true; introOpen = false; vm.finishSetup() },
        )
    }
    val last = STEP_TITLES.lastIndex

    var url by rememberSaveable { mutableStateOf(p.sheetUrl) }
    var mapsKey by rememberSaveable { mutableStateOf(p.mapsKey) }
    var sheetMsg by remember { mutableStateOf<String?>(null) }
    var mapsMsg by remember { mutableStateOf<String?>(null) }
    var showFree by rememberSaveable { mutableStateOf(false) }
    var provider by rememberSaveable { mutableStateOf(p.flightProvider) }
    var flightKey by rememberSaveable { mutableStateOf(p.flightKey) }
    var lounges by remember { mutableStateOf(p.loungePrograms) }
    var alerts by rememberSaveable { mutableStateOf(p.alertsEnabled) }
    var hasLoc by remember { mutableStateOf(OriginResolver.hasLocationPermission(ctx)) }
    // 5.6.0: values filled from the person's KL Master Config show up here (only where this step was still blank).
    val masterTick = planner?.masterConfigTick ?: 0
    LaunchedEffect(masterTick) {
        if (masterTick > 0) {
            if (mapsKey.isBlank()) mapsKey = p.mapsKey
            if (flightKey.isBlank()) { flightKey = p.flightKey; provider = p.flightProvider }
        }
    }
    // Ask only for what's still blank: a step whose value is already saved shows "done" with a way to change it.
    var changeMaps by rememberSaveable { mutableStateOf(false) }
    var changeFlight by rememberSaveable { mutableStateOf(false) }
    val locLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { hasLoc = OriginResolver.hasLocationPermission(ctx) }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val text = runCatching { ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } }.getOrNull()
            if (text.isNullOrBlank()) ctx.toast("Couldn't read that file.") else { vm.restoreBackup(text); vm.finishSetup() }
        }
    }

    /** Saves what this step collected (only what was filled in), then moves on. */
    fun saveStep() {
        when (step) {
            1 -> { val k = mapsKey.trim(); if (k.isNotEmpty()) { if (MapsKey.isWellFormed(k)) p.mapsKey = k else { mapsMsg = "That doesn't look like a Maps key. Fix it, or tap Skip this step."; return } } }
            2 -> if (flightKey.isNotBlank()) { p.flightProvider = provider; p.flightKey = flightKey.trim() }
            4 -> p.alertsEnabled = alerts
            5 -> if (url.isNotBlank() && url.trim() != p.sheetUrl) {
                val t = vm.activeTrip
                val ok = if (t == null) vm.addTrip("My trip", url) else vm.setTripLink(t.id, url)
                if (!ok) { sheetMsg = "That doesn't look like a Google Sheets link. Fix it, or tap Skip this step."; return }
            }
        }
        if (step < last) step++
    }

    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(if (step in 1 until last) "Step $step of ${last - 1}" else "KL Travel", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
            if (step < last) TextButton(onClick = { vm.finishSetup() }) { Text("Skip setup") }
        }
        LinearProgressIndicator(progress = { step / last.toFloat() }, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp))

        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(STEP_TITLES[step], style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            when (step) {
                0 -> {
                    // 5.16.0: the KL Travel logo (same as the iPhone app's setup screen).
                    Image(painterResource(R.drawable.kl_logo), "KL Travel logo",
                        Modifier.fillMaxWidth().heightIn(max = 140.dp).clip(RoundedCornerShape(16.dp)).testTag(SETUP_LOGO_TAG),
                        contentScale = ContentScale.Fit)
                    planner?.let { MasterConfigCard(it, p, inSetup = true) }
                    Text("A few quick steps to connect your Google keys, then your trip sheet. It takes about 3 minutes.")
                    Text("Nothing here is required. You can skip any step, or skip the whole guide, and change everything later in Travel settings.", style = MaterialTheme.typography.bodySmall)
                    var showGetClaude by rememberSaveable { mutableStateOf(false) }
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Prefer to have Claude do this with you?", fontWeight = FontWeight.Bold)
                            Text(CLAUDE_SETUP_BLURB, style = MaterialTheme.typography.bodySmall)
                            Button(onClick = { ctx.setUpWithClaude(CLAUDE_SETUP_PROMPT) }, modifier = Modifier.fillMaxWidth().testTag("claude_start")) { Text("Set up with Claude") }
                            OutlinedButton(onClick = { vm.receiveSetup(ctx.pasteText()) }, modifier = Modifier.fillMaxWidth().testTag("claude_paste")) { Text("Paste setup from Claude") }
                            TextButton(onClick = { ctx.copyText("Setup prompt", CLAUDE_SETUP_PROMPT) }) { Text("Copy the prompt to use on a computer") }
                            TextButton(onClick = { showGetClaude = !showGetClaude }) { Text(if (showGetClaude) "Hide: don't have Claude yet?" else "Don't have Claude yet?") }
                            if (showGetClaude) GET_CLAUDE_STEPS.forEachIndexed { i, s -> KeyStepCard(i + 1, s) }
                        }
                    }
                    OutlinedButton(onClick = { picker.launch(arrayOf("application/json", "text/plain", "application/octet-stream", "*/*")) }) { Text("I have a backup file to restore") }
                    TextButton(onClick = { vm.showGuide = true }) { Text("See the whole setup step by step (screenshots)") }
                }
                1 -> if (MapsKey.isWellFormed(p.mapsKey) && mapsKey == p.mapsKey && !changeMaps) {
                    AlreadySet("Your Google Maps key is already set. Nothing to do here.") { changeMaps = true }
                } else {
                    Text("A maps key powers routes, maps, photos and airport lounges. The free way is Geoapify (no card):")
                    GEOAPIFY_KEY_STEPS.forEachIndexed { i, s -> KeyStepCard(i + 1, s) }
                    Text("Or use a Google Maps key instead. Google's free monthly allowance covers a trip app, " +
                        "but Google asks for a card to turn it on. Follow the steps, then paste the key.")
                    MAPS_KEY_STEPS.dropLast(1).forEachIndexed { i, s -> KeyStepCard(i + 1, s) }
                    CardWhy()
                    KeyInputField(
                        "Maps key (Geoapify or Google)", mapsKey, { mapsKey = it; mapsMsg = null }, looksLikeAKey = MapsKey::isWellFormed,
                        onValidKey = { k -> p.mapsKey = k; MapsKey.keyChanged(); mapsMsg = null },
                    )
                    mapsMsg?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                    TextButton(onClick = { showFree = !showFree }) { Text(if (showFree) "Hide: keep Google free" else "Recommended: keep Google free (usage caps)") }
                    if (showFree) FREE_CAP_STEPS.forEachIndexed { i, s -> KeyStepCard(i + 1, s) }
                }
                2 -> if (p.flightKey.isNotBlank() && flightKey == p.flightKey && !changeFlight) {
                    AlreadySet("Your flight updates key is already set (${if (p.flightProvider == "aviationstack") "aviationstack" else "AeroDataBox"}). Nothing to do here.") { changeFlight = true }
                } else {
                    Text("Optional. A flight-data key gives live gate, delay and plane info. Skip it if you don't want live flight updates.")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(provider == "aerodatabox", { provider = "aerodatabox" }, { Text("AeroDataBox (RapidAPI)") })
                        FilterChip(provider == "aviationstack", { provider = "aviationstack" }, { Text("aviationstack") })
                    }
                    KeyInputField("Flight API key", flightKey, { flightKey = it }, onValidKey = { k -> p.flightProvider = provider; p.flightKey = k })
                    FlightKeyHelp(provider)
                    Text("Both have free plans. Sign up on their site, copy the key, paste it here. Lookups are limited each month to protect the free quota.", style = MaterialTheme.typography.bodySmall)
                }
                3 -> {
                    Text("Optional. Tick the lounge memberships and cards you have, and the flight screen shows the airport lounges you may get into.")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LoungeProgram.entries.filter { it != LoungeProgram.BUSINESS_TICKET }.forEach { prog ->
                            FilterChip(selected = prog in lounges, onClick = {
                                lounges = if (prog in lounges) lounges - prog else lounges + prog
                                p.loungePrograms = lounges
                            }, label = { Text(prog.label) })
                        }
                    }
                    Text("Access rules change, so always confirm with the lounge.", style = MaterialTheme.typography.bodySmall)
                }
                4 -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Leave-by, traffic and flight alerts", Modifier.weight(1f)); Switch(alerts, { alerts = it })
                    }
                    if (Build.VERSION.SDK_INT >= 33) OutlinedButton(onClick = { notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }) { Text("Allow notifications") }
                    Text(if (hasLoc) "Location: allowed" else "Location: not allowed. Routes then start from your previous stop or lodging.")
                    if (!hasLoc) OutlinedButton(onClick = { locLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)) }) { Text("Allow location") }
                    Text("Alert timing and travel mode can be tuned in Travel settings > Alerts.", style = MaterialTheme.typography.bodySmall)
                }
                5 -> {
                    Text("The app reads your trip from a Google Sheet with Events and Lodging tabs. Share it as \"Anyone with the link: Viewer\", then paste the link.")
                    OutlinedTextField(url, { url = it; sheetMsg = null }, label = { Text("Sheet link") }, modifier = Modifier.fillMaxWidth())
                    sheetMsg?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                    Button(onClick = { ctx.copyTemplateToSheets() }) { Text("Don't have one? Get a blank sheet") }
                    Text("Opens Google Sheets: tap Make a copy, fill it in, then share it as Anyone with the link: Viewer and paste that link here.", style = MaterialTheme.typography.bodySmall)
                    Text("You can add more trips later from Travel settings.", style = MaterialTheme.typography.bodySmall)
                }
                else -> {
                    fun mark(ok: Boolean) = if (ok) "Done" else "Skipped (add later in Travel settings)"
                    Text("Google Maps key: ${mark(MapsKey.effective(ctx) != null)}")
                    Text("Flight updates key: ${mark(p.flightKey.isNotBlank())}")
                    Text("Lounge memberships: ${if (p.loungePrograms.isEmpty()) "none ticked" else p.loungePrograms.joinToString { it.label }}")
                    Text("Sheet link: ${mark(p.sheetUrl.isNotBlank())}")
                    Text("Anything skipped is in Travel settings. You can run this guide again from Travel settings > About.", style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (step in 1 until last) TextButton(onClick = { step-- }) { Text("Back") }
            Spacer(Modifier.weight(1f))
            when {
                step == 0 -> OutlinedButton(onClick = { step = 1 }) { Text("Set up manually instead") }
                step < last -> {
                    TextButton(onClick = { step++ }) { Text("Skip this step") }
                    Button(onClick = { saveStep() }) { Text("Next") }
                }
                else -> Button(onClick = { vm.finishSetup() }) { Text("Finish") }
            }
        }
    }
}

internal const val SETUP_INTRO_TAG = "setupIntro"
internal const val SETUP_LOGO_TAG = "setupLogo"

/** What you can't do without each part of the setup -- shown in the first-run pop-up (3.8.0). */
internal val SETUP_LIMITS = listOf(
    "Your trip: the Timeline stays empty until you link a trip's Google Sheet (or make one).",
    "Maps, routes, travel times, \"leave now\" alerts, lodging photos and lounges need a free Google Maps key.",
    "Live flight status (gates and delays) needs a free flight-data key.",
    "Email import and Add to trip need your Google account, and an email account for import (Planner settings).",
)

/** First-run pop-up: setup is optional, but skipping it limits the app; offers the screenshot guide. */
@Composable
internal fun SetupIntroDialog(onGuide: () -> Unit, onSetUp: () -> Unit, onSkip: () -> Unit) {
    AlertDialog(
        onDismissRequest = onSetUp,
        modifier = Modifier.testTag(SETUP_INTRO_TAG),
        title = { Text("Setup is optional") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("You don't have to do the setup: you can skip it and start using KL Travel right away. But without it, parts of the app won't work:")
                SETUP_LIMITS.forEach { Row { Text("•  "); Text(it, style = MaterialTheme.typography.bodyMedium) } }
                Text("You can do any of it later in Travel settings and Planner settings.", style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(4.dp))
                Button(onClick = onGuide, modifier = Modifier.fillMaxWidth()) { Text("Show me step by step") }
                OutlinedButton(onClick = onSetUp, modifier = Modifier.fillMaxWidth()) { Text("Start setup") }
                TextButton(onClick = onSkip, modifier = Modifier.fillMaxWidth()) { Text("Skip setup for now") }
            }
        },
        confirmButton = {},
    )
}

/** 5.6.0: a setup step whose value is already saved (typed earlier, or from the KL Master Config). */
@Composable
private fun AlreadySet(text: String, onChange: () -> Unit) {
    Card(Modifier.fillMaxWidth().testTag("already_set"), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("\u2713 $text", fontWeight = FontWeight.Medium)
            TextButton(onClick = onChange) { Text("Change it") }
        }
    }
}
