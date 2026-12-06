package com.kl.travel.planner.net

import com.kl.travel.data.MasterConfig
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

/** A Google call that failed, already explained in plain words (see MasterConfig.explain). */
class MasterConfigException(message: String, val code: Int) : Exception(message)

/** What one sync found: the sheet, whether it was just made, the app tab's values, and which tab they came from. */
data class MasterConfigRead(val sheetId: String, val created: Boolean, val values: Map<String, String>, val tab: String)

/**
 * 5.6.0: finds the signed-in person's own "KL Master Config" in their Google Drive, makes it (private: a new Drive
 * file is shared with no one) when there isn't one, reads KL Travel's tab, and fills the sheet's blank cells with what
 * the app knows. Uses the scopes KL Travel's Google sign-in already has (Sheets + Drive). Never changes sharing.
 */
class MasterConfigClient(private val transport: Transport, private val accessToken: () -> String, private val email: String = "") {
    private val sheets = "https://sheets.googleapis.com/v4/spreadsheets"
    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

    private fun call(method: String, url: String, body: String? = null, api: String = "Sheets"): JSONObject {
        val r = try {
            transport.send(method, url, buildMap {
                put("Authorization", "Bearer ${accessToken()}")
                if (body != null) put("Content-Type", "application/json; charset=utf-8")
            }, body)
        } catch (e: NetworkException) { throw MasterConfigException(MasterConfig.explain(0, "", api, email), 0) }
        if (r.code !in 200..299) throw MasterConfigException(MasterConfig.explain(r.code, r.body, api, email), r.code)
        return if (r.body.isBlank()) JSONObject() else JSONObject(r.body)
    }

    /** The newest "KL Master Config" spreadsheet this account owns, or null. */
    fun find(): String? {
        val q = "name = '${MasterConfig.SHEET_NAME}' and mimeType = 'application/vnd.google-apps.spreadsheet' and trashed = false and 'me' in owners"
        val j = call("GET", "https://www.googleapis.com/drive/v3/files?q=${enc(q)}&orderBy=modifiedTime%20desc&pageSize=5&spaces=drive&fields=files(id%2Cname)", api = "Drive")
        val files = j.optJSONArray("files") ?: return null
        return (0 until files.length()).map { files.getJSONObject(it) }.firstOrNull { it.optString("name") == MasterConfig.SHEET_NAME }?.optString("id")?.ifBlank { null }
    }

    /** Makes a new private "KL Master Config" with Projects, Keys, Accounts and KL Travel tabs, headers filled. */
    fun create(): String {
        val tabs = listOf("Projects", "Keys", "Accounts", MasterConfig.APP_TAB)
        val body = JSONObject().put("properties", JSONObject().put("title", MasterConfig.SHEET_NAME))
            .put("sheets", JSONArray(tabs.map { JSONObject().put("properties", JSONObject().put("title", it)) }))
        val id = call("POST", sheets, body.toString()).optString("spreadsheetId")
        if (id.isBlank()) throw MasterConfigException("Google didn't make the KL Master Config sheet. Try \"Check my setup sheet\" again.", 500)
        write(id, listOf(
            "Projects!A1:H1" to MasterConfig.PROJECTS_HEADERS,
            "Keys!A1:D1" to MasterConfig.KEYS_HEADERS,
            "Keys!A2:D2" to MasterConfig.KEYS_ROWS[0],
            "Keys!A3:D3" to MasterConfig.KEYS_ROWS[1],
            "Accounts!A1:D1" to MasterConfig.ACCOUNTS_HEADERS,
            "${MasterConfig.quote(MasterConfig.APP_TAB)}!A1:B1" to listOf("Setting", "Value"),
        ))
        return id
    }

    fun tabTitles(id: String): List<String> {
        val j = call("GET", "$sheets/$id?fields=sheets.properties.title")
        val arr = j.optJSONArray("sheets") ?: return emptyList()
        return (0 until arr.length()).map { arr.getJSONObject(it).getJSONObject("properties").optString("title") }
    }

    fun rows(id: String, range: String): List<List<String>> {
        val j = call("GET", "$sheets/$id/values/${enc(range)}")
        val v = j.optJSONArray("values") ?: return emptyList()
        return (0 until v.length()).map { i -> v.getJSONArray(i).let { r -> (0 until r.length()).map { r.optString(it) } } }
    }

    fun addTab(id: String, title: String) {
        call("POST", "$sheets/$id:batchUpdate", JSONObject().put("requests", JSONArray().put(
            JSONObject().put("addSheet", JSONObject().put("properties", JSONObject().put("title", title)))
        )).toString())
    }

    /** RAW so a key or SHA-1 is stored as text exactly as written. */
    fun write(id: String, cells: List<Pair<String, List<String>>>) {
        if (cells.isEmpty()) return
        val data = JSONArray(cells.map { (range, row) -> JSONObject().put("range", range).put("values", JSONArray().put(JSONArray(row))) })
        call("POST", "$sheets/$id/values:batchUpdate", JSONObject().put("valueInputOption", "RAW").put("data", data).toString())
    }

    /**
     * The whole sync: use [savedId] if it still opens, else find the sheet, else make it. Read KL Travel's tab (if it's
     * missing, the first tab, but only when that tab isn't another app's), then fill the sheet's blanks from [known].
     */
    fun sync(savedId: String, known: Map<String, String>, packageName: String, version: String, sha1: String, projectId: String): MasterConfigRead {
        var created = false
        var id = savedId
        var titles = if (id.isNotBlank()) runCatching { tabTitles(id) }.getOrElse { e ->
            if (e is MasterConfigException && (e.code == 404 || (e.code == 403 && "turned on" !in e.message.orEmpty()))) null else throw e
        } else null
        if (titles == null) {
            id = find() ?: create().also { created = true }
            titles = tabTitles(id)
        }
        var tab = MasterConfig.APP_TAB
        var appRows = if (tab in titles) rows(id, "${MasterConfig.quote(tab)}!A:B") else emptyList()
        var values = MasterConfig.parse(appRows)
        if (tab !in titles) {
            // Spec: no tab named like the app -> fall back to the first tab, unless it belongs to another app.
            val first = titles.firstOrNull { it !in setOf("Projects", "Keys", "Accounts") }
            if (first != null && first == titles.firstOrNull()) {
                val firstValues = MasterConfig.parse(rows(id, "${MasterConfig.quote(first)}!A:B"))
                val pkg = firstValues[MasterConfig.PACKAGE_NAME].orEmpty()
                if (pkg.isEmpty() || pkg == packageName) { values = firstValues; tab = first }
            }
            if (tab == MasterConfig.APP_TAB) addTab(id, tab)
            appRows = if (tab == MasterConfig.APP_TAB) emptyList() else rows(id, "${MasterConfig.quote(tab)}!A:B")
        }
        val writes = MasterConfig.tabWrites(tab, appRows, known).toMutableList()
        if ("Projects" in titles) writes += MasterConfig.projectsWrites(rows(id, "Projects!A:H"), packageName, version, sha1, projectId)
        write(id, writes)
        return MasterConfigRead(id, created, values, tab)
    }
}
