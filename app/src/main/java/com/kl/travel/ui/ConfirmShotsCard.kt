package com.kl.travel.ui

import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ConfirmationNumber
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.kl.travel.data.ConfirmShots
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 5.5.0: "Confirmation screenshots" on an event's detail screen and on each Lodging card. Add booking confirmations,
 * boarding passes, tickets or QR codes from the gallery (Android's photo picker: no permission needed), see them as
 * thumbnails, tap one for full screen (pinch or double-tap to zoom, swipe between them, screen at full brightness so
 * a QR code scans), or delete one. Kept on this phone only (data/ConfirmShots.kt).
 */
@Composable
internal fun ConfirmShotsCard(vm: TravelViewModel, key: String, what: String) {
    val tick = vm.shotsTick
    val trip = vm.prefs.activeTripId
    val files = remember(key, tick, trip) { vm.shotsFor(key) }
    var viewing by remember { mutableStateOf<Int?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(ConfirmShots.MAX_PER_ITEM)) { uris ->
        vm.addShots(key, uris)
    }
    Card(Modifier.fillMaxWidth().testTag("confirm_shots")) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.ConfirmationNumber, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text("Confirmation screenshots", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                if (files.isNotEmpty()) Text("${files.size}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("confirm_shots_count"))
            }
            if (files.isEmpty()) {
                Text("Add a screenshot of the $what confirmation, ticket, boarding pass or QR code, so it's right here even with no signal. " +
                    "Kept on this phone only.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    itemsIndexed(files, key = { _, f -> f.name }) { i, f -> ShotThumb(f) { viewing = i } }
                }
            }
            OutlinedButton(
                onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                enabled = files.size < ConfirmShots.MAX_PER_ITEM, modifier = Modifier.testTag("confirm_shots_add"),
            ) {
                Icon(Icons.Filled.AddPhotoAlternate, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                Text(when {
                    files.isEmpty() -> "Add screenshot"
                    files.size >= ConfirmShots.MAX_PER_ITEM -> "${ConfirmShots.MAX_PER_ITEM} is the most for one item"
                    else -> "Add more"
                })
            }
        }
    }
    viewing?.let { start ->
        if (files.isEmpty()) viewing = null
        else ShotViewer(files, start.coerceAtMost(files.lastIndex), onDelete = { vm.deleteShot(it) }, onClose = { viewing = null })
    }
}

@Composable
private fun ShotThumb(f: File, onClick: () -> Unit) {
    val bmp by produceState<ImageBitmap?>(null, f) { value = withContext(Dispatchers.IO) { ConfirmShots.thumb(f)?.asImageBitmap() } }
    Box(
        Modifier.size(width = 96.dp, height = 132.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClickLabel = "View screenshot", onClick = onClick).testTag("confirm_shot_thumb"),
    ) {
        // Top of the screenshot: where the airline, hotel or booking details usually are.
        bmp?.let { Image(it, "Confirmation screenshot", Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = Alignment.TopCenter) }
    }
}

@Composable
private fun ShotViewer(files: List<File>, start: Int, onDelete: (File) -> Unit, onClose: () -> Unit) {
    var askDelete by remember { mutableStateOf<File?>(null) }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        // Full brightness while a confirmation is up, so a QR code or barcode scans at the gate.
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        DisposableEffect(window) {
            window?.attributes = window?.attributes?.apply { screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_FULL }
            onDispose { }
        }
        val pager = rememberPagerState(start) { files.size }
        var zoomed by remember { mutableStateOf(false) }
        Box(Modifier.fillMaxSize().background(Color.Black).testTag("confirm_shot_viewer")) {
            HorizontalPager(pager, Modifier.fillMaxSize(), userScrollEnabled = !zoomed, key = { files[it].name }) { page ->
                ZoomableShot(files[page]) { zoomed = it }
            }
            Row(
                Modifier.fillMaxWidth().safeDrawingPadding().padding(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onClose) { Icon(Icons.Filled.Close, "Close", tint = Color.White) }
                Text("${pager.currentPage + 1} of ${files.size}", color = Color.White, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                IconButton(onClick = { askDelete = files[pager.currentPage] }, modifier = Modifier.testTag("confirm_shot_delete")) {
                    Icon(Icons.Filled.Delete, "Delete this screenshot", tint = Color.White)
                }
            }
        }
    }
    askDelete?.let { f ->
        AlertDialog(
            onDismissRequest = { askDelete = null },
            title = { Text("Delete this screenshot?") },
            text = { Text("It's only on this phone, so it can't be brought back.") },
            confirmButton = { TextButton(onClick = { askDelete = null; onDelete(f) }, modifier = Modifier.testTag("confirm_shot_delete_yes")) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { askDelete = null }) { Text("Keep") } },
        )
    }
}

@Composable
private fun ZoomableShot(f: File, onZoomed: (Boolean) -> Unit) {
    val bmp by produceState<ImageBitmap?>(null, f) { value = withContext(Dispatchers.IO) { ConfirmShots.thumb(f, ConfirmShots.MAX_PX)?.asImageBitmap() } }
    var scale by remember(f) { mutableFloatStateOf(1f) }
    var offset by remember(f) { mutableStateOf(Offset.Zero) }
    fun set(s: Float, o: Offset) { scale = s.coerceIn(1f, 6f); offset = if (scale == 1f) Offset.Zero else o; onZoomed(scale > 1f) }
    Box(
        Modifier.fillMaxSize()
            .pointerInput(f) { detectTapGestures(onDoubleTap = { if (scale > 1f) set(1f, Offset.Zero) else set(2.5f, Offset.Zero) }) }
            // Two fingers (or once zoomed in) pan and zoom here; one finger at normal size is left to the pager, so
            // swiping to the next screenshot still works.
            .pointerInput(f) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val ev = awaitPointerEvent()
                        if (ev.changes.count { it.pressed } >= 2 || scale > 1f) {
                            set(scale * ev.calculateZoom(), offset + ev.calculatePan())
                            ev.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (ev.changes.any { it.pressed })
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        bmp?.let {
            Image(it, "Confirmation screenshot", Modifier.fillMaxSize().graphicsLayer {
                scaleX = scale; scaleY = scale; translationX = offset.x; translationY = offset.y
            }, contentScale = ContentScale.Fit)
        } ?: CircularProgressIndicator(color = Color.White)
    }
}
