package com.kl.travel.ui

import kotlinx.coroutines.launch

import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Groups

import androidx.compose.ui.platform.testTag

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DoNotDisturbOn
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.ConfirmationNumber
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kl.travel.data.Layover
import com.kl.travel.data.LayoverLevel
import com.kl.travel.data.Layovers
import com.kl.travel.data.TripItem
import com.kl.travel.work.FlightUpdater
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.LocalDateTime

internal sealed interface Row {
    data class Header(val date: LocalDate) : Row
    data class Entry(val item: TripItem) : Row
    data class Connection(val layover: Layover) : Row
    /** 5.18.0: each leg's time, each layover and the total, above the first flight of a connecting trip. */
    data class Journey(val journey: com.kl.travel.data.TripTimes.Journey) : Row
}

/**
 * [collapsed] days still get their Header row (so the day is visible and can be expanded again),
 * but their Entry/Connection rows are left out of the list.
 */
internal fun buildRows(items: List<TripItem>, layovers: List<Layover> = emptyList(), collapsed: Set<LocalDate> = emptySet(),
                       journeys: List<com.kl.travel.data.TripTimes.Journey> = emptyList()): List<Row> {
    val out = mutableListOf<Row>()
    var last: LocalDate? = null
    val byNextFlight = layovers.associateBy { it.to.id }
    val byFirstFlight = journeys.associateBy { it.legs.first().item.id }
    for (i in items) {
        if (i.date != last) { out += Row.Header(i.date); last = i.date }
        if (i.date in collapsed) continue
        byFirstFlight[i.id]?.let { out += Row.Journey(it) }
        byNextFlight[i.id]?.takeIf { l -> items.any { it.id == l.from.id } }?.let { out += Row.Connection(it) }
        out += Row.Entry(i)
    }
    return out
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimelineScreen(vm: TravelViewModel, pad: PaddingValues, onOpenSettings: () -> Unit, onOpenGroup: () -> Unit = {}) {
    val trip by vm.items.collectAsState()
    val now by produceState(LocalDateTime.now()) { while (true) { delay(30_000); value = LocalDateTime.now() } }
    val today = now.toLocalDate()

    Column(Modifier.padding(pad)) {
        TopAppBar(
            title = {
                Row(Modifier.clickable(onClickLabel = "Switch trip") { vm.openTrips() }, verticalAlignment = Alignment.CenterVertically) {
                    Text(vm.activeTrip?.name ?: "KL Travel", maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    Icon(Icons.Filled.ArrowDropDown, "Switch trip")
                }
            },
            actions = {
                val ctx = androidx.compose.ui.platform.LocalContext.current
                var shareMenu by remember { mutableStateOf(false) }
                // 5.2.0 fix: Group sits beside Share. In 5.0.0 both were in the Share box and drew on top of each other.
                // 5.13.3 (King Louie: "The number should be on the picture of people not the share"): how many people the
                // trip is shared with now sits on the Group button. Share is just Share.
                val n = vm.shareCount
                if (trip.isNotEmpty()) IconButton(onClick = onOpenGroup, modifier = Modifier.testTag("open_group")) {
                    BadgedBox(badge = { if (n > 0) Badge(Modifier.testTag("share_count")) { Text(if (n > 99) "99+" else "$n") } }) {
                        Icon(Icons.Filled.Groups, if (n > 0) "Group: where everyone is. Shared with $n ${if (n == 1) "person" else "people"}" else "Group: where everyone is")
                    }
                }
                if (trip.isNotEmpty()) Box {
                    IconButton(onClick = { shareMenu = true }, modifier = Modifier.testTag("share_trip")) {
                        Icon(Icons.Filled.Share, "Share trip plan")
                    }
                    DropdownMenu(shareMenu, onDismissRequest = { shareMenu = false }) {
                        DropdownMenuItem(text = { Text("Share with someone who has KL Travel") }, modifier = Modifier.testTag("share_app"), onClick = {
                            shareMenu = false
                            vm.openShareDialog()       // 3.9.3: checks the sheet can be read by link first
                        })
                        DropdownMenuItem(text = { Text("Share a web link (no app needed)") }, modifier = Modifier.testTag("share_web"), onClick = {
                            shareMenu = false
                            vm.openShareDialog(web = true)   // 5.4.0: the web page needs the sheet readable by link, so check first
                        })
                        DropdownMenuItem(text = { Text("Share as text") }, modifier = Modifier.testTag("share_text"), onClick = {
                            shareMenu = false
                            val text = com.kl.travel.data.TripSummary.text(vm.activeTrip?.name.orEmpty(), trip)
                            val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(android.content.Intent.EXTRA_SUBJECT, vm.activeTrip?.name ?: "Trip plan")
                                putExtra(android.content.Intent.EXTRA_TEXT, text)
                            }
                            ctx.startActivity(android.content.Intent.createChooser(send, "Share trip plan"))
                        })
                        DropdownMenuItem(text = { Text("Export to calendar (.ics)") }, modifier = Modifier.testTag("share_ics"), onClick = {
                            shareMenu = false
                            val name = vm.activeTrip?.name.orEmpty().ifBlank { "Trip" }
                            val dir = java.io.File(ctx.cacheDir, "shared").also { it.mkdirs() }
                            val f = java.io.File(dir, name.replace(Regex("[^A-Za-z0-9 _-]"), "").trim().ifBlank { "Trip" } + ".ics")
                            f.writeText(com.kl.travel.data.CalendarExport.ics(name, trip))
                            val uri = androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
                            val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                type = "text/calendar"
                                putExtra(android.content.Intent.EXTRA_STREAM, uri)
                                putExtra(android.content.Intent.EXTRA_SUBJECT, name)
                                addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            ctx.startActivity(android.content.Intent.createChooser(send, "Export trip to calendar"))
                        })
                    }
                }
                if (vm.syncing) CircularProgressIndicator(Modifier.size(24.dp).padding(end = 4.dp), strokeWidth = 2.dp)
                else IconButton(onClick = { vm.sync() }) { Icon(Icons.Filled.Sync, "Sync sheet") }
            },
        )
        val badgeCtx = androidx.compose.ui.platform.LocalContext.current
        val badge = remember(vm.lastSync, now, vm.syncing) {
            val last = vm.lastSync.takeIf { it > 0 }?.let { LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(it), java.time.ZoneId.systemDefault()) }
            com.kl.travel.data.SyncBadge.text(last, now, isOnline(badgeCtx))
        }
        ShareTripDialog(vm, trip)
        val sharedInfo = remember(vm.activeTrip, vm.lastSync, vm.syncing, vm.sharedTick) { vm.sharedInfo() }
        if (sharedInfo != null) SharedTripBanner(sharedInfo, now, vm.prefs.sharedCheckMin) { vm.sync() }
        val expiryWarn = remember(trip, vm.expiryTick) { vm.expiryWarnings(trip).firstOrNull { it.level != com.kl.travel.data.Expiry.Level.WARN } }
        if (expiryWarn != null) Text(expiryWarn.message + " See Tools > Documents.", style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp).testTag("expiry_banner"))
        if (badge != null) Text(badge, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.tertiary,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp).testTag("sync_badge"))
        if (trip.isEmpty()) {
            Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Text("No trip loaded yet", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(8.dp))
                Text("Paste your Google Sheets link in Travel settings, then tap sync.", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(16.dp))
                Button(onClick = onOpenSettings) { Text("Open Travel settings") }
            }
            return@Column
        }

        val minuteKey = now.hour * 60 + now.minute
        val layovers = remember(trip, minuteKey) { Layovers.find(trip) { vm.flightCache(it) } }
        // Past days start collapsed into a "N items" dropdown; a date the user taps open stays open until they tap it shut again.
        val expandedPastSaver = remember { listSaver<Set<String>, String>(save = { it.toList() }, restore = { it.toSet() }) }
        var expandedPast by rememberSaveable(stateSaver = expandedPastSaver) { mutableStateOf(emptySet()) }
        val collapsedDates = remember(trip, today, expandedPast) {
            trip.map { it.date }.filter { it.isBefore(today) && it.toString() !in expandedPast }.toSet()
        }
        val rows = remember(trip, layovers, collapsedDates) { buildRows(trip, layovers, collapsedDates) }
        val next = trip.firstOrNull { it.sortKey >= now }
        val offset = if (next != null) 1 else 0
        val listState = rememberLazyListState()
        var scrolled by rememberSaveable { mutableStateOf(false) }
        LaunchedEffect(rows.size) {
            if (!scrolled && rows.isNotEmpty()) {
                val idx = rows.indexOfFirst { it is Row.Header && !it.date.isBefore(today) }.coerceAtLeast(0)
                listState.scrollToItem(idx + offset)
                scrolled = true
            }
        }

        // 3.9.3: pull down to refresh this trip and every trip shared with you.
        androidx.compose.material3.pulltorefresh.PullToRefreshBox(isRefreshing = vm.syncing, onRefresh = { vm.refreshAll() },
            modifier = Modifier.fillMaxSize().testTag("timeline_refresh")) {
        LazyColumn(state = listState, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
            if (next != null) item { NextUpCard(vm, next, now) { vm.open(next.id) }; Spacer(Modifier.height(8.dp)) }
            itemsIndexed(rows) { idx, row ->
                when (row) {
                    is Row.Header -> {
                        // A visible break between one day and the next, not just extra padding.
                        if (idx != 0) HorizontalDivider(Modifier.padding(top = 12.dp), thickness = 2.dp, color = MaterialTheme.colorScheme.outlineVariant)
                        val isPast = row.date.isBefore(today)
                        val dateKey = row.date.toString()
                        val expanded = !isPast || dateKey in expandedPast
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(top = if (idx == 0) 8.dp else 16.dp, bottom = 4.dp)
                                .let { if (isPast) it.clickable(onClickLabel = if (expanded) "Hide this day" else "Show this day") {
                                    expandedPast = if (expanded) expandedPast - dateKey else expandedPast + dateKey
                                } else it },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    dayLabel(row.date, today), style = MaterialTheme.typography.titleSmall,
                                    color = if (isPast) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold,
                                )
                                if (!isPast) vm.weather[row.date]?.let { w ->
                                    Text("${w.text} · ${w.short()}" + if (w.source == "forecast") "" else " · ${sourceLabel(w)}",
                                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            if (isPast) {
                                val count = trip.count { it.date == row.date }
                                Text(
                                    if (expanded) "Hide" else "$count item" + if (count != 1) "s" else "",
                                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Icon(
                                    if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                    if (expanded) "Hide this past day" else "Show this past day",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    is Row.Connection -> LayoverRow(row.layover) { vm.open(row.layover.to.id) }
                    is Row.Journey -> JourneyCard(row.journey) { vm.open(row.journey.legs.first().item.id) }
                    is Row.Entry -> EntryRow(vm, row.item, past = row.item.endKey < now) { vm.open(row.item.id) }
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
        }
    }
}

@Composable
private fun NextUpCard(vm: TravelViewModel, item: TripItem, now: LocalDateTime, onClick: () -> Unit) {
    Card(
        onClick = onClick, modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("NEXT UP", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
            Text(item.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer)
            val whenText = listOfNotNull(countdown(now, item.start), item.start?.format(TIME_FMT), item.date.format(DAY_FMT)).joinToString(" · ")
            Text(whenText, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
            if (item.location.isNotBlank()) Text(item.location, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
            val leave = vm.prefs.getStr("leave_${item.id}")?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() }
            val dur = vm.prefs.getInt("dur_${item.id}")
            if (leave != null && leave.isAfter(now.minusMinutes(30))) {
                Text("Leave by ${leave.format(TIME_FMT)}" + if (dur > 0) " · $dur min trip" else "",
                    style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
            }
            // 5.18.0: how long the ride takes (flights count the time zones of both airports).
            remember(item) { com.kl.travel.data.TripTimes.leg(item) }?.minutes?.let { m ->
                Text("${if (item.isFlight) "Flight time" else "Trip time"} ${com.kl.travel.data.Layovers.durationText(m)}",
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.testTag("ride_time_${item.id}"))
            }
            if (item.isFlight) FlightUpdater.cached(vm.prefs, item.id)?.lineSequence()?.firstOrNull()?.takeIf { it.isNotBlank() }?.let {
                Text("Status: $it", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
            }
        }
    }
}

/**
 * 5.12.0 (King Louie: "once an event passes put it in a finished drop-down" -- "as the event ends it folds into its
 * own closed row"): an event that's over shows as one closed line ("✓ Finished" or "✗ Didn't do"); tap it to open it
 * back up, and "Fold" closes it again.
 */
@Composable
internal fun EntryRow(vm: TravelViewModel, item: TripItem, past: Boolean, extra: String = "", onClick: () -> Unit) {
    var open by androidx.compose.runtime.saveable.rememberSaveable(item.id) { mutableStateOf(false) }
    if (past && !open) { FinishedRow(item) { open = true }; return }
    Column {
        EntryRowFull(vm, item, past, extra, onClick)
        if (past) TextButton(onClick = { open = false }, modifier = Modifier.align(Alignment.End).testTag("fold_${item.id}")) {
            Icon(Icons.Filled.ExpandLess, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("Fold")
        }
    }
}

/** The closed line for an event that's over. */
@Composable
internal fun FinishedRow(item: TripItem, onOpen: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clickable(onClickLabel = "Show this finished event", onClick = onOpen).padding(vertical = 8.dp).testTag("finished_${item.id}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(if (item.skipped) Icons.Filled.DoNotDisturbOn else Icons.Filled.CheckCircle, null, Modifier.size(18.dp),
            tint = if (item.skipped) cs.error else cs.tertiary)
        Spacer(Modifier.width(8.dp))
        Text(item.start?.format(TIME_FMT) ?: "All day", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant,
            modifier = Modifier.widthIn(min = 64.dp))
        Text(item.title, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
            textDecoration = if (item.skipped) androidx.compose.ui.text.style.TextDecoration.LineThrough else null, modifier = Modifier.weight(1f))
        Text(if (item.skipped) "Didn't do" else "Finished", style = MaterialTheme.typography.labelSmall,
            color = if (item.skipped) cs.error else cs.onSurfaceVariant, modifier = Modifier.padding(horizontal = 6.dp))
        Icon(Icons.Filled.ExpandMore, "Show", Modifier.size(18.dp), tint = cs.onSurfaceVariant)
    }
    HorizontalDivider(color = cs.surfaceVariant)
}

@Composable
private fun EntryRowFull(vm: TravelViewModel, item: TripItem, past: Boolean, extra: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().alpha(if (past || item.skipped) 0.55f else 1f).clickable(onClickLabel = "Open details", onClick = onClick).padding(vertical = 8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(item.start?.format(TIME_FMT) ?: "All day", style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.widthIn(min = 68.dp, max = 110.dp).padding(top = 2.dp))
        Icon(iconFor(item), null, Modifier.size(20.dp).padding(top = 2.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(item.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    textDecoration = if (item.skipped) androidx.compose.ui.text.style.TextDecoration.LineThrough else null,
                    modifier = Modifier.weight(1f, fill = false))
                if (item.skipped) Text("Didn't do", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(start = 6.dp).testTag("didnt_do_tag"))
                // 5.5.0: this row has a confirmation screenshot.
                if (com.kl.travel.data.ConfirmShots.key(item) in vm.shotKeys) Icon(Icons.Filled.ConfirmationNumber, "Has a confirmation screenshot",
                    Modifier.padding(start = 6.dp).size(16.dp).testTag("has_confirm_shot"), tint = MaterialTheme.colorScheme.tertiary)
            }
            val slots = remember(vm.prefs.cardFields) { com.kl.travel.data.CardLayout.decode(vm.prefs.cardFields) }
            com.kl.travel.data.CardLayout.lines(item, extra, slots).forEach { line ->
                val isNote = line.field == com.kl.travel.data.CardField.NOTE
                val isDetails = line.field == com.kl.travel.data.CardField.DETAILS
                Text(line.text, style = MaterialTheme.typography.bodySmall,
                    color = if (isDetails) androidx.compose.ui.graphics.Color.Unspecified else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = if (isNote) 3 else 1, overflow = TextOverflow.Ellipsis)
            }
            // 5.18.0: how long the ride takes (flights count the time zones of both airports).
            remember(item) { com.kl.travel.data.TripTimes.leg(item) }?.minutes?.let { m ->
                Text("${if (item.isFlight) "Flight time" else "Trip time"} ${com.kl.travel.data.Layovers.durationText(m)}",
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.testTag("ride_time_${item.id}"))
            }
            if (item.isFlight) FlightUpdater.cached(vm.prefs, item.id)?.lineSequence()?.firstOrNull()?.takeIf { it.isNotBlank() }?.let {
                Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.tertiary)
            }
            // 5.14.0: the row's picture (place, lodging, plane/vehicle), same as on its detail screen.
            RowPhoto(vm, item)
        }
        if (vm.prefs.cardShowCost) item.cost?.takeIf { it > 0 }?.let {
            Text(vm.costText(it, item.currency, item.paid), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
}


/** 5.18.0: "DFW → TPE → MNL" with each flight's time, each layover and the total trip time. */
@Composable
internal fun JourneyCard(j: com.kl.travel.data.TripTimes.Journey, hint: String = "", onClick: (() -> Unit)? = null) {
    val cs = MaterialTheme.colorScheme
    val body: @Composable () -> Unit = {
        Column(Modifier.padding(12.dp).testTag("journey_card"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(j.route.ifBlank { "Connecting flights" }, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = cs.onPrimaryContainer)
            @Composable fun line(label: String, value: String, bold: Boolean = false) = Row(Modifier.fillMaxWidth()) {
                Text(label, style = MaterialTheme.typography.bodyMedium, color = cs.onPrimaryContainer, modifier = Modifier.weight(1f),
                    fontWeight = if (bold) FontWeight.Bold else null)
                Text(value, style = MaterialTheme.typography.bodyMedium, color = cs.onPrimaryContainer, fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium)
            }
            j.legs.forEachIndexed { k, leg ->
                line("Flight ${k + 1}: ${listOf(leg.item.flight, leg.label).filter { it.isNotBlank() }.distinct().joinToString(" · ")}", leg.text)
                j.layovers.getOrNull(k)?.let { l -> line("  Layover in ${l.airport}", l.durationText()) }
            }
            HorizontalDivider(color = cs.onPrimaryContainer.copy(alpha = 0.3f))
            line("Total trip", j.totalText, bold = true)
            if (j.total == null) Text("Add the missing arrival times (End Time, or \"arrives 5:25 AM\" in Notes) to see the total.",
                style = MaterialTheme.typography.bodySmall, color = cs.onPrimaryContainer)
            if (hint.isNotBlank()) Text(hint, style = MaterialTheme.typography.labelSmall, color = cs.onPrimaryContainer)
        }
    }
    val colors = CardDefaults.cardColors(containerColor = cs.primaryContainer)
    val mod = Modifier.fillMaxWidth().padding(vertical = 6.dp)
    if (onClick != null) Card(onClick = onClick, modifier = mod, colors = colors) { body() } else Card(modifier = mod, colors = colors) { body() }
}

/** "Layover in TPE: 2h 15m" between two connecting flights. Tap it to open the next flight (its lounge list starts at this airport). */
@Composable
internal fun LayoverRow(l: Layover, hint: String = "Tap for airport lounges", onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val (bg, fg) = when (l.level) {
        LayoverLevel.MISSED, LayoverLevel.SHORT -> cs.errorContainer to cs.onErrorContainer
        LayoverLevel.LONG, LayoverLevel.UNKNOWN -> cs.tertiaryContainer to cs.onTertiaryContainer
        LayoverLevel.STAY, LayoverLevel.OK -> cs.secondaryContainer to cs.onSecondaryContainer
    }
    val note = when (l.level) {
        LayoverLevel.MISSED -> "Delays may make you miss this connection. Check with the airline."
        LayoverLevel.SHORT -> "Short connection: head straight to the next gate."
        LayoverLevel.LONG -> "Long layover: a lounge could make the wait easier."
        LayoverLevel.STAY -> if (l.hotel) "Overnight stopover with a hotel stay in between." else "Overnight stopover."
        LayoverLevel.UNKNOWN -> "Add the arrival time for ${l.from.flight.ifBlank { "the first flight" }} (End Time, or \"arrives 5:25 AM\" in Notes) to see the layover time."
        LayoverLevel.OK -> ""
    }
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp), colors = CardDefaults.cardColors(containerColor = bg)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            val head = when (l.level) {
                LayoverLevel.MISSED -> "Connection at ${l.airport} at risk"
                LayoverLevel.UNKNOWN -> "Connection at ${l.airport}: arrival time missing"
                LayoverLevel.STAY -> "Stopover in ${l.airport}: ${l.durationText()}"
                else -> "Layover in ${l.airport}: ${l.durationText()}"
            }
            Text(head, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = fg)
            if (l.arrives != null) Text("Lands ${l.arrives.format(TIME_FMT)} · ${l.to.flight.ifBlank { "next flight" }} leaves ${l.departs.format(TIME_FMT)}" +
                if (l.live) " · live times" else "", style = MaterialTheme.typography.bodySmall, color = fg)
            else Text("${l.to.flight.ifBlank { "Next flight" }} leaves ${l.departs.format(TIME_FMT)}", style = MaterialTheme.typography.bodySmall, color = fg)
            if (note.isNotBlank()) Text(note, style = MaterialTheme.typography.bodySmall, color = fg)
            if (hint.isNotBlank()) Text(hint, style = MaterialTheme.typography.labelSmall, color = fg)
        }
    }
}

/** True when Android reports a network that can reach the internet. */
internal fun isOnline(ctx: android.content.Context): Boolean = runCatching {
    val cm = ctx.getSystemService(android.content.Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
    val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
    caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)
}.getOrDefault(true)
