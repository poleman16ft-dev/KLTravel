package com.kl.travel.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kl.travel.data.MasterConfig
import com.kl.travel.data.Prefs
import com.kl.travel.planner.ui.AppViewModel

internal const val MASTER_SIGN_IN_TAG = "master_sign_in"
internal const val MASTER_CHECK_TAG = "master_check"
internal const val MASTER_STATUS_TAG = "master_status"
internal const val MASTER_OPEN_TAG = "master_open"

/**
 * 5.6.0: the "Your saved setup" card -- first thing in setup (before any key is asked for) and in Travel settings.
 * [inSetup] = the setup wizard's version (Sign in with Google first; Check comes after).
 */
@Composable
internal fun MasterConfigCard(planner: AppViewModel, prefs: Prefs, inSetup: Boolean) {
    val ctx = LocalContext.current
    val signedIn = planner.googleAccountEmail.isNotBlank()
    val id = remember(planner.masterConfigStatus, planner.masterConfigTick) { prefs.masterConfigId }
    Card(Modifier.fillMaxWidth().testTag("master_card"),
        colors = if (inSetup) CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer) else CardDefaults.cardColors()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(if (inSetup) "Set up before? Load it from Google" else MasterConfig.SHEET_NAME, fontWeight = FontWeight.Bold)
            Text(
                "Sign in with Google and KL Travel looks in your Google Drive for your own private \"${MasterConfig.SHEET_NAME}\" sheet " +
                    "(it makes one if you don't have it). Anything saved there is filled in for you, so setup only asks for what's still " +
                    "missing. What you type here is never replaced, and KL Travel keeps working without the sheet.",
                style = MaterialTheme.typography.bodySmall,
            )
            if (signedIn) Text("Signed in as ${planner.googleAccountEmail}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
            if (planner.masterConfigBusy) Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp); Spacer(Modifier.width(8.dp)); Text("Checking your sheet...")
            }
            planner.masterConfigStatus?.let { Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag(MASTER_STATUS_TAG)) }
            if (!signedIn) Button(onClick = { planner.signInForMasterConfig() }, enabled = !planner.masterConfigBusy,
                modifier = Modifier.fillMaxWidth().testTag(MASTER_SIGN_IN_TAG)) { Text("Sign in with Google") }
            else OutlinedButton(onClick = { planner.syncMasterConfig(overwrite = !inSetup) }, enabled = !planner.masterConfigBusy,
                modifier = Modifier.fillMaxWidth().testTag(MASTER_CHECK_TAG)) { Text("Check my setup sheet") }
            if (!inSetup && signedIn) Text("Check my setup sheet uses the sheet's values, even where this phone already has one.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (id.isNotBlank()) TextButton(onClick = { ctx.openInBrowser("https://docs.google.com/spreadsheets/d/$id/edit") },
                modifier = Modifier.testTag(MASTER_OPEN_TAG)) { Text("Open my ${MasterConfig.SHEET_NAME}") }
        }
    }
}
