package com.kl.travel.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.kl.travel.data.CheckItem
import com.kl.travel.data.Checklist

/** More > Packing list: a packing / to-do list for the trip that's open, kept on the phone and in Backup. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChecklistScreen(vm: TravelViewModel, pad: PaddingValues) {
    val tripId = vm.prefs.activeTripId
    var items by remember(tripId) { mutableStateOf(vm.prefs.checklist(tripId)) }
    fun save(v: List<CheckItem>) { items = v; vm.prefs.setChecklist(tripId, v) }
    var newText by remember { mutableStateOf("") }
    Column(Modifier.padding(pad).fillMaxSize()) {
        TopAppBar(title = { Text("Packing list") })
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(vm.activeTrip?.name?.let { "For $it" } ?: "For this trip", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            val done = items.count { it.done }
            if (items.isNotEmpty()) {
                Text("$done of ${items.size} done", style = MaterialTheme.typography.labelLarge)
                LinearProgressIndicator(progress = { done.toFloat() / items.size }, modifier = Modifier.fillMaxWidth())
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(newText, { newText = it }, label = { Text("Add an item") }, singleLine = true,
                    modifier = Modifier.weight(1f).testTag("check_new"))
                Button(onClick = { if (newText.isNotBlank()) { save(items + CheckItem(newText.trim())); newText = "" } },
                    enabled = newText.isNotBlank(), modifier = Modifier.testTag("check_add")) { Text("Add") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { save(Checklist.withStarter(items)) }, modifier = Modifier.testTag("check_starter")) { Text("Add common items") }
                if (done > 0) OutlinedButton(onClick = { save(items.filterNot { it.done }) }) { Text("Remove done") }
            }
        }
        if (items.isEmpty()) Text("Nothing on the list yet. Add your own items or tap \"Add common items\".",
            Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp)) {
            itemsIndexed(items) { i, it ->
                Row(Modifier.fillMaxWidth().testTag("check_row_$i"), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(it.done, { v -> save(items.mapIndexed { j, x -> if (j == i) x.copy(done = v) else x }) })
                    Text(it.text, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge,
                        textDecoration = if (it.done) TextDecoration.LineThrough else null)
                    IconButton(onClick = { save(items.filterIndexed { j, _ -> j != i }) }) { Icon(Icons.Filled.Close, "Remove ${it.text}") }
                }
            }
        }
    }
}
