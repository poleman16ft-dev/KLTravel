package com.kl.travel.net

import java.net.URLEncoder

/**
 * Where to manage a stay: a known hotel group's own "Find My Reservation" / account page, matched by a
 * brand keyword inside the free-text hotel name (there's no universal code system for hotels the way
 * IATA codes work for airlines, so most groups' many sub-brands share one central lookup tool, matched
 * by name). An independent hotel, or one whose brand isn't in the list below, falls back to a search for
 * its own site. Researched and verified live Oct 2026 (see the project's
 * hotel-manage-booking-urls-research.md for sources and confidence per group). A few groups (Peninsula,
 * Mandarin Oriental, Rosewood, Jumeirah, Taj, Centara, Red Roof, Dusit) don't run a no-login,
 * confirmation-based lookup the way the bigger chains do -- the link still goes to their own official
 * site, just to an account/contact page rather than a guest-lookup form.
 */
object Hotels {
    data class HotelSite(val name: String, val url: String)

    /** Brand keyword fragments (lowercase, checked against the hotel name) -> (group display name, its page). */
    private val CHAINS: List<Pair<List<String>, Pair<String, String>>> = listOf(
        listOf(
            "marriott", "ritz-carlton", "ritz carlton", "st. regis", "st regis", "w hotel", "westin", "sheraton",
            "renaissance", "le méridien", "le meridien", "delta hotels", "gaylord", "autograph collection",
            "tribute portfolio", "edition hotel", "luxury collection", "courtyard by marriott", "residence inn",
            "springhill", "fairfield inn", "towneplace", "ac hotel", "moxy", "element by westin", "four points",
            "aloft hotel", "protea hotel", "city express", "design hotels",
        ) to ("Marriott" to "https://www.marriott.com/reservation/lookupReservation.mi"),
        listOf(
            "hilton", "waldorf astoria", "conrad hotel", "canopy by hilton", "signia", "curio collection",
            "doubletree", "tapestry collection", "embassy suites", "hilton garden inn", "hampton inn",
            "hampton by hilton", "tru by hilton", "homewood suites", "home2 suites", "motto by hilton",
        ) to ("Hilton" to "https://www.hilton.com/en/book/reservation/find/"),
        listOf(
            "hyatt", "andaz", "thompson hotels", "alila", "miraval", "unbound collection",
        ) to ("Hyatt" to "https://www.hyatt.com/res/en-US/find"),
        listOf(
            "intercontinental", "kimpton", "hotel indigo", "regent hotel", "six senses", "crowne plaza", "voco",
            "holiday inn", "staybridge suites", "candlewood suites", "vignette collection", "even hotel",
        ) to ("IHG" to "https://www.ihg.com/hotels/us/en/stay-mgmt/ManageYourStay"),
        listOf(
            "raffles", "fairmont", "sofitel", "mondrian hotel", "mövenpick", "movenpick", "pullman hotel",
            "swissôtel", "swissotel", "novotel", "mercure hotel", "ibis", "orient express", "25hours",
            "mama shelter", "the hoxton", "rixos",
        ) to ("Accor" to "https://all.accor.com/cancellation/searchForm.action"),
        listOf("shangri-la", "shangri la", "kerry hotel", "hotel jen") to
            ("Shangri-La" to "https://www.shangri-la.com/corporate/golden-circle/online-services/reservations-query/"),
        listOf(
            "the peninsula", "peninsula manila", "peninsula hong kong", "peninsula tokyo", "peninsula shanghai",
            "peninsula beijing", "peninsula paris", "peninsula london", "peninsula chicago",
            "peninsula beverly hills", "peninsula bangkok", "peninsula istanbul",
        ) to ("The Peninsula Hotels" to "https://www.peninsula.com/en/default"),
        listOf("mandarin oriental") to ("Mandarin Oriental" to "https://www.mandarinoriental.com/en/fans-of-mo/login"),
        listOf("four seasons") to ("Four Seasons" to "https://www.fourseasons.com/content/fourseasons/en/booking/find_reservations/"),
        listOf("dusit thani", "dusitd2", "dusit princess", "dusit devarana", "asai hotel") to
            ("Dusit International" to "https://www.dusit.com/my-account/"),
        listOf("rosewood hotel", "rosewood manor", "new world hotel", "carlyle & co") to
            ("Rosewood Hotel Group" to "https://www.rosewoodhotels.com/en/myaccount"),
        listOf("banyan tree", "angsana", "cassia hotel", "dhawa", "garrya") to ("Banyan Tree" to "https://www.banyantree.com/booking"),
        listOf("radisson", "park inn", "park plaza", "country inn & suites", "country inn and suites") to
            ("Radisson" to "https://www.radissonhotels.com/en-us/reservation/search"),
        listOf(
            "wyndham", "ramada", "days inn", "super 8", "howard johnson", "la quinta", "microtel", "baymont",
            "wingate by wyndham", "hawthorn suites", "tryp by wyndham", "dolce hotel", "dazzler", "travelodge",
            "americinn",
        ) to ("Wyndham" to "https://www.wyndhamhotels.com/find-reservation"),
        listOf(
            "comfort inn", "quality inn", "clarion hotel", "sleep inn", "econo lodge", "rodeway inn",
            "cambria hotel", "woodspring suites", "suburban studios", "mainstay suites",
            "ascend hotel collection", "everhome suites",
        ) to ("Choice Hotels" to "https://www.choicehotels.com/reservations"),
        listOf("best western") to ("Best Western" to "https://www.bestwestern.com/en-us/trips/find-reservation"),
        listOf("gran meliá", "gran melia", "meliá", "me by meliá", "me by melia", "innside", "sol house", "paradisus", "falcon's resort") to
            ("Meliá Hotels" to "https://www.melia.com/en/manage-reservation"),
        listOf("nh hotel", "nh collection", "nhow") to ("NH Hotel Group" to "https://www.nh-hotels.com/mynh"),
        listOf("jumeirah") to ("Jumeirah" to "https://www.jumeirah.com/en/stay"),
        listOf("taj hotel", "taj mahal palace", "vivanta", "seleqtions", "ginger hotel") to ("Taj Hotels" to "https://www.tajhotels.com/en-in/my-account"),
        listOf("centara") to ("Centara" to "https://www.centarahotelsresorts.com/centarareserve/user/login"),
        listOf("red roof") to ("Red Roof Inn" to "https://www.redroof.com/"),
    )

    /** The hotel group this name matches (if any) and its manage-booking/account page. */
    fun chainOf(name: String): HotelSite? {
        val n = name.lowercase()
        for ((words, chain) in CHAINS) if (words.any { n.contains(it) }) return HotelSite(chain.first, chain.second)
        return null
    }

    /**
     * [website], if given, wins outright -- that's the sheet's "Website" column, meant for exactly the
     * independent/not-a-major-brand case [chainOf] can't match. Otherwise [chainOf]'s match, or a search
     * for this specific hotel's own site.
     */
    fun forHotel(name: String, website: String = ""): HotelSite {
        val url = website.trim()
        if (url.isNotEmpty()) {
            val withScheme = if (url.startsWith("http://", true) || url.startsWith("https://", true)) url else "https://$url"
            return HotelSite(name.ifBlank { "the hotel" }, withScheme)
        }
        return chainOf(name) ?: run {
            val label = name.ifBlank { "the hotel" }
            HotelSite(label, "https://www.google.com/search?q=" + URLEncoder.encode("$label manage reservation", "UTF-8"))
        }
    }
}
