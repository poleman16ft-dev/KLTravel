package com.kl.travel.data

import java.net.URLDecoder

/**
 * 5.3.0 (King Louie: "The Claude option for set up needs to have Claude do as much as it can on its own"): Claude does
 * the setup work (Google Cloud key, flight key, trip sheet) and hands back ONE link that fills the whole app in:
 *
 *   kltravel://setup?maps=AIza...&flight=aerodatabox&flightKey=...&currency=USD&lounges=PRIORITY_PASS,AMEX&trip=Vegas&sheet=https://docs.google.com/...
 *
 * Every part is optional. Tapping the link opens KL Travel; or the person copies Claude's message and taps "Paste setup
 * from Claude". Nothing is saved until they confirm. Bad values are dropped and listed, never saved.
 */
object SetupLink {
    const val SCHEME = "kltravel"
    const val HOST = "setup"
    val FLIGHT_PROVIDERS = setOf("aerodatabox", "aviationstack")
    /** Lounge memberships a link may set (a business/first ticket is per flight, never a saved setting). */
    val LOUNGE_CODES = LoungeProgram.entries.filter { it != LoungeProgram.BUSINESS_TICKET }

    data class Parsed(
        val mapsKey: String? = null,
        val flightProvider: String? = null,
        val flightKey: String? = null,
        val currency: String? = null,
        val lounges: Set<LoungeProgram> = emptySet(),
        val tripName: String? = null,
        val sheetUrl: String? = null,
        /** What was in the link but looked wrong, so it was left out. */
        val skipped: List<String> = emptyList(),
    ) {
        val isEmpty get() = mapsKey == null && flightKey == null && currency == null && lounges.isEmpty() && sheetUrl == null

        /** One line per thing that will be set, keys masked. */
        fun lines(): List<String> = listOfNotNull(
            mapsKey?.let { "Google Maps key ••••${it.takeLast(4)}" },
            flightKey?.let { "Flight updates: ${if (flightProvider == "aviationstack") "aviationstack" else "AeroDataBox"} key ••••${it.takeLast(4)}" },
            currency?.let { "Default currency: $it" },
            lounges.takeIf { it.isNotEmpty() }?.let { "Lounge access: ${it.joinToString { l -> l.label }}" },
            sheetUrl?.let { "Trip: ${tripName ?: "My trip"} (its Google Sheet)" },
        )
    }

    private val LINK = Regex("""kltravel://setup\?[^\s<>"'`)\]]+""", RegexOption.IGNORE_CASE)

    /** Finds the setup link in [text] (the link itself, or a whole message from Claude that contains it). */
    fun find(text: String): String? = LINK.find(text)?.value

    fun parse(text: String): Parsed? {
        val link = find(text) ?: return null
        val q = link.substringAfter('?').split('&').mapNotNull { kv ->
            val k = kv.substringBefore('=').trim().lowercase()
            val v = runCatching { URLDecoder.decode(kv.substringAfter('=', ""), "UTF-8") }.getOrDefault("").trim()
            if (k.isEmpty() || v.isEmpty()) null else k to v
        }.toMap()
        val skipped = mutableListOf<String>()
        val maps = q["maps"]?.let { if (MapsKeyFormat.ok(it)) it else { skipped += "Maps key (doesn't look like a Google key)"; null } }
        val provider = q["flight"]?.lowercase()?.let { if (it in FLIGHT_PROVIDERS) it else { skipped += "flight provider \"$it\""; null } }
        val flightKey = q["flightkey"]?.takeIf { it.length >= 16 && !it.contains(' ') } ?: q["flightkey"]?.let { skipped += "flight key"; null }
        val currency = q["currency"]?.uppercase()?.let { if (Regex("[A-Z]{3}").matches(it)) it else { skipped += "currency \"$it\""; null } }
        val lounges = q["lounges"]?.split(',')?.mapNotNull { c ->
            LoungeProgram.decode(c.trim().uppercase()).firstOrNull()?.takeIf { it in LOUNGE_CODES } ?: run { if (c.isNotBlank()) skipped += "lounge \"${c.trim()}\""; null }
        }?.toSet().orEmpty()
        val sheet = q["sheet"]?.let { if (Regex("""docs\.google\.com/spreadsheets/d/[A-Za-z0-9_-]{20,}""").containsMatchIn(it)) it else { skipped += "trip sheet link"; null } }
        val trip = q["trip"]?.take(60)?.takeIf { sheet != null }
        return Parsed(maps, provider ?: flightKey?.let { "aerodatabox" }, flightKey, currency, lounges, trip, sheet, skipped)
    }

    /** Google API keys start with "AIza" (39 characters in all). */
    object MapsKeyFormat { fun ok(k: String) = Regex("""AIza[0-9A-Za-z_-]{30,40}""").matches(k) }
}
