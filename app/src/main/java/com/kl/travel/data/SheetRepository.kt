package com.kl.travel.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class SyncResult(val events: Int, val hotels: Int, val warnings: List<String>, val changed: Boolean = false)

/** A fetched tab's rows, and whether they came from the gviz fallback (see [SheetRepository.fetchTab]) --
 * when true, any "row N" a warning reports about these rows is only approximate. */
private data class FetchResult(val rows: List<List<String>>, val viaGviz: Boolean)

class SheetRepository(ctx: Context) {
    private val dao = TravelDb.get(ctx).dao()
    private val prefs = Prefs(ctx)

    /** Downloads the Events + Lodging tabs (a tab still called Hotels also works), parses them and replaces the offline cache. */
    suspend fun sync(tripId: Long = prefs.activeTripId): Result<SyncResult> = withContext(Dispatchers.IO) {
        syncInner(tripId).also { if (prefs.isShared(tripId)) SharedStatus.record(prefs, tripId, it) }
    }

    private suspend fun syncInner(tripId: Long): Result<SyncResult> =
        runCatching {
            val trip = prefs.trips().firstOrNull { it.id == tripId } ?: error("Pick or add a trip first.")
            val id = extractSheetId(trip.sheetUrl) ?: error("Paste this trip's Google Sheets link first (Travel settings, or the trips screen).")
            val warnings = mutableListOf<String>()

            val gids = discoverGids(id)
            val eventsFetch = fetchTab(id, "Events", gids["Events"])
            val events = SheetParser.parseEvents(eventsFetch.rows, warnings, approxRows = eventsFetch.viaGviz)

            val hotels = runCatching {
                val lodgingFetch = fetchLodging(id, gids)
                SheetParser.parseHotels(lodgingFetch.rows, warnings, approxRows = lodgingFetch.viaGviz)
            }.getOrElse { warnings += "Lodging tab: ${it.message}"; emptyList() }

            val newEvents = events.map { it.copy(tripId = tripId, id = Trips.scopedId(tripId, it.id)) }
            val newHotels = hotels.map { it.copy(tripId = tripId, id = Trips.scopedId(tripId, it.id)) }
            val changed = Trips.changed(dao.eventsOnce(tripId), newEvents, dao.hotelsOnce(tripId), newHotels)
            dao.replaceAll(tripId, newEvents, newHotels)
            prefs.setTripSynced(tripId, System.currentTimeMillis())
            SyncResult(events.size, hotels.size, warnings, changed)
        }

    // ------------------------------------------------------------------ fetch

    fun extractSheetId(input: String): String? {
        val s = input.trim()
        if (s.isEmpty()) return null
        Regex("/d/([a-zA-Z0-9_-]+)").find(s)?.let { return it.groupValues[1] }
        return if (Regex("^[a-zA-Z0-9_-]{20,}$").matches(s)) s else null
    }

    /**
     * The gviz endpoint blanks out cells that don't match a column's dominant type (e.g. the
     * hotel confirmation "K2E7Y1" in a column of all-numeric ones) and silently omits any fully
     * blank row (the sheet's spacer rows), which also shifts every "row N" a warning reports out
     * of sync with the sheet's real row numbers. The plain CSV export doesn't have either problem
     * -- it keeps every cell and every row as the sheet shows them -- but needs the tab's gid,
     * which we read from the sheet's page. Anything goes wrong here -> empty map -> fetchTab falls
     * back to gviz for every tab.
     */
    internal fun discoverGids(id: String): Map<String, String> {
        val html = httpGetWithRetry("https://docs.google.com/spreadsheets/d/$id/edit") ?: return emptyMap()
        return runCatching { parseGids(html) }.getOrDefault(emptyMap())
    }

    /** The Lodging tab, or the older Hotels tab. */
    private fun fetchLodging(id: String, gids: Map<String, String>): FetchResult {
        pickLodgingTab(gids)?.let { return fetchTab(id, it, gids[it]) }
        for (tab in LODGING_TABS) {
            val result = runCatching { fetchTab(id, tab, null) }.getOrNull() ?: continue
            if (result.rows.firstOrNull().orEmpty().any { it.contains("check", ignoreCase = true) }) return result
        }
        error("No Lodging tab found (also looked for Hotels).")
    }

