package com.kl.travel

import com.kl.travel.net.Hotels
import org.junit.Assert.*
import org.junit.Test

class HotelsTest {
    @Test fun knownChainsMatchByNameKeyword() {
        assertEquals("Marriott", Hotels.forHotel("JW Marriott Hong Kong").name)
        assertEquals("Hilton", Hotels.forHotel("Conrad Hotel Manila").name)
        assertEquals("Hyatt", Hotels.forHotel("Grand Hyatt Taipei").name)
        assertEquals("IHG", Hotels.forHotel("Holiday Inn Express Clark").name)
        assertEquals("Shangri-La", Hotels.forHotel("Shangri-La at the Fort, Manila").name)
        assertEquals("The Peninsula Hotels", Hotels.forHotel("The Peninsula Manila").name)
        assertEquals("The Peninsula Hotels", Hotels.forHotel("Peninsula Manila").name)
        assertTrue(Hotels.forHotel("JW Marriott Hong Kong").url.contains("marriott.com"))
        assertTrue(Hotels.forHotel("The Peninsula Manila").url.contains("peninsula.com"))
    }

    @Test fun commonWordsInBrandNamesDontFalsePositiveOnUnrelatedHotels() {
        // "Solaire Resort" (Manila) must never match Meliá's "Sol" sub-brand just because it contains "sol".
        assertNull(Hotels.chainOf("Solaire Resort & Casino"))
        // A generic independently-named hotel shouldn't accidentally match a chain either.
        assertNull(Hotels.chainOf("Sunset Garden Inn"))
    }

    @Test fun unknownHotelFallsBackToASearchForItsOwnSite() {
        val site = Hotels.forHotel("Sunset Garden Inn")
        assertEquals("Sunset Garden Inn", site.name)
        assertTrue(site.url.startsWith("https://www.google.com/search"))
        assertTrue(site.url.contains("Sunset"))
    }

    @Test fun blankNameStillReturnsAUsableFallback() {
        val site = Hotels.forHotel("")
        assertEquals("the hotel", site.name)
        assertTrue(site.url.startsWith("https://www.google.com/search"))
    }

    @Test fun sheetWebsiteOverridesSearchFallbackForAnIndependentHotel() {
        val site = Hotels.forHotel("Sunset Garden Inn", "sunsetgardeninn.com")
        assertEquals("Sunset Garden Inn", site.name)
        assertEquals("https://sunsetgardeninn.com", site.url)
    }

    @Test fun sheetWebsiteOverridesChainDetectionToo() {
        // If the user bothered to type a website, use it even when the name would also match a known chain.
        val site = Hotels.forHotel("JW Marriott Hong Kong", "https://www.marriott.com/some-specific-deep-link")
        assertEquals("JW Marriott Hong Kong", site.name)
        assertEquals("https://www.marriott.com/some-specific-deep-link", site.url)
    }

    @Test fun sheetWebsiteWithoutSchemeGetsHttpsAdded() {
        assertEquals("https://example.com", Hotels.forHotel("Example Inn", "example.com").url)
        assertEquals("http://example.com", Hotels.forHotel("Example Inn", "http://example.com").url)
    }

    @Test fun blankOrWhitespaceWebsiteFallsThroughNormally() {
        assertEquals("Marriott", Hotels.forHotel("JW Marriott Hong Kong", "   ").name)
        assertEquals("Sunset Garden Inn", Hotels.forHotel("Sunset Garden Inn", "").name)
    }
}
