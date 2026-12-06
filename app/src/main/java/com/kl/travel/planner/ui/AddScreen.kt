package com.kl.travel.planner.ui

import androidx.compose.ui.platform.testTag

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.kl.travel.planner.core.Links
import com.kl.travel.planner.core.Schema

@Composable
fun AddScreen(vm: AppViewModel, onOpenTrips: () -> Unit) {
    val ctx = LocalContext.current
    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        val trip = vm.activeTrip
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.weight(1f)) {
                Text(if (vm.editing != null) "Editing in" else "Adding to", style = MaterialTheme.typography.labelMedium)
                Text(trip?.name ?: "No trip selected", style = MaterialTheme.typography.titleMedium)
            }
            if (vm.editing == null) TextButton(onClick = onOpenTrips) { Text(if (trip == null) "Choose trip" else "Change") }
        }
        vm.editing?.let { ed ->
            Text("Editing row ${ed.rowNum} of the ${ed.tab} tab. Save changes that row; nothing new is added.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.testTag("edit_banner"))
        }

        // While editing, an event can switch between Activity and Flight/transport, but not become a stay (or back).
        val editingTab = vm.editing?.tab
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = vm.formKind == FormKind.ACTIVITY, onClick = { vm.chooseKind(FormKind.ACTIVITY) }, label = { Text("Activity") },
                enabled = editingTab == null || editingTab == Schema.TAB_EVENTS)
            FilterChip(selected = vm.formKind == FormKind.TRAVEL, onClick = { vm.chooseKind(FormKind.TRAVEL) }, label = { Text("Flight / transport") },
                enabled = editingTab == null || editingTab == Schema.TAB_EVENTS)
            FilterChip(selected = vm.formKind == FormKind.LODGING, onClick = { vm.chooseKind(FormKind.LODGING) }, label = { Text("Lodging") },
                enabled = editingTab == null || editingTab == Schema.TAB_LODGING)
        }

        when (vm.formKind) {
            FormKind.ACTIVITY -> ActivityForm(vm)
            FormKind.TRAVEL -> EventForm(vm)
            FormKind.LODGING -> LodgingForm(vm)
        }

        if (vm.formProblems.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                vm.formProblems.forEach { Text("• $it", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { vm.saveForm() }, enabled = vm.busy == null, modifier = Modifier.testTag("save_form")) {
                Text(if (vm.editing != null) "Save changes" else "Save to sheet")
            }
            OutlinedButton(onClick = { vm.clearForm() }) { Text(if (vm.editing != null) "Cancel edit" else "Clear") }
        }

        // Maps ideas (Google/Apple) belongs in KL Travel, not here -- removed from KL Planner (King Louie,
        // 2026-09-24: "I made a mistake the Apple maps was for travel app").
        when (vm.formKind) {
            FormKind.ACTIVITY -> {}
            FormKind.TRAVEL -> OutlinedButton(onClick = { openUrl(ctx, vm.flightsLink()) }) { Text("Check flight prices (Google Flights)") }
            FormKind.LODGING -> OutlinedButton(onClick = { openUrl(ctx, vm.hotelsLink()) }) { Text("Check rates (Google)") }
        }
    }
}

@Composable
private fun ActivityForm(vm: AppViewModel) {
    val e = vm.event
    Text("Things you do: dinners, tours, weddings, sights. Save one, then add the next; the date stays put.", style = MaterialTheme.typography.bodySmall)
    DateField("Date", e.date) { vm.updateEvent(e.copy(date = it)) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Field("Start time", e.startTime, { vm.updateEvent(e.copy(startTime = it)) }, Modifier.weight(1f), supporting = "Like 4:25 PM or 1625")
        Field("End time", e.endTime, { vm.updateEvent(e.copy(endTime = it)) }, Modifier.weight(1f), supporting = "optional")
    }
    DropdownField("Type", e.type.ifBlank { "Activity" }, Schema.ACTIVITY_TYPES) { vm.updateEvent(e.copy(type = it)) }
    Field("Title", e.title, { vm.updateEvent(e.copy(title = it)) }, supporting = "Example: Zoo with the kids")
    Field("Location", e.location, { vm.updateEvent(e.copy(location = it)) }, supporting = "Short place name")
    Field("Address", e.address, { vm.updateEvent(e.copy(address = it)) }, supporting = "Full address so Maps can route to it")
    OutlinedButton(onClick = { vm.findPlaceForEvent() }, enabled = vm.busy == null) { Text("Find address from name") }
    Field("Confirmation #", e.confirmation, { vm.updateEvent(e.copy(confirmation = it)) }, supporting = "Booking reference only, never ticket or passport numbers")
    CostFields(e.cost, e.currency, e.paid, vm.showCurrency) { c, cur, p -> vm.updateEvent(e.copy(cost = c, currency = cur, paid = p)) }
    DropdownField("Transport (how you get there)", e.transport, listOf("") + Schema.TRANSPORTS) { vm.updateEvent(e.copy(transport = it)) }
    Field("Notes", e.notes, { vm.updateEvent(e.copy(notes = it)) }, singleLine = false)
}

