package com.kl.travel.planner.net

import com.kl.travel.planner.core.EmailMessage
import com.kl.travel.planner.core.TextClean
import java.time.LocalDate
import java.time.ZoneId
import java.util.Properties
import javax.mail.BodyPart
import javax.mail.FetchProfile
import javax.mail.Folder
import javax.mail.Message
import javax.mail.Multipart
import javax.mail.Part
import javax.mail.Session
import javax.mail.Store
import javax.mail.internet.InternetAddress
import javax.mail.internet.MimeMessage

data class EmailAccount(
    val id: String,
    val label: String,
    val provider: String,
    val host: String,
    val port: Int = 993,
    val user: String,
    val password: String,
    val ssl: Boolean = true,
    val folder: String = "INBOX",
    /** True for a "Connect Gmail"/"Connect Outlook" account (see GmailApiClient/OutlookApiClient) -- no
     *  IMAP, no app password. False (the default, so old stored accounts round-trip unchanged) means the
     *  regular IMAP+app-password path below. */
    val oauth: Boolean = false,
    /** Outlook OAuth accounts only: the Microsoft refresh token used to mint a fresh access token on every
     *  use (see MicrosoftAuth.refreshAccessToken). Gmail OAuth accounts need no equivalent field -- Google
     *  Play Services already keeps the underlying Google account's own refresh token, GoogleAuth just asks
     *  it for a new access token each time. */
    val refreshToken: String = ""
)

data class ProviderPreset(val key: String, val label: String, val host: String, val port: Int, val folder: String, val help: String)

object Providers {
    val PRESETS = listOf(
        // Gmail without Google sign-in: plain IMAP with a 16-character app password. Works for anyone today --
        // the one-tap "Gmail" option below needs Google's app verification before it opens to the public.
        ProviderPreset("gmailapp", "Gmail (app password)", "imap.gmail.com", 993, "INBOX",
            "Works for any Gmail account. Tap \"Open Google app passwords\", create one (2-Step Verification must be on), then enter your Gmail address and the 16-character password below. Leave Folder blank for the Inbox, or use [Gmail]/All Mail to search everything."),
        ProviderPreset("gmail", "Gmail (one-tap sign-in, test users only)", "imap.gmail.com", 993, "INBOX",
            "Tap \"Connect Gmail\" below and approve the Google sign-in screen. No app password to create."),
        ProviderPreset("outlook", "Outlook / Hotmail / Live", "outlook.office365.com", 993, "INBOX",
            "Tap \"Connect Outlook\" below and sign in with Microsoft. No app password to create (Microsoft has switched app-password sign-in off for most personal accounts anyway)."),
        ProviderPreset("yahoo", "Yahoo Mail", "imap.mail.yahoo.com", 993, "INBOX",
            "Tap \"Open Yahoo account security\" below, sign in, open External connections, and create an app password there."),
        ProviderPreset("icloud", "iCloud Mail", "imap.mail.me.com", 993, "INBOX",
            "Create an app-specific password at account.apple.com > Sign-In and Security. Use your full iCloud address as the user."),
        ProviderPreset("aol", "AOL Mail", "imap.aol.com", 993, "INBOX",
            "Create an app password in AOL Account Security."),
        ProviderPreset("zoho", "Zoho Mail", "imap.zoho.com", 993, "INBOX", "Create an application-specific password in Zoho Accounts."),
        ProviderPreset("gmx", "GMX / Mail.com", "imap.gmx.com", 993, "INBOX", "Enable IMAP access in the GMX settings."),
        ProviderPreset("custom", "Other (custom IMAP)", "", 993, "INBOX", "Enter your provider's IMAP server, port 993 with SSL.")
    )
    fun byKey(key: String) = PRESETS.firstOrNull { it.key == key } ?: PRESETS.last()

    /** Providers hidden from the "Add an account" dropdown because their sign-in doesn't work well enough
     *  to offer yet (King Louie, 2026-10-14: "hide the emails that dont work for now" -- Yahoo; 2026-10-14 also iCloud, AOL, Zoho, GMX; 2026-10-15 Gmail one-tap). The preset
     *  itself stays in [PRESETS] so an already-saved Yahoo account still resolves and any helper that looks
     *  a provider up by key keeps working; remove the key from this set to bring the option back. */
    val HIDDEN = setOf("yahoo", "icloud", "aol", "zoho", "gmx", "gmail")

