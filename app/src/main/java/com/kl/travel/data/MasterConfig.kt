package com.kl.travel.data

/**
 * 5.6.0 (King Louie's "KL standard setup": "The master sheet should be made for each user saved in their own Google.
 * If the sheet is missing make one" -- "This is something the app should do").
 *
 * Every person's own Google Drive holds one private spreadsheet called "KL Master Config" (tabs: Projects, Keys,
 * Accounts, and one tab per app named exactly like the app, with Setting/Value rows). KL Travel signs in with Google,
 * finds that sheet (or makes it, private, if there isn't one), then:
 *  - fills only the app's BLANK settings from its own "KL Travel" tab (never overwrites what was typed here), and
 *  - writes what the app already knows into the sheet's BLANK cells (never overwrites what's in the sheet).
 * "Check my setup sheet" (Travel settings) is the one thing that lets the sheet's values replace the app's.
 *
 * Keys (the Google Maps key, the flight key) go only in the app's own tab, never in Projects, Keys or Accounts.
 * This file is the plain logic (tested without a network); planner/net/MasterConfigClient.kt does the Google calls.
 */
object MasterConfig {
    const val SHEET_NAME = "KL Master Config"
    const val APP_TAB = "KL Travel"
    const val APP_NAME = "KL Travel"

    val PROJECTS_HEADERS = listOf("App", "Package name", "Version", "SHA-1", "Web address", "Cloud project ID", "Play status", "Notes")
    val KEYS_HEADERS = listOf("Key name", "Used by", "Restrictions", "Value")
    val ACCOUNTS_HEADERS = listOf("Account", "Type", "Name", "Google account")
    /** What Keys says about KL Travel's keys: names and restrictions only, never a key itself. */
    val KEYS_ROWS = listOf(
        listOf("Google Maps key", APP_NAME, "Routes API, Maps JavaScript API, Places API (New); restrict to the app", "(stored in the KL Travel tab, not here)"),
        listOf("Flight status key", APP_NAME, "AeroDataBox (RapidAPI) or aviationstack account key", "(stored in the KL Travel tab, not here)"),
    )
    const val NOTES = "Keep this sheet Restricted (private). KL Travel reads its own tab after Sign in with Google."

    /** The app tab's settings, in order (the standard eight first, then KL Travel's own). */
    const val GOOGLE_ACCOUNT = "google_account"
    const val PROJECT_NAME = "project_name"
    const val PROJECT_ID = "project_id"
    const val PACKAGE_NAME = "package_name"
    const val SHA1 = "sha1"
    const val API_KEY = "api_key"
    const val WEB_ADDRESS = "web_address"
    const val NOTES_KEY = "notes"
    const val FLIGHT_PROVIDER = "flight_provider"
    const val FLIGHT_KEY = "flight_key"
    const val VERSION = "version"
    val SETTINGS = listOf(GOOGLE_ACCOUNT, PROJECT_NAME, PROJECT_ID, PACKAGE_NAME, SHA1, API_KEY, WEB_ADDRESS, NOTES_KEY, FLIGHT_PROVIDER, FLIGHT_KEY, VERSION)
    private val PROVIDERS = setOf("aerodatabox", "aviationstack")

    /** What this install knows, for the sheet's blank cells. Blank values are left out. */
    fun known(
        email: String, packageName: String, sha1: String, mapsKey: String, flightProvider: String, flightKey: String,
        version: String, projectId: String = "",
    ): Map<String, String> = linkedMapOf(
        GOOGLE_ACCOUNT to email, PROJECT_NAME to APP_NAME, PROJECT_ID to projectId, PACKAGE_NAME to packageName, SHA1 to sha1,
        API_KEY to mapsKey, WEB_ADDRESS to WebLink.BASE, NOTES_KEY to NOTES,
        FLIGHT_PROVIDER to if (flightKey.isNotBlank()) flightProvider else "", FLIGHT_KEY to flightKey, VERSION to version,
    ).filterValues { it.isNotBlank() }

    /** The app tab's rows (A:B) as setting -> value. Header row and unknown/blank names are skipped. */
    fun parse(rows: List<List<String>>): Map<String, String> = buildMap {
        rows.forEach { r ->
            val k = r.getOrNull(0)?.trim()?.lowercase().orEmpty()
            if (k.isNotEmpty() && k != "setting") put(k, r.getOrNull(1)?.trim().orEmpty())
        }
    }

    /** One app setting the sheet can fill. [current] is what the app has now; [apply] saves a new value. */
    class Field(val setting: String, val label: String, val current: String, val valid: (String) -> Boolean, val apply: (String) -> Unit)

    /** The app fields KL Travel reads back from its tab. */
    fun fields(p: Prefs, mapsKeyValid: (String) -> Boolean): List<Field> = listOf(
        Field(API_KEY, "Google Maps key", p.mapsKey, mapsKeyValid) { p.mapsKey = it },
        Field(FLIGHT_KEY, "Flight updates key", p.flightKey, { it.length >= 8 }) { p.flightKey = it },
        Field(FLIGHT_PROVIDER, "Flight data provider", if (p.flightKey.isBlank()) "" else p.flightProvider, { it in PROVIDERS }) { p.flightProvider = it },
    )

