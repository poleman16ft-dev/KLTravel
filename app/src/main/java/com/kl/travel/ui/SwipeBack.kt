package com.kl.travel.ui

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/** How far a horizontal drag has to travel before it counts as "swipe to go back" rather than an incidental touch. */
private val SWIPE_BACK_THRESHOLD = 80.dp

/**
 * Swipe left or right anywhere on this screen to go back -- the same action as the system back button/gesture
 * (or an on-screen back arrow, where there is one). Meant for a screen that was pushed on top of the main
 * tabs (a detail screen, a settings-style screen reached from a menu, a document viewer...): the main tabs
 * keep their own left/right swipe-between-tabs gesture, so this is never applied there.
 *
 * [onBack] should be exactly what the screen's own BackHandler (if it has one) already does, so swiping and
 * pressing back always agree on where you land.
 */
fun Modifier.swipeBack(enabled: Boolean = true, onBack: () -> Unit): Modifier =
    if (!enabled) this else this.pointerInput(Unit) {
        val threshold = SWIPE_BACK_THRESHOLD.toPx()
        var total = 0f
        detectHorizontalDragGestures(
            onDragStart = { total = 0f },
            onDragCancel = { total = 0f },
            onDragEnd = { if (abs(total) > threshold) onBack() },
        ) { change, dragAmount ->
            change.consume()
            total += dragAmount
        }
    }
