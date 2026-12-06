package com.kl.travel

import com.kl.travel.data.Backup
import com.kl.travel.data.CardField
import com.kl.travel.data.CardLayout
import com.kl.travel.data.CardSlot
import com.kl.travel.data.ItemKind
import com.kl.travel.data.TripItem
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class CardLayoutTest {
    private fun item(location: String = "Gate B7", transport: String = "Drive", address: String = "1 Main St", phone: String = "555-1234", notes: String = "Bring passport") = TripItem(
        id = "x", kind = ItemKind.EVENT, type = "Activity", title = "t", location = location, address = address, date = LocalDate.of(2027, 3, 1),
        start = null, end = null, flight = "", confirmation = "", phone = phone, cost = null, transport = transport, notes = notes,
    )

    @Test fun defaultsMatchTheOldCard() {
        val lines = CardLayout.lines(item(), "BR49 · Seat 6K", CardLayout.DEFAULT)
        assertEquals(listOf("Gate B7 · Drive", "BR49 · Seat 6K"), lines.map { it.text })   // address, phone and note stay off
    }

    @Test fun noteCanBeSwitchedOnAndMovedToTheTop() {
        var s = CardLayout.toggle(CardLayout.DEFAULT, CardLayout.DEFAULT.indexOfFirst { it.field == CardField.NOTE })
        repeat(5) { s = CardLayout.move(s, s.indexOfFirst { it.field == CardField.NOTE }, -1) }
        assertEquals(CardField.NOTE, s.first().field)
        val lines = CardLayout.lines(item(), "", s)
        assertEquals(listOf("Bring passport", "Gate B7 · Drive"), lines.map { it.text })
    }

    @Test fun locationAndTransportSplitWhenSeparated() {
        var s = CardLayout.DEFAULT
        s = CardLayout.move(s, 2, -1)  // DETAILS above TRANSPORT
        val lines = CardLayout.lines(item(), "Booking X", s)
        assertEquals(listOf("Gate B7", "Booking X", "Drive"), lines.map { it.text })
    }

    @Test fun blankValuesAreSkippedAndDisabledFieldsHidden() {
        val s = CardLayout.DEFAULT.map { it.copy(enabled = true) }
        val lines = CardLayout.lines(item(location = "", transport = "", address = "", phone = "", notes = ""), "", s)
        assertTrue(lines.isEmpty())
        val off = CardLayout.DEFAULT.map { it.copy(enabled = false) }
        assertTrue(CardLayout.lines(item(), "d", off).isEmpty())
    }

    @Test fun encodeDecodeRoundTripAndTolerance() {
        val s = CardLayout.move(CardLayout.toggle(CardLayout.DEFAULT, 5), 5, -3)
        assertEquals(s, CardLayout.decode(CardLayout.encode(s)))
        assertEquals(CardLayout.DEFAULT, CardLayout.decode(""))
        assertEquals(CardLayout.DEFAULT, CardLayout.decode(null))
        val partial = CardLayout.decode("NOTE:1,BOGUS:1,NOTE:0")             // unknown dropped, repeat ignored, missing appended
        assertEquals(CardField.NOTE, partial[0].field); assertTrue(partial[0].enabled)
        assertEquals(CardField.entries.size, partial.size)
        assertEquals(CardField.entries.toSet(), partial.map { it.field }.toSet())
    }

    @Test fun moveAtTheEdgesDoesNothing() {
        assertEquals(CardLayout.DEFAULT, CardLayout.move(CardLayout.DEFAULT, 0, -1))
        assertEquals(CardLayout.DEFAULT, CardLayout.move(CardLayout.DEFAULT, CardLayout.DEFAULT.lastIndex, 1))
    }

    @Test fun settingsAreBackedUp() {
        val enc = Backup.encode(mapOf("cardFields" to CardLayout.encode(CardLayout.DEFAULT), "cardShowCost" to false), emptyList(), "3.2.0")
        val b = Backup.decode(enc)
        assertEquals(CardLayout.encode(CardLayout.DEFAULT), b.prefs["cardFields"]); assertEquals(false, b.prefs["cardShowCost"])
    }
}
