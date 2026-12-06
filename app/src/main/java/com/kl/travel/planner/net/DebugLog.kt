package com.kl.travel.planner.net

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.kl.travel.BuildConfig
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** A small in-memory, timestamped log of what the app is actually doing -- not just network calls (the
 *  sheet bridge setup, the Places-key automation, flight lookups, place searches, the Claude AI email
 *  fallback, IMAP fetching -- v1.7.30), but, per King Louie's follow-up "everything in the app should be
 *  on the debug" (v1.7.31), every user action that can plausibly need troubleshooting: every async action
 *  in the app is logged generically at start/finish by AppViewModel's shared task() helper, and the local,
 *  non-network actions that don't go through task() (trip select/remove, settings changes, refused guard
 *  clauses like "no trip selected" or "give the trip a name") log directly at their own call sites. Not
 *  logged on purpose: per-keystroke field edits (typing into a key or name field) -- logging every
 *  character would flood the line cap almost instantly and bury everything actually useful. So when a
 *  problem can't be reproduced from here, the user can copy the log and paste it into chat instead of us
 *  re-guessing from a single screenshot of the final error each time. Capped so it can't grow forever; in
 *  memory only (cleared on app restart, and by "Clear log") since it's a troubleshooting aid, not a durable
 *  record. Never holds a full secret -- see mask(). */
object DebugLog {
    private const val MAX_LINES = 400
    private val lines = ArrayDeque<String>()
    private val stamp = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    // King Louie reported the on-screen Diagnostics preview in Settings "is not displaying updates"
    // (2026-09-24): confirmed the log buffer itself was fine, but nothing about it was Compose state, so
    // `text()` only ever showed whatever was logged as of the last unrelated recomposition of that screen --
    // e.g. just the one line already in the buffer when Settings first appeared, never the dozens of lines
    // logged afterward while the user stayed on that screen watching an action run. This counter is
    // Compose-observable state that changes on every log()/clear(); AppViewModel.debugLogText() reads it
    // before returning the text so any composable that calls it (SettingsScreen's Diagnostics preview)
    // automatically recomposes whenever a new line comes in, live, without needing to navigate away and back.
    var revision by mutableStateOf(0)
        private set

    @Synchronized
    fun log(line: String) {
        lines.addLast("${stamp.format(Date())}  $line")
        while (lines.size > MAX_LINES) lines.removeFirst()
        revision++
    }

    // This buffer lives only in memory and is wiped every time the app process restarts (see the class doc),
    // so every line currently in it was logged by the exact build that's running right now -- stamping the
    // version here (rather than per-line) is enough, and means a pasted log is never ambiguous about which
    // version produced it (King Louie flagged this ambiguity from a real log on 2026-09-23).
    private fun versionHeader(): String = "App v${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})"

    @Synchronized
    fun text(): String = if (lines.isEmpty())
        "${versionHeader()}\n(empty -- nothing logged yet this app run. Trigger the problem again, then come back and copy the log.)"
    else "${versionHeader()}\n${lines.joinToString("\n")}"

    @Synchronized
    fun clear() { lines.clear(); revision++ }

    /** Never put a full secret in the log -- just enough to tell two values apart across attempts
     *  (e.g. "did the token actually change between retries?") without exposing the real value. */
    fun mask(secret: String): String =
        if (secret.length <= 8) "*".repeat(secret.length) else "${secret.take(4)}…${secret.takeLast(4)} (${secret.length} chars)"
}
