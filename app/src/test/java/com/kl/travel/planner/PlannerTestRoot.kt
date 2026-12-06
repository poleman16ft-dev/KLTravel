package com.kl.travel.planner

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.kl.travel.planner.ui.AppViewModel
import com.kl.travel.planner.ui.PlannerDialogs
import com.kl.travel.planner.ui.PlannerPage
import com.kl.travel.planner.ui.PlannerPageContent
import com.kl.travel.planner.ui.PlannerSnackEffect
import kotlinx.coroutines.launch

/**
 * Test-only stand-in for the old standalone KL Planner shell: the four Planner screens as swipeable pages
 * with a bottom bar (same test tags as before -- navAdd, navInbox, navTrips, navSettings). In the real app
 * these screens live under Travel's More tab; the tests care about what the screens do, not where they sit.
 */
@Composable
fun PlannerTestRoot(vm: AppViewModel) {
    val pager = rememberPagerState(pageCount = { 4 })
    val scope = rememberCoroutineScope()
    val tab = pager.currentPage
    fun go(i: Int) { scope.launch { pager.animateScrollToPage(i) } }
    val snackbar = remember { SnackbarHostState() }
    PlannerSnackEffect(vm, snackbar)
    LaunchedEffect(vm.goToTab) { vm.goToTab?.let { pager.animateScrollToPage(it); vm.goToTab = null } }
    PlannerDialogs(vm)
    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(modifier = Modifier.testTag("navAdd"), selected = tab == 0, onClick = { go(0) }, icon = { Icon(Icons.Filled.Add, null) }, label = { Text("Add") })
                NavigationBarItem(modifier = Modifier.testTag("navInbox"), selected = tab == 1, onClick = { go(1) }, icon = { Icon(Icons.Filled.Email, null) }, label = { Text("Inbox") })
                NavigationBarItem(modifier = Modifier.testTag("navTrips"), selected = tab == 2, onClick = { go(2) }, icon = { Icon(Icons.Filled.Place, null) }, label = { Text("Trips") })
                NavigationBarItem(modifier = Modifier.testTag("navSettings"), selected = tab == 3, onClick = { go(3) }, icon = { Icon(Icons.Filled.Settings, null) }, label = { Text("Settings") })
            }
        },
    ) { pad ->
        HorizontalPager(state = pager, modifier = Modifier.padding(pad).fillMaxSize()) { page ->
            PlannerPageContent(vm, PlannerPage.entries[page], PaddingValues(), onOpenTrips = { go(2) })
        }
    }
}

/** Test helper: puts a trip into KL Travel's shared trip list (where the Planner now reads its trips from),
 *  keeping the currently active trip unless [makeActive] says otherwise, and remembers its start/end dates.
 *  Sheet ids must look like real ones (20+ characters), same as in the app. */
fun AppViewModel.seedTrip(t: com.kl.travel.planner.data.Trip, makeActive: Boolean = false) {
    val previous = store.activeTripId
    if (store.trips().none { it.sheetId == t.sheetId }) store.addTravelTrip(t.name, t.url)
    store.saveTrips(store.trips().map { if (it.sheetId == t.sheetId) t else it })
    if (!makeActive && previous.isNotEmpty()) store.activeTripId = previous
    refreshTripsFromTravel()
}

/** Test helper: empties the shared trip list. */
fun AppViewModel.clearTrips() {
    store.trips().forEach { store.removeTravelTrip(it.sheetId) }
    refreshTripsFromTravel()
}
