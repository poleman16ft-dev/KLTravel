package com.kl.travel.net

import org.json.JSONObject
import java.net.URLEncoder

/** Free place photos from Wikipedia, used with a Geoapify key. Only well-known places have one. */
object WikiPhoto {
    fun url(name: String) = "https://en.wikipedia.org/w/api.php?action=query&format=json&generator=search&gsrlimit=1" +
        "&prop=pageimages&piprop=thumbnail&pithumbsize=900&gsrsearch=" + URLEncoder.encode(name, "UTF-8")

    private fun words(s: String) = s.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length > 1 && it != "the" }.toSet()

    /** The picture's address, only when the article title really is about this place (no wrong photos). */
    fun parse(json: String, name: String): String? {
        val pages = JSONObject(json).optJSONObject("query")?.optJSONObject("pages") ?: return null
        val page = pages.keys().asSequence().map { pages.getJSONObject(it) }.firstOrNull() ?: return null
        val title = words(page.optString("title"))
        if (title.isEmpty() || !words(name).containsAll(title) && !title.containsAll(words(name))) return null
        return page.optJSONObject("thumbnail")?.optString("source")?.takeIf { it.startsWith("https://") }
    }
}
