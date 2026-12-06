package com.kl.travel.net

import android.content.Context
import com.kl.travel.planner.net.GoogleAuth
import com.kl.travel.planner.net.SheetClient
import com.kl.travel.planner.net.UrlTransport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/**
 * 3.9.3: can the people you share a trip with read your sheet? Their app reads it without signing in, so it must be
 * shared as "Anyone with the link". Checked with Drive's permissions when you're signed in to Google (and then it can
 * be fixed with one tap), otherwise by reading the sheet the way their app does.
 */
object LinkAccess {
    enum class State { PUBLIC, NOT_PUBLIC, UNKNOWN, NO_SHEET }

    /** The signed-in Google account's Drive access to a sheet's sharing settings. */
    class Drive(val isShared: (String) -> Boolean, val share: (String) -> Unit)

    fun signedInDrive(ctx: Context): Drive? {
        val auth = GoogleAuth(ctx)
        val account = auth.lastAccount() ?: return null
        val c = SheetClient(UrlTransport) { GoogleAuth(ctx).accessToken(account) }
        return Drive({ c.isSharedByLink(it) }, { c.shareByLink(it) })
    }

    /** Reads the sheet without signing in, like another person's app does. True = readable, false = not, null = offline. */
    fun publicRead(sheetId: String): Boolean? {
        val conn = (URL("https://docs.google.com/spreadsheets/d/$sheetId/export?format=csv").openConnection() as HttpURLConnection).apply {
            connectTimeout = 15000; readTimeout = 20000; instanceFollowRedirects = true
        }
        return try {
            val code = conn.responseCode
            if (code !in 200..299) return false
            if (conn.url.host.contains("accounts.google.com")) return false        // sent to a sign-in page
            val head = conn.inputStream.bufferedReader().use { r -> CharArray(200).let { b -> String(b, 0, maxOf(0, r.read(b))) } }
            !head.trimStart().startsWith("<")
        } catch (e: java.io.IOException) {
            null
        } finally { conn.disconnect() }
    }

    suspend fun check(sheetId: String?, drive: Drive?, read: (String) -> Boolean? = ::publicRead): State = withContext(Dispatchers.IO) {
        if (sheetId.isNullOrBlank()) return@withContext State.NO_SHEET
        drive?.let { d -> runCatching { d.isShared(sheetId) }.getOrNull()?.let { return@withContext if (it) State.PUBLIC else State.NOT_PUBLIC } }
        when (runCatching { read(sheetId) }.getOrNull()) { true -> State.PUBLIC; false -> State.NOT_PUBLIC; null -> State.UNKNOWN }
    }

    /**
     * 5.2.0: how many people the trip is shared with, for the number on the Share button: everyone Drive lists with
     * access to the sheet by email, plus everyone in the trip's Group, not counting you. People who only got a
     * .kltrip and never joined Group can't be seen, so they aren't counted. Null when nothing could be read.
     */
    suspend fun sharedCount(ctx: Context, sheetId: String, group: List<String>): Int? =
        count(peopleWithAccess(ctx, sheetId), group, GoogleAuth(ctx).lastAccount()?.email)

    /** Emails Drive lists with access to the sheet; null when not signed in or Drive can't say (not your sheet). */
    suspend fun peopleWithAccess(ctx: Context, sheetId: String): List<String>? = withContext(Dispatchers.IO) {
        val account = GoogleAuth(ctx).lastAccount() ?: return@withContext null
        runCatching { SheetClient(UrlTransport) { GoogleAuth(ctx).accessToken(account) }.sharedWithEmails(sheetId) }.getOrNull()
    }

    fun count(drive: List<String>?, group: List<String>, me: String?): Int? {
        if (drive == null && group.isEmpty()) return null
        val mine = me?.trim()?.lowercase()
        return (drive.orEmpty() + group.map { it.trim().lowercase() }).filter { it.isNotBlank() && it != mine }.toSet().size
    }
}
