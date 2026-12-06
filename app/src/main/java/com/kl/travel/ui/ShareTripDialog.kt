package com.kl.travel.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kl.travel.data.TripItem
import com.kl.travel.net.LinkAccess
import kotlinx.coroutines.launch

internal const val SHARE_DIALOG_TAG = "shareTripDialog"

/** 3.9.3: what goes with a shared trip, and what never does (shown on the share screen). */
internal val SHARED_ITEMS = listOf(
    "Every event, flight and stay, with times, addresses, confirmations, costs and notes",
    "Your sheet's link, so their copy updates when you change the trip",
    "How you're getting to each place (Drive, Transit...), so their routes and leave-by times match",
    "Your name, so they know who it's from",
)
internal val NOT_SHARED_ITEMS = listOf(
    "Your Maps and flight API keys",
    "Your Google and email accounts",
    "Expenses, receipts and cost splitting",
    "Packing list and travel documents",
    "Alerts and other app settings",
    "Live flight status and \"Check out & leave\" times (their app works these out)",
)

/** 5.4.0: what the web page shows, and what it never does. */
internal val WEB_SHOWN = listOf(
    "Every event, flight and stay, by day, with times, addresses, confirmations and notes",
    "Directions, map and flight-status links",
    "Your latest changes: the page reads your sheet each time it opens and every few minutes",
)
internal val WEB_NOT_SHOWN = listOf(
    "Costs",
    "Your Maps and flight API keys, Google and email accounts",
    "Expenses, receipts, packing list and travel documents",
    "Group locations",
)

/**
 * 3.9.3: Timeline > Share > "Share with someone who has KL Travel". Checks first that your sheet can be read by link,
 * because that's how their copy keeps updating; offers a one-tap fix, or the steps, and never shares a trip that
 * won't update without saying so.
 */
