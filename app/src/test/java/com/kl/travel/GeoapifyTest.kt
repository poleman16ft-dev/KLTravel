package com.kl.travel

import com.google.android.gms.maps.model.LatLng
import com.kl.travel.net.Geoapify
import com.kl.travel.net.MapsKey
import com.kl.travel.net.TravelMode
import com.kl.travel.net.WikiPhoto
import org.junit.Assert.*
import org.junit.Test

class GeoapifyTest {
    private val key = "0123456789abcdef0123456789abcdef"

    @Test fun tellsGeoapifyKeysFromGoogleKeys() {
        assertTrue(Geoapify.isKey(key)); assertTrue(MapsKey.isWellFormed(key))
        assertFalse(Geoapify.isKey("AIzaSyA-1234567890_abcdefghijklmnopqrs")); assertFalse(Geoapify.isKey(null))
    }

    @Test fun routeUrlPicksTheMode() {
        val a = LatLng(33.9, -98.5); val b = LatLng(32.9, -97.0)
        // Geoapify's "approximated" traffic made a 2 hour drive read 3 h 23 m, so it is never asked for.
        assertTrue(Geoapify.routeUrl(key, a, b, TravelMode.DRIVE).contains("mode=drive&apiKey="))
        assertTrue(Geoapify.routeUrl(key, a, b, TravelMode.TRANSIT).contains("mode=approximated_transit"))
    }

    @Test fun picksTheAirportNotTheFirstMatch() {
        fun hit(n: String, a: String) = Geoapify.Hit(n, a, 0.0, 0.0, "", "")
        val hits = listOf(hit("TPE", "Tursunzoda Street 25, Dushanbe"), hit("Taiwan Taoyuan International Airport", "Taoyuan"))
        assertEquals("Taiwan Taoyuan International Airport", Geoapify.pickAirport(hits)?.name)
        assertNull(Geoapify.pickAirport(emptyList()))
    }

    @Test fun readsSearchAndRoute() {
        val h = Geoapify.parseSearch("""{"results":[{"name":"Hotel A","formatted":"1 Main St","lat":1.5,"lon":2.5,"place_id":"x"}]}""").single()
        assertEquals("Hotel A", h.name); assertEquals(2.5, h.lng, 0.0)
        val r = Geoapify.parseRoute("""{"features":[{"properties":{"time":600.4,"distance":1609},"geometry":{"type":"MultiLineString","coordinates":[[[2.0,1.0],[4.0,3.0]]]}}]}""")
        assertEquals(600L, r.durationSec); assertEquals(1609, r.distanceMeters)
        assertEquals(LatLng(1.0, 2.0), r.start); assertEquals(LatLng(3.0, 4.0), r.end)
    }

    @Test fun mapPageCannotBeBrokenByAName() {
        val html = Geoapify.mapHtml(key, emptyList(), listOf("</script><b>" to LatLng(1.0, 2.0)))
        assertFalse(html.contains("</script><b>")); assertTrue(html.contains("Powered by"))
    }

    @Test fun onlyUsesAWikipediaPhotoOfTheSamePlace() {
        val j = """{"query":{"pages":{"1":{"title":"Tokyo Tower","thumbnail":{"source":"https://x/y.jpg"}}}}}"""
        assertEquals("https://x/y.jpg", WikiPhoto.parse(j, "Tokyo Tower"))
        assertNull(WikiPhoto.parse(j, "Joe's Diner"))
    }
}
