package com.kl.travel.planner

import com.icegreen.greenmail.util.GreenMail
import com.icegreen.greenmail.util.GreenMailUtil
import com.icegreen.greenmail.util.ServerSetup
import com.kl.travel.planner.core.Draft
import com.kl.travel.planner.core.EmailParsers
import com.kl.travel.planner.net.DebugLog
import com.kl.travel.planner.net.EmailAccount
import com.kl.travel.planner.net.ImapClient
import com.kl.travel.planner.net.SearchDepth
import com.kl.travel.planner.net.MailException
import javax.mail.internet.MimeMessage
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/** Runs the real ImapClient against an in-process IMAP server. */
class ImapClientTest {
    private val setup = ServerSetup(31430, "127.0.0.1", "imap")
    private lateinit var server: GreenMail
    private val account = EmailAccount("a1", "Test", "custom", "127.0.0.1", 31430, "me@localhost", "pw", ssl = false)

    private fun fixtureMessage(name: String): MimeMessage {
        val f = Fixtures.load(name)
        return GreenMailUtil.createTextEmail("me@localhost", f.from, f.subject, f.body, setup)
    }

    @Before fun start() {
        server = GreenMail(setup)
        server.setUser("me@localhost", "me@localhost", "pw")
        server.start()
        val user = server.getManagers().userManager.getUserByEmail("me@localhost")
        user.deliver(fixtureMessage("generic_unknown.txt"))
        user.deliver(fixtureMessage("ihg_hotel_indigo.txt"))
        user.deliver(fixtureMessage("ihg_marketing.txt"))
        user.deliver(fixtureMessage("opentable_copper_creek.txt"))
        user.deliver(fixtureMessage("cebu_ojhwvm.txt"))
        // an HTML-only confirmation, as many hotels send
        val html = MimeMessage(GreenMailUtil.getSession(setup))
        html.setFrom("reservations@marriott.com")
        html.setRecipients(javax.mail.Message.RecipientType.TO, "me@localhost")
        html.subject = "Your reservation at Courtyard Dallas Downtown is confirmed"
        html.setContent(
            "<html><head><style>p{color:red}</style></head><body><p>Confirmation Number: 88812345</p><p>Check-in: Sep 25, 2026</p>" +
                "<p>Check-out: Sep 26, 2026</p></body></html>", "text/html"
        )
        html.saveChanges()
        user.deliver(html)
    }

    @After fun stop() { server.stop(); DebugLog.clear() }

    @Test fun connectionTestReportsMessageCount() {
        val msg = ImapClient().testConnection(account)
        assertTrue(msg, msg.startsWith("Connected. 6 messages"))
    }

    @Test fun wrongPasswordIsExplained() {
        try {
            ImapClient().testConnection(account.copy(password = "nope"))
            fail("expected MailException")
        } catch (e: MailException) {
            assertTrue(e.message!!, e.message!!.contains("app password"))
        }
    }

    @Test fun unknownServerAndFolderAreExplained() {
        try { ImapClient().testConnection(account.copy(port = 31999)); fail() } catch (e: MailException) { assertTrue(e.message!!.contains("Could not connect")) }
        try { ImapClient().testConnection(account.copy(folder = "Nope")); fail() } catch (e: MailException) { assertTrue(e.message!!.contains("Nope")) }
    }

    @Test fun onlyTravelLookingMailIsFetchedAndParsesEndToEnd() {
        val msgs = ImapClient().fetchCandidates(account)
        val subjects = msgs.map { it.subject }
        assertFalse("unrelated mail must be ignored", subjects.contains("Dinner Friday?"))
        assertFalse("marketing must be ignored", subjects.any { it.startsWith("Destination Deals") })
        assertEquals(4, msgs.size)

        val drafts = msgs.flatMap { EmailParsers.parse(it).drafts }
        val lodgings = drafts.filterIsInstance<Draft.Lodging>().map { it.row }
        val events = drafts.filterIsInstance<Draft.Event>().map { it.row }
        assertEquals(setOf("Hotel Indigo Dallas Downtown", "Courtyard Dallas Downtown"), lodgings.map { it.name }.toSet())
        assertEquals("61770838", lodgings.first { it.name.startsWith("Hotel Indigo") }.confirmation)
        val marriott = lodgings.first { it.name.startsWith("Courtyard") }
        assertEquals("88812345", marriott.confirmation)
        assertEquals("2026-09-25", marriott.checkInDate)
        assertEquals(setOf("Dinner — Copper Creek Fine Texas Dining (Table for 4)", "Cebgo DG6887 - ENI > TAG"), events.map { it.title }.toSet())
    }