    /** What the Settings dropdown actually offers: every preset except the hidden ones. */
    val VISIBLE: List<ProviderPreset> get() = PRESETS.filter { it.key !in HIDDEN }
}

class MailException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** Reads travel-looking messages from any IMAP mailbox (read-only; never marks mail as read). */
class ImapClient {
    private fun connect(acc: EmailAccount): Store {
        val proto = if (acc.ssl) "imaps" else "imap"
        val props = Properties().apply {
            put("mail.store.protocol", proto)
            put("mail.$proto.connectiontimeout", "15000")
            put("mail.$proto.timeout", "45000")
            put("mail.$proto.peek", "true")
            put("mail.$proto.ssl.trust", acc.host)
            if (acc.ssl) put("mail.$proto.ssl.enable", "true")
        }
        val store = Session.getInstance(props).getStore(proto)
        try {
            store.connect(acc.host, acc.port, acc.user, acc.password)
        } catch (e: javax.mail.AuthenticationFailedException) {
            DebugLog.log("imap connect ${acc.host} (${acc.user}) -> sign-in refused")
            throw MailException("Sign-in was refused. Check the user name and use an app password (not your normal password).", e)
        } catch (e: Exception) {
            DebugLog.log("imap connect ${acc.host} (${acc.user}) -> failed: ${e.message ?: e.javaClass.simpleName}")
            throw MailException("Could not connect to ${acc.host}: ${e.message ?: e.javaClass.simpleName}", e)
        }
        DebugLog.log("imap connect ${acc.host} (${acc.user}) -> ok")
        return store
    }

    fun testConnection(acc: EmailAccount): String {
        val store = connect(acc)
        try {
            val f = store.getFolder(acc.folder)
            if (!f.exists()) throw MailException("Folder \"${acc.folder}\" was not found on this account")
            f.open(Folder.READ_ONLY)
            val n = f.messageCount
            f.close(false)
            return "Connected. $n messages in ${acc.folder}."
        } finally {
            runCatching { store.close() }
        }
    }

    /** Newest-first travel-looking messages from the last [sinceDays] days (older overload, kept for callers/tests). */
    fun fetchCandidates(acc: EmailAccount, sinceDays: Int = 120, scanLimit: Int = 400, maxMessages: Int = 60): List<EmailMessage> =
        fetchCandidates(acc, SearchDepth(sinceDays, maxMessages, scanLimit))

    /** Newest-first travel-looking messages per [depth]. A normal scan reads the account's own folder
     *  (Inbox by default); [SearchDepth.entire] walks every folder that holds messages and drops duplicates
     *  (the same message-id appearing in two folders, as Gmail's IMAP does with labels). */
    fun fetchCandidates(acc: EmailAccount, depth: SearchDepth): List<EmailMessage> {
        val store = connect(acc)
        try {
            val folders: List<Folder> = if (depth.entire) {
                val all = store.defaultFolder.list("*").toList()
                val trash = deletedFolderNames(all)
                all.filter { it.type and Folder.HOLDS_MESSAGES != 0 && !inDeleted(it, trash) }
            } else {
                val f = store.getFolder(acc.folder)
                if (!f.exists()) throw MailException("Folder \"${acc.folder}\" was not found on this account")
                listOf(f)
            }
            val cutoff = depth.sinceDays?.let { LocalDate.now().minusDays(it.toLong()) }
            val out = mutableListOf<EmailMessage>()
            val seen = HashSet<String>()
            var scanned = 0
            for (folder in folders) {
                if (out.size >= depth.maxMessages) break
                try { folder.open(Folder.READ_ONLY) } catch (e: Exception) {
                    DebugLog.log("imap fetch ${acc.host} -> skipped folder ${folder.fullName}: ${e.message}")
                    continue
                }
                try {
                    val total = folder.messageCount
                    if (total == 0) continue
                    val oldest = if (depth.scanLimit >= total) 1 else total - depth.scanLimit + 1
                    // Walk newest-first in chunks so a huge folder is never held in memory all at once.
                    var hi = total
                    while (hi >= oldest && out.size < depth.maxMessages) {
                        val lo = maxOf(oldest, hi - 199)
                        val msgs = folder.getMessages(lo, hi)
                        folder.fetch(msgs, FetchProfile().apply { add(FetchProfile.Item.ENVELOPE) })
                        scanned += msgs.size
                        for (m in msgs.reversed()) {
                            if (out.size >= depth.maxMessages) break
                            val date = dateOf(m) ?: continue
                            if (cutoff != null && date.isBefore(cutoff)) continue
                            val from = fromOf(m)
                            val subject = runCatching { m.subject }.getOrNull().orEmpty()
                            if (!looksLikeTravel(from, subject)) continue
                            val id = runCatching { (m as? MimeMessage)?.messageID }.getOrNull() ?: "${acc.id}:${folder.fullName}:${m.messageNumber}"
                            if (!seen.add(id)) continue
                            val body = runCatching { bodyOf(m) }.getOrDefault("")
                            out += EmailMessage(id, from, subject, date, body)
                        }
                        hi = lo - 1
                    }
                } finally {
                    runCatching { folder.close(false) }
                }
            }
            DebugLog.log("imap fetch ${acc.host} (${acc.user}) -> scanned $scanned in ${folders.size} folder(s), ${out.size} travel-looking, window=${depth.sinceDays?.let { "${it}d" } ?: "all time"}")
            return out
        } finally {
            runCatching { store.close() }
        }
    }

