package com.kl.travel

import com.kl.travel.data.SheetRepository
import org.junit.Assert.assertEquals
import org.junit.Test

/** 3.9.1: phones are sent the /htmlview page; its tab ids must be read too, or sync falls back to gviz (which blanked "3:30 PM"). */
class HtmlviewGidsTest {
    // Copied from the page Google sends an Android phone for King Louie's Philippines 2027 sheet.
    private val htmlview = """var items = [];items.push({name: "Events", pageUrl: "https:\/\/docs.google.com\/spreadsheets\/d\/1zURVKfqUmzo3wixcF29AQOeUOtnI5vDJ0zBBNGIgrh0\/htmlview\/sheet?headers\x3dtrue&gid=833445118", gid: "833445118",initialSheet: ("833445118" == gid)});items.push({name: "Lodging", pageUrl: "https:\/\/docs.google.com\/spreadsheets\/d\/1zURVKfqUmzo3wixcF29AQOeUOtnI5vDJ0zBBNGIgrh0\/htmlview\/sheet?headers\x3dtrue&gid=759455535", gid: "759455535",initialSheet: ("759455535" == gid)});items.push({name: "How to use", pageUrl: "https:\/\/docs.google.com\/spreadsheets\/d\/1zURVKfqUmzo3wixcF29AQOeUOtnI5vDJ0zBBNGIgrh0\/htmlview\/sheet?headers\x3dtrue&gid=1064162533", gid: "1064162533",initialSheet: ("1064162533" == gid)});"""

    @Test fun readsTabIdsFromThePagePhonesGet() {
        assertEquals(mapOf("Events" to "833445118", "Lodging" to "759455535", "How to use" to "1064162533"), SheetRepository.parseGids(htmlview))
        assertEquals("Lodging", SheetRepository.pickLodgingTab(SheetRepository.parseGids(htmlview)))
    }

    @Test fun escapedTabNamesAndTenOrMoreTabs() {
        val h = """items.push({name: "Alfredo\x27s \"Trip\"", pageUrl: "x", gid: "42",initialSheet: false});"""
        assertEquals(mapOf("Alfredo's \"Trip\"" to "42"), SheetRepository.parseGids(h))
        val edit = """[12,0,\"555\",[{\"1\":[[0,0,\"Events\"]"""
        assertEquals(mapOf("Events" to "555"), SheetRepository.parseGids(edit))
    }
}
