package com.kl.travel.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selectableGroup
import androidx.compose.foundation.layout.size
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable

@Composable
fun KLRoot(vm: TravelViewModel, planner: com.kl.travel.planner.ui.AppViewModel) {
    val isPro by vm.isPro.collectAsState()
    val items by vm.items.collectAsState()
    val selected = vm.selectedId?.let { id -> items.firstOrNull { it.id == id } }
    // Bottom tabs are pages: swipe left/right or tap. The pager is the single source of truth for which tab is showing.
    val pager = androidx.compose.foundation.pager.rememberPagerState { 5 }
    val scope = rememberCoroutineScope()
    val tab = pager.currentPage
    fun goTab(i: Int) { scope.launch { pager.animateScrollToPage(i) } }
    // Inside "More": 0 = the menu, 1 = Expenses, 2 = Tools, 3 = Travel settings, 8 = Packing list, 9 = Group, and 4..7 =
    // the Planner screens (4 Add to trip, 5 Email import, 6 Create & fix trips, 7 Planner settings -- see PlannerPage).
    var more by rememberSaveable { mutableIntStateOf(0) }
    androidx.activity.compose.BackHandler(enabled = tab == 4 && more != 0) { more = 0 }
    val snack = remember { SnackbarHostState() }
    // Keep Travel's trip list and database in step when the Planner side adds, removes or switches a trip.
    DisposableEffect(planner, vm) {
        planner.tripHost = object : com.kl.travel.planner.ui.TripHost {
            private fun travelId(sheetId: String) = vm.prefs.trips().firstOrNull {
                com.kl.travel.planner.core.Links.sheetId(it.sheetUrl) == sheetId
            }?.id
            override fun addTrip(name: String, sheetUrl: String) { vm.addTrip(name, sheetUrl) }
            override fun deleteTrip(sheetId: String) { travelId(sheetId)?.let(vm::deleteTrip) }
            override fun selectTrip(sheetId: String) { travelId(sheetId)?.let(vm::selectTrip) }
            override fun syncTravel() { vm.sync(silent = true) }
        }
        onDispose { planner.tripHost = null }
    }
    com.kl.travel.planner.ui.PlannerSnackEffect(planner, snack)
    // 5.6.0: already signed in with Google? Quietly fill blanks from (and into) this person's KL Master Config.
    LaunchedEffect(planner) { planner.masterConfigOnStart() }
    LaunchedEffect(vm.restoreTick) { if (vm.restoreTick > 0) planner.reloadFromStore() }
    LaunchedEffect(planner.goToTab) {
        planner.goToTab?.let { more = 4 + it; goTab(4); planner.goToTab = null }
    }

    LaunchedEffect(vm.openGroup) { if (vm.openGroup) { more = 9; goTab(4); vm.openGroup = false } }
    LaunchedEffect(vm.syncMessage) {
        vm.syncMessage?.let { snack.showSnackbar(it); vm.syncMessage = null }
    }
    val notifPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(vm.showSetup) {
        // During first-run setup the alerts step asks for this instead.
        if (!vm.showSetup && Build.VERSION.SDK_INT >= 33) notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    // 3.9.0: someone sent you a trip. Shown over everything (even first-run setup), after the logo.
    if (!LocalSplashShowing.current) SharedTripDialog(vm)
    if (!LocalSplashShowing.current) SetupLinkDialog(vm)
    if (!LocalSplashShowing.current) ClaudeSetupReturn(vm)   // 5.5.2: help if Claude showed an error

    if (vm.showGuide) {
        androidx.activity.compose.BackHandler { vm.showGuide = false }
        SetupGuide(onClose = { vm.showGuide = false }, onStartSetup = { vm.showGuide = false; vm.startSetup() })
        return
    }

    if (vm.showSetup) {
        SetupWizard(vm, planner = planner)
        return
    }

    if (vm.showTrips) {
        TripsScreen(vm)
        return
    }

    if (selected != null) {
        DetailScreen(vm, selected, onBack = vm::close, onEdit = { key -> vm.close(); planner.startEdit(key) },
            onStatus = { key, status -> planner.setEventStatus(key, status) })
        return
    }

    com.kl.travel.planner.ui.PlannerDialogs(planner)

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snack) },
        bottomBar = {
            androidx.compose.foundation.layout.Column {
                ProBanner(isPro)
                NavigationBar {
                    val tabs = listOf(
                        "Timeline" to Icons.Filled.Schedule, "Transport" to Icons.Filled.Commute, "Activities" to Icons.Filled.Attractions,
                        "Lodging" to Icons.Filled.Hotel, "More" to Icons.Filled.MoreHoriz,
                    )
                    tabs.forEachIndexed { i, (label, icon) ->
                        NavigationBarItem(selected = tab == i, onClick = { if (i == 4) more = 0; goTab(i) },
                            icon = { Icon(icon, label) }, label = { Text(label) })
                    }
                }
            }
        },
    ) { pad ->
        // Inside "More", a sub-screen (Expenses/Tools/Settings) is reached by tapping the menu, not by
        // swiping the main pager to it -- so while one is open, swiping left/right should close it (back to
        // the menu) instead of paging to an adjacent main tab. Tools handles its own case (it can nest the
        // document vault, which needs the same swipe reserved for closing the vault first).
        androidx.compose.foundation.pager.HorizontalPager(
            // 5.3.1: edge-to-edge means the window no longer shrinks for the keyboard; lift the page above it
            // (minus the bottom bar, which the page's own padding already clears).
            pager, Modifier.fillMaxSize().consumeWindowInsets(pad).imePadding(), userScrollEnabled = !(tab == 4 && more != 0),
        ) { page ->
        when (page) {
            0 -> TimelineScreen(vm, pad, onOpenSettings = { more = 3; goTab(4) }, onOpenGroup = { more = 9; goTab(4) })
            1 -> CategoryScreen(vm, pad, "Transportation", "No flights, boats, drives or trains yet. Set Type to Flight, Transport, Boat, Ferry, Train, Bus or Drive in your sheet.",
                filter = { com.kl.travel.data.Categories.isTransport(it) }, extra = ::transportExtra)
            2 -> CategoryScreen(vm, pad, "Activities", "No activities yet. Rows with Type Activity, Tour, Wedding and similar show up here.",
                filter = { com.kl.travel.data.Categories.isActivity(it) })
            3 -> HotelsScreen(vm, pad)
            else -> when (more) {
                1 -> Box(Modifier.swipeBack(onBack = { more = 0 })) { ExpensesScreen(vm, pad) }
                2 -> ToolsScreen(vm, pad, onClose = { more = 0 })
                3 -> Box(Modifier.swipeBack(onBack = { more = 0 })) { SettingsScreen(vm, pad, planner) }
                8 -> Box(Modifier.swipeBack(onBack = { more = 0 })) { ChecklistScreen(vm, pad) }
                10 -> Box(Modifier.swipeBack(onBack = { more = 0 })) { ProScreen(vm, pad) }
                9 -> Box(Modifier.swipeBack(onBack = { more = 0 })) { GroupScreen(vm, pad, onPlannerSettings = { more = 7 }) }
                in 4..7 -> Box(Modifier.swipeBack(onBack = { more = 0 })) {
                    com.kl.travel.planner.ui.PlannerPageContent(
                        planner, com.kl.travel.planner.ui.PlannerPage.entries[more - 4], pad,
                        onOpenTrips = { more = 6 },
                    )
                }
                else -> MoreMenu(pad) { more = it }
            }
        }
        }
    }
}

