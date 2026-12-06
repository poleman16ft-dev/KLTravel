package com.kl.travel.planner.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.kl.travel.planner.core.Draft

@Composable
fun InboxScreen(vm: AppViewModel) {
    LazyColumn(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Column(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Email import", style = MaterialTheme.typography.titleLarge)
                Text(
                    "Scans your connected mailboxes for confirmations (last ${com.kl.travel.planner.net.SearchDepth.daysLabel(vm.searchDays)}, up to ${vm.searchMax} emails -- change that in Planner settings), then lists what it found. " +
                        "Nothing is written to your sheet until you approve it.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { vm.scanInbox() }, enabled = vm.busy == null) { Text("Scan email") }
                    OutlinedButton(onClick = { vm.forgetImported() }) { Text("Forget imported") }
                }
                OutlinedButton(onClick = { vm.scanInbox(entire = true) }, enabled = vm.busy == null, modifier = Modifier.fillMaxWidth()) {
                    Text("Search entire account")
                }
                Text(
                    "Looks through every folder and every date (not Deleted Items or Trash), keeping up to ${com.kl.travel.planner.net.SearchDepth.ENTIRE_MAX} travel-looking emails. Can take several minutes.",
                    style = MaterialTheme.typography.bodySmall
                )
                TripSearchCard(vm)
                vm.scanLog.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
                // 5.2.1: developer tool (full email text) -- hidden in release builds unless developer options are on.
                if (vm.lastEmails.isNotEmpty() && com.kl.travel.ui.DevMode.on) {
                    // 3.6.1: so a missed booking can be traced to its email and a reader added for that sender.
                    val ctx = LocalContext.current
                    OutlinedButton(onClick = { shareEmails(ctx, vm) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Share these ${vm.lastEmails.size} emails")
                    }
                    Text(
                        "Missed a booking or got it wrong? This puts the text of the emails just read into one file and opens " +
                            "Android's share menu, so you can send it to whoever is fixing the app. Nothing is sent until you pick where.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
        items(vm.inbox, key = { it.id }) { item -> InboxCard(item, vm) }
        if (vm.inbox.any { it.selected && !it.already }) {
            item {
                val n = vm.inbox.count { it.selected && !it.already }
                Button(onClick = { vm.addSelected() }, enabled = vm.busy == null, modifier = Modifier.fillMaxWidth()) {
                    Text("Add $n selected to ${vm.activeTrip?.name ?: "trip"}")
                }
            }
        }
        item { Column(Modifier.padding(bottom = 16.dp)) {} }
    }
}

/** Email import > Search for one trip: pick a trip, a mailbox and one of its folders (and optionally a keyword),
 *  and only that folder is read; the bookings found are limited to the trip's dates and go into that trip. */
@Composable
private fun TripSearchCard(vm: AppViewModel) {
    val trips = vm.trips
    var tripId by remember { mutableStateOf(vm.activeTrip?.sheetId ?: trips.firstOrNull()?.sheetId.orEmpty()) }
    val trip = trips.firstOrNull { it.sheetId == tripId }
    val saved = remember(tripId) { trip?.let { vm.savedTripSearch(it) } }
    var accountId by remember(tripId) { mutableStateOf(saved?.accountId?.takeIf { id -> vm.accounts.any { it.id == id } } ?: vm.accounts.firstOrNull()?.id.orEmpty()) }
    var folderId by remember(tripId) { mutableStateOf(saved?.takeIf { it.accountId == accountId }?.folderId.orEmpty()) }
    var folderName by remember(tripId) { mutableStateOf(saved?.takeIf { it.accountId == accountId }?.folderName.orEmpty()) }
    var keyword by remember(tripId) { mutableStateOf(saved?.keyword.orEmpty()) }
    val account = vm.accounts.firstOrNull { it.id == accountId }
    // Label plus the signed-in address, so two Microsoft accounts (hotmail.com vs outlook.com) are told apart.
    fun accLabel(a: com.kl.travel.planner.net.EmailAccount) = if (a.label.isBlank() || a.label == a.user) a.user else "${a.label} (${a.user})"

    // Folded by default so the results of a normal scan stay near the top of the screen.
    var open by rememberSaveable { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 40.dp).clickable(onClickLabel = if (open) "Hide trip search" else "Show trip search") { open = !open },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Search for one trip", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Icon(if (open) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, contentDescription = null)
            }
            if (open) Text(
                "Reads every email in one folder of one mailbox, with no date limit, and lists everything for this trip. " +
                    "An email the app can't read is still listed, from its subject, so check those. " +
                    "Handy when you keep each trip's confirmations in their own folder or label.",
                style = MaterialTheme.typography.bodySmall
            )
            if (open) when {
                trips.isEmpty() -> Text("Add a trip first (Trips tab).", style = MaterialTheme.typography.bodySmall)
                vm.accounts.isEmpty() -> Text("Add an email account first (Planner settings, step 2).", style = MaterialTheme.typography.bodySmall)
                else -> {
                    DropdownField("Trip", trip?.name.orEmpty(), trips.map { it.name }) { name ->
                        trips.firstOrNull { it.name == name }?.let { tripId = it.sheetId }
                    }
                    if (trip != null && (trip.startDate.isBlank() || trip.endDate.isBlank())) {
                        Text("This trip has no dates set, so bookings of any date will be listed.", style = MaterialTheme.typography.bodySmall)
                    }
                    DropdownField("Email account", account?.let { accLabel(it) }.orEmpty(), vm.accounts.map { accLabel(it) }) { label ->
                        vm.accounts.firstOrNull { accLabel(it) == label }?.let {
                            if (it.id != accountId) { accountId = it.id; folderId = ""; folderName = "" }
                        }
                    }
                    val folders = if (vm.mailFoldersAccount == accountId) vm.mailFolders else emptyList()
                    if (folders.isEmpty()) {
                        OutlinedButton(onClick = { vm.loadFolders(accountId) }, enabled = vm.busy == null && account != null, modifier = Modifier.fillMaxWidth()) {
                            Text(if (folderName.isBlank()) "Load folders" else "Folder: $folderName (tap to change)")
                        }
                    } else {
                        // Long folder lists get a filter box, so a folder deep in the list is easy to reach.
                        var find by remember(accountId) { mutableStateOf("") }
                        if (folders.size > 12) Field("Find a folder", find, { find = it })
                        val shown = folders.filter { find.isBlank() || it.name.contains(find.trim(), ignoreCase = true) }
                        DropdownField("Folder", folderName, shown.map { it.name }) { name ->
                            folders.firstOrNull { it.name == name }?.let { folderId = it.id; folderName = it.name }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("${folders.size} folders" + if (shown.size != folders.size) ", ${shown.size} match" else "",
                                style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                            TextButton(onClick = { vm.loadFolders(accountId) }, enabled = vm.busy == null) { Text("Reload folders") }
                        }
                    }
                    Field("Keyword (optional)", keyword, { keyword = it },
                        supporting = "Only emails mentioning this: a city, hotel, airline or confirmation number")
                    Button(
                        onClick = { trip?.let { vm.searchTrip(it, com.kl.travel.planner.net.TripMailSearch(accountId, folderId, folderName, keyword.trim(), true)) } },
                        enabled = vm.busy == null && trip != null && account != null && folderId.isNotBlank(),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(if (trip == null) "Search" else "Search for ${trip.name}") }
                }
            }
        }
    }
}

private fun shareEmails(ctx: android.content.Context, vm: AppViewModel) {
    try {
        val text = com.kl.travel.planner.core.EmailExport.text(vm.lastEmails, com.kl.travel.BuildConfig.VERSION_NAME)
        val dir = java.io.File(ctx.cacheDir, "shared").also { it.mkdirs() }
        val f = java.io.File(dir, "KLTravel_emails_${java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd_HHmm"))}.txt")
        f.writeText(text)
        val uri = androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
        val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(android.content.Intent.EXTRA_STREAM, uri)
            putExtra(android.content.Intent.EXTRA_SUBJECT, "KL Travel email import: ${vm.lastEmails.size} emails")
            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        ctx.startActivity(android.content.Intent.createChooser(send, "Share emails").addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
        com.kl.travel.planner.net.DebugLog.log("shareEmails: ${vm.lastEmails.size} emails -> ${f.name}")
    } catch (e: Exception) {
        vm.snack = "Couldn't share the emails: ${e.message}"
    }
}

@Composable
private fun InboxCard(item: InboxItem, vm: AppViewModel) {
    val d = item.draft
    val (title, sub) = when (d) {
        is Draft.Event -> d.row.title.ifBlank { "(no title)" } to listOf(d.row.date, d.row.startTime, d.row.type).filter { it.isNotBlank() }.joinToString("  ")
        is Draft.Lodging -> d.row.name.ifBlank { "(no name)" } to "Lodging  ${d.row.checkInDate} to ${d.row.checkOutDate}"
    }
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
            Checkbox(checked = item.selected, onCheckedChange = { vm.toggleItem(item.id) }, enabled = !item.already)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(sub, style = MaterialTheme.typography.bodySmall)
                val conf = when (d) { is Draft.Event -> d.row.confirmation; is Draft.Lodging -> d.row.confirmation }
                if (conf.isNotBlank()) Text("Confirmation $conf", style = MaterialTheme.typography.bodySmall)
                Text(d.source, style = MaterialTheme.typography.labelSmall)
                if (item.already) Text("Already added", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                item.problems.forEach { Text("• $it", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                d.notes.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
            }
            TextButton(onClick = { vm.editItem(item) }) { Text("Edit") }
        }
    }
}