    @Test fun readingDoesNotMarkMailAsRead() {
        ImapClient().fetchCandidates(account)
        val user = server.getManagers().userManager.getUserByEmail("me@localhost")
        val inbox = server.getManagers().imapHostManager.getInbox(user)
        assertTrue(inbox.messages.none { it.isSet(javax.mail.Flags.Flag.SEEN) })
    }

    @Test fun olderThanTheWindowIsIgnored() {
        assertEquals(0, ImapClient().fetchCandidates(account, sinceDays = -1).size)
    }

    @Test fun theMessageLimitCapsHowManyAreKept() {
        assertEquals(2, ImapClient().fetchCandidates(account, SearchDepth(120, 2, 600)).size)
    }

    @Test fun entireAccountIgnoresTheDateWindowAndWalksEveryFolderWithoutDuplicates() {
        // A window of -1 days keeps nothing, but the entire-account search has no date limit at all.
        assertEquals(0, ImapClient().fetchCandidates(account, SearchDepth(-1, 60, 600)).size)
        val all = ImapClient().fetchCandidates(account, SearchDepth.ENTIRE)
        assertEquals(4, all.size)
        assertEquals(all.size, all.map { it.id }.toSet().size)
    }

    /** v1.7.30: King Louie asked whether the debug log shows everything in the app -- IMAP fetching wasn't
     *  logged at all before this, so a failed scan gave no trail to paste into chat. */
    @Test fun connectAndFetchAreLogged() {
        DebugLog.clear()
        ImapClient().testConnection(account)
        assertTrue(DebugLog.text().contains("imap connect 127.0.0.1 (me@localhost) -> ok"))
        DebugLog.clear()
        ImapClient().fetchCandidates(account)
        assertTrue(DebugLog.text().contains("imap fetch 127.0.0.1 (me@localhost) -> scanned 6 in 1 folder(s), 4 travel-looking"))
        DebugLog.clear()
        try { ImapClient().testConnection(account.copy(password = "nope")) } catch (e: MailException) {}
        assertTrue(DebugLog.text().contains("imap connect 127.0.0.1 (me@localhost) -> sign-in refused"))
    }

    @Test fun looksLikeTravelRules() {
        assertTrue(ImapClient.looksLikeTravel("no-reply@opentable.com", "Your reservation confirmation for X"))
        assertTrue(ImapClient.looksLikeTravel("someone@random.com", "Your itinerary receipt"))
        assertTrue(ImapClient.looksLikeTravel("mail@southwest.com", "Thanks for flying"))
        assertFalse(ImapClient.looksLikeTravel("friend@example.com", "Lunch?"))
        assertFalse(ImapClient.looksLikeTravel("IHGOneRewards@mc.ihg.com", "Your points won't redeem themselves"))
        assertFalse(ImapClient.looksLikeTravel("news@travel.com", "Hotel deals: save up to 30%"))
    }

    /** v1.7.53: Yahoo moved app-password creation to a section called "External connections" -- locks in
     *  that the preset's own host/port/help text (what Settings shows next to the one-tap deep link) still
     *  matches Yahoo's current account security page, not the old "Generate app password" wording. */
    @Test fun yahooPresetPointsAtExternalConnections() {
        val yahoo = com.kl.travel.planner.net.Providers.byKey("yahoo")
        assertEquals("imap.mail.yahoo.com", yahoo.host)
        assertEquals(993, yahoo.port)
        assertTrue(yahoo.help.contains("External connections"))
    }

