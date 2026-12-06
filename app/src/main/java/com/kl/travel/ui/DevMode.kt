package com.kl.travel.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.kl.travel.BuildConfig

/**
 * 5.2.1 (public launch): developer-only bits (Diagnostics log, ad status line) are hidden in release builds. Always on
 * in debug builds. In a release build, tapping the version line in Planner settings 7 times shows them until the app
 * is closed, so a log can still be shared with support. "Clear sheet" is not part of this: it exists only in debug
 * builds.
 */
object DevMode {
    var on by mutableStateOf(BuildConfig.DEBUG)
        internal set
    private var taps = 0
    const val TAPS = 7

    /** One tap on the version line; returns a message when developer options turn on. */
    fun tap(): String? {
        if (on) return null
        taps++
        if (taps < TAPS) return null
        taps = 0; on = true
        return "Developer options on until you close the app (Diagnostics log)."
    }

    internal fun resetForTests(value: Boolean = BuildConfig.DEBUG) { on = value; taps = 0 }
}
