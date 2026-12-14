package com.kl.travel

import com.kl.travel.net.Airports
import org.junit.Assert.*
import org.junit.Test

/** 5.17.1: airport codes resolve from the bundled OurAirports table, not a geocoder's guess (live Geoapify sent LAS to California, TPE to Tajikistan). */
class AirportsTest {
    @Test fun tableLoadsWithTheAirportsKingLouieFlies() {
        assertTrue(Airports.size > 3500)
        assertEquals("Harry Reid International Airport", Airports.find("LAS")?.name)
        assertEquals(32.8968, Airports.find("dfw")!!.lat, 0.01)
        assertEquals(121.233, Airports.find("TPE")!!.lng, 0.01)
        for (c in listOf("SPS", "DAL", "MNL", "CEB", "HND", "NRT", "MPH")) assertNotNull(c, Airports.find(c))
    }

    @Test fun findsTheCodeInPlaceText() {
        assertEquals("DFW", Airports.inText("DFW")?.code)
        assertEquals("TPE", Airports.inText("(TPE)")?.code)
        assertEquals("LAS", Airports.inText("LAS airport")?.code)
        assertEquals("DFW", Airports.inText("dfw Airport")?.code)
        assertEquals("TPE", Airports.inText("Taiwan Taoyuan International Airport (TPE)")?.code)
        assertEquals("MNL", Airports.inText("NAIA Terminal 3, MNL Airport, Pasay")?.code)
    }

    @Test fun leavesOrdinaryAddressesAlone() {
        assertNull(Airports.inText("Harry Reid International Airport"))   // no code: the geocoder handles full names
        assertNull(Airports.inText("123 Main St, Wichita Falls, TX"))
        assertNull(Airports.inText("Spa"))                                 // a bare code must be capitals
        assertNull(Airports.inText("Hilton DFW Lakes, Grapevine"))         // a code without the word airport isn't an airport
    }
}
