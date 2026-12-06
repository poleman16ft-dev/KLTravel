package com.kl.travel.planner.net

import com.kl.travel.planner.core.EmailMessage
import com.kl.travel.planner.core.TextClean
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.OffsetDateTime

/** Reads travel-looking messages via Microsoft Graph (graph.microsoft.com) using an OAuth access token
 *  from MicrosoftAuth -- the "Connect Outlook" replacement for IMAP+app-password sign-in, which Microsoft
 *  blocks for most personal Hotmail/Outlook.com/Live accounts. Read-only (Mail.Read scope): never
 *  modifies, sends, deletes or marks anything read, same guarantee as ImapClient/GmailApiClient.
 *
 *  Graph hands back each message's body as plain text or HTML directly (body.contentType/body.content) --
 *  no MIME-part walking needed the way ImapClient/GmailApiClient have to do. */
class OutlookApiClient(
    private val transport: Transport,
    private val accessToken: () -> String
) {
    private fun call(url: String): JSONObject {
        val headers = mapOf("Authorization" to "Bearer ${accessToken()}")
        val res = transport.send("GET", url, headers)
        val text = res.body.trim()
        val json = try { if (text.isEmpty()) JSONObject() else JSONObject(text) } catch (e: Exception) { JSONObject() }
        if (res.code !in 200..299) {
            val msg = json.optJSONObject("error")?.optString("message")?.takeIf { it.isNotBlank() }
                ?: "Microsoft Graph error (HTTP ${res.code})"
            // v1.7.57: the message above is often generic ("Microsoft Graph error (HTTP 403)") because the
            // response body doesn't always match Graph's usual {"error":{"message":...}} shape -- logging the
            // raw body (truncated) here too so a failure this app can't explain to the user is still fully
            // diagnosable from Settings' debug log, without needing to reproduce it with a packet capture.
            DebugLog.log("outlook GET -> HTTP ${res.code}, error: $msg, body: ${text.take(500)}")
            throw MailException(msg)
        }
        return json
    }

    /** v1.7.58: used to call GET /v1.0/me?$select=mail,userPrincipalName just to report back the signed-in
     *  address -- but King Louie's real hotmail.com account hit a reproducible 403 "UnknownError" (Graph's
     *  own generic, empty-message catch-all) specifically on /me, confirmed via Microsoft's own Q&A forum as
     *  a known, account-specific /me quirk on personal Microsoft accounts that leaves every OTHER Graph
     *  endpoint working fine for the same account/token/app registration. Since this app already has the
     *  signed-in address from the ID token (MicrosoftAuth.exchangeCode's TokenResult.email, no Graph call
     *  needed for that at all), /me was only ever being called here to prove the token/permissions work --
     *  and this app's actual job is reading mail, not reading a profile, so a tiny real mail call
     *  ($top=1, no body) proves the exact same thing without ever touching the endpoint that's broken for
     *  this account. [knownEmail] (the caller's already-known address) is used for the confirmation message. */
    fun testConnection(knownEmail: String = ""): String {
        call("https://graph.microsoft.com/v1.0/me/messages?\$top=1&\$select=subject")
        return "Connected${if (knownEmail.isNotBlank()) " as $knownEmail" else ""}."
    }

    /** Newest-first travel-looking messages from the last [sinceDays] days, filtered server-side by date
     *  and then re-checked against the exact same [ImapClient.looksLikeTravel] rule every other provider
     *  in this app uses, so Outlook/Gmail/IMAP accounts all behave identically from here on. */
    fun fetchCandidates(sinceDays: Int = 120, maxMessages: Int = 60): List<EmailMessage> =
        fetchCandidates(SearchDepth(sinceDays, maxMessages, maxMessages * 10))

    /** Pages newest-first through the mailbox (200 per page, headers only), keeps what looks like travel,
     *  and fetches the body only for those matches -- so even an "entire account" scan stays light. */
    fun fetchCandidates(depth: SearchDepth): List<EmailMessage> {
        val filterPart = depth.sinceDays?.let {
            val since = LocalDate.now().minusDays(it.toLong())
            "&\$filter=${enc("receivedDateTime ge ${since}T00:00:00Z")}"
        } ?: ""
        var url: String? = "https://graph.microsoft.com/v1.0/me/messages?" +
            "\$top=200&\$orderby=${enc("receivedDateTime desc")}$filterPart&\$select=${enc("subject,from,receivedDateTime,parentFolderId")}"
        val hits = mutableListOf<Triple<String, String, JSONObject>>()
        var scanned = 0
        // 3.6.3: mail in Deleted Items (and folders inside it) is ignored. Looked up only once a message says
        // which folder it's in.
        var deleted: Set<String>? = null
        while (url != null && scanned < depth.scanLimit && hits.size < depth.maxMessages) {
            val j = call(url)
            val arr = j.optJSONArray("value") ?: JSONArray()
            for (i in 0 until arr.length()) {
                scanned++
                val m = arr.getJSONObject(i)
                val subject = m.optString("subject")
                val from = m.optJSONObject("from")?.optJSONObject("emailAddress")?.optString("address").orEmpty()
                if (!ImapClient.looksLikeTravel(from, subject)) continue
                val folder = m.optString("parentFolderId")
                if (folder.isNotBlank()) {
                    val d = deleted ?: deletedFolderIds().also { deleted = it }
                    if (folder in d) continue
                }
                hits += Triple(subject, from, m)
                if (hits.size >= depth.maxMessages) break
            }
            url = j.optString("@odata.nextLink").takeIf { it.isNotBlank() }
        }
        val out = mutableListOf<EmailMessage>()
        for ((subject, from, m) in hits) {
            val date = try { OffsetDateTime.parse(m.optString("receivedDateTime")).toLocalDate() } catch (e: Exception) { continue }
            val id = m.optString("id")
            val bodyObj = call("https://graph.microsoft.com/v1.0/me/messages/${enc(id)}?\$select=body").optJSONObject("body")
            val content = bodyObj?.optString("content").orEmpty()
            val body = if (bodyObj?.optString("contentType").equals("html", ignoreCase = true)) TextClean.htmlToText(content) else content
            out += EmailMessage(id, from, subject, date, body)
        }
        DebugLog.log("outlook fetch -> scanned $scanned, ${out.size} travel-looking, window=${depth.sinceDays?.let { "${it}d" } ?: "all time"}")
        return out
    }

    /** Deleted Items (Microsoft's well-known "deleteditems" folder, whatever it's called in the account's
     *  language) and every folder inside it. Empty when it can't be looked up, so nothing else is affected. */
    fun deletedFolderIds(): Set<String> = try {
        val root = call("https://graph.microsoft.com/v1.0/me/mailFolders/deleteditems?\$select=id").optString("id")
        val out = LinkedHashSet<String>()
        fun walk(id: String, depth: Int) {
            if (id.isBlank() || !out.add(id) || depth > 6) return
            var next: String? = "https://graph.microsoft.com/v1.0/me/mailFolders/${enc(id)}/childFolders?includeHiddenFolders=true&\$top=250&\$select=${enc("id")}"
            while (next != null) {
                val j = call(next)
                val arr = j.optJSONArray("value") ?: JSONArray()
                for (i in 0 until arr.length()) walk(arr.getJSONObject(i).optString("id"), depth + 1)
                next = j.optString("@odata.nextLink").takeIf { it.isNotBlank() }
            }
        }
        walk(root, 0)
        out
    } catch (e: Exception) {
        DebugLog.log("outlook: couldn't look up Deleted Items (${e.message?.take(80)}), not filtering it")
        emptySet()
    }

    /** Every mail folder, nested ones as "Parent/Child", Inbox first and the rest A to Z.
     *  3.5.1: two passes, merged by folder id, because one alone missed folders on some Outlook.com accounts:
     *  1. Microsoft's folder "delta" list, which returns every folder at every depth in one flat list (with each
     *     folder's parent), so sub-folders don't depend on a parent reporting its child count;
     *  2. a walk down the folder tree including hidden folders (includeHiddenFolders=true), which also covers
     *     accounts where the delta list isn't available. */
    fun listFolders(): List<MailFolder> {
        val sel = enc("id,displayName,parentFolderId,childFolderCount")
        // --- pass 1: delta (flat, every depth)
        data class Raw(val id: String, val name: String, val parent: String)
        val flat = LinkedHashMap<String, Raw>()
        val deltaOk = try {
            var next: String? = "https://graph.microsoft.com/v1.0/me/mailFolders/delta?\$select=$sel"
            var pages = 0
            while (next != null && pages < 50) {
                val j = call(next); pages++
                val arr = j.optJSONArray("value") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val f = arr.getJSONObject(i)
                    val id = f.optString("id").takeIf { it.isNotBlank() } ?: continue
                    if (f.has("@removed")) continue
                    flat[id] = Raw(id, f.optString("displayName").ifBlank { "(no name)" }, f.optString("parentFolderId"))
                }
                next = j.optString("@odata.nextLink").takeIf { it.isNotBlank() }
            }
            true
        } catch (e: Exception) {
            DebugLog.log("outlook folders: delta list failed (${e.message?.take(80)}), using the folder tree only")
            false
        }
        // The mailbox root ("Top of Information Store") is the parent of the top-level folders; it is not a folder
        // you can file mail in, so it is left out of names and of the list.
        val rootIds = HashSet<String>()
        fun pathOf(id: String): String {
            val parts = mutableListOf<String>()
            var cur = flat[id]; var guard = 0
            while (cur != null && cur.id !in rootIds && guard++ < 12) { parts += cur.name; cur = flat[cur.parent] }
            return parts.reversed().joinToString("/")
        }
        val byId = LinkedHashMap<String, String>()
        // --- pass 2: tree walk, hidden folders included
        val treeCount = intArrayOf(0)
        fun walk(url: String, prefix: String, depth: Int) {
            var next: String? = url
            while (next != null) {
                val j = call(next)
                val arr = j.optJSONArray("value") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val f = arr.getJSONObject(i)
                    val id = f.optString("id").takeIf { it.isNotBlank() } ?: continue
                    val name = prefix + f.optString("displayName").ifBlank { "(no name)" }
                    if (depth == 0) f.optString("parentFolderId").takeIf { it.isNotBlank() }?.let { rootIds += it }
                    treeCount[0]++
                    byId[id] = name
                    if (f.optInt("childFolderCount", 0) > 0 && depth < 8) {
                        walk("https://graph.microsoft.com/v1.0/me/mailFolders/${enc(id)}/childFolders?includeHiddenFolders=true&\$top=250&\$select=$sel", "$name/", depth + 1)
                    }
                }
                next = j.optString("@odata.nextLink").takeIf { it.isNotBlank() }
            }
        }
        try {
            walk("https://graph.microsoft.com/v1.0/me/mailFolders?includeHiddenFolders=true&\$top=250&\$select=$sel", "", 0)
        } catch (e: Exception) {
            if (!deltaOk) throw e
            DebugLog.log("outlook folders: folder tree failed (${e.message?.take(80)}), using the delta list only")
        }
        // Without the tree, the root is the one folder that is nobody's child but is everyone's ancestor: a delta
        // folder whose parent isn't in the list. If that folder is itself in the list (some accounts), drop it.
        if (rootIds.isEmpty()) flat.values.filter { it.parent.isNotBlank() && it.parent !in flat }.forEach { rootIds += it.parent }
        flat.values.filter { it.name.equals("Top of Information Store", true) }.forEach { rootIds += it.id }
        for (id in flat.keys) if (id !in byId && id !in rootIds) byId[id] = pathOf(id)
        rootIds.forEach { byId.remove(it) }
        // 3.6.3: Deleted Items and everything inside it are left out of the list.
        val deleted = deletedFolderIds()
        val out = byId.filterKeys { it !in deleted }.map { (id, name) -> MailFolder(id, name) }
        DebugLog.log("outlook folders -> ${out.size} (delta ${flat.size}${if (deltaOk) "" else " failed"}, tree ${treeCount[0]}): " +
            out.joinToString(", ") { it.name }.take(1500))
        val inbox = out.filter { it.name.equals("Inbox", true) }
        return inbox + out.filterNot { it.name.equals("Inbox", true) }.sortedBy { it.name.lowercase() }
    }

    /** Trip search: the newest emails in one folder (no date limit), optionally only those mentioning [keyword]
     *  (Microsoft's own search over subject, sender and text) and, unless [everyEmail], only those that look like
     *  bookings. Bodies are fetched only for the emails kept. */
    fun fetchFolder(folderId: String, keyword: String, everyEmail: Boolean, depth: SearchDepth = TripMailSearch.DEPTH): List<EmailMessage> {
        val k = keyword.trim().replace("\"", "")
        val base = "https://graph.microsoft.com/v1.0/me/mailFolders/${enc(folderId)}/messages?"
        val select = "\$select=${enc("subject,from,receivedDateTime")}"
        // Graph won't combine $search with $orderby, so keyword results are sorted here instead.
        var url: String? = if (k.isNotEmpty()) "$base\$top=100&\$search=${enc("\"$k\"")}&$select"
            else "$base\$top=200&\$orderby=${enc("receivedDateTime desc")}&$select"
        val heads = mutableListOf<JSONObject>()
        var scanned = 0
        while (url != null && scanned < depth.scanLimit) {
            val j = call(url)
            val arr = j.optJSONArray("value") ?: JSONArray()
            for (i in 0 until arr.length()) {
                scanned++
                val m = arr.getJSONObject(i)
                val from = m.optJSONObject("from")?.optJSONObject("emailAddress")?.optString("address").orEmpty()
                if (!everyEmail && !ImapClient.looksLikeTravel(from, m.optString("subject"))) continue
                heads += m
            }
            url = j.optString("@odata.nextLink").takeIf { it.isNotBlank() }
        }
        val out = mutableListOf<EmailMessage>()
        for (m in heads.sortedByDescending { it.optString("receivedDateTime") }.take(depth.maxMessages)) {
            val date = try { OffsetDateTime.parse(m.optString("receivedDateTime")).toLocalDate() } catch (e: Exception) { continue }
            val id = m.optString("id")
            val from = m.optJSONObject("from")?.optJSONObject("emailAddress")?.optString("address").orEmpty()
            val bodyObj = call("https://graph.microsoft.com/v1.0/me/messages/${enc(id)}?\$select=body").optJSONObject("body")
            val content = bodyObj?.optString("content").orEmpty()
            val body = if (bodyObj?.optString("contentType").equals("html", ignoreCase = true)) TextClean.htmlToText(content) else content
            out += EmailMessage(id, from, m.optString("subject"), date, body)
        }
        DebugLog.log("outlook trip search folder -> scanned $scanned, ${out.size} kept, keyword=${if (k.isEmpty()) "-" else "\"$k\""}")
        return out
    }

    private fun enc(s: String) = java.net.URLEncoder.encode(s, "UTF-8")
}
