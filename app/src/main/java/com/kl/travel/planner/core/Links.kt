package com.kl.travel.planner.core

import java.net.URLEncoder

/** Deep links into Google Flights / Hotels so price checks open pre-filled. Prices are never scraped. */
object Links {
    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    fun flightsSearch(title: String, date: String, location: String = ""): String {
        val route = Regex("""\b([A-Z]{3}) ?(?:>|to|-) ?([A-Z]{3})\b""").find(title)
        val q = buildString {
            if (route != null) append("Flights from ${route.groupValues[1]} to ${route.groupValues[2]}")
            else append("Flights")
            if (date.isNotBlank()) append(" on $date")
        }
        return "https://www.google.com/travel/flights?q=${enc(q)}"
    }

    /** kind is the lodging type ("Hotel", "Airbnb", "Campground"...); blank or "Hotel" searches plain "Hotels". */
    fun hotelsSearch(kind: String, place: String, checkIn: String, checkOut: String): String {
        val label = when {
            kind.isBlank() || kind.equals("Hotel", true) -> "Hotels"
            kind.equals("Friends/Family", true) -> "places to stay"
            kind.endsWith("s", ignoreCase = true) -> kind
            else -> "${kind}s"
        }
        val q = buildString {
            append(label)
            if (place.isNotBlank()) append(" in $place")
            if (checkIn.isNotBlank()) append(" $checkIn")
            if (checkOut.isNotBlank()) append(" to $checkOut")
        }
        return "https://www.google.com/travel/search?q=${enc(q)}"
    }

    // mapsSearch()/appleMapsSearch() (Google/Apple Maps "find ideas" links) were removed here -- that
    // feature belongs in KL Travel, not KL Planner (King Louie, 2026-09-24).

    /** Where "Manage booking" should take the user, in the same priority order the sheet template's own
     *  "How to use" tab documents for the Lodging Website column: [website] wins if filled in, even for a
     *  recognized chain; otherwise a recognized chain's own reservation-lookup page (Hotels.manageBookingUrl);
     *  otherwise a plain search for the hotel's own official site. */
    fun manageBookingUrl(name: String, website: String): String {
        if (website.isNotBlank()) return withScheme(website)
        Hotels.manageBookingUrl(name)?.let { return it }
        return hotelWebsiteSearch(name)
    }

    private fun withScheme(url: String): String {
        val t = url.trim()
        return if (t.startsWith("http://", true) || t.startsWith("https://", true)) t else "https://$t"
    }

    /** Fallback when no Website is saved and the name doesn't match a known chain -- a plain search for
     *  that specific property's own site (not Links.hotelsSearch, which searches for places to stay in an
     *  area; this is for finding one already-booked property's own booking-management page). */
    fun hotelWebsiteSearch(name: String): String = "https://www.google.com/search?q=${enc("$name official website")}"

    /** Pulls a sheet id from a docs.google.com URL, or accepts a bare id. */
    fun sheetId(input: String): String? {
        val s = input.trim()
        Regex("""/spreadsheets/d/([a-zA-Z0-9_-]{20,})""").find(s)?.let { return it.groupValues[1] }
        return if (Regex("""^[a-zA-Z0-9_-]{25,}$""").matches(s)) s else null
    }

    fun sheetUrl(id: String) = "https://docs.google.com/spreadsheets/d/$id/edit"
}