    /** Every folder on the account that can hold mail, by full name ("INBOX", "Travel/Lisbon 2027",
     *  "[Gmail]/All Mail"), Inbox first and the rest A to Z. */
    fun listFolders(acc: EmailAccount): List<MailFolder> {
        val store = connect(acc)
        try {
            val all = store.defaultFolder.list("*").toList()
            val trash = deletedFolderNames(all)
            val names = all
                .filter { runCatching { it.type and Folder.HOLDS_MESSAGES != 0 }.getOrDefault(false) && !inDeleted(it, trash) }
                .map { it.fullName }
                .distinct()
            val sorted = names.filter { it.equals("INBOX", true) } + names.filterNot { it.equals("INBOX", true) }.sortedBy { it.lowercase() }
            DebugLog.log("imap folders ${acc.host} (${acc.user}) -> ${sorted.size}")
            return sorted.map { MailFolder(it, it) }
        } finally {
            runCatching { store.close() }
        }
    }

    /** Trip search: the newest emails in one folder (no date limit), optionally only those mentioning [keyword]
     *  (searched by the mail server in subject, sender and text) and, unless [everyEmail], only those that look
     *  like bookings. Read-only, like everything else here. */
    fun fetchFolder(acc: EmailAccount, folderName: String, keyword: String, everyEmail: Boolean, depth: SearchDepth = TripMailSearch.DEPTH): List<EmailMessage> {
        val store = connect(acc)
        try {
            val folder = store.getFolder(folderName)
            if (!folder.exists()) throw MailException("Folder \"$folderName\" was not found on this account")
            folder.open(Folder.READ_ONLY)
            try {
                val k = keyword.trim()
                fun newest(): Array<Message> {
                    val total = folder.messageCount
                    return if (total == 0) emptyArray() else folder.getMessages(maxOf(1, total - depth.scanLimit + 1), total)
                }
                // With a keyword the mail server does the searching. A few servers refuse that kind of search; then
                // the newest messages are read and checked here instead ([checkKeywordHere]).
                var checkKeywordHere = false
                val all: Array<Message> = if (k.isEmpty()) newest() else try {
                    folder.search(javax.mail.search.OrTerm(arrayOf(
                        javax.mail.search.SubjectTerm(k), javax.mail.search.FromStringTerm(k), javax.mail.search.BodyTerm(k))))
                } catch (e: javax.mail.MessagingException) {
                    DebugLog.log("imap trip search ${acc.host}: server search refused (${e.message?.take(80)}), checking the keyword on the phone")
                    checkKeywordHere = true
                    newest()
                }
                folder.fetch(all, FetchProfile().apply { add(FetchProfile.Item.ENVELOPE) })
                val out = mutableListOf<EmailMessage>()
                val seen = HashSet<String>()
                for (m in all.sortedByDescending { runCatching { it.receivedDate ?: it.sentDate }.getOrNull() }) {
                    if (out.size >= depth.maxMessages) break
                    val date = dateOf(m) ?: continue
                    val from = fromOf(m)
                    val subject = runCatching { m.subject }.getOrNull().orEmpty()
                    if (!everyEmail && !looksLikeTravel(from, subject)) continue
                    val id = runCatching { (m as? MimeMessage)?.messageID }.getOrNull() ?: "${acc.id}:${folder.fullName}:${m.messageNumber}"
                    if (!seen.add(id)) continue
                    val body = runCatching { bodyOf(m) }.getOrDefault("")
                    if (checkKeywordHere && !TripMailSearch.matches(k, from, subject, body)) continue
                    out += EmailMessage(id, from, subject, date, body)
                }
                DebugLog.log("imap trip search ${acc.host} (${acc.user}) folder=$folderName keyword=${if (k.isEmpty()) "-" else "\"$k\""} -> ${all.size} matched, ${out.size} kept")
                return out
            } finally {
                runCatching { folder.close(false) }
            }
        } finally {
            runCatching { store.close() }
        }
    }

