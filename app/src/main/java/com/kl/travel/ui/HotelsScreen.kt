package com.kl.travel.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kl.travel.data.HotelEntity
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HotelsScreen(vm: TravelViewModel, pad: PaddingValues) {
    val hotels by vm.hotels.collectAsState()
    Column(Modifier.padding(pad)) {
        TopAppBar(title = { Text("Lodging") })
        if (hotels.isEmpty()) {
            Text("No lodging yet. Fill the Lodging tab in your sheet and sync.", Modifier.padding(24.dp), style = MaterialTheme.typography.bodyMedium)
            return@Column
        }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(hotels) { HotelCard(it, vm) }
        }
    }
}

@Composable
private fun HotelCard(h: HotelEntity, vm: TravelViewModel) {
    val ctx = LocalContext.current
    val inDate = LocalDate.parse(h.checkInDate); val outDate = LocalDate.parse(h.checkOutDate)
    // 5.14.1: no check-in time on the sheet = the same time the Timeline uses (after a late landing that day).
    val all by vm.items.collectAsState()
    val inAt = h.checkInTime?.let { inDate.atTime(LocalTime.parse(it)) } ?: com.kl.travel.data.TripBuilder.lateCheckIn(all, inDate)
    val outAt = outDate.atTime(LocalTime.parse(h.checkOutTime ?: "12:00"))
    val now = LocalDateTime.now()
    val nights = ChronoUnit.DAYS.between(inDate, outDate)
    val status = when {
        now.isAfter(outAt) -> "Past stay"
        now.isAfter(inAt) -> "Staying now · checkout ${outAt.format(TIME_FMT)}"
        else -> "Check-in in ${fmtMinutes(java.time.Duration.between(now, inAt).toMinutes())}"
    }
    // 5.12.0: a stay you've checked out of folds into one closed row; tap it to open it again.
    var open by androidx.compose.runtime.saveable.rememberSaveable(h.id) { mutableStateOf(false) }
    if (now.isAfter(outAt) && !open) {
        Card(onClick = { open = true }, modifier = Modifier.fillMaxWidth().testTag("finished_stay_${h.id}"),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.CheckCircle, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.tertiary)
                Spacer(Modifier.width(8.dp))
                Text(h.name, Modifier.weight(1f), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Checked out ${outAt.format(DAY_FMT)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Icon(Icons.Filled.ExpandMore, "Show", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        return
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (now.isAfter(outAt)) TextButton(onClick = { open = false }, modifier = Modifier.align(Alignment.End).testTag("fold_stay_${h.id}")) {
                Icon(Icons.Filled.ExpandLess, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("Fold")
            }
            PlacePhoto(h.name, h.address, noun = "lodging")
            Text(h.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(status, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.tertiary)
            Text("Check-in: ${inAt.format(DAY_FMT)}, ${inAt.format(TIME_FMT)}" + if (h.checkInTime == null) (if (inAt.toLocalTime() == LocalTime.of(15, 0)) " (default)" else " (after your flight lands)") else "")
            Text("Check-out: ${outAt.format(DAY_FMT)}, ${outAt.format(TIME_FMT)}" + if (h.checkOutTime == null) " (default)" else "")
            Text("$nights night" + if (nights == 1L) "" else "s", style = MaterialTheme.typography.bodySmall)
            if (h.confirmation.isNotBlank()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Reservation #: ")
                    Text(h.confirmation, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                    IconButton(onClick = { ctx.copyText("Reservation #", h.confirmation) }) { Icon(Icons.Filled.ContentCopy, "Copy") }
                }
            } else Text("Reservation #: not in sheet yet", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            h.cost?.let { Text("Cost: ${vm.costText(it, h.currency, h.paid)}" + if (h.paid.isNotBlank()) " · paid" else "") }
            if (h.notes.isNotBlank()) Text(h.notes, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (h.address.isNotBlank()) OutlinedButton(onClick = { ctx.navigateTo(h.address, "d") }) { Icon(Icons.Filled.Navigation, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("Directions") }
                if (h.phone.isNotBlank()) OutlinedButton(onClick = { ctx.dial(h.phone) }) { Icon(Icons.Filled.Call, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("Call") }
            }
            val site = com.kl.travel.net.Hotels.forHotel(h.name, h.website)
            OutlinedButton(onClick = { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(site.url))) }) {
                Icon(Icons.Filled.Hotel, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("Manage booking on ${site.name}")
            }
            ConfirmShotsCard(vm, com.kl.travel.data.ConfirmShots.key(h), "booking")   // 5.5.0
        }
    }
}
