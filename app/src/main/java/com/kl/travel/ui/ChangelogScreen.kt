package com.kl.travel.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kl.travel.data.Changelog

/**
 * Settings > About > What's new: the bundled CHANGELOG.md (assets/CHANGELOG.md), so what changed in this and
 * every past version is always on the phone itself -- no repo, no internet connection needed.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChangelogScreen(pad: PaddingValues, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val entries = remember {
        val text = runCatching { ctx.assets.open("CHANGELOG.md").bufferedReader().use { it.readText() } }.getOrDefault("")
        Changelog.parse(text)
    }
    Column(Modifier.padding(pad).swipeBack(onBack = onClose)) {
        TopAppBar(
            title = { Text("What's new") },
            navigationIcon = { IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
        )
        if (entries.isEmpty()) {
            Text("Couldn't load the change history.", Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium)
            return@Column
        }
        Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            entries.forEach { e ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(e.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            if (e.date.isNotBlank()) Text(e.date, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        e.lines.forEach { line -> Text("•  $line", style = MaterialTheme.typography.bodySmall) }
                    }
                }
            }
        }
    }
}
