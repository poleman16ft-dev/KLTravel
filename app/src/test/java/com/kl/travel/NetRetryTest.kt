package com.kl.travel

import com.kl.travel.planner.net.NetRetry
import com.kl.travel.planner.net.NetworkException
import com.kl.travel.planner.net.UrlTransport
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.net.ServerSocket
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.mail.MessagingException

/** 5.9.0 (King Louie: "I get a time out when having the app try and search my out look"). */
class NetRetryTest {
    private val waits = mutableListOf<Long>()
    @Before fun noRealWaiting() { NetRetry.sleep = { waits += it } }
    @After fun restore() { NetRetry.sleep = { Thread.sleep(it) } }

    @Test fun noInternetIsTriedThreeTimesThenExplainedPlainly() {
        val e = runCatching { UrlTransport.send("GET", "http://login.microsoftonline.invalid/token") }.exceptionOrNull()
        assertTrue(e is NetworkException)
        assertEquals("waited 2 s then 5 s", listOf(2_000L, 5_000L), waits)
        assertTrue(e!!.message!!, e.message!!.startsWith("Couldn't reach login.microsoftonline.invalid -- your phone had no working internet"))
        assertTrue(e.message!!.contains("Private DNS"))
        assertFalse(e.message!!.contains("Network problem"))
    }

    @Test fun aPostThatNeverReachedTheServerIsRetriedButOneThatDidIsNot() {
        runCatching { UrlTransport.send("POST", "http://login.microsoftonline.invalid/token", body = "x") }
        assertEquals(2, waits.size)
        // A POST that reached a server and then timed out is not sent again (it might have gone through).
        var tries = 0
        runCatching { NetRetry.run("post", retryIf = NetRetry::neverConnected) { tries++; throw SocketTimeoutException("Read timed out") } }
        assertEquals(1, tries)
    }

    @Test fun aServerThatRefusesIsRetriedAndARealAnswerIsNot() {
        val port = ServerSocket(0).use { it.localPort }        // nothing listens here now
        runCatching { UrlTransport.send("GET", "http://127.0.0.1:$port/") }.exceptionOrNull()!!.let {
            assertTrue(it.message!!, it.message!!.startsWith("Couldn't connect to 127.0.0.1"))
        }
        assertEquals(2, waits.size)
    }

    @Test fun aBlipThatClearsUpJustWorks() {
        var tries = 0
        val r = NetRetry.run("search") { tries++; if (tries < 3) throw SocketTimeoutException("timeout") else "found 4 emails" }
        assertEquals("found 4 emails", r); assertEquals(3, tries)
    }

    @Test fun gmailLostFolderConnectionIsABlipAndSignInRefusedIsNot() {
        assertTrue(NetRetry.isBlip(MessagingException("Lost folder connection to server")))
        assertTrue(NetRetry.isBlip(RuntimeException("Could not connect", UnknownHostException("imap.gmail.com"))))
        assertFalse(NetRetry.isBlip(javax.mail.AuthenticationFailedException("Invalid credentials")))
        assertFalse(NetRetry.isBlip(IllegalStateException("Folder \"Phil vaca\" was not found")))
        var tries = 0
        runCatching { NetRetry.run("imap") { tries++; throw javax.mail.AuthenticationFailedException("no") } }
        assertEquals("a wrong password isn't retried", 1, tries)
        assertEquals("The connection to imap.gmail.com dropped (tried 3 times). Check your internet and try again.",
            NetRetry.explain(MessagingException("Lost folder connection to server"), "imap.gmail.com"))
        assertTrue(NetRetry.explain(SocketTimeoutException("Read timed out"), "graph.microsoft.com").startsWith("graph.microsoft.com took too long to answer"))
    }
}
