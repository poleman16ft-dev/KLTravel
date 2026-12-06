package com.kl.travel.planner.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.kl.travel.planner.core.Schema
import com.kl.travel.planner.data.Trip

@Composable
fun TripsScreen(vm: AppViewModel) {
    val ctx = LocalContext.current
    var newName by rememberSaveable { mutableStateOf("") }
    var newStart by rememberSaveable { mutableStateOf("") }
    var newEnd by rememberSaveable { mutableStateOf("") }
    var linkName by rememberSaveable { mutableStateOf("") }
    var link by rememberSaveable { mutableStateOf("") }
    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Trips", style = MaterialTheme.typography.titleLarge)

        SectionCard("Your trips") {
            if (vm.trips.isEmpty()) Text("No trips yet. Create one from the template or add an existing sheet below.", style = MaterialTheme.typography.bodyMedium)
            vm.trips.forEach { t -> TripRow(t, t.sheetId == vm.activeTripId, vm, ctx) }
        }

        SectionCard("New trip from the KL Travel template", step = 1) {
            Text("Copies template v${Schema.TEMPLATE_VERSION} into your Drive and shares it view-only, ready for KL Travel.", style = MaterialTheme.typography.bodyMedium)
            Field("Trip name", newName, { newName = it }, supporting = "Example: Japan 2027")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DateField("Trip start", newStart, Modifier.weight(1f)) { newStart = it }
                DateField("Trip end", newEnd, Modifier.weight(1f)) { newEnd = it }
            }
            Text("Optional. When set, saving an entry or importing an email dated inside this range sends it to this trip automatically, even if a different trip is active — so each trip's own sheet stays separate. Nothing is written to the sheet itself.", style = MaterialTheme.typography.bodySmall)
            Button(onClick = { vm.createTrip(newName, newStart, newEnd); newName = ""; newStart = ""; newEnd = "" }, enabled = vm.busy == null) { Text("Create trip") }
        }

        SectionCard("Add an existing sheet", step = 2) {
            Text("The sheet needs the template's Events and Lodging tabs, and must be owned by (or shared with) the Google account that runs your script.", style = MaterialTheme.typography.bodyMedium)
            Field("Name (optional)", linkName, { linkName = it })
            Field("Sheet link", link, { link = it })
            Text("You can set its date range afterwards with \"Edit dates\" above.", style = MaterialTheme.typography.bodySmall)
            Button(
                onClick = { vm.addTripFromLink(linkName, link); link = ""; linkName = "" },
                enabled = vm.busy == null
            ) { Text("Add sheet") }
        }

        if (vm.activeTrip != null) {
            SectionCard("Latest rows in ${vm.activeTrip?.name}") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { vm.refreshRecent() }, enabled = vm.busy == null) { Text("Refresh") }
                    // v1.7.62: matches the sheet to the template and fills in whatever it can, reporting
                    // what it couldn't -- see the doc comment on AppViewModel.fixSheet() for the full story.
                    OutlinedButton(onClick = { vm.fixSheet() }, enabled = vm.busy == null) { Text("Fix sheet") }
                }
                Text("Events", style = MaterialTheme.typography.titleSmall)
                if (vm.recentEvents.isEmpty()) Text("Nothing loaded yet.", style = MaterialTheme.typography.bodySmall)
                vm.recentEvents.forEach { r -> Text("${r.getOrElse(0) { "" }}  ${r.getOrElse(1) { "" }}  ${r.getOrElse(4) { "" }}", style = MaterialTheme.typography.bodySmall) }
                Text("Lodging", style = MaterialTheme.typography.titleSmall)
                vm.recentLodging.forEach { r -> Text("${r.getOrElse(2) { "" }} to ${r.getOrElse(4) { "" }}  ${r.getOrElse(0) { "" }}", style = MaterialTheme.typography.bodySmall) }
            }
        }
    }
}

private fun dateRangeLabel(t: Trip): String = when {
    t.startDate.isBlank() && t.endDate.isBlank() -> "No dates set"
    t.endDate.isBlank() -> "From ${t.startDate}"
    t.startDate.isBlank() -> "Until ${t.endDate}"
    else -> "${t.startDate} to ${t.endDate}"
}

@Composable
private fun TripRow(t: Trip, active: Boolean, vm: AppViewModel, ctx: android.content.Context) {
    var editing by rememberSaveable(t.sheetId) { mutableStateOf(false) }
    var start by rememberSaveable(t.sheetId) { mutableStateOf(t.startDate) }
    var end by rememberSaveable(t.sheetId) { mutableStateOf(t.endDate) }
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RadioButton(selected = active, onClick = { vm.selectTrip(t.sheetId) })
            Column(Modifier.weight(1f)) {
                Text(t.name, style = MaterialTheme.typography.titleSmall)
                Text(dateRangeLabel(t), style = MaterialTheme.typography.bodySmall)
            }
            TextButton(onClick = { openUrl(ctx, t.url) }) { Text("Open") }
            TextButton(onClick = { vm.removeTrip(t.sheetId) }) { Text("Remove") }
        }
        TextButton(onClick = { editing = !editing }) { Text(if (editing) "Hide dates" else "Edit dates") }
        if (editing) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DateField("Start date", start, Modifier.weight(1f)) { start = it }
                DateField("End date", end, Modifier.weight(1f)) { end = it }
            }
            Button(onClick = { vm.updateTripDates(t.sheetId, start, end); editing = false }) { Text("Save dates") }
        }
    }
}