/** One entry in the More screen: where it goes, its name, a one-line hint and its icon. */
private data class MoreItem(val id: Int, val title: String, val hint: String, val icon: androidx.compose.ui.graphics.vector.ImageVector)

/** 3.7.0 (King Louie: "group everything in three categories ... more streamlined and user-friendly"): the More
 *  tab is three groups -- what you use on the trip, planning and importing, and settings -- each one card with
 *  a short line under every entry saying what's inside. */
private val MORE_GROUPS: List<Pair<String, List<MoreItem>>> = listOf(
    "On the trip" to listOf(
        MoreItem(9, "Group", "Where everyone is, with a route to them", Icons.Filled.Groups),
        MoreItem(2, "Tools", "Currency, weather and documents", Icons.Filled.Build),
        MoreItem(8, "Packing list", "What to bring, ticked off as you pack", Icons.Filled.Checklist),
        MoreItem(1, "Expenses", "Receipts, budget and splitting costs", Icons.Filled.Payments),
    ),
    "Plan & import" to listOf(
        MoreItem(5, "Email import", "Find bookings in your email", Icons.Filled.Email),
        MoreItem(4, "Add to trip", "Type in a flight, activity or stay", Icons.Filled.AddCircle),
        MoreItem(6, "Create & fix trips", "New trips and repairing sheets", Icons.Filled.Edit),
    ),
    "Settings" to listOf(
        MoreItem(3, "Travel settings", "Trips, maps, alerts and flights", Icons.Filled.Settings),
        MoreItem(7, "Planner settings", "Google, email accounts and lookup keys", Icons.Filled.ManageAccounts),
    ),
    // 5.7.0: Pro is its own section.
    "KL Travel Pro" to listOf(
        MoreItem(10, "KL Travel Pro", "Remove ads, restore your purchase or use a code", Icons.Filled.WorkspacePremium),
    ),
)

