package com.kl.travel.planner.net

import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/**
 * 5.9.0 (King Louie, searching his Outlook "Phil vaca" folder: "I get a time out when having the app try and search
 * my out look" -- with "Unable to resolve host login.microsoftonline.com" and Gmail's "Lost folder connection to
 * server" underneath). A phone's connection drops for a few seconds all the time (switching Wi-Fi to data, a weak
 * signal); one blip used to end the whole search. Now a dropped or slow connection is tried again, twice, after a
 * short wait, and if it still fails the message says what happened in plain words.
 */
object NetRetry {
    /** Waits before the 2nd and 3rd try. */
    val WAITS_MS = listOf(2_000L, 5_000L)
    /** Tests replace this so they don't really wait. */
    @Volatile var sleep: (Long) -> Unit = { Thread.sleep(it) }

    /** The causes chain, outermost first. */
    private fun chain(e: Throwable): List<Throwable> = generateSequence(e) { it.cause?.takeIf { c -> c !== it } }.take(8).toList()

    /** Never reached the server (no internet, DNS, refused): always safe to try again, even for a POST. */
    fun neverConnected(e: Throwable) = chain(e).any { it is UnknownHostException || it is ConnectException || it is NoRouteToHostException }

    /** A blip: never connected, or the connection was slow or dropped. Safe to retry for reads. */
    fun isBlip(e: Throwable): Boolean = chain(e).any {
        it is UnknownHostException || it is ConnectException || it is NoRouteToHostException || it is SocketTimeoutException ||
            it is SSLException || it is SocketException ||
            it.javaClass.simpleName in setOf("FolderClosedException", "StoreClosedException") ||
            (it.message.orEmpty().let { m -> m.contains("Lost folder connection", true) || m.contains("Connection reset", true) ||
                m.contains("connection dropped", true) || m.contains("timed out", true) })
    }

    /** Runs [block]; on a blip ([retryIf]) waits and tries again, up to [WAITS_MS].size more times. */
    fun <T> run(what: String, retryIf: (Throwable) -> Boolean = ::isBlip, block: () -> T): T {
        var last: Throwable? = null
        for (attempt in 0..WAITS_MS.size) {
            if (attempt > 0) { DebugLog.log("retry $attempt for $what after: ${last?.message}"); sleep(WAITS_MS[attempt - 1]) }
            try { return block() } catch (e: Throwable) {
                if (!retryIf(e)) throw e
                last = e
            }
        }
        throw last!!
    }

    /** What to tell the person after the retries ran out. */
    fun explain(e: Throwable, host: String): String {
        val c = chain(e)
        return when {
            c.any { it is UnknownHostException } ->
                "Couldn't reach $host -- your phone had no working internet just then (tried 3 times). Check Wi-Fi or mobile data, " +
                    "turn off any VPN, ad blocker or Private DNS that might block it, then try again."
            c.any { it is SocketTimeoutException } || c.any { it.message.orEmpty().contains("timed out", true) } ->
                "$host took too long to answer (tried 3 times). Try again on a stronger connection, or add a keyword " +
                    "(like the confirmation number) so fewer emails are read."
            c.any { it is ConnectException || it is NoRouteToHostException } ->
                "Couldn't connect to $host (tried 3 times). Check your internet and try again."
            else -> "The connection to $host dropped (tried 3 times). Check your internet and try again."
        }
    }
}
