package com.kl.travel.planner.net

import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.time.LocalDate
import java.time.temporal.ChronoUnit

class SheetException(message: String) : Exception(message)

data class PingResult(val user: String)
data class SheetInfo(val title: String, val eventsTab: String, val lodgingTab: String)
data class AppendResult(val appended: Int, val skippedDuplicates: Int, val firstRow: Int)
data class CreatedTrip(val id: String, val url: String, val name: String)
data class StructureFix(val tab: String, val movedColumns: List<String>, val addedColumns: List<String>, val blockedByColumns: List<String>)

/** Talks to Google's Sheets API (sheets.googleapis.com) and Drive API (www.googleapis.com/drive/v3)
 *  directly, using the signed-in Google account's own OAuth access token (see net/GoogleAuth.kt).
 *
 *  Replaces the old Apps-Script-web-app bridge (apps-script/Code.gs, retired v1.7.37): that whole
 *  "deploy a script, wait for Google's serving layer to catch up, token mismatch / still finishing" saga
 *  (CHANGELOG v1.7.8 through v1.7.36) was specific to how Apps Script *deployments* propagate across
 *  Google's serving instances -- not to these REST APIs, which are called directly over plain HTTPS with
 *  no separate publish/rollout step in between. King Louie relayed his friend's suggestion (2026-09-24:
 *  "have the app use Google OAuth ... Sheets API to read/write") after we confirmed KL Travel's own code
 *  never used the Apps Script bridge either -- this retires that entire problem class instead of working
 *  around it again.
 *
 *  `accessToken` is a lambda, not a plain string, so minting it (a blocking network call -- see
 *  GoogleAuth.accessToken()'s own doc comment) only happens when a request is actually about to go out,
 *  which is always already inside AppViewModel's task(){} IO dispatcher -- constructing a SheetClient
 *  itself (see AppViewModel.sheetClient()) stays synchronous and safe to call from the main thread. */
