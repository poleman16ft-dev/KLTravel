package com.kl.travel

import com.kl.travel.data.Alliance
import com.kl.travel.data.LoungeProgram
import com.kl.travel.net.*
import com.kl.travel.ui.loungeHtml
import org.junit.Assert.*
import org.junit.Test

class LoungeTest {
    @Test fun airportCodesFromRow() {
        assertEquals(listOf("TPE", "NRT"), LoungeClient.airportCodes("Taipei Taoyuan (TPE) T2", "EVA BR184 — TPE → NRT"))
        assertEquals(listOf("DFW", "TPE"), LoungeClient.airportCodes("Dallas/Fort Worth (DFW)", "EVA BR49 — DFW → TPE"))
        assertEquals(listOf("MNL"), LoungeClient.airportCodes("Manila NAIA (MNL)", "no arrow"))
        assertEquals(emptyList<String>(), LoungeClient.airportCodes("", ""))
    }

    @Test fun parsesAndFiltersPlaces() {
        val json = """{"places":[
          {"id":"a","displayName":{"text":"Plaza Premium Lounge"},"formattedAddress":"T2","location":{"latitude":25.078,"longitude":121.233},"googleMapsUri":"https://maps.google.com/?cid=1"},
          {"id":"b","displayName":{"text":"Airport Hotel"},"location":{"latitude":25.079,"longitude":121.234}},
          {"id":"c","displayName":{"text":"Far Away Lounge"},"location":{"latitude":26.5,"longitude":122.5}},
          {"id":"a","displayName":{"text":"Plaza Premium Lounge"},"location":{"latitude":25.078,"longitude":121.233}},
          {"displayName":{"text":"No location"}}]}"""
        val all = LoungeClient.parsePlaces(json)
        assertEquals(4, all.size)
        val kept = LoungeClient.filterLounges(all, 25.077, 121.232)
        assertEquals(listOf("Plaza Premium Lounge"), kept.map { it.name })
        assertEquals("https://maps.google.com/?cid=1", kept[0].mapsUri)
    }

    @Test fun cacheRoundTrip() {
        val a = AirportLounges("TPE", 25.0, 121.0, listOf(Lounge("x", "The Infinity Lounge", "T2", 25.1, 121.1, null)), 123L)
        val b = AirportLounges.fromJson(a.toJson())
        assertEquals(a, b)
    }

    @Test fun accessMatching() {
        val mine = setOf(LoungeProgram.PRIORITY_PASS, LoungeProgram.AIRLINE_STATUS)
        assertEquals(listOf(LoungeProgram.PRIORITY_PASS), LoungeProgram.matches("Plaza Premium Lounge (T1)", mine))
        assertEquals(listOf(LoungeProgram.AIRLINE_STATUS), LoungeProgram.matches("EVA Air Infinity Lounge", mine, Alliance.STAR_ALLIANCE))
        assertEquals(emptyList<LoungeProgram>(), LoungeProgram.matches("Centurion Lounge", mine))
        assertEquals(listOf(LoungeProgram.AMEX), LoungeProgram.matches("The Centurion Lounge", setOf(LoungeProgram.AMEX)))
        assertEquals(setOf(LoungeProgram.AMEX, LoungeProgram.CHASE), LoungeProgram.decode(LoungeProgram.encode(setOf(LoungeProgram.AMEX, LoungeProgram.CHASE))))
    }

    @Test fun airlineStatusOnlyMatchesTheSameAlliance() {
        val mine = setOf(LoungeProgram.AIRLINE_STATUS)
        // EVA Air Infinity Lounge is Star Alliance; a oneworld flyer shouldn't be shown as matching it.
        assertEquals(emptyList<LoungeProgram>(), LoungeProgram.matches("EVA Air Infinity Lounge", mine, Alliance.ONEWORLD))
        assertEquals(listOf(LoungeProgram.AIRLINE_STATUS), LoungeProgram.matches("EVA Air Infinity Lounge", mine, Alliance.STAR_ALLIANCE))
        // No known alliance for the flight: never claim a match, even if the lounge is a known alliance's.
        assertEquals(emptyList<LoungeProgram>(), LoungeProgram.matches("EVA Air Infinity Lounge", mine, null))
        // Cathay is oneworld; British Airways' Galleries lounges are too.
        assertEquals(listOf(LoungeProgram.AIRLINE_STATUS), LoungeProgram.matches("British Airways Galleries Lounge", mine, Alliance.ONEWORLD))
    }

    @Test fun ultraPremiumLoungesAreNeverMatchedByAllianceReciprocity() {
        val mine = setOf(LoungeProgram.AIRLINE_STATUS, LoungeProgram.BUSINESS_TICKET)
        assertEquals(emptyList<LoungeProgram>(), LoungeProgram.matches("United Polaris Lounge", mine, Alliance.STAR_ALLIANCE))
        assertEquals(emptyList<LoungeProgram>(), LoungeProgram.matches("Lufthansa HON Circle Lounge", mine, Alliance.STAR_ALLIANCE))
        assertEquals(emptyList<LoungeProgram>(), LoungeProgram.matches("SWISS First Class Lounge", mine, Alliance.STAR_ALLIANCE))
        assertEquals(emptyList<LoungeProgram>(), LoungeProgram.matches("The Private Room (Singapore Airlines)", mine, Alliance.STAR_ALLIANCE))
        assertEquals(emptyList<LoungeProgram>(), LoungeProgram.matches("British Airways Concorde Room", mine, Alliance.ONEWORLD))
        // A regular Star Alliance lounge from the same flight still matches.
        assertEquals(listOf(LoungeProgram.AIRLINE_STATUS, LoungeProgram.BUSINESS_TICKET), LoungeProgram.matches("United Club", mine, Alliance.STAR_ALLIANCE))
    }

