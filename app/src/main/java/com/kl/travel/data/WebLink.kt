package com.kl.travel.data

import java.net.URLEncoder

/**
 * 5.4.0 (King Louie: "make a web version that can be shared from the app for those that don't have the app"):
 * a link anyone can open in a browser. The page (web/index.html, hosted on GitHub Pages from poleman16ft-dev/KLTravel)
 * reads the trip's Google Sheet live, so it always shows the latest plan. It needs the sheet shared
 * "Anyone with the link: Viewer" -- the same thing app-to-app sharing needs. Costs are never shown on it.
 *
 *   https://poleman16ft-dev.github.io/KLTravel/?s=<sheet id>&t=<trip name>&f=<who shared it>
 */
object WebLink {
    const val BASE = "https://poleman16ft-dev.github.io/KLTravel/"
    private val SHEET_ID = Regex("""^[A-Za-z0-9_-]{20,}$""")

    /** The web link for a trip, or null when there's no usable sheet id. */
    fun url(sheetId: String?, tripName: String, from: String = ""): String? {
        val id = sheetId?.trim()?.takeIf { SHEET_ID.matches(it) } ?: return null
        fun e(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")
        return buildString {
            append(BASE).append("?s=").append(id)
            tripName.trim().take(80).takeIf { it.isNotEmpty() }?.let { append("&t=").append(e(it)) }
            from.trim().take(40).takeIf { it.isNotEmpty() }?.let { append("&f=").append(e(it)) }
        }
    }

    /** The message that goes with it. */
    fun message(url: String, tripName: String, from: String = ""): String =
        (if (from.isNotBlank()) "${from.trim()} shared " else "Here's ") + "${tripName.ifBlank { "the trip" }.trim()}" +
            (if (from.isNotBlank()) " with you" else "") + ". Open it in any browser, no app needed. It always shows the latest plan:\n$url"
}