    /** Copies sheet values into the app: only blank app fields, unless [overwrite] ("Check my setup sheet").
     *  Returns the labels that changed. Values that don't look right (a broken key) are never used. */
    fun applyToApp(sheet: Map<String, String>, fields: List<Field>, overwrite: Boolean): List<String> = fields.mapNotNull { f ->
        val v = sheet[f.setting]?.trim().orEmpty()
        when {
            v.isEmpty() || !f.valid(v) || v == f.current -> null
            f.current.isNotBlank() && !overwrite -> null
            else -> { f.apply(v); f.label }
        }
    }

    /** Cells to write in the app tab: blank values get the app's, missing settings get a new row. Never overwrites.
     *  Returns (A1 range, row) pairs, 1-based rows, for a values batch update. [rows] is the tab as read (A:B). */
    fun tabWrites(tab: String, rows: List<List<String>>, known: Map<String, String>): List<Pair<String, List<String>>> {
        val out = mutableListOf<Pair<String, List<String>>>()
        val q = quote(tab)
        if (rows.isEmpty()) out += "$q!A1:B1" to listOf("Setting", "Value")
        var next = maxOf(rows.size, 1) + 1
        val have = rows.mapIndexed { i, r -> r.getOrNull(0)?.trim()?.lowercase().orEmpty() to i }.filter { it.first.isNotEmpty() }.toMap()
        known.forEach { (k, v) ->
            val i = have[k]
            when {
                i == null -> { out += "$q!A$next:B$next" to listOf(k, v); next++ }
                rows[i].getOrNull(1).isNullOrBlank() -> out += "$q!B${i + 1}" to listOf(v)
            }
        }
        return out
    }

    /** Cells to write on Projects for this app's row: its blank cells, plus Version when the installed one is newer. */
    fun projectsWrites(rows: List<List<String>>, packageName: String, version: String, sha1: String, projectId: String): List<Pair<String, List<String>>> {
        val mine = listOf(APP_NAME, packageName, version, sha1, WebLink.BASE, projectId, "", "Android app + shareable web trip page")
        val out = mutableListOf<Pair<String, List<String>>>()
        if (rows.isEmpty()) out += "Projects!A1:H1" to PROJECTS_HEADERS
        val i = rows.indexOfFirst { r -> r.getOrNull(0)?.trim().equals(APP_NAME, true) || r.getOrNull(1)?.trim() == packageName }
        if (i < 0) {
            val n = maxOf(rows.size, 1) + 1
            out += "Projects!A$n:H$n" to mine
            return out
        }
        val row = rows[i]
        mine.forEachIndexed { c, v ->
            val cur = row.getOrNull(c)?.trim().orEmpty()
            val col = ('A' + c)
            if (v.isNotBlank() && (cur.isEmpty() || (c == 2 && newer(v, cur)))) out += "Projects!$col${i + 1}" to listOf(v)
        }
        return out
    }

    /** "5.6.0" newer than "5.5.3"? Non-numeric parts count as 0. */
    fun newer(a: String, b: String): Boolean {
        val x = a.split('.').map { it.toIntOrNull() ?: 0 }; val y = b.split('.').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(x.size, y.size)) { val d = x.getOrElse(i) { 0 } - y.getOrElse(i) { 0 }; if (d != 0) return d > 0 }
        return false
    }

    fun quote(tab: String) = "'" + tab.replace("'", "''") + "'"

    /** A plain-language message for a failed Google call. [api] is "Sheets" or "Drive". */
    fun explain(code: Int, body: String, api: String, email: String): String {
        val b = body.lowercase()
        val who = email.ifBlank { "this Google account" }
        return when {
            code == 0 -> "No internet right now. KL Travel keeps working as it is; tap \"Check my setup sheet\" later."
            code == 401 -> "Your Google sign-in has expired. Tap \"Sign in with Google\" again."
            "service_disabled" in b || "has not been used" in b || "it is disabled" in b ->
                "The Google $api API isn't turned on for KL Travel's Google Cloud project. Turn it on (Google Cloud > APIs & Services > Library > " +
                    "Google $api API > Enable), wait a minute, then tap \"Check my setup sheet\"."
            "insufficient" in b || "scope" in b ->
                "Google didn't give KL Travel permission to see your sheets. Tap \"Sign in with Google\" again and allow access to Google Sheets and Drive."
            code == 403 || code == 404 ->
                "Your KL Master Config isn't shared with $who. Sign in with the Google account that owns it (wrong account?), " +
                    "or open the sheet in Google Sheets and share it with $who."
            code == 429 -> "Google is busy. Try \"Check my setup sheet\" again in a minute."
            else -> "Couldn't read your KL Master Config (Google said $code). KL Travel keeps working as it is."
        }
    }
}
