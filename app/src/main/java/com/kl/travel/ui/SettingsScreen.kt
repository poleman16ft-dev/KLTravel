package com.kl.travel.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.ui.platform.testTag
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.kl.travel.data.Alliance
import com.kl.travel.data.LoungeProgram
import com.kl.travel.data.RedeemOutcome
import com.kl.travel.net.MapsKey
import com.kl.travel.net.OriginResolver
import com.kl.travel.net.TravelMode
import com.kl.travel.net.UserPhotos
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun SettingsScreen(vm: TravelViewModel, pad: PaddingValues, planner: com.kl.travel.planner.ui.AppViewModel? = null) {
    // A restore bumps restoreTick (and a KL Master Config check bumps masterConfigTick), which rebuilds every field.
    key(vm.restoreTick, planner?.masterConfigTick) { SettingsBody(vm, pad, planner) }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun SettingsBody(vm: TravelViewModel, pad: PaddingValues, planner: com.kl.travel.planner.ui.AppViewModel?) {
    val p = vm.prefs
    val ctx = LocalContext.current
    var showChangelog by rememberSaveable { mutableStateOf(false) }
    if (showChangelog) { ChangelogScreen(pad, onClose = { showChangelog = false }); return }
    var showPrivacy by rememberSaveable { mutableStateOf(false) }
    if (showPrivacy) { PrivacyScreen(pad, onClose = { showPrivacy = false }); return }
    var url by remember(vm.activeTrip?.id) { mutableStateOf(p.sheetUrl) }
    var provider by remember { mutableStateOf(p.flightProvider) }
    var key by remember { mutableStateOf(p.flightKey) }
    var mapsKeyText by remember { mutableStateOf(p.mapsKey) }
    val scope = rememberCoroutineScope()
    var vehicle by remember { mutableStateOf(p.myVehicle) }
    var vehiclePhotoTick by remember { mutableIntStateOf(0) }
    val vehiclePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch { if (UserPhotos.save(ctx, uri, UserPhotos.vehicleFile(ctx))) vehiclePhotoTick++ }
    }
    var mapsKeyMsg by remember { mutableStateOf<String?>(null) }
    var lounges by remember { mutableStateOf(p.loungePrograms) }
    var statusAlliance by remember { mutableStateOf(p.statusAlliance) }
    var loungeNotes by remember { mutableStateOf(p.loungeNotes) }
    var cap by remember { mutableStateOf(p.flightMonthlyCap.toString()) }
    var alerts by remember { mutableStateOf(p.alertsEnabled) }
    var lead by remember { mutableStateOf(p.alertLeadMin.toString()) }
    var buf by remember { mutableStateOf(p.leaveBufferMin.toString()) }
    var airBuf by remember { mutableStateOf(p.airportBufferMin.toString()) }
    var defMode by remember { mutableStateOf(TravelMode.from(p.defaultMode)) }
    var hasLoc by remember { mutableStateOf(OriginResolver.hasLocationPermission(ctx)) }
    val locLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        hasLoc = OriginResolver.hasLocationPermission(ctx)
    }

    Column(Modifier.padding(pad)) {
        TopAppBar(title = { Text("Travel settings") })
        Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {

            planner?.let { pl -> Section("Your saved setup") { MasterConfigCard(pl, p, inSetup = false) } }

            Section("Google Sheet") {
                Text("Trip: ${vm.activeTrip?.name ?: "none yet"}", fontWeight = FontWeight.Bold)
                OutlinedButton(onClick = { vm.openTrips() }) { Text("Switch or add a trip") }
                OutlinedTextField(url, { url = it }, label = { Text("Sheet link") }, modifier = Modifier.fillMaxWidth(),
                    supportingText = { Text("Share it as \"Anyone with the link: Viewer\". Tabs: Events and Lodging.") })
                var showTemplate by rememberSaveable { mutableStateOf(false) }
                Button(onClick = { showTemplate = true }) { Text("New trip: get a blank sheet") }
                if (showTemplate) AlertDialog(
                    onDismissRequest = { showTemplate = false },
                    title = { Text("Blank trip sheet (template v${com.kl.travel.data.Versions.TEMPLATE})") },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("An empty copy with the Events and Lodging tabs, seat, aircraft and everything else this app reads. No data in it.", style = MaterialTheme.typography.bodySmall)
                            TEMPLATE_STEPS.forEachIndexed { i, (t, b) ->
                                Column { Text("${i + 1}. $t", fontWeight = FontWeight.Bold); Text(b, style = MaterialTheme.typography.bodySmall) }
                            }
                        }
                    },
                    confirmButton = { Button(onClick = { ctx.copyTemplateToSheets() }) { Text("Open in Google Sheets") } },
                    dismissButton = {
                        Row { TextButton(onClick = { ctx.openTemplate() }) { Text("Use the file") }; TextButton(onClick = { showTemplate = false }) { Text("Close") } }
                    },
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Button(enabled = !vm.syncing, onClick = { p.sheetUrl = url; vm.sync() }) {
                        if (vm.syncing) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp) else Text("Save & sync")
                    }
                    Spacer(Modifier.width(12.dp))
                    val last = if (vm.lastSync > 0) LocalDateTime.ofInstant(Instant.ofEpochMilli(vm.lastSync), ZoneId.systemDefault())
                        .format(DateTimeFormatter.ofPattern("MMM d, h:mm a", Locale.US)) else "never"
                    Text("Last sync: $last", style = MaterialTheme.typography.bodySmall)
                }
            }

            AddingEntriesNote()

            // 5.11.0 (King Louie: "have a default currency for when showing cost").
            Section("Costs") {
                com.kl.travel.planner.ui.DropdownField("Show costs in", vm.showCurrency,
                    (listOf(vm.showCurrency) + com.kl.travel.planner.core.Money.COMMON).distinct(),
                    Modifier.fillMaxWidth().testTag("show_currency")) { vm.changeShowCurrency(it) }
                Text("A cost in another currency shows both, like ¥25,000 (≈ \$166.12). Not paid yet: today's rate. " +
                    "Already paid: the rate on the day it was paid. A cost with no currency is in this one.",
                    style = MaterialTheme.typography.bodySmall)
            }

            Section("Maps key") {
                // Starts expanded only when no key is saved yet, so a returning visit with a key already set
                // opens collapsed -- not just within one session, since this is keyed off the saved value itself.
                var mapsKeyEditing by rememberSaveable { mutableStateOf(p.mapsKey.isBlank()) }
                if (mapsKeyEditing) {
                    KeyInputField(
                        "Maps key (Geoapify or Google)", mapsKeyText, { mapsKeyText = it; mapsKeyMsg = null },
                        supportingText = { Text("A free Geoapify key, or your own Google key (starts with AIza).") },
                        looksLikeAKey = MapsKey::isWellFormed,
                        onValidKey = { k -> p.mapsKey = k; MapsKey.keyChanged(); mapsKeyMsg = "Saved automatically. Photos and routes pick it up right away."; mapsKeyEditing = false },
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            val k = mapsKeyText.trim()
                            if (k.isEmpty()) { p.mapsKey = ""; MapsKey.keyChanged(); mapsKeyMsg = "Cleared." }
                            else if (!MapsKey.isWellFormed(k)) mapsKeyMsg = "That doesn't look like a Maps key (letters, numbers, - and _ only, 20+ characters)."
                            else { p.mapsKey = k; MapsKey.keyChanged(); mapsKeyMsg = "Saved."; mapsKeyEditing = false }
                        }) { Text("Save key") }
                        OutlinedButton(onClick = { mapsKeyText = ""; p.mapsKey = ""; MapsKey.keyChanged(); mapsKeyMsg = "Cleared." }) { Text("Clear") }
                    }
                    mapsKeyMsg?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                } else {
                    SavedKeyRow("Maps key added.", onReAdd = { mapsKeyEditing = true })
                }
                Text("Free option (no card): Geoapify", fontWeight = FontWeight.Bold)
                GEOAPIFY_KEY_STEPS.forEachIndexed { i, step -> KeyStepCard(i + 1, step) }
                var howTo by rememberSaveable { mutableStateOf(false) }
                TextButton(onClick = { howTo = !howTo }) { Text(if (howTo) "Hide: how to get a key" else "How to get a Google key instead") }
                if (howTo) {
                    MAPS_KEY_STEPS.forEachIndexed { i, step -> KeyStepCard(i + 1, step) }
                    CardWhy()
                    Text("Keep the key private.", style = MaterialTheme.typography.bodySmall)
                }
                var blocked by rememberSaveable { mutableStateOf(false) }
                TextButton(onClick = { blocked = !blocked }) { Text(if (blocked) "Hide: fix the API blocked error" else "Fix: API is blocked error") }
                if (blocked) {
                    Text("If lounges, photos or routes say Requests to this API are blocked, your key isn't allowed to use that API yet.", style = MaterialTheme.typography.bodySmall)
                    BLOCKED_API_STEPS.forEachIndexed { i, step -> KeyStepCard(i + 1, step) }
                }
                var free by rememberSaveable { mutableStateOf(false) }
                TextButton(onClick = { free = !free }) { Text(if (free) "Hide: keep Google free (usage caps)" else "Keep Google free (usage caps)") }
                if (free) {
                    Text("Google has no single monthly cap switch. You cap each API per day instead: a daily limit times 30 is your monthly limit. Budgets only email you, they do not stop charges.", style = MaterialTheme.typography.bodySmall)
                    FREE_CAP_STEPS.forEachIndexed { i, step -> KeyStepCard(i + 1, step) }
                }
                val src = when {
                    MapsKey.userKey(ctx) != null -> "using the key you entered"
                    MapsKey.buildKey() != null -> "using the key built into this app"
                    else -> "MISSING. Paste a key above."
                }
                Text("Status: $src", style = MaterialTheme.typography.bodySmall)
            }

            Section("Google usage") {
                Text("The app counts its own Google calls each month and stops at the limit you set, so nothing runs up a bill. Recent routes are reused for 10 minutes, and background checks wait longer when a trip is far off.",
                    style = MaterialTheme.typography.bodySmall)
                com.kl.travel.data.GoogleApi.entries.forEach { api ->
                    var capText by remember(vm.restoreTick) { mutableStateOf(com.kl.travel.data.GoogleUsage.cap(p, api).toString()) }
                    NumberField("${api.label}: monthly limit", capText) {
                        capText = it.filter(Char::isDigit).take(6)
                        capText.toIntOrNull()?.let { n -> com.kl.travel.data.GoogleUsage.setCap(p, api, n) }
                    }
                    Text("Used this month: ${com.kl.travel.data.GoogleUsage.used(p, api)} of ${com.kl.travel.data.GoogleUsage.cap(p, api)}. Google's ${api.freeNote}.",
                        style = MaterialTheme.typography.labelSmall)
                }
                var live by remember { mutableStateOf(p.liveTraffic) }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text("Live traffic for driving", fontWeight = FontWeight.Bold)
                        Text("Off uses plain travel time: Google's cheaper tier with twice the free allowance. Drive times may run a little short in rush hour.",
                            style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(live, { live = it; p.liveTraffic = it })
                }
                Text("This only counts what this app does. If you use the same key elsewhere, or want a hard stop at Google, use Keep Google free (usage caps) under the Google Maps key section.",
                    style = MaterialTheme.typography.labelSmall)
            }

            Section("My vehicle") {
                Text("For rows where you drive yourself, the trip detail shows your own vehicle. Type what you drive, add a photo, or both. A photo wins over the typed name.",
                    style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(vehicle, { vehicle = it; p.myVehicle = it }, label = { Text("What you drive") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(), supportingText = { Text("For example: 2019 Toyota RAV4, or Ford Transit camper van.") })
                val vf = remember(vehiclePhotoTick) { UserPhotos.vehicleFile(ctx) }
                val hasPhoto = remember(vehiclePhotoTick) { UserPhotos.has(vf) }
                val bmp = remember(vehiclePhotoTick) { if (hasPhoto) decodeScaled(vf.path)?.asImageBitmap() else null }
                if (bmp != null) androidx.compose.foundation.Image(bmp, "My vehicle", Modifier.fillMaxWidth().height(160.dp)
                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp)), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { vehiclePicker.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                        Text(if (hasPhoto) "Change photo" else "Choose photo")
                    }
                    if (hasPhoto) TextButton(onClick = { UserPhotos.delete(vf); vehiclePhotoTick++ }) { Text("Remove photo") }
                }
                Text("Photos stay on this phone and are not part of the backup.", style = MaterialTheme.typography.labelSmall)
            }

            Section("Lounge access") {
                Text("Tick what you have. The flight screen then shows which airport lounges you may get into.", style = MaterialTheme.typography.bodySmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LoungeProgram.entries.filter { it != LoungeProgram.BUSINESS_TICKET }.forEach { prog ->
                        FilterChip(selected = prog in lounges, onClick = {
                            lounges = if (prog in lounges) lounges - prog else lounges + prog
                            p.loungePrograms = lounges
                        }, label = { Text(prog.label) })
                    }
                }
                if (LoungeProgram.AIRLINE_STATUS in lounges) {
                    Text("Which alliance is your status in? Leave none picked if you're not sure or it applies broadly.",
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Alliance.entries.forEach { a ->
                            FilterChip(selected = statusAlliance == a, onClick = {
                                statusAlliance = if (statusAlliance == a) null else a
                                p.statusAlliance = statusAlliance
                            }, label = { Text(a.label) })
                        }
                    }
                }
                OutlinedTextField(loungeNotes, { loungeNotes = it; p.loungeNotes = it }, label = { Text("Other access or notes") },
                    modifier = Modifier.fillMaxWidth(), minLines = 2,
                    supportingText = { Text("For example: EVA Diamond, Priority Pass 2 guests, AAdvantage Executive Platinum.") })
                Text("Matches are best guesses from lounge names. Always confirm access rules, guest limits and hours with the lounge or your card issuer.", style = MaterialTheme.typography.labelSmall)
            }

            Section("Flight updates") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(provider == "aerodatabox", { provider = "aerodatabox"; p.flightProvider = provider }, { Text("AeroDataBox (RapidAPI)") })
                    FilterChip(provider == "aviationstack", { provider = "aviationstack"; p.flightProvider = provider }, { Text("aviationstack") })
                }
                var flightKeyEditing by rememberSaveable { mutableStateOf(p.flightKey.isBlank()) }
                if (flightKeyEditing) {
                    KeyInputField("API key", key, { key = it; p.flightKey = it }, onValidKey = { flightKeyEditing = false })
                    FlightKeyHelp(provider)
                } else {
                    SavedKeyRow("Flight API key added.", onReAdd = { flightKeyEditing = true })
                }
                NumberField("Monthly lookup limit (protects your free quota)", cap) { cap = it; it.toIntOrNull()?.let { n -> p.flightMonthlyCap = n } }
                Text("Used this month: ${p.flightCallsThisMonth}", style = MaterialTheme.typography.bodySmall)
            }

            CardDetailsSection(p)

            Section("Alerts") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Leave-by, traffic and flight alerts", Modifier.weight(1f))
                    Switch(alerts, { alerts = it; p.alertsEnabled = it })
                }
                NumberField("Alert me this many minutes before leave time", lead) { lead = it; it.toIntOrNull()?.let { n -> p.alertLeadMin = n } }
                NumberField("Buffer for normal events (min)", buf) { buf = it; it.toIntOrNull()?.let { n -> p.leaveBufferMin = n } }
                NumberField("Buffer for flights (min before departure)", airBuf) { airBuf = it; it.toIntOrNull()?.let { n -> p.airportBufferMin = n } }
                Text("Default travel mode", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TravelMode.entries.forEach { m ->
                        FilterChip(defMode == m, { defMode = m; p.defaultMode = m.name }, { Text(m.label) })
                    }
                }
                OutlinedButton(onClick = { vm.checkAlertsNow(); ctx.toast("Checking now…") }) { Text("Check alerts now") }
                Text("Alerts run about every 15 minutes in the background.", style = MaterialTheme.typography.bodySmall)
            }

            SharedCheckSection(vm)

            Section("Currency converter") {
                Text("The Tools tab's currency converter opens to this \"To\" currency by default, and it's always one tap away as the first chip there.",
                    style = MaterialTheme.typography.bodySmall)
                var defaultTo by remember(vm.restoreTick) { mutableStateOf(vm.fxDefaultTo) }
                var defaultToMsg by remember { mutableStateOf<String?>(null) }
                OutlinedTextField(defaultTo, {
                    defaultTo = it.uppercase().take(3)
                    defaultToMsg = null
                    if (defaultTo.length == 3 && defaultTo.all(Char::isLetter)) { vm.setFxDefault(defaultTo); defaultToMsg = "Saved." }
                }, label = { Text("Default currency to convert to") }, singleLine = true, modifier = Modifier.width(220.dp),
                    supportingText = { Text("3-letter code, like USD, EUR or PHP.") })
                defaultToMsg?.let { Text(it, style = MaterialTheme.typography.labelSmall) }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("USD", "EUR", "PHP", "JPY", "GBP").filter { it != defaultTo }.forEach { c ->
                        AssistChip(onClick = { defaultTo = c; vm.setFxDefault(c); defaultToMsg = "Saved." }, label = { Text(c) })
                    }
                }
            }

            Section("Permissions") {
                Text(if (hasLoc) "Location: allowed" else "Location: not allowed (routes start from your previous stop or lodging instead)")
                if (!hasLoc) Button(onClick = {
                    locLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                }) { Text("Allow location") }
                Text("Background alerts can't read your live location on newer Android, so they measure from your previous stop or lodging.",
                    style = MaterialTheme.typography.bodySmall)
            }

            Section("Backup and restore") {
                Text("Saves your keys, lounge memberships, alert settings, trips and expenses to one file. Restore it after a reinstall or on a new phone so you don't type anything again. The file contains your API keys, so keep it private.",
                    style = MaterialTheme.typography.bodySmall)
                val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                    if (uri != null) {
                        val text = runCatching { ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } }.getOrNull()
                        if (text.isNullOrBlank()) vm.syncMessage = "Couldn't read that file." else vm.restoreBackup(text)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { scope.launch { runCatching { ctx.shareBackup(vm.backupText()) }.onFailure { vm.syncMessage = "Couldn't make the backup." } } }) { Text("Back up") }
                    OutlinedButton(onClick = { picker.launch(arrayOf("application/json", "text/plain", "application/octet-stream", "*/*")) }) { Text("Restore") }
                }
                Text("Back up: choose Drive, Files or email to save it. Restore: pick the KLTravel_backup file.", style = MaterialTheme.typography.labelSmall)
            }

            Section("About") {
                com.kl.travel.UpdateCheckRow()
                OutlinedButton(onClick = { vm.startSetup() }) { Text("Run the setup guide again") }
                OutlinedButton(onClick = { vm.showGuide = true }) { Text("How to set up (step by step, with screenshots)") }
                Button(onClick = { ctx.setUpWithClaude(CLAUDE_SETUP_PROMPT) }) { Text("Set up with Claude") }
                OutlinedButton(onClick = { vm.receiveSetup(ctx.pasteText()) }, modifier = Modifier.testTag("settings_claude_paste")) { Text("Paste setup from Claude") }
                TextButton(onClick = { ctx.copyText("Setup prompt", CLAUDE_SETUP_PROMPT) }) { Text("Copy the prompt to use on a computer") }
                Text(CLAUDE_SETUP_BLURB, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("First time using Claude? It'll ask you to make a free account (just an email) before the chat opens -- that's normal, and only takes a minute.",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Google Maps key: " + if (MapsKey.effective(ctx) != null) "set" else "MISSING (add it in the Google Maps key section above)")
                Text("KL Travel v${com.kl.travel.BuildConfig.VERSION_NAME} · sheet template v${com.kl.travel.data.Versions.TEMPLATE}", style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = { showChangelog = true }) { Text("What's new") }
                Text("The full change history, right on your phone -- this is always the place to look, in any future version.",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedButton(onClick = { showPrivacy = true }, modifier = Modifier.testTag("privacy_policy")) { Text("Privacy policy") }
                val optionsRequired by Consent.privacyOptionsRequired.collectAsState()
                if (optionsRequired) OutlinedButton(onClick = {
                    ctx.findActivity()?.let { a -> Consent.showPrivacyOptions(a) { err -> if (err != null) ctx.toast(err) } }
                }, modifier = Modifier.testTag("privacy_choices")) { Text("Privacy choices (ads)") }
                CrashReportRow()
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

/** 5.5.2: "Why does Google need a card if it's free?" -- tap to open the full answer ([CARD_WHY]). */
@Composable
internal fun CardWhy(startOpen: Boolean = false) {
    var open by rememberSaveable { mutableStateOf(startOpen) }
    OutlinedCard(Modifier.fillMaxWidth().testTag("card_why")) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            TextButton(onClick = { open = !open }, contentPadding = PaddingValues(0.dp), modifier = Modifier.testTag("card_why_toggle")) {
                Text((if (open) "▾ " else "▸ ") + CARD_WHY_TITLE, style = MaterialTheme.typography.titleSmall)
            }
            if (open) CARD_WHY.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
        }
    }
}

/** One numbered how-to card; [links] are tappable buttons that open the exact Google Cloud page. */
internal data class KeyStep(val title: String, val body: String, val links: List<Pair<String, String>> = emptyList())

private const val GC = "https://console.cloud.google.com"
private val LINK_PROJECT = "Create project" to "$GC/projectcreate"
private val LINK_BILLING = "Open billing" to "$GC/billing"
private val LINK_ROUTES = "Routes API" to "$GC/apis/library/routes.googleapis.com"
private val LINK_MAPS_JS = "Maps JavaScript API" to "$GC/apis/library/maps-backend.googleapis.com"
private val LINK_PLACES = "Places API (New)" to "$GC/apis/library/places.googleapis.com"
private val LINK_KEYS = "Open my keys" to "$GC/apis/credentials"
private val LINK_CONSOLE = "Open Google Cloud" to GC
private val LINK_GEOAPIFY = "Open Geoapify" to com.kl.travel.net.Geoapify.SIGNUP_URL

/**
 * 5.5.2 (King Louie: "If anywhere in the instructions ask for a credit card even though it will be free in the end go
 * into further detail on why the credit card is needed"). Shown wherever setup asks for a card.
 */
internal const val CARD_WHY_TITLE = "Why does Google need a card if it's free?"
internal val CARD_WHY = listOf(
    "Google only lets Maps, Routes and Places run on a project that has a billing account, even when you stay inside the free amount. " +
        "There's no card-free version of these.",
    "The card proves a real person owns the key (it stops bots and spam accounts) and tells Google who pays if use ever goes over the free amount.",
    "Google's free monthly allowance is far more than one person's trips use: about 10,000 map loads, 10,000 routes and 5,000 place searches a month.",
    "To make sure it stays free, do Keep Google free (in Travel settings) after you paste the key: daily caps stop each feature before it could cost anything, " +
        "and a \$1 budget alert emails you if anything is ever charged.",
    "You might see a small temporary hold on the card while Google checks it. It drops off by itself.",
    "If you start Google's free trial: it does not charge you when it ends. Google asks you to tap Activate full account to keep the key working; " +
        "even then you only pay above the free amounts, which the caps prevent.",
)

/**
 * 5.5.2 (King Louie: "it tells him to go to the Google cloud. But if they haven't set up an organization yet they can't
 * go any further -- correct instructions for all steps if the user is brand new and have not set up anything"):
 * written for someone who has never opened Google Cloud. A personal Gmail account has no organization and needs
 * none: projects go under "No organization". The first visit asks for a country and the Terms of Service; billing
 * starts with "Link a billing account" > "Create billing account". Matches Google's own first-time flow
 * (developers.google.com/maps/get-started). The setup wizard shows all but the last step (it has its own key box).
 */
/**
 * 5.5.2 (King Louie's screenshots, Nov 11 2026): the first time a Maps API page opens, Google shows "Welcome, <name>"
 * with required questions (Submit stays gray until each is answered). They only tailor Google's tips; any answer works.
 */
internal const val GOOGLE_WELCOME_ANSWERS =
    "First time, Google may show \"Welcome, <your name>\" with a few questions. Any answers work (they don't change the key or the price), " +
    "or tap Skip for now. For KL Travel pick:\n" +
    "• What's your industry of focus? Student or hobbyist\n" +
    "• Which services are most important to you? Get directions & trip planning, and Add place details on a map (Add API Key too if you like). Tap OK.\n" +
    "• What's your preferred approach? Full code (customize everything from scratch)\n" +
    "• Platform(s): Android and Web. Tap OK.\n" +
    "• Framework(s): Compose (KL Travel is built with it). Tap OK.\n" +
    "Then tap Submit."

/** 5.17.0: the free, no-card way. */
internal val GEOAPIFY_KEY_STEPS = listOf(
    KeyStep("Sign up for Geoapify (free)", "Tap Open Geoapify. Create an account with your email (or Sign in with Google). No card is asked for. " +
        "If it sends a confirmation email, tap the link in it, then sign in.", listOf(LINK_GEOAPIFY)),
    KeyStep("Create a project", "Tap Create a new project, name it KL Travel, and tap OK.", listOf(LINK_GEOAPIFY)),
    KeyStep("Copy the API key", "Open the KL Travel project, find API Keys, and copy the key (32 letters and numbers). " +
        "Leave the key's restrictions empty.", listOf(LINK_GEOAPIFY)),
    KeyStep("Paste your Geoapify key", "Paste it into the Maps key box below. It saves by itself. The free plan allows 3,000 lookups a day."),
)

internal val MAPS_KEY_STEPS = listOf(
    KeyStep("Sign in to Google Cloud", "Tap Open Google Cloud. It opens in your web browser (not the Google Cloud app, which can't do these steps; a computer is easiest). " +
        "If a bar at the bottom says Use the app, tap Not now, on every page. " +
        "Sign in with your personal Google account (your Gmail). The first time, it asks for your country: " +
        "pick it, tick the box to agree to the Terms of Service, and tap Agree and continue. If it offers a free trial, you can skip it here; billing is step 3. " +
        "Use a personal Gmail, not a work or school account: those can be blocked from making projects.", listOf(LINK_CONSOLE)),
    KeyStep("Create a project (no organization needed)", "Tap Create project. Project name: KL Travel. If it shows Organization or Location, leave it on " +
        "No organization: personal accounts don't have one and don't need one. Tap Create and wait a few seconds. Then check the project name at the top " +
        "of the page says KL Travel. If not, tap it and pick KL Travel.", listOf(LINK_PROJECT)),
    KeyStep("Set up billing (first time)", "Tap Open billing. With KL Travel picked at the top, it says the project has no billing account: tap Link a billing account, " +
        "then Create billing account. Choose your country, account type Individual, add a card, and finish (Submit or Start free). If it asks which project, " +
        "pick KL Travel. Why a card when it's free? Google requires one on every Maps project to prove you're a real person and to know who pays if " +
        "use ever goes over the free amount. A trip app stays far under it, and the caps in Keep Google free make sure of it. Tap \"$CARD_WHY_TITLE\" below for the details.", listOf(LINK_BILLING)),
    KeyStep("Enable three APIs", "Make sure KL Travel is picked at the top. Tap each button below, then Enable (if it says Manage, it's already on). Choose " +
        "Places API (New), not the plain Places API: it's used for lodging photos, airport lounges and place lookups.\n" +
        GOOGLE_WELCOME_ANSWERS, listOf(LINK_ROUTES, LINK_MAPS_JS, LINK_PLACES)),
    KeyStep("Create the key", "Tap Open my keys, then + Create credentials > API key. If it asks about restrictions now, pick the three APIs from step 4. " +
        "Copy the key (it starts with AIza).", listOf(LINK_KEYS)),
    KeyStep("Restrict it", "Open the key. Under API restrictions choose Restrict key and tick Routes API, Maps JavaScript API and Places API (New). " +
        "Leave Application restrictions on None. Save.", listOf(LINK_KEYS)),
    KeyStep("Stuck?", "\"You don't have permission\" or \"organization policy\": you're in a work or school account. Sign out and use your personal Gmail. " +
        "Billing asks for a project and lists none: finish step 2 first. Changes can take up to 5 minutes to work.", emptyList()),
    KeyStep("Paste it here", "Paste the key in the box above and tap Save key. Open any event to check the route and map show up."),
)

/** For the error "Requests to this API ... are blocked": the key isn't allowed to use that API. */
internal val BLOCKED_API_STEPS = listOf(
    KeyStep("Enable the API", "Tap each button, then Enable if it isn't enabled yet.", listOf(LINK_PLACES, LINK_ROUTES, LINK_MAPS_JS)),
    KeyStep("Allow it on your key", "Open your key. Under API restrictions, tick Places API (New), Routes API and Maps JavaScript API. Save.", listOf(LINK_KEYS)),
    KeyStep("Check billing", "The project must have a billing account linked, or Google still refuses the calls.", listOf(LINK_BILLING)),
    KeyStep("Wait, then retry", "Google takes 2 to 5 minutes to apply the change. Then reopen the flight or lodging page and try again."),
)

private val LINK_Q_PLACES = "Places quotas" to "$GC/apis/api/places.googleapis.com/quotas"
private val LINK_Q_ROUTES = "Routes quotas" to "$GC/apis/api/routes.googleapis.com/quotas"
private val LINK_Q_MAPS = "Maps JS quotas" to "$GC/apis/api/maps-backend.googleapis.com/quotas"
private val LINK_BUDGETS = "Open budgets" to "$GC/billing/budgets"

/** Keeping the key inside Google's free monthly allowance. Google only offers per-day / per-minute quotas, so monthly = daily x 30. */
internal val FREE_CAP_STEPS = listOf(
    KeyStep("Know the free monthly limits", "Map loads 10,000. Routes 10,000. Places Text Search Pro 5,000. Place Details 10,000. Stay under these and nothing is charged."),
    KeyStep("Cap Places at 100 a day", "Open Places quotas. Type Text Search in the filter box, tick the row that says per day, tap Edit quotas, enter 100, Submit request. 100 x 30 = 3,000 a month, under the 5,000 free.", listOf(LINK_Q_PLACES)),
    KeyStep("Cap Routes at 150 a day", "Open Routes quotas. Tick the Compute Routes row that says per day, Edit quotas, enter 150, Submit. 150 x 30 = 4,500 a month, under the 10,000 free.", listOf(LINK_Q_ROUTES)),
    KeyStep("Cap map loads at 200 a day", "Open Maps JS quotas. Tick the Map loads row that says per day, Edit quotas, enter 200, Submit. 200 x 30 = 6,000 a month, under the 10,000 free.", listOf(LINK_Q_MAPS)),
    KeyStep("If there is no per day row", "Lower the per minute row to 5 instead. Nobody can run up a big bill at 5 a minute in a trip app.", emptyList()),
    KeyStep("Add a $1 budget alert", "Create budget, amount 1, alerts at 50% and 100%. It emails you; it does not stop anything, so keep the caps too.", listOf(LINK_BUDGETS)),
    KeyStep("Leave application restrictions off", "Do not restrict the key to Android apps. The map and lounge screens load inside the app and would stop working. The API restrictions from the key steps are enough.", listOf(LINK_KEYS)),
    KeyStep("What a cap does", "Once a day's cap is hit, that feature shows an error until the next day. That is the point: it stops charges. Raise the number if you travel a lot."),
)

private val LINK_ADB_SIGNUP = "Sign up (RapidAPI)" to "https://rapidapi.com/auth/sign-up"
private val LINK_ADB_PLAN = "Free plan page" to "https://rapidapi.com/aedbx-aedbx/api/aerodatabox/pricing"
/** The Flight status endpoint page. Once you are signed in and subscribed its Headers tab and code snippet hold your x-rapidapi-key. */
private val LINK_ADB_KEY = "Open the key page" to "https://rapidapi.com/aedbx-aedbx/api/aerodatabox/playground/apiendpoint_37f1f719-ef9e-4596-abf6-b3f882435e4e"
private val LINK_ADB_APPS = "Open My Apps" to "https://rapidapi.com/developer"
private val LINK_AVS_SIGNUP = "Sign up (free)" to "https://aviationstack.com/signup/free"
private val LINK_AVS_KEY = "Open my key (dashboard)" to "https://aviationstack.com/dashboard"

/** The page a tap on "Get my free key" opens for each provider. */
internal fun flightKeyUrl(provider: String) =
    if (provider == "aviationstack") "https://aviationstack.com/signup/free" else "https://rapidapi.com/aedbx-aedbx/api/aerodatabox/pricing"

internal val AERODATABOX_STEPS = listOf(
    KeyStep("Make a RapidAPI account", "AeroDataBox is sold through RapidAPI. Sign up (Google or GitHub sign-in works), then sign in.", listOf(LINK_ADB_SIGNUP)),
    KeyStep("Subscribe to the free plan", "On the pricing page tap Subscribe under Basic ($0). It allows 400 units a month, and a flight lookup costs 2, so about 200 lookups. The app's monthly limit below keeps you under that.", listOf(LINK_ADB_PLAN)),
    KeyStep("Easiest: get it from My Apps", "Open My Apps below. You'll see a row called default-application. Tap the shield icon under Authorization. The Application Key shown there is your key. Copy it and paste it above.", listOf(LINK_ADB_APPS)),
    KeyStep("Or: use the code snippet", "Open the key page while signed in. On a phone it looks cramped: tap the </> icon on the right edge (Code snippets). The line that says x-rapidapi-key is your key. Press and hold it to copy, then paste it above. Tip: in Chrome tap the three dots > Desktop site to see it all at once.", listOf(LINK_ADB_KEY)),
)

internal val AVIATIONSTACK_STEPS = listOf(
    KeyStep("Sign up for the free plan", "Fill in the form (it asks for a billing address, not a card) and choose Free. The free plan allows 100 lookups a month.", listOf(LINK_AVS_SIGNUP)),
    KeyStep("Copy the access key", "Sign in. The dashboard shows your API access key. Copy it and paste it above.", listOf(LINK_AVS_KEY)),
)

/**
 * Handed to Claude by "Set up with Claude" (Welcome step and Travel settings > About). 5.3.0 (King Louie: "needs to have
 * Claude do as much as it can on its own"): Claude does the work itself wherever it can use a browser, stops only for
 * what only the person may do, and hands back one kltravel://setup link (data/SetupLink.kt) that fills the app in.
 * 5.3.2 (King Louie: "when asking questions it should be where I can just click something not sitting in text"):
 * every question and every "do this, then carry on" stop is asked with tappable choices, not inside a paragraph.
 * 5.5.3 (King Louie: "ask for screen shots when it has questions on what you can see. Also have Claude explain what
 * is needed to a new user that doesn't know what they are doing"): Claude starts with a beginner's explanation (what,
 * why, what to have ready) and asks for a screenshot instead of guessing what's on the screen. King Louie also: "if Claude
 * desktop and chrome extension is not installed walk the user through that 1st unless a free Claude account can't
 * utilize that" -- the desktop app is free on every plan; Claude in Chrome needs a paid plan (Pro, Max, Team or
 * Enterprise, per support.claude.com "Get started with Claude in Chrome", Nov 2026), so on Free Claude says so and
 * guides step by step instead.
 * Keep the API names, the template link and the link format in step with the app.
 */
internal val CLAUDE_SETUP_PROMPT = """
    Please set up the KL Travel app (Android) for me, doing as much of it yourself as you can.

    Start by explaining it to me as a beginner. Assume I've never made an API key, used Google Cloud or done anything
    like this. Before any steps, in a short, friendly message with no jargon (or a plain explanation when a technical
    word can't be avoided), tell me:
    - What we're setting up and why: KL Travel shows my trip from a Google Sheet. Three things make it work:
      (1) a Google Maps key, which is like a password that lets the app show maps, routes, hotel photos and airport
      lounges; (2) an optional flight key for live flight times and gates; (3) the trip sheet itself.
    - What Google Cloud is: Google's website where you turn on Maps for your own use and get that key.
    - What I'll need ready: my personal Google account (Gmail), a credit or debit card (I'll explain why before
      asking), my phone with KL Travel on it, and about 15 to 20 minutes. A computer is easiest, but a phone works.
    - That it stays free for a trip app, and that you'll tell me each time something needs me.
    Then, during every step, say in one plain line why we're doing it, before saying how.

    Screenshots: whenever you can't see my screen, or aren't sure what I'm looking at, what a button is called, or
    why something didn't work, ask me for a screenshot instead of guessing. Tell me how the first time: on most
    Android phones, press Power and Volume down together (on a computer, Windows key + Shift + S, or Cmd + Shift + 4
    on a Mac). Then tap the + or paperclip in this chat to attach it. Also ask for one whenever I say something
    looks different from what you described, or I'm stuck. Read the screenshot, then tell me exactly what to tap or
    choose. If a screenshot shows a key, card number or password, don't repeat it back to me.

    Get Claude's helpers set up first. Before the Google steps, ask me two quick questions with tappable choices:
      "Are you on a computer or a phone?" (Computer / Phone) and "Which Claude plan do you have?"
      (Free / Pro, Max, Team or Enterprise / Not sure, then tell me where to check: Settings > Billing).
    - On a computer: if I don't have the Claude desktop app, walk me through it first (it's free on every plan):
      open https://claude.ai/download, download it for Windows or Mac, install it, open it and sign in with the
      same account. Then I paste this setup into a new chat there.
    - On a computer with a paid plan (Pro, Max, Team or Enterprise): if Claude in Chrome isn't installed, walk me
      through that too, one step at a time: it needs Google Chrome; open the Chrome Web Store page for "Claude"
      (https://chromewebstore.google.com/detail/claude/fcoeoabgfenejglbffodgkkbkcdhcgfn), click "Add to Chrome", sign
      in with my Claude account, pin it (puzzle piece icon > the pin next to Claude), and allow what it asks for (it
      needs those to click, type and read pages for me). Then use it to do the Google steps in my browser yourself.
    - On the Free plan: tell me plainly that Claude in Chrome needs a paid plan, so you can't click through the
      pages for me. That's fine: you'll guide me one step at a time instead, with screenshots when needed, and it
      works just as well, only a bit slower. Upgrading is optional; don't push it.
    - On a phone: tell me a computer is easiest (bigger screen; Google Cloud pages are cramped on a phone), and
      offer: "Continue on this phone" / "I'll switch to a computer". For the computer, tell me to tap
      "Copy the prompt to use on a computer" in KL Travel and send it to myself. Either way, carry on.

    How to work:
    - If you can use a web browser or my computer (for example Claude in Chrome or computer use), do every step
      yourself in my browser. Only stop and ask me for what you're not allowed to or can't do: signing in to my
      Google account, accepting terms, typing payment or card details, solving a CAPTCHA, or creating a new account.
      When you stop, tell me in one line exactly what to do, with a "Done" button to tap (see "Asking me" below),
      then carry on as soon as I tap it.
    - If you can't use a browser, guide me one short step at a time, in plain words (I may never have done this
      before), and after each step give me buttons to tap ("Done" / "It didn't work") instead of waiting for me to type.

    Asking me: never bury a question in a paragraph. Every question gets choices I can tap, using your
    multiple-choice / tappable-options tool (one question per screen if that's how it works). Only if you have no
    such tool, put each question on its own line in bold with numbered short answers I can reply with ("1", "2").
    Ask these at the start, before any other work, so you don't have to stop again later:
      1. "Live flight updates (free)?" Choices: Yes / No.
      2. "Default currency?" Choices: USD, EUR, GBP, CAD, MXN, JPY, Other (then ask me to type it).
      3. "Lounge memberships or cards?" Let me pick several, plus "None". Choices (show the name, put the code in
         the link): $LOUNGE_CHOICES.
      4. "Your trip sheet?" Choices: "Make one for me" / "I already have one" (then ask me to paste its link).
      5. "Trip name?" The one thing I type (for example "Vegas 2027").

    The steps:
    1. Google Maps key (needed for maps, routes, lodging photos and lounges). At https://console.cloud.google.com :
       assume I've never used Google Cloud. The first visit asks for my country and the Terms of Service (I agree to
       them). Use my personal Google account; it has no organization and needs none, so the project goes under
       "No organization" (a work or school account can be blocked from making projects). Create a project named
       "KL Travel" and make sure it's selected at the top; for billing, if there's no billing account yet, it's
       Billing > Link a billing account > Create billing account (country, account type Individual); turn on billing (I type the card details).
       Before you ask me for the card, explain in a few short lines why Google needs one even though this stays free:
       Maps/Routes/Places only run on a project with a billing account, even inside the free amount; the card proves
       a real person owns the key and says who pays if use ever goes over the free amount; the free monthly allowance
       (about 10,000 map loads, 10,000 routes, 5,000 place searches) is far more than a trip app uses; the daily caps
       below stop each feature before it could cost anything; a small temporary hold may show while Google checks the
       card; and a free trial never charges by itself when it ends (it asks to "Activate full account").
       Then enable "Routes API", "Maps JavaScript API" and "Places API (New)". (The first time, Google shows "Welcome"
       questions; answer: industry Student or hobbyist; services Get directions & trip planning + Add place details on
       a map; approach Full code; platforms Android and Web; framework Compose; Submit. If a bar says "Use the app",
       tap "Not now".) Create an API
       key; restrict it to those three APIs (API restrictions only, no application restriction). Then, to keep it
       free, set per-day request limits on each API's Quotas page: Places API (New) Text Search 100 a day, Routes API
       Compute Routes 150 a day, Maps JavaScript API map loads 200 a day (all under Google's free monthly amounts),
       and add a $1 budget alert under Billing > Budgets & alerts.
    2. Flight updates, only if I want them: AeroDataBox through RapidAPI (free Basic plan). I create the RapidAPI
       account if I don't have one; you subscribe to the free Basic plan of the AeroDataBox API and copy my
       X-RapidAPI-Key. (If RapidAPI won't work, use aviationstack's free plan and its access key instead.)
    3. The trip sheet: if I don't have one, open $TEMPLATE_COPY_URL to copy the KL Travel template into my Google
       Drive, name it after my trip, then Share > General access > "Anyone with the link" > Viewer, and copy its link.
    4. Finish by giving me ONE setup link, built exactly like this, with every value URL-encoded and anything we
       skipped left out:
       kltravel://setup?maps=<Maps key>&flight=<aerodatabox or aviationstack>&flightKey=<flight key>&currency=<USD>&lounges=<CODE,CODE>&trip=<trip name>&sheet=<sheet link>
       The lounge codes are the capitalised names in the list above (for example PRIORITY_PASS,AMEX).
       Show it as a link I can tap, and again in a code block I can copy. Then tell me: on my phone, tap the link
       (it opens KL Travel and fills everything in after I tap "Use it"), or copy it and in KL Travel tap
       "Paste setup from Claude". The last two things only I can do on the phone: allow notifications and location
       when KL Travel asks.

    Check before you hand anything over: a Maps key starts with "AIza" and is 39 characters; the sheet link is a
    docs.google.com/spreadsheets link. My keys go only into that setup link, nowhere else.

    (Not part of setup: if I ever ask what changed in a newer version, point me to KL Travel's Travel settings >
    About > "What's new" instead of guessing.)
""".trimIndent()

/** What "Set up with Claude" does, shown under the button (Welcome step and Settings > About). */
internal const val CLAUDE_SETUP_BLURB = "Claude (Anthropic's free AI assistant) does the setup for you: it makes your Google Maps key, " +
    "a flight key and your trip sheet, and only stops for what only you can do (signing in, accepting terms, your card for Google billing: " +
    "Google needs one even for its free amount, and Claude explains why and sets caps so it stays free). " +
    "When it's done it gives you one setup link: tap it, or copy Claude's reply and tap Paste setup from Claude. " +
    "Works best on a computer where Claude can use your browser (Claude in Chrome); copy the prompt there."

/** Built from the app's own lounge list so Claude is only ever told codes KL Travel understands. */
private val LOUNGE_CHOICES get() = com.kl.travel.data.SetupLink.LOUNGE_CODES.joinToString { "${it.name} (${it.label})" }

/** Big "go get the key" button plus numbered steps for the chosen flight-data provider. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun FlightKeyHelp(provider: String) {
    val ctx = LocalContext.current
    val name = if (provider == "aviationstack") "aviationstack" else "AeroDataBox"
    Button(onClick = {
        runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(flightKeyUrl(provider)))) }
    }, modifier = Modifier.fillMaxWidth()) { Text("Get my free $name key") }
    val steps = if (provider == "aviationstack") AVIATIONSTACK_STEPS else AERODATABOX_STEPS
    steps.forEachIndexed { i, s -> KeyStepCard(i + 1, s) }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun KeyStepCard(n: Int, step: KeyStep) {
    val ctx = LocalContext.current
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("$n. ${step.title}", fontWeight = FontWeight.Bold)
            Text(step.body, style = MaterialTheme.typography.bodySmall)
            if (step.links.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                step.links.forEach { (label, url) ->
                    FilledTonalButton(onClick = { ctx.openInBrowser(url) }) { Text(label) }
                }
            }
        }
    }
}

/**
 * Compact stand-in for [KeyInputField] once a key is already saved: a checkmark, a short confirmation, and
 * a "Re-add key" click target that brings the raw input field back. Keeps a set-up key section out of the
 * way instead of always showing the editable field.
 */
@Composable
internal fun SavedKeyRow(label: String, onReAdd: () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(Icons.Filled.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
        Text(label, Modifier.weight(1f))
        TextButton(onClick = onReAdd) { Text("Re-add key") }
    }
}

/**
 * A password-style field for pasting in an API key, made as low-friction as possible:
 * - an eye toggle to check what you actually typed/pasted before saving
 * - a one-tap Paste button, so there's no long-press-select-paste on a masked field
 * - when the field is still empty and the app comes back to the foreground (e.g. after
 *   copying a key in the browser) with something on the clipboard that looks like a key,
 *   it offers to fill it in — one tap instead of switching apps and pasting by hand.
 */
@Composable
internal fun KeyInputField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    supportingText: (@Composable () -> Unit)? = null,
    looksLikeAKey: (String) -> Boolean = { it.trim().length >= 8 },
    /** Automated saving: called once, the moment the field first holds something that looks like a real
     *  key (typed, pasted, or taken from the clipboard suggestion) — so there's no separate "Save" tap. */
    onValidKey: ((String) -> Unit)? = null,
) {
    val ctx = LocalContext.current
    var visible by rememberSaveable { mutableStateOf(false) }
    var suggestion by remember { mutableStateOf<String?>(null) }
    var lastSeenClip by rememberSaveable { mutableStateOf<String?>(null) }
    // Seeded with whatever the field started with, so an already-saved key doesn't re-trigger a save
    // (and whatever depends on it, e.g. a photo refresh) just from this screen being opened again.
    var lastAutoSaved by rememberSaveable { mutableStateOf(value.trim()) }

    LaunchedEffect(value) {
        val v = value.trim()
        if (onValidKey != null && v.isNotEmpty() && v != lastAutoSaved && looksLikeAKey(v)) {
            onValidKey(v)
            lastAutoSaved = v
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, value) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && value.isBlank()) {
                val clip = ctx.pasteText()?.trim()
                suggestion = if (!clip.isNullOrBlank() && clip != lastSeenClip && looksLikeAKey(clip)) clip else null
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    suggestion?.let { s ->
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
            Row(Modifier.padding(12.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Found a key on your clipboard. Use it?", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { onChange(s); lastSeenClip = s; suggestion = null }) { Text("Use it") }
                TextButton(onClick = { lastSeenClip = s; suggestion = null }) { Text("No") }
            }
        }
    }

    OutlinedTextField(
        value, onChange, label = { Text(label) }, singleLine = true,
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        modifier = modifier.fillMaxWidth(), supportingText = supportingText,
        trailingIcon = {
            Row {
                IconButton(onClick = { visible = !visible }) {
                    Icon(if (visible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, if (visible) "Hide key" else "Show key")
                }
                IconButton(onClick = { ctx.pasteText()?.trim()?.let { if (it.isNotEmpty()) onChange(it) } }) {
                    Icon(Icons.Filled.ContentPaste, "Paste")
                }
            }
        },
    )
}

/** Free vs. Pro: a one-time $5 purchase that removes ads (the trip-entry/Planner screens included -- they are
 * part of this app now). The product itself ("kl_travel_pro") has to be created by hand in Play Console
 * before a real purchase will work -- see ProProduct/ProManager in data/Billing.kt. */
@Composable
private fun ProSection(vm: TravelViewModel) {
    val ctx = LocalContext.current
    val isPro by vm.isPro.collectAsState()
    var busy by remember { mutableStateOf(false) }
    var codeInput by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }

    Section("KL Travel Pro") {
        if (isPro) {
            Text("✓ Pro active -- no ads.", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        } else {
            Text("Free version shows ads. A one-time \$5 purchase removes them for good.",
                style = MaterialTheme.typography.bodySmall)
            val adStatus by AdStatus.text.collectAsState()
            if (DevMode.on) Text("Ad status: ${AdStatus.label(adStatus)}", style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(enabled = !busy, onClick = {
                    val activity = ctx.findActivity()
                    if (activity == null) { message = "Can't open the purchase screen from here." }
                    else { busy = true; vm.proManager.launchPurchase(activity) { err -> busy = false; message = err } }
                }) { Text("Go Pro -- \$5") }
                OutlinedButton(onClick = { vm.proManager.restore(); message = "Checked for an existing purchase." }) { Text("Restore purchase") }
            }
            Text("Got a code? Enter a free giveaway code here:", style = MaterialTheme.typography.bodySmall)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(codeInput, { codeInput = it }, label = { Text("Giveaway code") }, modifier = Modifier.weight(1f), singleLine = true, enabled = !busy)
                Button(enabled = !busy, onClick = {
                    busy = true; message = "Checking..."
                    vm.redeemProCode(codeInput) { outcome ->
                        busy = false
                        message = when (outcome) {
                            is RedeemOutcome.Unlocked -> "Pro unlocked!"
                            is RedeemOutcome.Rejected -> outcome.message
                        }
                    }
                }) { Text("Unlock") }
            }
        }
        message?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary) }
    }
}

