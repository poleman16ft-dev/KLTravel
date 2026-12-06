package com.kl.travel.planner.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.kl.travel.planner.net.EmailAccount
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom

/** startDate/endDate are optional (yyyy-MM-dd) and only shown to help tell trips apart; nothing enforces them. */
data class Trip(val name: String, val sheetId: String, val url: String, val startDate: String = "", val endDate: String = "")

/** Everything the app remembers. Secrets (token, API keys, mail passwords) go in encrypted storage. */
class Store(context: Context) {
    private val plain: SharedPreferences = context.getSharedPreferences("kl_trip_entry", Context.MODE_PRIVATE)
    private val secure: SharedPreferences = try {
        val key = MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
        EncryptedSharedPreferences.create(
            context, "kl_trip_entry_secure", key,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    } catch (e: Exception) {
        context.getSharedPreferences("kl_trip_entry_secure_fallback", Context.MODE_PRIVATE)
    }

    /** Email of the Google account currently connected for reading/writing trip sheets directly (Sheets +
     *  Drive APIs -- see net/SheetClient.kt), just for showing "Connected as ..." in Settings. Not a
     *  secret, so plain prefs are fine. v1.7.37 retired the old Apps-Script-bridge deployment machinery
     *  (scriptUrl/googleScriptId/googleStillFinishingSince/token all went with it -- there's no deployed
     *  script left to point at, redeploy, or wait on). */
    var googleAccountEmail: String
        get() = plain.getString("googleAccountEmail", "") ?: ""
        set(v) = plain.edit().putString("googleAccountEmail", v.trim()).apply()

    /** Wall-clock time (System.currentTimeMillis()) of the last time the app actually connected to Google
     *  successfully -- whether from a manual "Test connection" tap or right after connecting the account.
     *  Persisted (not just in-memory state) so it survives the app being closed and reopened -- King Louie
     *  asked for something that "stays so you can see it whenever". 0 means never. */
    var googleLastConnectedAt: Long
        get() = plain.getLong("googleLastConnectedAt", 0L)
        set(v) = plain.edit().putLong("googleLastConnectedAt", v).apply()

    /** Google Cloud project ID the automatic "Auto-create Places key" flow created (or will create), kept
     *  so a retry reuses that same project instead of leaving a new orphaned one behind every tap -- same
     *  reuse pattern as googleScriptId above. Not a secret (a project ID is not sensitive) -- plain prefs.
     *  Generated once with resetPlacesProjectId() below; blank means none created yet. */
    var googlePlacesProjectId: String
        get() = plain.getString("googlePlacesProjectId", "") ?: ""
        set(v) = plain.edit().putString("googlePlacesProjectId", v.trim()).apply()

    /** Returns the existing project ID if one was already generated, otherwise makes and saves a new one.
     *  Google Cloud project IDs are globally unique across every Google Cloud customer, not just this
     *  app's users, so this can't be a fixed/predictable name -- a random suffix keeps collisions
     *  effectively impossible without needing to check availability first. */
    fun ensurePlacesProjectId(): String {
        googlePlacesProjectId.ifBlank { null }?.let { return it }
        val chars = "abcdefghijklmnopqrstuvwxyz0123456789"
        val r = SecureRandom()
        val suffix = (1..8).map { chars[r.nextInt(chars.length)] }.joinToString("")
        val id = "kl-planner-$suffix"
        googlePlacesProjectId = id
        return id
    }

    /** A Places key typed in Planner settings, just for the Planner. Usually empty: see [placesKeyToUse]. */
    var placesKey: String
        get() = secure.getString("placesKey", "") ?: ""
        set(v) = secure.edit().putString("placesKey", v.trim()).apply()
    /** 5.5.1 (King Louie: "im having trouble with my google places api key" -- "Add a Google Places API key in
     *  Planner settings first" while KL Travel already had his Google Maps key): the Planner uses KL Travel's own
     *  Google Maps key (Travel settings), which already covers Places API (New), unless a separate Planner key was
     *  typed. Same as [flightKey] falling back to KL Travel's flight key. */
    val travelMapsKey: String get() = travel.mapsKey.trim()
    fun placesKeyToUse(): String = placesKey.ifBlank { travelMapsKey }
    /** Falls back to the flight key already saved in KL Travel's own Settings, so the merged app asks for
     *  one AeroDataBox key, not two. A key typed here is kept separately and wins. */
    var flightKey: String
        get() = (secure.getString("flightKey", "") ?: "").ifBlank { travel.flightKey }
        set(v) = secure.edit().putString("flightKey", v.trim()).apply()

    var claudeKey: String
        get() = secure.getString("claudeKey", "") ?: ""
        set(v) = secure.edit().putString("claudeKey", v.trim()).apply()
    /** Email search depth (see net/SearchDepth.kt): how many days back, and how many travel-looking emails to keep. */
    var searchDays: Int
        get() = plain.getInt("searchDays", 120)
        set(v) = plain.edit().putInt("searchDays", v).apply()
    var searchMax: Int
        get() = plain.getInt("searchMax", 60)
        set(v) = plain.edit().putInt("searchMax", v).apply()

    var claudeModel: String
        get() = plain.getString("claudeModel", "claude-sonnet-5") ?: "claude-sonnet-5"
        set(v) = plain.edit().putString("claudeModel", v.trim().ifEmpty { "claude-sonnet-5" }).apply()

    // King Louie, 2026-09-24: "after keys are inputted and verified to work... just have something like
    // change keys displayed" -- Settings collapses each key's long setup instructions down to a compact
    // "key set" row once it's actually been used successfully, instead of showing the full setup steps
    // forever even after the key demonstrably works. Persisted (not just in-memory) so the collapse
    // survives closing and reopening the app; cleared automatically whenever the key text itself changes
    // (see AppViewModel.savePlacesKey() etc.) since a *new* key hasn't been proven to work yet.
    // commit(), not apply() (unlike everything else in this file): each of these is written at most a
    // handful of times ever (the first successful use of a key, then only again if the key changes), never
    // on a hot path, so the synchronous write is free in practice -- and a test caught apply()'s async write
    // from one test landing AFTER a later test's own SharedPreferences.clear(), silently resurrecting a
    // "verified" flag that should have been reset. commit() removes that whole class of race.
    var placesKeyVerified: Boolean
        get() = plain.getBoolean("placesKeyVerified", false)
        set(v) { plain.edit().putBoolean("placesKeyVerified", v).commit() }
    var flightKeyVerified: Boolean
        get() = plain.getBoolean("flightKeyVerified", false)
        set(v) { plain.edit().putBoolean("flightKeyVerified", v).commit() }
    var claudeKeyVerified: Boolean
        get() = plain.getBoolean("claudeKeyVerified", false)
        set(v) { plain.edit().putBoolean("claudeKeyVerified", v).commit() }

    // ---- trips: shared with KL Travel (merged app, 2026-10-14) ----
    // KL Planner used to keep its own trip list. Now that Planner lives inside KL Travel there is exactly
    // one list of trips and one active trip, and Travel's Prefs owns both. This class only reads them (and
    // remembers the optional start/end dates, which Travel has no field for); adding, removing and
    // switching trips goes through TripHost so Travel's own screens and database stay in step.
    private val travel = com.kl.travel.data.Prefs(context)

    private fun sheetIdOf(url: String): String? = com.kl.travel.planner.core.Links.sheetId(url)

    private fun dates(): JSONObject = try { JSONObject(plain.getString("tripDates", "{}") ?: "{}") } catch (e: Exception) { JSONObject() }

    /** Trips whose link is a real Google Sheets link, in Travel's order. A Travel trip with a blank or
     *  unrecognizable link can't be written to, so it simply isn't offered here. */
    fun trips(): List<Trip> {
        val d = dates()
        return travel.trips().mapNotNull { t ->
            val id = sheetIdOf(t.sheetUrl) ?: return@mapNotNull null
            val range = d.optJSONArray(id)
            Trip(t.name, id, t.sheetUrl, range?.optString(0) ?: "", range?.optString(1) ?: "")
        }
    }

    /** Only the start/end dates live here; list membership is Travel's (see the note above). */
    fun saveTrips(trips: List<Trip>) {
        val d = JSONObject()
        trips.forEach { if (it.startDate.isNotBlank() || it.endDate.isNotBlank()) d.put(it.sheetId, JSONArray().put(it.startDate).put(it.endDate)) }
        plain.edit().putString("tripDates", d.toString()).apply()
    }

    /** Headless fallbacks used only when no [com.kl.travel.planner.ui.TripHost] is attached (unit tests,
     *  previews); in the real app Travel's view model does these so its own screens and database follow. */
    fun addTravelTrip(name: String, url: String) { travel.activeTripId = travel.addTrip(name, url).id }
    fun removeTravelTrip(sheetId: String) {
        travel.trips().firstOrNull { sheetIdOf(it.sheetUrl) == sheetId }?.let { travel.deleteTrip(it.id) }
    }

    /** The sheet id of Travel's currently active trip ("" when there is none). */
    var activeTripId: String
        get() = travel.activeTrip()?.let { sheetIdOf(it.sheetUrl) } ?: ""
        set(v) { travel.trips().firstOrNull { sheetIdOf(it.sheetUrl) == v }?.let { travel.activeTripId = it.id } }

    fun accounts(): List<EmailAccount> {
        val arr = JSONArray(secure.getString("accounts", "[]"))
        return (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            EmailAccount(
                id = o.getString("id"), label = o.optString("label"), provider = o.optString("provider", "custom"),
                host = o.getString("host"), port = o.optInt("port", 993), user = o.getString("user"),
                password = o.getString("password"), ssl = o.optBoolean("ssl", true), folder = o.optString("folder", "INBOX"),
                oauth = o.optBoolean("oauth", false), refreshToken = o.optString("refreshToken", "")
            )
        }
    }

    fun saveAccounts(list: List<EmailAccount>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(
                JSONObject().put("id", it.id).put("label", it.label).put("provider", it.provider).put("host", it.host)
                    .put("port", it.port).put("user", it.user).put("password", it.password).put("ssl", it.ssl).put("folder", it.folder)
                    .put("oauth", it.oauth).put("refreshToken", it.refreshToken)
            )
        }
        secure.edit().putString("accounts", arr.toString()).apply()
    }