@Composable
internal fun MoreMenu(pad: androidx.compose.foundation.layout.PaddingValues, onPick: (Int) -> Unit) {
    androidx.compose.foundation.layout.Column(
        androidx.compose.ui.Modifier.padding(pad).safeTop().testTag("more_menu").verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(16.dp),
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
    ) {
        Text("More", style = MaterialTheme.typography.headlineSmall)
        AppearanceSection()
        MORE_GROUPS.forEach { (group, entries) ->
            Text(
                group, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
                modifier = androidx.compose.ui.Modifier.padding(top = 12.dp, start = 4.dp)
                    .semantics { heading() },
            )
            Card(modifier = androidx.compose.ui.Modifier.fillMaxWidth()) {
                entries.forEachIndexed { i, e ->
                    if (i > 0) HorizontalDivider(androidx.compose.ui.Modifier.padding(start = 56.dp))
                    ListItem(
                        headlineContent = { Text(e.title, style = MaterialTheme.typography.titleMedium) },
                        supportingContent = { Text(e.hint, style = MaterialTheme.typography.bodySmall) },
                        leadingContent = { Icon(e.icon, null, tint = MaterialTheme.colorScheme.primary) },
                        trailingContent = { Icon(Icons.Filled.ChevronRight, null) },
                        colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
                        modifier = androidx.compose.ui.Modifier.fillMaxWidth().clickable(onClickLabel = "Open ${e.title}") { onPick(e.id) },
                    )
                }
            }
        }
    }
}

/** 5.13.0: Appearance -- Match phone / Light / Dark, at the top of More. */
@Composable
internal fun AppearanceSection() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    Text(
        "Appearance", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 12.dp, start = 4.dp).semantics { heading() },
    )
    Card(modifier = Modifier.fillMaxWidth()) {
        androidx.compose.foundation.layout.Column(Modifier.padding(16.dp)) {
            androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Icon(Icons.Filled.DarkMode, null, tint = MaterialTheme.colorScheme.primary)
                Text("Dark mode", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 16.dp))
            }
            androidx.compose.foundation.layout.Row(
                Modifier.fillMaxWidth().padding(top = 12.dp).testTag("theme_mode").semantics { selectableGroup() },
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
            ) {
                ThemeMode.ALL.forEach { (key, label) ->
                    val on = ThemeMode.mode == key
                    FilterChip(
                        selected = on,
                        onClick = { ThemeMode.mode = key; com.kl.travel.data.Prefs(ctx).themeMode = key },
                        label = { Text(label, maxLines = 1) },
                        leadingIcon = if (on) { { Icon(Icons.Filled.Check, null, Modifier.size(FilterChipDefaults.IconSize)) } } else null,
                        modifier = Modifier.testTag("theme_$key"),
                    )
                }
            }
        }
    }
}

/** 3.9.0: "Add <trip>?" when someone sent you a trip (a .kltrip file). */
@Composable
internal fun SharedTripDialog(vm: TravelViewModel) {
    val p = vm.pendingShare ?: return
    run {
        val existing = vm.pendingShareExisting
        AlertDialog(
            onDismissRequest = { vm.pendingShare = null },
            modifier = Modifier.testTag("sharedTrip"),
            title = { Text(if (existing != null) "Update ${existing.name}?" else "Add ${p.name}?") },
            text = {
                Text("Someone shared this trip with you: ${p.summary}. You get every detail, even if you haven't set up the app." +
                    if (p.sheetUrl.isNotBlank()) "\n\nWhen they change the trip, your copy updates too and you get a notification." else "")
            },
            confirmButton = { Button(onClick = { vm.acceptShared() }) { Text(if (existing != null) "Update" else "Add trip") } },
            dismissButton = { TextButton(onClick = { vm.pendingShare = null }) { Text("Not now") } },
        )
    }
}

/** 5.3.0: "Use this setup from Claude?" -- what the link will set, keys masked; nothing is saved before Use it. */
@Composable
internal fun SetupLinkDialog(vm: TravelViewModel) {
    val p = vm.pendingSetup ?: return
    AlertDialog(
        onDismissRequest = { vm.pendingSetup = null },
        modifier = Modifier.testTag("setupLink"),
        title = { Text("Use this setup from Claude?") },
        text = {
            androidx.compose.foundation.layout.Column {
                p.lines().forEach { Text("• $it") }
                if (p.skipped.isNotEmpty()) Text("\nLeft out (looked wrong): ${p.skipped.joinToString()}", style = MaterialTheme.typography.bodySmall)
                Text("\nIt replaces any key or setting you already have for these.", style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { Button(onClick = { vm.applySetup() }, modifier = Modifier.testTag("setupLink_use")) { Text("Use it") } },
        dismissButton = { TextButton(onClick = { vm.pendingSetup = null }) { Text("Not now") } },
    )
}
