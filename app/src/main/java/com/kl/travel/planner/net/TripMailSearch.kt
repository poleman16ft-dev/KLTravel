package com.kl.travel.planner.net

import com.kl.travel.planner.core.Draft
import org.json.JSONObject

/** One folder in a mailbox. [id] is what the provider needs to open it (the IMAP full name, e.g.
 *  "Travel/Lisbon 2027", or the Microsoft Graph folder id); [name] is what the user sees ("Travel/Lisbon 2027"). */
data class MailFolder(val id: String, val name: String)

/** "Search one folder of one mailbox for one trip" (Email import > Search for one trip). Saved per trip, so the
 *  next search for that trip is one tap.
 *  [keyword] is optional: only emails whose subject, sender or text contain it are read (a city, a hotel name,
 *  a confirmation number). [everyEmail] = the folder holds only this trip's mail, so every email in it is read,
 *  not just the ones that look like bookings (a forwarded confirmation with a subject like "Fwd: stuff" still
 *  counts). */
data class TripMailSearch(
    val accountId: String,
    val folderId: String,
    val folderName: String,
    val keyword: String = "",
    val everyEmail: Boolean = true,
) {
    fun encode(): String = JSONObject().put("account", accountId).put("folderId", folderId).put("folderName", folderName)
        .put("keyword", keyword).put("everyEmail", everyEmail).toString()

    companion object {
        /** How many emails one trip search reads at most. No date limit: the folder (and keyword) already narrow it. */
        const val MAX_EMAILS = 300
        val DEPTH = SearchDepth(null, MAX_EMAILS, 5000)

        fun decode(s: String?): TripMailSearch? = try {
            if (s.isNullOrBlank()) null else JSONObject(s).let {
                TripMailSearch(it.getString("account"), it.getString("folderId"), it.optString("folderName", it.getString("folderId")),
                    it.optString("keyword"), it.optBoolean("everyEmail", true))
            }
        } catch (e: Exception) { null }

        /** True when an email matches [keyword] (blank matches everything), case-insensitive, in the subject,
         *  the sender or the text. */
        fun matches(keyword: String, from: String, subject: String, body: String): Boolean {
            val k = keyword.trim()
            if (k.isEmpty()) return true
            return listOf(subject, from, body).any { it.contains(k, ignoreCase = true) }
        }

        /** Keeps only the drafts that fall inside the trip's dates (yyyy-MM-dd, inclusive). A stay counts when any
         *  night overlaps the trip. Drafts with no date are kept (they show up with a "date missing" problem) and so
         *  is everything when the trip has no dates set. Returns kept to how many were left out. */
        fun keepTripDates(drafts: List<Draft>, start: String, end: String): Pair<List<Draft>, Int> {
            if (start.isBlank() || end.isBlank()) return drafts to 0
            val kept = drafts.filter { d ->
                when (d) {
                    is Draft.Event -> d.row.date.isBlank() || d.row.date in start..end
                    is Draft.Lodging -> {
                        val inn = d.row.checkInDate; val out = d.row.checkOutDate.ifBlank { inn }
                        inn.isBlank() || (inn <= end && out >= start)
                    }
                }
            }
            return kept to (drafts.size - kept.size)
        }
    }
}
