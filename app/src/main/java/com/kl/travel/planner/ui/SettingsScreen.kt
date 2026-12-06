package com.kl.travel.planner.ui

import androidx.compose.foundation.clickable

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.kl.travel.BuildConfig
import com.kl.travel.planner.net.EmailAccount
import com.kl.travel.planner.net.Providers
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.UUID

// Bright, fixed colors for the "needs your attention" cards below -- deliberately NOT theme colors, so
// they stay equally noticeable (and readable) whether the phone is in light or dark mode.
private val AlertAmber = Color(0xFFFFC107)
private val AlertAmberText = Color(0xFF3E2E00)
private val AlertRed = Color(0xFFFF5252)
private val AlertRedText = Color(0xFFFFFFFF)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(vm: AppViewModel) {
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Planner settings", style = MaterialTheme.typography.titleLarge)

        SectionCard("Google account (reads/writes your sheets)", step = 1) {
            Text("KL Planner talks to your trip sheets directly through Google's Sheets and Drive APIs -- connect your account below, no separate script to set up.", style = MaterialTheme.typography.bodyMedium)
            Button(onClick = { vm.connectGoogleAccount() }, enabled = vm.busy == null) {
                Text(if (vm.googleAccountEmail.isBlank()) "Connect Google Account" else "Reconnect Google Account")
            }
            if (vm.googleAccountEmail.isNotBlank()) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Connected as ${vm.googleAccountEmail}", style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = { vm.disconnectGoogleAccount() }) { Text("Disconnect") }
                }
            }
            // Stays visible regardless of what Test connection last did -- King Louie's explicit ask, so a
            // success doesn't just disappear with the snackbar. Persisted, so it survives reopening the app.
            vm.googleLastConnectedAt?.let { LastConnected(it) }

            // Always-available way to re-check the connection, whether or not the account was just connected.
            Button(onClick = { vm.testScript() }, enabled = vm.busy == null) { Text("Test connection") }

            // v1.7.62: King Louie -- "Let's add a fix sheet button. I want you to take whatever the sheet
            // is and fix it to fit the template. Also if there are blank areas fill in anything you can.
            // Let me know what was not fixed in a report." Shown here too (not just on the Trips tab --
            // he asked for both) since this section is already "the sheet bridge" home base.
            Text(
                "Straightens the active trip's sheet to match the template and fills in whatever it can (addresses, phone numbers, lodging type, flight details) using your lookup keys above.",
                style = MaterialTheme.typography.bodySmall
            )
            OutlinedButton(onClick = { vm.fixSheet() }, enabled = vm.busy == null && vm.activeTrip != null) { Text("Fix sheet") }

            // 3.6.0, for testing: start a trip over from an empty sheet after each update.
            // 5.2.1: debug builds only -- never in the Play or "small" release builds.
            if (com.kl.travel.BuildConfig.DEBUG) {
            var confirmClear by remember { mutableStateOf(false) }
            Text(
                "For testing: empties the active trip's Events and Lodging (the headers stay) and lets Email import offer every email again, so you can start fresh.",
                style = MaterialTheme.typography.bodySmall
            )
            OutlinedButton(
                onClick = { confirmClear = true },
                enabled = vm.busy == null && vm.activeTrip != null,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
            ) { Text("Clear sheet") }
            if (confirmClear) {
                val name = vm.activeTrip?.name.orEmpty()
                AlertDialog(
                    onDismissRequest = { confirmClear = false },
                    title = { Text("Clear $name?") },
                    text = { Text("Every event and lodging row in this trip's Google Sheet is deleted. The headers stay. This can't be undone in the app (Google Sheets' version history can bring them back).") },
                    confirmButton = { TextButton(onClick = { confirmClear = false; vm.clearSheet() }) { Text("Clear sheet", color = MaterialTheme.colorScheme.error) } },
                    dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } }
                )
            }
            }
        }

        SectionCard("Email accounts", step = 2) {
            Text("Outlook connects with one tap, no password to create. Gmail and other providers use IMAP with an app password (Gmail's one-tap sign-in is for test users only). The app only reads; it never sends, deletes or marks mail read.", style = MaterialTheme.typography.bodyMedium)
            vm.accounts.forEach { a ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f)) {
                        Text(a.label.ifBlank { a.user }, style = MaterialTheme.typography.titleSmall)
                        Text(if (a.oauth) "${a.user} (connected via sign-in)" else "${a.user} on ${a.host}", style = MaterialTheme.typography.bodySmall)
                    }
                    TextButton(onClick = { vm.testAccount(a) }) { Text("Test") }
                    TextButton(onClick = { vm.removeAccount(a.id) }) { Text("Remove") }
                }
            }
            Text("Search depth", style = MaterialTheme.typography.titleSmall)
            Text("How far back, and how many travel-looking emails \"Scan email\" keeps. Wider means slower. \"Search entire account\" in Email import ignores these.", style = MaterialTheme.typography.bodySmall)
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                com.kl.travel.planner.net.SearchDepth.DAY_CHOICES.forEach { d ->
                    androidx.compose.material3.FilterChip(selected = vm.searchDays == d, onClick = { vm.saveSearchDays(d) },
                        label = { Text(com.kl.travel.planner.net.SearchDepth.daysLabel(d)) }, modifier = Modifier.testTag("days_$d"))
                }
            }
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                com.kl.travel.planner.net.SearchDepth.MAX_CHOICES.forEach { n ->
                    androidx.compose.material3.FilterChip(selected = vm.searchMax == n, onClick = { vm.saveSearchMax(n) },
                        label = { Text("$n emails") }, modifier = Modifier.testTag("max_$n"))
                }
            }
            AddAccountForm(vm, ctx, clipboard)
        }

        SectionCard("Lookups", step = 3) {
            Text("Optional. These fill in addresses, phone numbers and flight details for you.", style = MaterialTheme.typography.bodyMedium)

            // King Louie, 2026-09-24: "after keys are inputted and verified to work... just have something
            // like change keys displayed" -- once a key has actually been used successfully (see
            // AppViewModel.placesKeyVerified/flightKeyVerified), the long setup block below collapses to one
            // line + a "Change key" button, instead of showing the same field/instructions/buttons forever
            // even after they've clearly already worked. "Change key" re-expands it for editing; editing the
            // key itself (see save*Key()) un-verifies it, so a genuinely new key gets the full block back
            // until IT'S proven to work too.
            var placesExpanded by remember { mutableStateOf(false) }
            // 5.5.1: no Planner key typed but KL Travel has its Google Maps key -> that key is used; say so instead of
            // showing an empty box that looks like it still needs filling in.
            val usingTravelKey = vm.placesKey.isBlank() && vm.travelMapsKey().isNotBlank()
            if (usingTravelKey && !placesExpanded) {
                Row(Modifier.fillMaxWidth().testTag("places_uses_travel_key"), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("✓ Place lookups use your KL Travel Google Maps key", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    TextButton(onClick = { placesExpanded = true }) { Text("Use a different key") }
                }
            } else if (vm.placesKeyVerified && !placesExpanded) {
                KeyVerifiedRow("Places key") { placesExpanded = true }
            }
            if ((!vm.placesKeyVerified && !usingTravelKey) || placesExpanded) {
                Field("Google Places API key", vm.placesKey, { vm.savePlacesKey(it) },
                    supporting = if (vm.travelMapsKey().isNotBlank()) "Optional: leave empty to use your KL Travel Google Maps key." else
                        "For hotel/restaurant/activity addresses. Easiest: add your Google Maps key in Travel settings and it's used here too.")
                // Real automation, not just a deep link + steps: reuses your connected Google account to
                // create/restrict this key itself. The one thing Google flatly won't let any app do for you
                // is add a payment method -- if there's no billing account yet, this stops and shows the
                // billing card below instead of failing confusingly partway through.
                Button(onClick = { vm.autoCreatePlacesKey() }, enabled = vm.busy == null) { Text("Auto-create Places key") }
                if (vm.placesNeedsBilling) {
                    AlertCard(background = AlertAmber, content = AlertAmberText) {
                        Text(
                            "Almost there -- your Google account doesn't have a Cloud Billing account yet. This is the one " +
                                "step no app is allowed to do for you (Google blocks adding a payment method through any " +
                                "API), so it needs a couple of taps in Google's own site.",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            "What \"billing\" actually means here: telling Google which card covers this one project, so it's " +
                                "allowed to turn the Places API on. Google requires a card even for its free amount: it proves a real person " +
                                "owns the key and says who pays if use ever goes over the free amount. It does NOT charge you anything by itself. Google gives " +
                                "about 5,000 free place searches a month, and this app only searches when you tap \"Find " +
                                "place\" -- normal trip planning is nowhere close to that. Past the free amount it's " +
                                "currently about 3¢ per search. You can also set a spending cap in Google's console if " +
                                "you'd like extra peace of mind.",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = { openUrl(ctx, "https://console.cloud.google.com/billing/create") }) { Text("Set up billing") }
                            TextButton(onClick = { openUrl(ctx, "https://developers.google.com/maps/billing-and-pricing/pricing") }) { Text("See Google's current pricing") }
                        }
                        Button(onClick = { vm.autoCreatePlacesKey() }, enabled = vm.busy == null) { Text("Retry") }
                    }
                }
                if (vm.googleCloudApiEnableUrl != null) {
                    // Only ever shown if a real attempt actually hit this -- replaces having to guess-and-click
                    // through every Google Cloud API this flow might depend on ahead of time (King Louie asked
                    // for less upfront manual work here; Google's own error tells us exactly which ONE API, if
                    // any, still needs a tap).
                    AlertCard(background = AlertAmber, content = AlertAmberText) {
                        Text(
                            "One more Google Cloud setting needs turning on before this can finish -- a one-time thing for " +
                                "this app's own project, not something you'll see again once it's on.",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = { vm.googleCloudApiEnableUrl?.let { openUrl(ctx, it) } }) { Text("Turn it on") }
                            Button(onClick = { vm.autoCreatePlacesKey() }, enabled = vm.busy == null) { Text("Retry") }
                        }
                    }
                }
                TextButton(onClick = { openUrl(ctx, "https://console.cloud.google.com/apis/library/places.googleapis.com") }) { Text("Or get a Places key yourself") }
            }

            var flightExpanded by remember { mutableStateOf(false) }
            if (vm.flightKeyVerified && !flightExpanded) {
                KeyVerifiedRow("Flight lookup key") { flightExpanded = true }
            }
            if (!vm.flightKeyVerified || flightExpanded) {
                Field("Flight lookup key (RapidAPI)", vm.flightKey, { vm.saveFlightKey(it) },
                    supporting = "AeroDataBox on RapidAPI: aircraft, times, airports from a flight #.")
                // RapidAPI has no way for this app to create the account/subscription itself (no OAuth-style
                // "connect" flow the way Google's setup has, and no public API a third-party app can call to
                // read a user's key back either -- confirmed against RapidAPI's own docs, 2026-09-24) -- so
                // unlike the sheet bridge, this can't be a single tap. What WAS automatable: which page to send
                // you to. Digging the key out of a per-endpoint code sample (the old step 3) was the "pain" King
                // Louie reported and hard to select-and-copy out of a syntax-highlighted block on mobile -- the
                // key actually lives in one plain field on the Security tab of your default App instead, next to
                // its own copy icon. Can't deep-link straight to THAT tab -- it lives at a URL containing your
                // app's own id (e.g. "default-application_12331155"), which RapidAPI generates per account with
                // no documented, predictable pattern and no API to look it up -- so "Find my key" gets you as
                // close as a link can (your Apps dashboard) and step 2 spells out the one extra tap from there
                // (King Louie's screenshot, 2026-09-24: landed on the Dashboard, one level up from the key).
                Text(
                    "1. Already subscribed to AeroDataBox? Skip to step 2. If not, tap \"Subscribe (free)\" below, " +
                        "sign up or log in, then tap \"Subscribe\" on the \$0 Basic plan.\n" +
                        "2. Tap \"Find my key\" below, then on the Dashboard that opens tap your app under \"My Apps\" " +
                        "on the left (it's usually named something like \"default-application_...\").\n" +
                        "3. On that app's page, open its \"Security\" tab -- the key sits in one field labeled " +
                        "\"X-RapidAPI-Key\", with its own copy icon next to it.\n" +
                        "4. Tap that copy icon (not select-and-copy -- more reliable on mobile), then come back " +
                        "here and paste it above.",
                    style = MaterialTheme.typography.bodySmall
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { openUrl(ctx, "https://rapidapi.com/aedbx-aedbx/api/aerodatabox/pricing") }) { Text("Subscribe (free)") }
                    TextButton(onClick = { openUrl(ctx, "https://rapidapi.com/developer/dashboard") }) { Text("Find my key") }
                }
            }
        }

        SectionCard("AI fallback for unusual emails", step = 4) {
            Text("Optional. When no built-in rule recognizes an email, Claude reads it and proposes rows. Emails are sent to Anthropic only in that case.", style = MaterialTheme.typography.bodyMedium)
            var claudeExpanded by remember { mutableStateOf(false) }
            if (vm.claudeKeyVerified && !claudeExpanded) {
                KeyVerifiedRow("Anthropic API key") { claudeExpanded = true }
            }
            if (!vm.claudeKeyVerified || claudeExpanded) {
                Field("Anthropic API key", vm.claudeKey, { vm.saveClaudeKey(it) })
                Field("Model", vm.claudeModel, { vm.saveClaudeModel(it) }, supporting = "Leave as is unless a model is retired")
                TextButton(onClick = { openUrl(ctx, "https://console.anthropic.com/settings/keys") }) { Text("Get an API key") }
            }
        }

        // 5.2.1: hidden in release builds; tap the version line below 7 times to show it (for support).
        if (com.kl.travel.ui.DevMode.on) SectionCard("Diagnostics", step = 5) {
            Text(
                "A log of what Email import and the sheet connection did, kept only on this phone. If something goes wrong, you can share it with support.",
                style = MaterialTheme.typography.bodyMedium
            )
            // Shown on screen now, not just copyable blind -- King Louie reported the copy "isn't working
            // right", and the log buffer itself was confirmed fine by inspection (only "Clear log" ever
            // clears it); the real gap was that there was no way to SEE what was actually in it before
            // pasting elsewhere, so a short-but-accurate log naturally read as a broken copy. This preview
            // is the same text "Copy debug log" puts on the clipboard, and it's itself selectable as a
            // fallback if the copy button ever doesn't take.
            val logText = vm.debugLogText()
            SelectionContainer {
                Text(
                    logText.ifBlank { "(empty -- nothing logged yet)" },
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 220.dp)
                        .verticalScroll(rememberScrollState())
                        .border(1.dp, MaterialTheme.colorScheme.outline)
                        .padding(8.dp)
                )
            }
            // FlowRow, not Row: on a narrow phone these three labels together don't fit one line, and a plain
            // Row (no weights) still hands the last child whatever sliver of width is left over rather than
            // overflowing -- that squeezed "Clear log" down to a single vertical column of letters. FlowRow
            // just wraps the overflow button onto its own line at full, readable size instead.
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { clipboard.setText(AnnotatedString(vm.debugLogText())) }) { Text("Copy debug log") }
                OutlinedButton(onClick = { shareText(ctx, vm.debugLogText()) }) { Text("Share log") }
                OutlinedButton(onClick = { vm.clearDebugLog() }) { Text("Clear log") }
            }
        }

        Text("KL Travel ${BuildConfig.VERSION_NAME} • writes rows for sheet template v${BuildConfig.TEMPLATE_VERSION}", style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.testTag("planner_version").clickable(interactionSource = null, indication = null) { com.kl.travel.ui.DevMode.tap()?.let { vm.snack = it } })
    }
}