    // ---------------------------------------------------------------- Search for one trip (3.5.0)
    /** Puts a "Lisbon 2027" folder on the server holding one booking and one plain email that doesn't look like
     *  travel (a forwarded note), the way someone files a trip's mail. */
    private fun makeTripFolder() {
        val props = java.util.Properties()
        val store = javax.mail.Session.getInstance(props).getStore("imap")
        store.connect("127.0.0.1", 31430, "me@localhost", "pw")
        val f = store.getFolder("Lisbon 2027")
        f.create(javax.mail.Folder.HOLDS_MESSAGES)
        f.open(javax.mail.Folder.READ_WRITE)
        val note = GreenMailUtil.createTextEmail("me@localhost", "ana@example.com", "Fwd: stuff for Lisbon", "Tram 28 tickets at Martim Moniz", setup)
        f.appendMessages(arrayOf(fixtureMessage("ihg_hotel_indigo.txt"), note))
        f.close(false); store.close()
    }

    @Test fun listsFoldersInboxFirst() {
        makeTripFolder()
        val names = ImapClient().listFolders(account).map { it.name }
        assertEquals("INBOX", names.first())
        assertTrue(names.toString(), names.contains("Lisbon 2027"))
    }

    @Test fun tripFolderSearchReadsOnlyThatFolderAndEveryEmailInIt() {
        makeTripFolder()
        val every = ImapClient().fetchFolder(account, "Lisbon 2027", "", everyEmail = true)
        assertEquals(setOf("Fwd: stuff for Lisbon", Fixtures.load("ihg_hotel_indigo.txt").subject), every.map { it.subject }.toSet())
        val bookingsOnly = ImapClient().fetchFolder(account, "Lisbon 2027", "", everyEmail = false)
        assertEquals(listOf(Fixtures.load("ihg_hotel_indigo.txt").subject), bookingsOnly.map { it.subject })
    }

    @Test fun tripFolderSearchKeywordAndMissingFolder() {
        makeTripFolder()
        val hits = ImapClient().fetchFolder(account, "Lisbon 2027", "tram 28", everyEmail = true)
        assertEquals(listOf("Fwd: stuff for Lisbon"), hits.map { it.subject })
        assertTrue(DebugLog.text().contains("imap trip search 127.0.0.1 (me@localhost) folder=Lisbon 2027"))
        try { ImapClient().fetchFolder(account, "Nope", "", true); fail() } catch (e: MailException) { assertTrue(e.message!!.contains("Nope")) }
    }

    /** 3.6.3: mail in the deleted-items folder (and folders inside it) is never read. */
    @Test fun deletedFoldersAreIgnored() {
        val store = javax.mail.Session.getInstance(java.util.Properties()).getStore("imap")
        store.connect("127.0.0.1", 31430, "me@localhost", "pw")
        val trash = store.getFolder("Deleted Items"); trash.create(javax.mail.Folder.HOLDS_MESSAGES or javax.mail.Folder.HOLDS_FOLDERS)
        trash.open(javax.mail.Folder.READ_WRITE)
        val gone = GreenMailUtil.createTextEmail("me@localhost", "reservations@marriott.com", "Your reservation is confirmed - old", "Check-in: Jan 5, 2026", setup)
        trash.appendMessages(arrayOf(gone)); trash.close(false)
        val kid = store.getFolder("Deleted Items" + trash.separator + "POP"); kid.create(javax.mail.Folder.HOLDS_MESSAGES)
        kid.open(javax.mail.Folder.READ_WRITE); kid.appendMessages(arrayOf(GreenMailUtil.createTextEmail("me@localhost", "noreply@opentable.com", "Reservation confirmation for Gone Cafe", "x", setup))); kid.close(false)
        store.close()
        val all = ImapClient().fetchCandidates(account, SearchDepth.ENTIRE).map { it.subject }
        assertFalse(all.toString(), all.any { it.contains("old") || it.contains("Gone Cafe") })
        assertEquals(4, all.size)                                   // the Inbox ones are still found
        val names = ImapClient().listFolders(account).map { it.name }
        assertFalse(names.toString(), names.any { it.startsWith("Deleted Items") })
    }
}