    /** Draft keys already written to a sheet, so the Inbox does not offer them twice. */
    /** Settings a backup carries, keyed with Backup.PLANNER_PREFIX. Mail account passwords and the Google
     *  sign-in are left out on purpose: reconnect those after a restore. */
    fun exportBackup(): Map<String, Any?> = mapOf(
        "planner_tripDates" to plain.getString("tripDates", "{}"),
        "planner_googlePlacesProjectId" to googlePlacesProjectId,
        "planner_claudeModel" to claudeModel,
        "planner_placesKey" to placesKey,
        "planner_claudeKey" to claudeKey,
        "planner_searchDays" to searchDays,
        "planner_searchMax" to searchMax,
    )

    fun importBackup(m: Map<String, Any>) {
        (m["planner_tripDates"] as? String)?.let { plain.edit().putString("tripDates", it).apply() }
        (m["planner_googlePlacesProjectId"] as? String)?.let { googlePlacesProjectId = it }
        (m["planner_claudeModel"] as? String)?.let { claudeModel = it }
        (m["planner_placesKey"] as? String)?.let { placesKey = it }
        (m["planner_claudeKey"] as? String)?.let { claudeKey = it }
        (m["planner_searchDays"] as? Int)?.let { searchDays = it }
        (m["planner_searchMax"] as? Int)?.let { searchMax = it }
    }

    /** Email import > Search for one trip: the mailbox, folder and keyword last used for this trip (by sheet id). */
    fun tripMailSearch(sheetId: String): com.kl.travel.planner.net.TripMailSearch? =
        com.kl.travel.planner.net.TripMailSearch.decode(plain.getString("tripMail_$sheetId", null))

    fun setTripMailSearch(sheetId: String, s: com.kl.travel.planner.net.TripMailSearch) =
        plain.edit().putString("tripMail_$sheetId", s.encode()).apply()

    fun imported(): Set<String> = plain.getStringSet("imported", emptySet()) ?: emptySet()

    fun markImported(keys: Collection<String>) {
        val all = (imported() + keys).toList().takeLast(3000).toSet()
        plain.edit().putStringSet("imported", all).apply()
    }

    fun clearImported() = plain.edit().remove("imported").apply()
}
