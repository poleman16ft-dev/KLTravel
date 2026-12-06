package com.kl.travel.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag

/**
 * 5.3.1 (Play Console: edge-to-edge on Android 15+, forced by targetSdk 36). The app draws behind the status bar,
 * navigation bar and camera cutout; these keep content out from under them:
 *  - [SafeSides] wraps the whole app and takes the left/right insets (landscape cutout, 3-button nav on the side),
 *    so no screen has to. Top bars and the bottom navigation then only add their own top/bottom inset.
 *  - [safeTop] is for screens with no top bar (More, Group, the Planner pages): their first line would otherwise sit
 *    under the status bar or cutout.
 * Top bars (TopAppBar) and the bottom NavigationBar handle the status and navigation bars themselves.
 */
@Composable
fun SafeSides(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)).testTag(SAFE_SIDES_TAG)) { content() }
}

@Composable
fun Modifier.safeTop(): Modifier = windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))

const val SAFE_SIDES_TAG = "safe_sides"