@Composable
fun ShareTripDialog(vm: TravelViewModel, trip: List<TripItem>) {
    if (!vm.shareDialog) return
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(vm.prefs.shareName) }
    val state = vm.shareState
    val tripName = vm.activeTrip?.name.orEmpty().ifBlank { "this trip" }
    var sending by remember { mutableStateOf(false) }
    val web = vm.shareWeb
    fun send() {
        vm.prefs.shareName = name
        if (web) {
            // 5.4.0: a browser link for people without the app.
            val url = vm.webLink(name)
            if (url == null) { vm.syncMessage = "This trip has no Google Sheet, so it has no web link."; vm.shareDialog = false; return }
            val i = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain")
                .putExtra(android.content.Intent.EXTRA_SUBJECT, tripName)
                .putExtra(android.content.Intent.EXTRA_TEXT, com.kl.travel.data.WebLink.message(url, tripName, name))
            ctx.startActivity(android.content.Intent.createChooser(i, "Share web link").addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
            vm.shareDialog = false
            return
        }
        sending = true
        // 4.1.2 fix: build and send the file first, then close. Closing first cancelled this job (the scope belongs
        // to this dialog), which showed "Couldn't make the shared trip." every time.
        scope.launch {
            try {
                val json = vm.sharedTripText(name)
                val public = state == LinkAccess.State.PUBLIC
                ctx.shareTripFile(tripName, json, com.kl.travel.data.TripSummary.text(tripName, trip), name, public,
                    webLink = if (public) vm.webLink(name) else null)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                vm.syncMessage = "Couldn't make the shared trip: ${e.message ?: e.javaClass.simpleName}"
            }
            sending = false
            vm.shareDialog = false
        }
    }
    AlertDialog(
        onDismissRequest = { vm.shareDialog = false },
        modifier = Modifier.testTag(SHARE_DIALOG_TAG),
        title = { Text(if (web) "Web link for $tripName" else "Share $tripName") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(name, { name = it.take(40) }, label = { Text("Your name (so they know who it's from)") },
                    singleLine = true, modifier = Modifier.fillMaxWidth())
                when (state) {
                    null -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text("Checking that your sheet can be read by link…", style = MaterialTheme.typography.bodyMedium)
                    }
                    LinkAccess.State.PUBLIC -> Text(if (web) "✓ Your sheet can be read by link. Anyone with the web link sees your latest plan in their browser, no app needed."
                        else "✓ Your sheet can be read by link. They'll get your changes, usually within a few minutes.",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.testTag("share_ok"))
                    else -> Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer), modifier = Modifier.testTag("share_warning")) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(if (web) when (state) {
                                LinkAccess.State.NO_SHEET -> "This trip has no Google Sheet, so it can't have a web link."
                                LinkAccess.State.UNKNOWN -> "Couldn't check your sheet (no connection?). The web link only works if the sheet is shared by link."
                                else -> "Your sheet isn't shared by link, so the web page can't show it yet."
                            } else when (state) {
                                LinkAccess.State.NO_SHEET -> "This trip has no sheet link, so they'd get a copy that never updates."
                                LinkAccess.State.UNKNOWN -> "Couldn't check your sheet (no connection?). If it isn't shared by link, they'll get a copy that never updates."
                                else -> "Your sheet isn't shared by link, so they'd get a copy that never updates."
                            }, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onErrorContainer)
                            if (state != LinkAccess.State.NO_SHEET) {
                                if (vm.shareSignedIn) Button(onClick = { vm.makeViewableByLink() }, enabled = !vm.shareFixing,
                                    modifier = Modifier.testTag("make_viewable")) { Text(if (vm.shareFixing) "Changing…" else "Make it viewable by link") }
                                Text("Or in Google Sheets: open the sheet > Share > General access > Anyone with the link > Viewer > Done.",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer)
                                if (state == LinkAccess.State.UNKNOWN) TextButton(onClick = { vm.checkShare() }) { Text("Check again") }
                            }
                            vm.shareError?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
                        }
                    }
                }
                Text(if (web) "The page shows" else "They get", style = MaterialTheme.typography.titleSmall)
                (if (web) WEB_SHOWN else SHARED_ITEMS).forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
                Text(if (web) "Never on the page" else "Not shared", style = MaterialTheme.typography.titleSmall)
                Column(Modifier.testTag("not_shared")) { (if (web) WEB_NOT_SHOWN else NOT_SHARED_ITEMS).forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) } }
            }
        },
        confirmButton = {
            val ok = state == LinkAccess.State.PUBLIC
            // 5.4.0: a web link to a sheet that isn't shared by link can't show anything, so it can't be sent (only when
            // the check couldn't run, it can be sent anyway).
            val webBlocked = web && (state == LinkAccess.State.NO_SHEET || (state != null && !ok && state != LinkAccess.State.UNKNOWN))
            Button(onClick = { send() }, enabled = state != null && !sending && !webBlocked, modifier = Modifier.testTag("share_send"),
                colors = if (ok || webBlocked) ButtonDefaults.buttonColors() else ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)) {
                Text(when {
                    web && (ok || state == null || webBlocked) -> "Share web link"
                    web -> "Share anyway"
                    ok || state == null -> "Share"
                    else -> "Share anyway (won't update)"
                })
            }
        },
        dismissButton = { TextButton(onClick = { vm.shareDialog = false }) { Text("Cancel") } },
    )
}

/** 3.9.3: on a trip someone shared with you -- who it's from, when it last updated, and a warning when it can't. */
@Composable
fun SharedTripBanner(info: com.kl.travel.data.SharedStatus.Info, now: java.time.LocalDateTime, checkMin: Int = com.kl.travel.data.SharedCheck.DEFAULT_MIN, onRetry: () -> Unit) {
    val from = info.from.ifBlank { "the sender" }
    val last = info.lastUpdated.takeIf { it > 0 }?.let {
        val t = java.time.LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(it), java.time.ZoneId.systemDefault())
        val fmt = if (t.toLocalDate() == now.toLocalDate()) "'today' h:mm a" else "MMM d, h:mm a"
        t.format(java.time.format.DateTimeFormatter.ofPattern(fmt, java.util.Locale.US))
    } ?: "not yet"
    val bad = info.cantRead
    Surface(
        color = if (bad) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).testTag("shared_banner"),
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(if (bad) "Not getting updates – ask $from to share the sheet by link" else "Shared by $from · checks ${com.kl.travel.data.SharedCheck.label(checkMin).lowercase()}",
                    style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold,
                    color = if (bad) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer)
                Text("Last updated from $from: $last", style = MaterialTheme.typography.labelMedium,
                    color = if (bad) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer)
            }
            if (bad) TextButton(onClick = onRetry) { Text("Try again") }
        }
    }
}