/** The compact replacement for a key's full setup block once it's actually been used successfully -- see
 *  the placesKeyVerified doc comment in AppViewModel. "Change key" re-expands the full block (field +
 *  instructions) so a new key can be pasted in; editing it there un-verifies it automatically. */
@Composable
private fun KeyVerifiedRow(label: String, onChangeKey: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text("✓ $label verified working", style = MaterialTheme.typography.bodyMedium)
        TextButton(onClick = onChangeKey) { Text("Change key") }
    }
}

private val LastConnectedFormat = SimpleDateFormat("MMM d 'at' h:mm a", Locale.US)

/** A small, always-visible line saying the last time the sheet bridge actually connected -- separate from
 *  every other card above, which come and go depending on what's currently wrong. Persisted (AppViewModel
 *  reads it from Store at startup), so it survives closing and reopening the app, not just this screen. */
@Composable
private fun LastConnected(atMillis: Long) {
    Text(
        "✓ Last connected ${LastConnectedFormat.format(java.util.Date(atMillis))}",
        style = MaterialTheme.typography.labelSmall
    )
}


@Composable
private fun AddAccountForm(vm: AppViewModel, ctx: android.content.Context, clipboard: androidx.compose.ui.platform.ClipboardManager) {
    var providerKey by rememberSaveable { mutableStateOf("gmailapp") }
    var user by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var host by rememberSaveable { mutableStateOf("") }
    var folder by rememberSaveable { mutableStateOf("") }
    val preset = Providers.byKey(providerKey)
    Text("Add an account", style = MaterialTheme.typography.titleSmall)
    DropdownField("Provider", preset.label, Providers.VISIBLE.map { it.label }) { label ->
        providerKey = Providers.VISIBLE.first { it.label == label }.key
    }
    Text(preset.help, style = MaterialTheme.typography.bodySmall)
    when (providerKey) {
        // Both Gmail and Outlook are a single tap: "Connect Outlook" points at the one shared Microsoft
        // app registration baked into MicrosoftAuth.CLIENT_ID (King Louie set that up once, the same role
        // Google Cloud's own registered OAuth client already plays for "Connect Gmail" -- see that
        // constant's doc comment). No end user, including King Louie from here on, registers an app or
        // enters a Client ID anymore.
        // v1.7.59: removed the "Outlook sign-in blocked? Fix account type here" link and "Copy Client ID"
        // button that lived here since v1.7.48. Those existed because MicrosoftAuth.CLIENT_ID used to point
        // at a broken app registration (Microsoft's own "ADIbizaUX" portal app, not one King Louie had ever
        // registered) that genuinely could not be fixed from inside this app -- see MicrosoftAuth.CLIENT_ID's
        // doc comment for the full saga. v1.7.55 replaced it with a real, working registration, and
        // v1.7.55-58 fixed the follow-on API-permissions and /me-endpoint issues King Louie hit testing it;
        // "Connect Outlook" now completes end-to-end with his real hotmail.com account, confirmed live. The
        // workaround link had no purpose left once the thing it worked around was actually fixed.
        "outlook" -> Button(onClick = { vm.connectOutlookAccount() }, enabled = vm.busy == null) { Text("Connect Outlook") }
        else -> {
            // v1.7.53: Yahoo moved app-password creation under a section called "External connections" on
            // its account security page (confirmed against Yahoo's own current help article, SLN15241) --
            // the app can't create the app password itself (that's Yahoo's own 2FA-gated flow, same category
            // of thing as Google/Apple's account security pages), so this one-tap link is the automation:
            // it skips straight to the right page instead of making King Louie -- or any end user -- type
            // login.yahoo.com from the help text and hunt for the right section themselves. Uses the stable
            // https://login.yahoo.com/account/security URL, not the session-specific "?.scrumb=..." link a
            // signed-in browser shows (that token is tied to one login session and would be dead on arrival
            // for anyone else, or even King Louie's own next session).
            // v1.7.54: King Louie asked for this to be as easy to spot as "Connect Outlook" -- switched from
            // a low-emphasis TextButton to a filled Button, same as Outlook/Gmail's connect buttons, so it
            // reads as the one thing to tap here instead of blending into the field labels below it.
            if (providerKey == "gmailapp") {
                Button(onClick = { openUrl(ctx, "https://myaccount.google.com/apppasswords") }) { Text("Open Google app passwords") }
            }
            if (providerKey == "yahoo") {
                Button(onClick = { openUrl(ctx, "https://login.yahoo.com/account/security") }) {
                    Text("Open Yahoo account security (External connections)")
                }
            }
            Field("Email address", user, { user = it }, keyboard = KeyboardType.Email)
            Field("App password", password, { password = it }, keyboard = KeyboardType.Password)
            if (providerKey == "custom") Field("IMAP server", host, { host = it }, supporting = "Example: imap.example.com")
            Field("Folder", folder, { folder = it }, supporting = "Blank means INBOX. Gmail archive: [Gmail]/All Mail")
            Button(
                enabled = vm.busy == null && user.isNotBlank() && password.isNotBlank(),
                onClick = {
                    vm.addAccount(
                        EmailAccount(
                            id = UUID.randomUUID().toString(),
                            label = preset.label,
                            provider = preset.key,
                            host = if (providerKey == "custom") host.trim() else preset.host,
                            port = preset.port,
                            user = user.trim(),
                            password = password.replace(" ", ""),
                            folder = folder.trim().ifEmpty { preset.folder }
                        )
                    )
                    password = ""
                }
            ) { Text("Test and save account") }
        }
    }
}