class SheetClient(
    private val transport: Transport,
    private val accessToken: () -> String
) {
    companion object {
        val EVENT_HEADERS = listOf(
            "Date", "Start Time", "End Time", "Type", "Title", "Location", "Address", "Flight #",
            "Confirmation #", "Cost", "Transport", "Notes", "Seat", "Aircraft", "Cabin", "Currency", "Paid", "Status"
        )
        /** Events before 5.11.0 (15 columns). */
        val EVENT_HEADERS_V1 = EVENT_HEADERS.take(15)
        // Older ("v1") Lodging tabs have just these 10 columns. v3.0 of the shared template (2026-10) added
        // an 11th, "Website" (for KL Travel's "Manage booking" button) -- LODGING_HEADERS_V2 is that shape.
        // "Type" (KL Planner's own column, Hotel/Airbnb/... -- not part of the shared template at all, so
        // KL Travel never sees or needs it) comes after that, at 12. Before v3.0 existed, though, every trip
        // KL Planner tracked had Type at column 11 instead (no Website at all) -- a third shape checkHeaders()
        // below also recognizes and migrates (added v1.7.61). checkHeaders() auto-upgrades a tab at any of
        // these older shapes the first time it's touched (same one-time-upgrade pattern Code.gs's old
        // ensureLodgingTypeColumn_ used), so nobody has to hand-edit an existing trip sheet.
        val LODGING_HEADERS_V1 = listOf(
            "Lodging Name", "Address", "Check-In Date", "Check-In Time", "Check-Out Date",
            "Check-Out Time", "Confirmation #", "Phone", "Cost", "Notes"
        )
        val LODGING_HEADERS_V2 = LODGING_HEADERS_V1 + "Website"
        val LODGING_HEADERS_V3 = LODGING_HEADERS_V2 + "Type"
        /** 5.11.0: each cost's Currency and the day it was Paid, after everything else on both tabs. */
        val LODGING_HEADERS = LODGING_HEADERS_V3 + "Currency" + "Paid"
        const val TEMPLATE_ID = "1MJ4WKVJwA5wH8YEtU49SzjKEl8cdId8kQz94jEKgKLo"
    }

    private fun headersFor(tab: String) = if (tab == "Events") EVENT_HEADERS else LODGING_HEADERS

    // v1.7.63: found while chasing down the same "sheet sync silently drops a row" bug King Louie hit in
    // KL Travel (gviz blanks a cell whose type doesn't match the rest of its column). KL Travel doesn't
    // share this file, but it turned out KL Planner was the actual source: every write here used
    // valueInputOption=RAW, which never parses strings -- a Date/Check-In Date/Check-Out Date value was
    // always being stored as literal TEXT, never a real Sheets date, however correct-looking it was
    // on-screen. That's exactly the shape of cell KL Travel's CSV/gviz export later blanks out. The
    // Philippines 2027 "Tokyo sky tree" apostrophe-date the user found by hand was very likely written by
    // this app in the first place, not typed in by hand.
    private val SHEETS_EPOCH: LocalDate = LocalDate.of(1899, 12, 30)
    private val BARE_SERIAL = Regex("^\\d{5}(\\.0+)?$")

    /** Google Sheets' own date serial (days since [SHEETS_EPOCH], the same epoch Sheets and Excel both use)
     *  -- sent as a JSON *number* instead of a string so Sheets stores a real date, matching exactly what
     *  typing a date into the grid by hand produces. Returns null (write as a plain string, today's
     *  behavior) for anything that isn't a clean ISO yyyy-MM-dd date: a blank cell, or a format this app's
     *  own date fields never actually produce -- never guesses at a format, same spirit as the rest of this
     *  file's "don't guess, leave it for a person" rule. */
    private fun dateSerial(v: String): Double? {
        if (v.isBlank()) return null
        // A day number read back from a sheet whose date column has no date format ("46352") stays a number.
        if (BARE_SERIAL.matches(v.trim())) return v.trim().toDouble()
        val d = runCatching { LocalDate.parse(v) }.getOrNull() ?: return null
        return ChronoUnit.DAYS.between(SHEETS_EPOCH, d).toDouble()
    }

    /** Which canonical column indices hold a date, for [tab] -- the columns [dateSerial] applies to. */
    private fun dateColsFor(tab: String): Set<Int> =
        if (tab == "Events") setOf(EVENT_HEADERS.indexOf("Date"), EVENT_HEADERS.indexOf("Paid"))
        else setOf(LODGING_HEADERS.indexOf("Check-In Date"), LODGING_HEADERS.indexOf("Check-Out Date"), LODGING_HEADERS.indexOf("Paid"))

    private fun encode(s: String): String = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

    private fun urlTail(url: String): String = url.substringAfter("googleapis.com/").substringBefore("?")

    private fun call(method: String, url: String, body: JSONObject? = null): JSONObject {
        val headers = mapOf(
            "Authorization" to "Bearer ${accessToken()}",
            "Content-Type" to "application/json; charset=utf-8"
        )
        val res = transport.send(method, url, headers, body?.toString())
        val text = res.body.trim()
        if (text.isNotEmpty() && !text.startsWith("{")) {
            // Same reasoning as the old bridge's non-JSON handling (v1.7.33): capture a snippet of what
            // actually came back (an auth wall, or -- per King Louie's 2026-09-24 log -- what looks like a
            // network-level content filter's own interstitial page) instead of a content-free error.
            val snippet = text.take(200).replace("\n", " ").replace(Regex("\\s+"), " ")
            DebugLog.log("google $method ${urlTail(url)} -> HTTP ${res.code}, non-JSON body: $snippet")
            throw SheetException("Google returned something unreadable (HTTP ${res.code}), not the API response expected.")
        }
        val json = if (text.isEmpty()) JSONObject() else JSONObject(text)
        if (res.code !in 200..299) {
            val msg = json.optJSONObject("error")?.optString("message")?.takeIf { it.isNotBlank() }
                ?: "Google API error (HTTP ${res.code})"
            DebugLog.log("google $method ${urlTail(url)} -> HTTP ${res.code}, error: $msg")
            throw SheetException(friendlyError(res.code, msg))
        }
        DebugLog.log("google $method ${urlTail(url)} -> HTTP ${res.code} ok")
        return json
    }

    private fun friendlyError(code: Int, msg: String): String = when (code) {
        404 -> "Can't find that sheet with this Google account. Open it while signed in as this account, or share it with this account."
        403 -> "This Google account doesn't have access to that sheet. Share it with this account (or open it while signed in as this account)."
        else -> msg
    }

    fun ping(): PingResult {
        val j = call("GET", "https://www.googleapis.com/drive/v3/about?fields=${encode("user(emailAddress)")}")
        return PingResult(j.optJSONObject("user")?.optString("emailAddress").orEmpty())
    }

    /** Retries ping() with short backoff -- a transient network hiccup shouldn't surface as a failure on
     *  the very first attempt. No longer needs pingWithPatience()'s old much-longer variant: that existed
     *  purely for Apps Script's deployment-propagation delay, which direct API calls have no equivalent of. */
    fun pingWithRetry(attempts: Int = 4, initialDelayMs: Long = 800): PingResult {
        var wait = initialDelayMs
        var last: Exception? = null
        repeat(attempts) { i ->
            if (i > 0) {
                Thread.sleep(wait)
                wait = (wait * 2).coerceAtMost(4000)
            }
            try {
                return ping()
            } catch (e: Exception) {
                last = e
            }
        }
        throw last ?: SheetException("ping failed")
    }

    private fun colLetter(n: Int): String {
        var x = n
        val sb = StringBuilder()
        while (x > 0) {
            val r = (x - 1) % 26
            sb.insert(0, ('A' + r))
            x = (x - r - 1) / 26
        }
        return sb.toString()
    }

    /** (spreadsheet title, every tab's title) -- always cheap, since sheet metadata is returned in full
     *  regardless of which (if any) data ranges are requested. */
    private fun tabTitles(sheetId: String): Pair<String, List<String>> {
        val j = call("GET", "https://sheets.googleapis.com/v4/spreadsheets/$sheetId?fields=${encode("properties.title,sheets.properties(title,sheetId)")}")
        val title = j.optJSONObject("properties")?.optString("title").orEmpty()
        val arr = j.optJSONArray("sheets") ?: JSONArray()
        val props = (0 until arr.length()).map { arr.getJSONObject(it).getJSONObject("properties") }
        props.forEach { p -> if (p.has("sheetId")) tabGids[p.getString("title")] = p.getInt("sheetId") }
        return title to props.map { it.getString("title") }
    }

    /** Each tab's numeric id (the "gid"), filled in by [tabTitles]; needed to format cells. */
    private val tabGids = HashMap<String, Int>()

    /** 3.5.2: dates are written as real Sheets dates (a day number, see [dateSerial]), but a sheet whose date
     *  columns aren't formatted as dates then shows that raw number ("46352" for Nov 26, 2026) -- to a person
     *  and to KL Travel's sync. This gives exactly those cells a yyyy-mm-dd date format. [cells] are
     *  (1-based row, 0-based column). Returns how many cells were formatted (0 when the tab id is unknown). */
    private fun formatAsDates(sheetId: String, tabTitle: String, cells: List<Pair<Int, Int>>, values: List<Double>? = null): Int {
        val gid = tabGids[tabTitle] ?: return 0
        if (cells.isEmpty()) return 0
        val requests = JSONArray()
        cells.forEachIndexed { i, (row, col) ->
            val cell = JSONObject().put("userEnteredFormat", JSONObject().put("numberFormat",
                JSONObject().put("type", "DATE").put("pattern", "yyyy-mm-dd")))
            // With [values], the cell's value is (re)written as a real number too -- a day number that was
            // stored as text ("46352") can't be shown as a date until it is one.
            values?.let { cell.put("userEnteredValue", JSONObject().put("numberValue", it[i])) }
            requests.put(JSONObject().put("repeatCell", JSONObject()
                .put("range", JSONObject().put("sheetId", gid).put("startRowIndex", row - 1).put("endRowIndex", row)
                    .put("startColumnIndex", col).put("endColumnIndex", col + 1))
                .put("cell", cell)
                .put("fields", if (values != null) "userEnteredValue,userEnteredFormat.numberFormat" else "userEnteredFormat.numberFormat")))
        }
        call("POST", "https://sheets.googleapis.com/v4/spreadsheets/$sheetId:batchUpdate", JSONObject().put("requests", requests))
        return cells.size
    }

    /** Fix sheet: date cells in [rows] (as just read by [rawRows], header first) that show a bare day number
     *  instead of a date get a date format, and a real number value if they were stored as text (see
     *  [formatAsDates]). No request at all when there are none. */
    fun fixDateCells(sheetId: String, tabTitle: String, tab: String, rows: List<List<String>>): Int {
        val cols = dateColsFor(tab)
        val cells = mutableListOf<Pair<Int, Int>>()
        val values = mutableListOf<Double>()
        rows.drop(1).forEachIndexed { i, r -> cols.forEach { c ->
            val v = r.getOrElse(c) { "" }.trim()
            if (BARE_SERIAL.matches(v)) { cells += (i + 2) to c; values += v.toDouble() }
        } }
        return formatAsDates(sheetId, tabTitle, cells, values)
    }

    /** Finds the tab for "Events" or "Lodging" (an older "Hotels" tab also counts for Lodging) -- same
     *  fallback Code.gs's tab_() used to apply. */
    private fun resolveTab(tabTitles: List<String>, name: String): String {
        if (tabTitles.contains(name)) return name
        if (name == "Lodging" && tabTitles.contains("Hotels")) return "Hotels"
        throw SheetException("Tab \"$name\" not found. Keep the template tab names.")
    }

    /** Every row (including the header at index 0) of `tabTitle`'s first `width` columns, as the same
     *  display strings a person would see in the cell (dates, phone numbers, confirmation codes exactly
     *  as typed) -- Sheets API's FORMATTED_VALUE render option. */
    private fun readTabRows(sheetId: String, tabTitle: String, width: Int): List<List<String>> {
        val range = "$tabTitle!A1:${colLetter(width)}"
        val j = call(
            "GET",
            "https://sheets.googleapis.com/v4/spreadsheets/$sheetId?ranges=${encode(range)}" +
                "&fields=${encode("sheets.data.rowData.values.formattedValue")}"
        )
        val sheetsArr = j.optJSONArray("sheets") ?: return emptyList()
        if (sheetsArr.length() == 0) return emptyList()
        val dataArr = sheetsArr.getJSONObject(0).optJSONArray("data") ?: return emptyList()
        if (dataArr.length() == 0) return emptyList()
        val rowDataArr = dataArr.getJSONObject(0).optJSONArray("rowData") ?: return emptyList()
        return (0 until rowDataArr.length()).map { r ->
            val valuesArr = rowDataArr.getJSONObject(r).optJSONArray("values") ?: JSONArray()
            (0 until width).map { c -> if (c < valuesArr.length()) valuesArr.getJSONObject(c).optString("formattedValue", "") else "" }
        }
    }

    private fun writeRange(sheetId: String, range: String, values: JSONArray) {
        val body = JSONObject().put("range", range).put("majorDimension", "ROWS").put("values", values)
        call("PUT", "https://sheets.googleapis.com/v4/spreadsheets/$sheetId/values/${encode(range)}?valueInputOption=RAW", body)
    }

    private fun writeCell(sheetId: String, range: String, value: String) {
        writeRange(sheetId, range, JSONArray().put(JSONArray().put(value)))
    }

    /** Confirms `rows`' header (row 0) matches the template -- auto-upgrading an older Lodging tab first,
     *  the same one-time upgrade pattern Code.gs used to do, so nobody has to hand-edit an existing trip
     *  sheet. Three shapes are recognized:
     *   - **KL-Planner-only pre-v1.7.60 shape** (11 columns, "Type" already at K, no Website -- what every
     *     trip tracked before v1.7.60 looks like, since that's where Type lived before the shared template
     *     ever added Website). Each row's existing Type value is moved from K to L in one write, then K is
     *     relabeled "Website" and L "Type". (Added v1.7.61, after King Louie's Philippines 2027 sheet needed
     *     this exact fix by hand -- that trip's Type column happened to be empty, but a trip with real Type
     *     values filled in would otherwise have had those values silently relabeled as "Website", with Type
     *     left blank.)
     *   - **Pre-v3.0 original 10-column shape**: add the template's own v3.0 Website column.
     *   - **Template has Website but not yet KL Planner's own Type column**: add it right after.
     *  Returns the (possibly patched-in-memory) rows for the caller to keep using. */
    private fun checkHeaders(sheetId: String, tabTitle: String, tab: String, rows: List<List<String>>): List<List<String>> {
        var effective = rows
        if (tab == "Lodging") {
            var header = rows.getOrElse(0) { emptyList() }
            var dataRows = rows.drop(1)
            // KL-Planner-only shape: Type already at K, Website never added. Migrate any real per-row
            // Type values from K to L before relabeling the headers, so none are silently lost.
            if (header.take(10) == LODGING_HEADERS_V1 && header.getOrElse(10) { "" } == "Type") {
                val lastRow = 1 + dataRows.size
                val values = JSONArray().put(JSONArray().put("Website").put("Type"))
                dataRows.forEach { r -> values.put(JSONArray().put("").put(r.getOrElse(10) { "" })) }
                writeRange(sheetId, "$tabTitle!K1:L$lastRow", values)
                header = header.toMutableList().also { while (it.size < 12) it.add(""); it[10] = "Website"; it[11] = "Type" }
                dataRows = dataRows.map { r ->
                    val patched = r.toMutableList()
                    while (patched.size < 12) patched.add("")
                    val oldType = patched.getOrElse(10) { "" }
                    patched[10] = ""
                    patched[11] = oldType
                    patched
                }
            }
            // Pre-v3.0 trip sheet (just the original 10 columns): add the template's own v3.0 Website column.
            if (header.getOrElse(10) { "" }.isBlank() && header.take(10) == LODGING_HEADERS_V1) {
                writeCell(sheetId, "$tabTitle!K1", "Website")
                header = header.toMutableList().also { while (it.size < 11) it.add(""); it[10] = "Website" }
            }
            // Template has Website but not yet KL Planner's own Type column: add it right after.
            if (header.getOrElse(11) { "" }.isBlank() && header.getOrElse(10) { "" } == "Website") {
                writeCell(sheetId, "$tabTitle!L1", "Type")
                header = header.toMutableList().also { while (it.size < 12) it.add(""); it[11] = "Type" }
            }
            effective = listOf(header) + dataRows
        }
        // 5.11.0 / 5.12.0: add the newer headings ("Currency", "Paid", then Events' "Status") after the last column of
        // an older Events or Lodging tab -- only where those cells are still empty.
        run {
            val old = if (tab == "Events") EVENT_HEADERS_V1 else LODGING_HEADERS_V3
            val want = headersFor(tab)
            val header = effective.getOrElse(0) { emptyList() }
            var n = old.size
            if (header.take(n) != old) return@run
            while (n < want.size && header.getOrElse(n) { "" } == want[n]) n++
            if (n >= want.size || (n until want.size).any { header.getOrElse(it) { "" }.isNotBlank() }) return@run
            val add = want.subList(n, want.size)
            writeRange(sheetId, "$tabTitle!${colLetter(n + 1)}1:${colLetter(want.size)}1", JSONArray().put(JSONArray(add)))
            effective = listOf(header.take(n) + add) + effective.drop(1)
        }
        val want = headersFor(tab)
        val have = effective.getOrElse(0) { emptyList() }
        for (i in want.indices) {
            val got = have.getOrElse(i) { "" }
            if (got != want[i]) {
                throw SheetException(
                    "Header row of \"$tabTitle\" does not match the template (column ${i + 1} should be " +
                        "\"${want[i]}\" but is \"$got\")."
                )
            }
        }
        return effective
    }

    /** Same confirmation number and same first identifying column means the row is already there --
     *  ported straight from Code.gs's dupKey_(). */
    private fun dupKey(tab: String, row: List<String>): String? {
        val conf = (if (tab == "Events") row.getOrElse(8) { "" } else row.getOrElse(6) { "" }).trim().lowercase()
        if (conf.isBlank()) return null
        val ident = if (tab == "Events") "${row.getOrElse(0) { "" }.trim()}|${row.getOrElse(4) { "" }.trim()}"
        else "${row.getOrElse(2) { "" }.trim()}|${row.getOrElse(0) { "" }.trim()}"
        return "$conf|${ident.lowercase()}"
    }

    /** Parses the starting row number out of a values.append response's "updatedRange" (e.g. "Events!A5:O5"
     *  or "'My Tab'!A5:O6" -> 5). */
    private fun parseFirstRow(updatedRange: String): Int {
        val afterBang = updatedRange.substringAfter("!", "")
        val digits = afterBang.dropWhile { !it.isDigit() }.takeWhile { it.isDigit() }
        return digits.toIntOrNull() ?: 0
    }

    fun validate(sheetId: String): SheetInfo {
        val (title, titles) = tabTitles(sheetId)
        val eventsTab = resolveTab(titles, "Events")
        val lodgingTab = resolveTab(titles, "Lodging")
        checkHeaders(sheetId, eventsTab, "Events", readTabRows(sheetId, eventsTab, EVENT_HEADERS.size))
        checkHeaders(sheetId, lodgingTab, "Lodging", readTabRows(sheetId, lodgingTab, LODGING_HEADERS.size))
        return SheetInfo(title, eventsTab, lodgingTab)
    }

    fun append(sheetId: String, tab: String, rows: List<List<String>>): AppendResult {
        val (_, titles) = tabTitles(sheetId)
        val tabTitle = resolveTab(titles, tab)
        val width = headersFor(tab).size
        val costCol = headersFor(tab).indexOf("Cost")
        val dateCols = dateColsFor(tab)
        val existingRows = checkHeaders(sheetId, tabTitle, tab, readTabRows(sheetId, tabTitle, width))

        val existing = mutableSetOf<String>()
        existingRows.drop(1).forEach { r -> dupKey(tab, r)?.let { existing += it } }

        val toWrite = mutableListOf<List<String>>()
        var skipped = 0
        for (raw in rows) {
            val row = (0 until width).map { raw.getOrElse(it) { "" } }
            if (row.all { it.isBlank() }) continue
            val key = dupKey(tab, row)
            if (key != null && key in existing) { skipped++; continue }
            if (key != null) existing += key
            toWrite += row
        }
        if (toWrite.isEmpty()) return AppendResult(0, skipped, 0)

        val valuesArr = JSONArray()
        toWrite.forEach { row ->
            val jrow = JSONArray()
            // Text format keeps times, phone numbers and confirmation codes exactly as typed -- valueInputOption=RAW
            // below already does this for strings. Cost is sent as a number (same as Code.gs's own number-format
            // pass used to), and so is a Date/Check-In/Check-Out Date -- as a real Sheets date serial, not text
            // (see dateSerial()'s doc comment above).
            row.forEachIndexed { c, v ->
                val serial = if (c in dateCols) dateSerial(v) else null
                when {
                    serial != null -> jrow.put(serial)
                    c == costCol && v.isNotBlank() && v.toDoubleOrNull() != null -> jrow.put(v.toDouble())
                    else -> jrow.put(v)
                }
            }
            valuesArr.put(jrow)
        }
        val body = JSONObject().put("range", "$tabTitle!A1").put("majorDimension", "ROWS").put("values", valuesArr)
        val appendUrl = "https://sheets.googleapis.com/v4/spreadsheets/$sheetId/values/${encode("$tabTitle!A1")}:append" +
            "?valueInputOption=RAW&insertDataOption=INSERT_ROWS"
        val j = call("POST", appendUrl, body)
        val updatedRange = j.optJSONObject("updates")?.optString("updatedRange").orEmpty()
        val firstRow = parseFirstRow(updatedRange)
        // Show the new rows' dates as dates even when the tab's date columns have no date format (blank sheets).
        if (firstRow > 0) runCatching {
            val cells = toWrite.indices.flatMap { i -> dateCols.filter { c -> dateSerial(toWrite[i].getOrElse(c) { "" }) != null }.map { c -> (firstRow + i) to c } }
            formatAsDates(sheetId, tabTitle, cells)
        }.onFailure { DebugLog.log("sheet: couldn't format the new rows' dates: ${it.message}") }
        if (firstRow > 0) runCatching { formatCosts(sheetId, tabTitle, tab, toWrite.mapIndexed { i, r -> (firstRow + i) to r }) }
        return AppendResult(toWrite.size, skipped, firstRow)
    }

    // ------------------------------------------------------------------ Fix sheet (v1.7.62)
    // King Louie, after v1.7.61's auto-upgrade fix: "Let's add a fix sheet button... take whatever the
    // sheet is and fix it to fit the template." checkHeaders() above (called implicitly on every open) only
    // recognizes the three specific legacy shapes it's been taught about. This is the general case: match
    // columns by their header LABEL rather than assume they're already in the template's position, so a
    // reordered or renamed-but-recognizable header gets straightened out too, not just the three shapes seen
    // so far. AppViewModel.fixSheet() calls this, then fills in whatever blank fields it can (Places/Flight
    // lookups, chain Website, Type inference) and reports what it couldn't.

    /** Resolves `tab`'s real sheet title and reads every row (header included) across `width` columns --
     *  wider than the canonical header by default, so a malformed sheet's extra or renamed columns can still
     *  be seen and matched by label instead of being invisible past the usual read width. */
    fun rawRows(sheetId: String, tab: String, width: Int = headersFor(tab).size + 10): Pair<String, List<List<String>>> {
        val (_, titles) = tabTitles(sheetId)
        val tabTitle = resolveTab(titles, tab)
        return tabTitle to readTabRows(sheetId, tabTitle, width)
    }

    /** Rewrites `tab`'s header + data into the canonical column order, matching each canonical column to
     *  whichever original column has the same label (trimmed, case-insensitive) -- wherever that happens to
     *  sit, not just the three specific legacy positions checkHeaders() recognizes. A canonical column with
     *  no match is inserted blank, for the caller to try filling in. An original column that doesn't match
     *  any canonical label, but sits outside the canonical width, is simply left alone (harmless -- the
     *  template's own rule is that extra columns are ignored). The one case this refuses to guess at: an
     *  unmatched original column that sits *inside* the canonical width and actually has data in it -- a
     *  straight rewrite would silently overwrite that data with whatever canonical column lands on top of
     *  it, so this bails out and reports it instead (`blockedByColumns`), leaving the tab untouched. */
    fun fixStructure(sheetId: String, tab: String): StructureFix {
        val canonical = headersFor(tab)
        val (tabTitle, rows) = rawRows(sheetId, tab)
        val header = rows.getOrElse(0) { emptyList() }
        fun norm(s: String) = s.trim().lowercase()
        val canonicalNorm = canonical.map(::norm).toSet()
        val originalByLabel = header.withIndex().associate { (i, h) -> norm(h) to i }
        val sourceIndex = canonical.map { originalByLabel[norm(it)] }
        val dataRows = rows.drop(1)

        val blocked = header.withIndex().filter { (i, h) ->
            i < canonical.size && h.isNotBlank() && norm(h) !in canonicalNorm && dataRows.any { it.getOrElse(i) { "" }.isNotBlank() }
        }.map { it.value }
        if (blocked.isNotEmpty()) return StructureFix(tab, emptyList(), emptyList(), blocked)

        val moved = mutableListOf<String>()
        val added = mutableListOf<String>()
        canonical.forEachIndexed { newIdx, name ->
            val oldIdx = sourceIndex[newIdx]
            when { oldIdx == null -> added += name; oldIdx != newIdx -> moved += name }
        }
        if (moved.isEmpty() && added.isEmpty()) return StructureFix(tab, emptyList(), emptyList(), emptyList())

        val costCol = canonical.indexOf("Cost")
        val dateCols = dateColsFor(tab)
        val newValues = JSONArray()
        val headerRow = JSONArray(); canonical.forEach { headerRow.put(it) }; newValues.put(headerRow)
        dataRows.forEach { r ->
            val row = JSONArray()
            canonical.indices.forEach { newIdx ->
                val oldIdx = sourceIndex[newIdx]
                val v = if (oldIdx != null) r.getOrElse(oldIdx) { "" } else ""
                val serial = if (newIdx in dateCols) dateSerial(v) else null
                when {
                    serial != null -> row.put(serial)
                    newIdx == costCol && v.isNotBlank() && v.toDoubleOrNull() != null -> row.put(v.toDouble())
                    else -> row.put(v)
                }
            }
            newValues.put(row)
        }
        writeRange(sheetId, "$tabTitle!A1:${colLetter(canonical.size)}${1 + dataRows.size}", newValues)
        return StructureFix(tab, moved, added, emptyList())
    }

    /** Overwrites one data row (never the header) at `rowNum` (1-based, so row 2 is the first data row) with
     *  `cells` -- used by AppViewModel.fixSheet() after it fills in blank fields it found a value for. Same
     *  Cost-as-a-number handling as append(), so a filled-in row's Cost cell behaves identically to one a
     *  person typed into the form. */
    fun writeRow(sheetId: String, tabTitle: String, tab: String, rowNum: Int, cells: List<String>) {
        // 5.11.1 (King Louie's rickshaw: "Doesn't show in USD also"): an edit wrote JPY into column P of an older
        // Events tab that had no "Currency" heading, so KL Travel never saw it. Add the new headings first, the
        // same way append() does. A tab whose headings differ in some other way is still edited as before.
        if (cells.size > EVENT_HEADERS_V1.size.coerceAtMost(LODGING_HEADERS_V3.size))
            runCatching { checkHeaders(sheetId, tabTitle, tab, readTabRows(sheetId, tabTitle, headersFor(tab).size)) }
        val costCol = headersFor(tab).indexOf("Cost")
        val dateCols = dateColsFor(tab)
        val row = JSONArray()
        cells.forEachIndexed { i, v ->
            val serial = if (i in dateCols) dateSerial(v) else null
            when {
                serial != null -> row.put(serial)
                i == costCol && v.isNotBlank() && v.toDoubleOrNull() != null -> row.put(v.toDouble())
                else -> row.put(v)
            }
        }
        writeRange(sheetId, "$tabTitle!A$rowNum:${colLetter(cells.size)}$rowNum", JSONArray().put(row))
        // 5.11.2: an edit's dates (the new Paid column has no date format on older tabs) and its cost's currency.
        runCatching { formatAsDates(sheetId, tabTitle, dateCols.filter { dateSerial(cells.getOrElse(it) { "" }) != null }.map { rowNum to it }) }
        runCatching { formatCosts(sheetId, tabTitle, tab, listOf(rowNum to cells)) }
    }

    /**
     * 5.12.0 (King Louie: "the ability to go to an event and click something at the bottom that says something like
     * did not do"): writes just an event's Status cell ("Skipped", or "" to undo), after making sure the Status heading
     * is there. Returns false when the row with that key isn't in the sheet any more.
     */
    fun setEventStatus(sheetId: String, key: com.kl.travel.planner.core.EditMatch.Key, status: String): Boolean {
        val (tabTitle, rows) = rawRows(sheetId, "Events", EVENT_HEADERS.size)
        runCatching { checkHeaders(sheetId, tabTitle, "Events", rows) }
        val rowNum = com.kl.travel.planner.core.EditMatch.find(rows, key) ?: return false
        val col = EVENT_HEADERS.indexOf("Status") + 1
        writeRange(sheetId, "$tabTitle!${colLetter(col)}$rowNum", JSONArray().put(JSONArray().put(status)))
        return true
    }

    /**
     * 5.11.2 (King Louie's Ginza Steak dinner showed "$32,560.00" in the sheet although it's yen): the template's
     * Cost column has a dollar format, so a cost in another currency gets that currency's own format ("¥36,146").
     * Rows in USD or with no currency keep the column's format.
     */
    private fun formatCosts(sheetId: String, tabTitle: String, tab: String, rows: List<Pair<Int, List<String>>>) {
        val gid = tabGids[tabTitle] ?: return
        val costCol = headersFor(tab).indexOf("Cost"); val curCol = headersFor(tab).indexOf("Currency")
        val requests = JSONArray()
        rows.forEach { (rowNum, r) ->
            val cur = r.getOrElse(curCol) { "" }.trim()
            if (cur.isEmpty() || cur == "USD" || r.getOrElse(costCol) { "" }.isBlank()) return@forEach
            requests.put(JSONObject().put("repeatCell", JSONObject()
                .put("range", JSONObject().put("sheetId", gid).put("startRowIndex", rowNum - 1).put("endRowIndex", rowNum)
                    .put("startColumnIndex", costCol).put("endColumnIndex", costCol + 1))
                .put("cell", JSONObject().put("userEnteredFormat", JSONObject().put("numberFormat",
                    JSONObject().put("type", "CURRENCY").put("pattern", com.kl.travel.planner.core.Money.sheetPattern(cur)))))
                .put("fields", "userEnteredFormat.numberFormat")))
        }
        if (requests.length() > 0) call("POST", "https://sheets.googleapis.com/v4/spreadsheets/$sheetId:batchUpdate", JSONObject().put("requests", requests))
    }


    /** Testing aid (3.6.0, "Clear sheet"): empties every row below the header on [tab], leaving the header,
     *  the columns and their formats alone. Returns how many rows had something in them. */
    fun clearData(sheetId: String, tab: String): Int {
        val (tabTitle, rows) = rawRows(sheetId, tab)
        val used = rows.drop(1).count { r -> r.any { it.isNotBlank() } }
        if (rows.size > 1) call("POST", "https://sheets.googleapis.com/v4/spreadsheets/$sheetId/values/${encode("$tabTitle!A2:ZZ")}:clear", JSONObject())
        return used
    }

    fun recent(sheetId: String, tab: String, n: Int = 15): List<List<String>> {
        val (_, titles) = tabTitles(sheetId)
        val tabTitle = resolveTab(titles, tab)
        val width = headersFor(tab).size
        val rows = readTabRows(sheetId, tabTitle, width).drop(1) // drop header
        return rows.takeLast(n.coerceIn(1, 50))
    }

    // ---- 5.0.0: the trip sheet's "Group" tab (where everyone in the group is) ----
    /** Every row of the Group tab (header first), or null when the sheet has no Group tab yet. */
    fun groupRows(sheetId: String): List<List<String>>? {
        val (_, titles) = tabTitles(sheetId)
        if (com.kl.travel.data.Group.TAB !in titles) return null
        return readTabRows(sheetId, com.kl.travel.data.Group.TAB, com.kl.travel.data.Group.HEADER.size)
    }

    /** Adds the Group tab with its header row if the sheet doesn't have one. */
    fun ensureGroupTab(sheetId: String) {
        val (_, titles) = tabTitles(sheetId)
        if (com.kl.travel.data.Group.TAB in titles) return
        call("POST", "https://sheets.googleapis.com/v4/spreadsheets/$sheetId:batchUpdate", JSONObject().put("requests",
            JSONArray().put(JSONObject().put("addSheet", JSONObject().put("properties", JSONObject().put("title", com.kl.travel.data.Group.TAB))))))
        writeGroupRow(sheetId, 1, com.kl.travel.data.Group.HEADER)
    }

    fun writeGroupRow(sheetId: String, rowNum: Int, cells: List<String>) = writeGroupCells(sheetId, rowNum, 1, cells)

    /** Writes [cells] into one Group row starting at column [firstCol] (1 = A), leaving the other columns alone --
     *  so a ping written into someone's row never overwrites the location they just sent. */
    fun writeGroupCells(sheetId: String, rowNum: Int, firstCol: Int, cells: List<String>) {
        val row = JSONArray(); cells.forEach { row.put(it) }
        writeRange(sheetId, "${com.kl.travel.data.Group.TAB}!${colLetter(firstCol)}$rowNum:${colLetter(firstCol + cells.size - 1)}$rowNum", JSONArray().put(row))
    }

    /** "Add someone to the group": lets [email] edit the trip sheet (Google emails them). */
    fun addEditor(sheetId: String, email: String) {
        call("POST", "https://www.googleapis.com/drive/v3/files/$sheetId/permissions?sendNotificationEmail=true",
            JSONObject().put("role", "writer").put("type", "user").put("emailAddress", email.trim()))
    }

    /** 3.9.3: true when anyone with the link can open the sheet (an "anyone" permission, any role). This is what
     *  someone you shared the trip with needs for their copy to keep updating. */
    fun isSharedByLink(sheetId: String): Boolean {
        val j = call("GET", "https://www.googleapis.com/drive/v3/files/$sheetId/permissions?fields=${encode("permissions(type,role)")}")
        val a = j.optJSONArray("permissions") ?: return false
        return (0 until a.length()).any { a.getJSONObject(it).optString("type") == "anyone" }
    }

    /** 5.2.0: the people the sheet is shared with by email (Drive's "people with access"), lowercased. */
    fun sharedWithEmails(sheetId: String): List<String> {
        val j = call("GET", "https://www.googleapis.com/drive/v3/files/$sheetId/permissions?fields=${encode("permissions(type,emailAddress)")}")
        val a = j.optJSONArray("permissions") ?: return emptyList()
        return (0 until a.length()).map { a.getJSONObject(it) }.filter { it.optString("type") == "user" }
            .mapNotNull { it.optString("emailAddress").trim().lowercase().ifBlank { null } }
    }

    /** 3.9.3: "Make it viewable by link" -- the same permission createTrip gives a new trip. */
    fun shareByLink(sheetId: String) {
        call("POST", "https://www.googleapis.com/drive/v3/files/$sheetId/permissions", JSONObject().put("role", "reader").put("type", "anyone"))
    }

    /** Copies the KL Travel template into the signed-in account's Drive as a new trip and shares it
     *  view-only (what KL Travel needs) -- same as Code.gs's old createTrip_(). */
    fun createTrip(name: String): CreatedTrip {
        val copyBody = JSONObject().put("name", name)
        val j = call("POST", "https://www.googleapis.com/drive/v3/files/$TEMPLATE_ID/copy?fields=${encode("id,name")}", copyBody)
        val id = j.getString("id")
        val actualName = j.optString("name", name)
        call(
            "POST", "https://www.googleapis.com/drive/v3/files/$id/permissions",
            JSONObject().put("role", "reader").put("type", "anyone")
        )
        return CreatedTrip(id, "https://docs.google.com/spreadsheets/d/$id/edit", actualName)
    }
}