    @Test fun effectiveAddsBusinessTicketAutomaticallyFromCabin() {
        assertEquals(setOf(LoungeProgram.PRIORITY_PASS, LoungeProgram.BUSINESS_TICKET), LoungeProgram.effective(setOf(LoungeProgram.PRIORITY_PASS), "Business"))
        assertEquals(setOf(LoungeProgram.BUSINESS_TICKET), LoungeProgram.effective(emptySet(), "First"))
        assertEquals(emptySet<LoungeProgram>(), LoungeProgram.effective(emptySet(), "Economy"))
        // Never saved back into Settings' set; this is purely a per-flight, in-memory addition.
        assertEquals(setOf(LoungeProgram.AMEX), LoungeProgram.effective(setOf(LoungeProgram.AMEX), ""))
    }

    @Test fun statusAllianceNarrowsAirlineStatusButNotABusinessTicket() {
        val statusOnly = setOf(LoungeProgram.AIRLINE_STATUS)
        // Status said to be in oneworld; this flight and lounge are Star Alliance -> no match.
        assertEquals(emptyList<LoungeProgram>(), LoungeProgram.matches("United Club", statusOnly, Alliance.STAR_ALLIANCE, Alliance.ONEWORLD))
        // Status in Star Alliance, flight and lounge Star Alliance -> matches.
        assertEquals(listOf(LoungeProgram.AIRLINE_STATUS), LoungeProgram.matches("United Club", statusOnly, Alliance.STAR_ALLIANCE, Alliance.STAR_ALLIANCE))
        // Status alliance left unset -> falls back to matching whichever alliance the flight is in (old behavior).
        assertEquals(listOf(LoungeProgram.AIRLINE_STATUS), LoungeProgram.matches("United Club", statusOnly, Alliance.STAR_ALLIANCE, null))
        // A business/first ticket isn't narrowed by statusAlliance -- it's tied to that flight's own cabin, not stored status.
        val ticketOnly = setOf(LoungeProgram.BUSINESS_TICKET)
        assertEquals(listOf(LoungeProgram.BUSINESS_TICKET), LoungeProgram.matches("United Club", ticketOnly, Alliance.STAR_ALLIANCE, Alliance.ONEWORLD))
    }

    @Test fun allianceOfFlight() {
        assertEquals(Alliance.STAR_ALLIANCE, Airlines.allianceOf("BR49"))
        assertEquals(Alliance.ONEWORLD, Airlines.allianceOf("JL12"))
        assertEquals(Alliance.SKYTEAM, Airlines.allianceOf("DL100"))
        // No alliance (Emirates), and Philippine Airlines deliberately not yet tagged oneworld.
        assertNull(Airlines.allianceOf("EK203"))
        assertNull(Airlines.allianceOf("PR103"))
        assertNull(Airlines.allianceOf("XX1"))
    }

    @Test fun mapHtmlEscapesNames() {
        val h = loungeHtml("AIzaSyA-1234567890_abcdefghijklmnopqrs", 25.0, 121.0, listOf(Lounge("1", "Bad </script><b>\"Lounge\"", "", 25.0, 121.0, null)))
        assertFalse(h.contains("</script><b>"))
        assertTrue(h.contains("key=AIzaSyA-1234567890_abcdefghijklmnopqrs&callback=init"))
    }

    @Test fun businessCabinDetection() {
        assertTrue(LoungeProgram.isBusinessCabin("Business")); assertTrue(LoungeProgram.isBusinessCabin("first class"))
        assertTrue(LoungeProgram.isBusinessCabin("Royal Laurel Class"))
        assertFalse(LoungeProgram.isBusinessCabin("Economy")); assertFalse(LoungeProgram.isBusinessCabin("Premium Economy"))
        assertFalse(LoungeProgram.isBusinessCabin(""))
    }

    @Test fun businessTicketMatchesAirlineLoungesOnly() {
        val biz = setOf(LoungeProgram.BUSINESS_TICKET)
        assertEquals(listOf(LoungeProgram.BUSINESS_TICKET), LoungeProgram.matches("EVA Air Infinity Lounge", biz, Alliance.STAR_ALLIANCE))
        assertEquals(emptyList<LoungeProgram>(), LoungeProgram.matches("Plaza Premium Lounge", biz, Alliance.STAR_ALLIANCE))
        assertEquals(listOf("eva", "infinity", "the star"), Airlines.ownLoungeWords("BR49"))
        assertEquals(emptyList<String>(), Airlines.ownLoungeWords("XX1"))
    }

    @Test fun businessTicketIsNeverSavedAndOldAirlineChipMigrates() {
        assertEquals("AMEX", LoungeProgram.encode(setOf(LoungeProgram.AMEX, LoungeProgram.BUSINESS_TICKET)))
        assertEquals(setOf(LoungeProgram.AIRLINE_STATUS), LoungeProgram.decode("AIRLINE"))
        assertEquals(emptySet<LoungeProgram>(), LoungeProgram.decode("BUSINESS_TICKET"))
    }

    @Test fun cabinColumnParses() {
        val ev = com.kl.travel.data.SheetParser.parseEvents(listOf(listOf("Date", "Title", "Class"), listOf("2027-02-21", "BR49", "Business")), mutableListOf())
        assertEquals("Business", ev[0].cabin)
    }
}
