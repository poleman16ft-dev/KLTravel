package com.kl.travel.planner.ui

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.media.RingtoneManager
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.platform.testTag
import com.kl.travel.ui.safeTop
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

/** Which Planner screen to show. The order matches the old standalone app's tabs (Add, Inbox, Trips,
 *  Settings) so [AppViewModel.goToTab] still means the same thing. */
enum class PlannerPage(val label: String) {
    ADD("Add to trip"), INBOX("Email import"), TRIPS("Create & fix trips"), SETTINGS("Planner settings");

    companion object { fun fromTab(i: Int): PlannerPage? = entries.getOrNull(i) }
}

/** One Planner screen, with its progress bar, laid out inside the space Travel's scaffold leaves free. */
@Composable
fun PlannerPageContent(vm: AppViewModel, page: PlannerPage, pad: PaddingValues, onOpenTrips: () -> Unit) {
    // Travel's trip list is the source of truth; pick up anything added or switched on the Travel side.
    LaunchedEffect(page) { vm.refreshTripsFromTravel() }
    Surface(Modifier.padding(pad).fillMaxSize()) {
        // 5.3.1: no top bar on these pages, so keep their first line out from under the status bar / cutout.
        Column(Modifier.safeTop().testTag("planner_page")) {
        Column {
            if (vm.busy != null) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(vm.busy ?: "", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            }
            when (page) {
                PlannerPage.ADD -> AddScreen(vm, onOpenTrips = onOpenTrips)
                PlannerPage.INBOX -> InboxScreen(vm)
                PlannerPage.TRIPS -> TripsScreen(vm)
                PlannerPage.SETTINGS -> SettingsScreen(vm)
            }
        }
        }
    }
}

/** The pick-a-match and "Fix sheet" report dialogs; shown from the app root so they appear wherever the
 *  Planner screen that raised them was opened from. */
@Composable
fun PlannerDialogs(vm: AppViewModel) {
    vm.pick?.let { PickDialog(it) { vm.pick = null } }
    vm.fixReport?.let { FixReportDialog(it) { vm.fixReport = null } }
}

/** Shows the Planner's status messages (save confirmations, errors, "tap Fix token"...) in the app's
 *  snackbar and buzzes/chimes so nothing needing attention is missed with the phone in a pocket. */
@Composable
fun PlannerSnackEffect(vm: AppViewModel, snackbar: SnackbarHostState) {
    val ctx = LocalContext.current
    LaunchedEffect(vm.snack) {
        vm.snack?.let {
            alertUser(ctx)
            snackbar.showSnackbar(it)
            vm.snack = null
        }
    }
}

/** Buzzes and plays the default notification sound. Best-effort: some phones have no vibrator and Do Not
 *  Disturb can silence the sound, and neither should ever crash the app. VIBRATE is an install-time
 *  permission, so this needs no runtime prompt. */
private fun alertUser(ctx: Context) {
    // Robolectric (unit tests) fakes a MediaPlayer that keeps the main looper busy, so Compose tests never
    // see the app go idle -- and a test run has no phone to buzz anyway.
    if (Build.FINGERPRINT == "robolectric") return
    try {
        val vibrator = if (Build.VERSION.SDK_INT >= 31) {
            (ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            ctx.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }
        vibrator.vibrate(VibrationEffect.createOneShot(250, VibrationEffect.DEFAULT_AMPLITUDE))
    } catch (e: Exception) { /* no vibrator, or the OS refused */ }
    try {
        val uri = RingtoneManager.getActualDefaultRingtoneUri(ctx, RingtoneManager.TYPE_NOTIFICATION)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        RingtoneManager.getRingtone(ctx, uri)?.play()
    } catch (e: Exception) { /* best effort */ }
}