/** 5.7.0 (King Louie: "Make the pro its own section in more"): More > KL Travel Pro -- buying, restoring and
 *  giveaway codes on their own screen instead of inside Travel settings. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ProScreen(vm: TravelViewModel, pad: PaddingValues) {
    Column(Modifier.padding(pad).testTag("pro_screen")) {
        TopAppBar(title = { Text("KL Travel Pro") })
        Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            ProSection(vm)
            Section("What Pro gives you") {
                Text("• No ads anywhere in the app, including Plan & import.", style = MaterialTheme.typography.bodySmall)
                Text("• One payment of \$5. No subscription.", style = MaterialTheme.typography.bodySmall)
                Text("• Everything else in KL Travel works the same, free or Pro.", style = MaterialTheme.typography.bodySmall)
            }
            Section("New phone or reinstalled?") {
                Text("Bought Pro on Google Play? It stays with your Play account. Sign in to the same Play account and Pro " +
                    "comes back by itself, or tap Restore purchase.", style = MaterialTheme.typography.bodySmall)
                Text("Used a giveaway code? Each code works once, so it can't be used again after a reinstall. Ask King Louie for a new one.",
                    style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun AddingEntriesNote() {
    Section("Adding trip entries") {
        Text("Writing rows into your trip's sheet and importing bookings from email are built in now (this used to be the separate KL Planner app). " +
            "Open More > Plan & import (Add to trip, Email import, Create & fix trips) or More > Settings > Planner settings.",
            style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            content()
        }
    }
}

@Composable
private fun NumberField(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(value, onChange, label = { Text(label) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
}

/** More > Settings > Card details: which details each event card lists, and in what order. */
@Composable
private fun CardDetailsSection(p: com.kl.travel.data.Prefs) {
    var slots by remember { mutableStateOf(com.kl.travel.data.CardLayout.decode(p.cardFields)) }
    var showCost by remember { mutableStateOf(p.cardShowCost) }
    fun save(v: List<com.kl.travel.data.CardSlot>) { slots = v; p.cardFields = com.kl.travel.data.CardLayout.encode(v) }
    Section("Card details") {
        Text("Choose which details show under each event on Timeline, Transportation and Activities, and the order they appear in. Everything is always shown when you open an event.",
            style = MaterialTheme.typography.bodySmall)
        slots.forEachIndexed { i, s ->
            Row(Modifier.fillMaxWidth().testTag("card_row_${s.field.name}"), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = s.enabled, onCheckedChange = { save(com.kl.travel.data.CardLayout.toggle(slots, i)) },
                    modifier = Modifier.testTag("card_on_${s.field.name}"))
                Text(s.field.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                IconButton(onClick = { save(com.kl.travel.data.CardLayout.move(slots, i, -1)) }, enabled = i > 0,
                    modifier = Modifier.testTag("card_up_${s.field.name}")) { Icon(Icons.Filled.KeyboardArrowUp, "Move ${s.field.label} up") }
                IconButton(onClick = { save(com.kl.travel.data.CardLayout.move(slots, i, +1)) }, enabled = i < slots.lastIndex,
                    modifier = Modifier.testTag("card_down_${s.field.name}")) { Icon(Icons.Filled.KeyboardArrowDown, "Move ${s.field.label} down") }
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = showCost, onCheckedChange = { showCost = it; p.cardShowCost = it }, modifier = Modifier.testTag("card_cost"))
            Text("Show the planned cost on the right", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        }
        OutlinedButton(onClick = { save(com.kl.travel.data.CardLayout.DEFAULT); showCost = true; p.cardShowCost = true },
            modifier = Modifier.testTag("card_reset")) { Text("Reset to default") }
    }
}

/** Settings > About: only shown after a crash. Share opens Android's share sheet (the person picks where it goes). */
@Composable
private fun CrashReportRow() {
    val ctx = LocalContext.current
    var report by remember { mutableStateOf(com.kl.travel.data.CrashLog.read(ctx)) }
    val r = report ?: return
    Text("The app crashed last time. Sharing the report helps fix it.", style = MaterialTheme.typography.bodySmall,
        modifier = Modifier.testTag("crash_notice"))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = {
            val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(android.content.Intent.EXTRA_SUBJECT, "KL Travel crash report")
                putExtra(android.content.Intent.EXTRA_TEXT, r)
            }
            ctx.startActivity(android.content.Intent.createChooser(send, "Share crash report"))
        }) { Text("Share crash report") }
        OutlinedButton(onClick = { com.kl.travel.data.CrashLog.clear(ctx); report = null }, modifier = Modifier.testTag("crash_delete")) { Text("Delete") }
    }
}

internal const val SHARED_CHECK_TAG = "sharedCheck"

/** 4.1.0: Travel settings > Shared trips -- how often trips someone shared with you are checked for changes. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun SharedCheckSection(vm: TravelViewModel) {
    var every by remember { mutableIntStateOf(vm.prefs.sharedCheckMin) }
    Section("Shared trips") {
        Text("How often to check trips someone shared with you for their changes.", style = MaterialTheme.typography.bodySmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.testTag(SHARED_CHECK_TAG)) {
            com.kl.travel.data.SharedCheck.OPTIONS.forEach { m ->
                FilterChip(every == m, { every = m; vm.setSharedCheck(m) }, { Text(com.kl.travel.data.SharedCheck.label(m)) },
                    modifier = Modifier.testTag("sharedCheck_$m"))
            }
        }
        Text(com.kl.travel.data.SharedCheck.explain(every), style = MaterialTheme.typography.bodySmall)
        Text("Checking more often uses a little more data and battery. Pull down on the Timeline to check right now.",
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