    /** 3.6.3: the account's deleted-mail folders -- flagged \Trash by the server (Gmail's "[Gmail]/Trash",
     *  Outlook's "Deleted Items"), or named like one when the server doesn't flag it. Mail in them, or in folders
     *  inside them, is ignored. */
    private fun deletedFolderNames(all: List<Folder>): Set<String> = all.filter { f ->
        val attrs = runCatching { (f as? com.sun.mail.imap.IMAPFolder)?.attributes?.toList() }.getOrNull().orEmpty()
        attrs.any { it.equals("\\Trash", true) } || DELETED_NAME.matches(f.name)
    }.map { it.fullName }.toSet()

    private fun inDeleted(f: Folder, trash: Set<String>): Boolean {
        val sep = runCatching { f.separator }.getOrDefault('/')
        return trash.any { t -> f.fullName == t || f.fullName.startsWith("$t$sep") }
    }

    private fun fromOf(m: Message): String {
        val a = runCatching { m.from?.firstOrNull() }.getOrNull()
        return if (a is InternetAddress) a.address.orEmpty() else a?.toString().orEmpty()
    }

    private fun dateOf(m: Message): LocalDate? {
        val d = runCatching { m.receivedDate ?: m.sentDate }.getOrNull() ?: return null
        return d.toInstant().atZone(ZoneId.systemDefault()).toLocalDate()
    }

    companion object {
        private val DELETED_NAME = Regex("(?i)trash|deleted|deleted (items|messages)|bin|papierkorb|corbeille|papelera")
        private val SUBJECT_HINT = Regex("(?i)confirm|itinerary|reservation|booking|e-?ticket|receipt|your trip|flight|check-?in|boarding|your stay|hotel")
        private val PROMO = Regex("(?i)\\b(sale|deal|deals|offer|points|rewards|newsletter|rate your|survey|% off|save up|enjoy your|gift|unsubscribe)\\b")
        private val SENDER_HINT = Regex(
            "(?i)opentable|ihg\\.com|expedia|booking\\.com|airbnb|marriott|hilton|hyatt|southwest|@.*aa\\.com|delta|united\\.com|jetblue|alaskaair|" +
                "spirit\\.com|flyfrontier|rover\\.com|sevenrooms|stubhub|ticketmaster|chasetravel|cebupacific|kayak|hotels\\.com|vrbo|priceline|orbitz|travelocity|agoda|viator|getyourguide|resy|tock"
        )

        fun looksLikeTravel(from: String, subject: String): Boolean {
            val subjectHit = SUBJECT_HINT.containsMatchIn(subject)
            val senderHit = SENDER_HINT.containsMatchIn(from)
            if (!subjectHit && !senderHit) return false
            if (PROMO.containsMatchIn(subject) && !Regex("(?i)confirm|itinerary|receipt").containsMatchIn(subject)) return false
            return true
        }

        fun bodyOf(p: Part): String {
            val plain = findText(p, "text/plain")
            if (!plain.isNullOrBlank()) return plain
            val html = findText(p, "text/html") ?: return ""
            return TextClean.htmlToText(html)
        }

        private fun findText(p: Part, mime: String): String? {
            if (p.isMimeType(mime)) return (p.content as? String)
            if (p.isMimeType("multipart/*")) {
                val mp = p.content as Multipart
                for (i in 0 until mp.count) {
                    val part: BodyPart = mp.getBodyPart(i)
                    if (Part.ATTACHMENT.equals(part.disposition, ignoreCase = true)) continue
                    findText(part, mime)?.let { return it }
                }
            }
            return null
        }
    }
}