    /** 5.0.0: reads one tab by name without signing in (the trip sheet's "Group" tab). Null when there's no such tab. */
    fun publicTab(id: String, tab: String): List<List<String>>? {
        val gid = discoverGids(id)[tab] ?: return null
        return httpGetWithRetry("https://docs.google.com/spreadsheets/d/$id/export?format=csv&gid=$gid",
            isValid = { !it.trimStart().startsWith("<") })?.let { Csv.parse(it) }
    }

    private fun fetchTab(id: String, tab: String, gid: String?): FetchResult {
        if (gid != null) {
            httpGetWithRetry(
                "https://docs.google.com/spreadsheets/d/$id/export?format=csv&gid=$gid",
                // A leading "<" means Google answered with an interstitial/consent page instead
                // of CSV -- that's retried too, not just a thrown exception.
                isValid = { !it.trimStart().startsWith("<") },
            )?.let { return FetchResult(Csv.parse(it), viaGviz = false) }
        }
        return FetchResult(
            Csv.parse(httpGet("https://docs.google.com/spreadsheets/d/$id/gviz/tq?tqx=out:csv&sheet=${URLEncoder.encode(tab, "UTF-8")}")),
            viaGviz = true,
        )
    }

    /**
     * Google's anonymous CSV export can answer the very first request with a transient
     * interstitial/consent page (or a plain hiccup) and succeed moments later, so give it one
     * retry before the caller gives up on it (and, for [fetchTab], falls back to gviz).
     */
    private fun httpGetWithRetry(url: String, attempts: Int = 2, isValid: (String) -> Boolean = { true }): String? {
        repeat(attempts) { attempt ->
            val text = runCatching { httpGet(url) }.getOrNull()
            if (text != null && isValid(text)) return text
            if (attempt < attempts - 1) Thread.sleep(500)
        }
        return null
    }

    private fun httpGet(url: String): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15000; readTimeout = 20000; instanceFollowRedirects = true
            // 3.9.1: from an Android phone Google sends /edit to the simpler /htmlview page. That page used to give
            // no tab ids, so every sync fell back to gviz, which blanks text cells in a time column (King Louie's
            // "3:30 PM" Meiji Jingu showed "All day"). Ask for the desktop page; parseGids also reads /htmlview.
            if (url.endsWith("/edit")) setRequestProperty("User-Agent", DESKTOP_UA)
        }
        try {
            val code = conn.responseCode
            if (code == 401 || code == 403 || code == 404) {
                error("Can't open the sheet (HTTP $code). Share it as \"Anyone with the link: Viewer\".")
            }
            if (code !in 200..299) error("Sheet request failed (HTTP $code).")
            val text = conn.inputStream.bufferedReader().use { it.readText() }
            if (text.trimStart().startsWith("<") && url.contains("gviz")) {
                error("Google returned a web page instead of data. Share the sheet as \"Anyone with the link: Viewer\".")
            }
            return text
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        private val LODGING_TABS = listOf("Lodging", "Hotels")

        /** Prefers a tab named Lodging, else Hotels (case-insensitive); null if neither is in [gids]. */
        fun pickLodgingTab(gids: Map<String, String>): String? =
            LODGING_TABS.firstNotNullOfOrNull { want -> gids.keys.firstOrNull { it.equals(want, ignoreCase = true) } }

        private const val DESKTOP_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0.0.0 Safari/537.36"
        private val GID_RE = Regex("""\[\d+,0,\\"(\d+)\\",\[\{\\"1\\":\[\[0,0,\\"([^"\\]+)\\"""")
        /** The /htmlview page (what phones get): items.push({name: "Events", pageUrl: "...", gid: "833445118", ...}) */
        private val HTMLVIEW_RE = Regex("""items\.push\(\{name: "((?:[^"\\]|\\.)*)", pageUrl: "[^"]*", gid: "(-?\d+)"""")

        private fun unescapeJs(s: String): String = s
            .replace(Regex("""\\x([0-9a-fA-F]{2})""")) { it.groupValues[1].toInt(16).toChar().toString() }
            .replace(Regex("""\\u([0-9a-fA-F]{4})""")) { it.groupValues[1].toInt(16).toChar().toString() }
            .replace(Regex("""\\(.)"""), "$1")

        /** Extracts {tab name -> gid} from the sheet's /edit page, or from the /htmlview page phones are sent to. */
        fun parseGids(html: String): Map<String, String> =
            GID_RE.findAll(html).associate { it.groupValues[2] to it.groupValues[1] }.ifEmpty {
                HTMLVIEW_RE.findAll(html).associate { unescapeJs(it.groupValues[1]) to it.groupValues[2] }
            }
    }
}