@Composable
private fun EventForm(vm: AppViewModel) {
    val e = vm.event
    val isFlight = e.type.equals("Flight", true) || e.flightNo.isNotBlank()
    DateField("Date", e.date) { vm.updateEvent(e.copy(date = it)) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Field("Start time", e.startTime, { vm.updateEvent(e.copy(startTime = it)) }, Modifier.weight(1f), supporting = "Like 4:25 PM or 1625")
        Field("End time", e.endTime, { vm.updateEvent(e.copy(endTime = it)) }, Modifier.weight(1f), supporting = "optional")
    }
    DropdownField("Type", e.type, Schema.TRAVEL_TYPES) { vm.updateEvent(e.copy(type = it)) }
    Field("Title", e.title, { vm.updateEvent(e.copy(title = it)) }, supporting = "Example: Dinner with family")
    Field("Location", e.location, { vm.updateEvent(e.copy(location = it)) }, supporting = "Short place name")
    Field("Address", e.address, { vm.updateEvent(e.copy(address = it)) }, supporting = "Full address so Maps can route to it")
    OutlinedButton(onClick = { vm.findPlaceForEvent() }, enabled = vm.busy == null) { Text("Find address from name") }

    if (isFlight) {
        Field("Flight #", e.flightNo, { vm.updateEvent(e.copy(flightNo = it)) }, supporting = "Example: WN1934")
        OutlinedButton(onClick = { vm.lookupFlight() }, enabled = vm.busy == null) { Text("Look up flight details") }
        Field("Seat", e.seat, { vm.updateEvent(e.copy(seat = it)) }, supporting = "Luis 32A / Sabrina 32B")
        Field("Aircraft", e.aircraft, { vm.updateEvent(e.copy(aircraft = it)) })
        DropdownField("Cabin", e.cabin, listOf("") + Schema.CABINS) { vm.updateEvent(e.copy(cabin = it)) }
    } else {
        OutlinedButton(onClick = { vm.updateEvent(e.copy(type = "Flight")) }) { Text("This is a flight") }
    }
    Field("Confirmation #", e.confirmation, { vm.updateEvent(e.copy(confirmation = it)) }, supporting = "Booking reference only, never ticket or passport numbers")
    CostFields(e.cost, e.currency, e.paid, vm.showCurrency) { c, cur, p -> vm.updateEvent(e.copy(cost = c, currency = cur, paid = p)) }
    DropdownField("Transport (how you get there)", e.transport, listOf("") + Schema.TRANSPORTS) { vm.updateEvent(e.copy(transport = it)) }
    Field("Notes", e.notes, { vm.updateEvent(e.copy(notes = it)) }, singleLine = false)
}

@Composable
private fun LodgingForm(vm: AppViewModel) {
    val ctx = LocalContext.current
    val l = vm.lodging
    Field("Lodging name", l.name, { vm.updateLodging(l.copy(name = it)) }, supporting = "Example: Hotel Indigo, or a host/campground name")
    DropdownField("Type", l.type.ifBlank { "Hotel" }, Schema.LODGING_TYPES) { vm.updateLodging(l.copy(type = it)) }
    OutlinedButton(onClick = { vm.findPlaceForLodging() }, enabled = vm.busy == null) { Text("Find address and phone") }
    Field("Address", l.address, { vm.updateLodging(l.copy(address = it)) })
    DateField("Check-in date", l.checkInDate) { vm.updateLodging(l.copy(checkInDate = it)) }
    Field("Check-in time", l.checkInTime, { vm.updateLodging(l.copy(checkInTime = it)) }, supporting = "Blank means 3:00 PM")
    DateField("Check-out date", l.checkOutDate) { vm.updateLodging(l.copy(checkOutDate = it)) }
    Field("Check-out time", l.checkOutTime, { vm.updateLodging(l.copy(checkOutTime = it)) }, supporting = "Blank means 12:00 PM")
    Field("Confirmation #", l.confirmation, { vm.updateLodging(l.copy(confirmation = it)) })
    Field("Phone", l.phone, { vm.updateLodging(l.copy(phone = it)) }, keyboard = KeyboardType.Phone, supporting = "Include the country code")
    CostFields(l.cost, l.currency, l.paid, vm.showCurrency) { c, cur, p -> vm.updateLodging(l.copy(cost = c, currency = cur, paid = p)) }
    Field("Notes", l.notes, { vm.updateLodging(l.copy(notes = it)) }, singleLine = false)
    // v1.7.60: the shared sheet template added a Website column for "Manage booking" links (King Louie,
    // 2026-10-08). Leave blank for a chain the app already recognizes (Marriott, Hilton, Hyatt, IHG...);
    // fill it in for an independent property, same rule the template's own help text documents -- a filled
    // -in website always wins, even over a recognized chain.
    Field("Website", l.website, { vm.updateLodging(l.copy(website = it)) }, supporting = "Leave blank for a recognized chain -- the app finds the right page on its own")
    OutlinedButton(onClick = { openUrl(ctx, Links.manageBookingUrl(l.name, l.website)) }, enabled = l.name.isNotBlank()) { Text("Manage booking") }
}
