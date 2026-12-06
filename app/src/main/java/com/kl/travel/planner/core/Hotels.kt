package com.kl.travel.planner.core

/** Known hotel-chain "manage booking" pages, matched by brand keyword against the free-text lodging name
 *  (there's no universal code system for hotels the way IATA codes work for airlines). Ported from this
 *  project's own research (claude/hotel-manage-booking-urls-research.md, verified Oct 2026) into a second,
 *  independent copy for KL Planner -- King Louie asked for the same "Manage booking" shortcut KL Travel's
 *  Lodging screen already has, now that the shared sheet template has a Website column for it (v3.0, added
 *  2026-10). An independent hotel, or a brand not on this list, falls back to Links.hotelWebsiteSearch(). */
object Hotels {
    /** Keyword list (matched lowercase, substring) to that chain's own reservation-lookup/account page. */
    private val CHAINS: List<Pair<List<String>, String>> = listOf(
        listOf(
            "marriott", "ritz-carlton", "st. regis", "w hotel", "westin", "sheraton", "renaissance",
            "le méridien", "le meridien", "delta hotels", "gaylord", "autograph collection", "tribute portfolio",
            "edition hotel", "luxury collection", "courtyard by marriott", "residence inn", "springhill",
            "fairfield inn", "towneplace", "ac hotel", "moxy", "element by westin", "four points",
            "protea hotel", "city express", "design hotels"
        ) to "https://www.marriott.com/reservation/lookupReservation.mi",
        listOf(
            "hilton", "waldorf astoria", "conrad hotel", "canopy by hilton", "signia", "curio collection",
            "doubletree", "tapestry collection", "embassy suites", "hilton garden inn", "hampton inn",
            "tru by hilton", "homewood suites", "home2 suites", "motto by hilton"
        ) to "https://www.hilton.com/en/book/reservation/find/",
        listOf("hyatt", "andaz", "thompson hotels", "alila", "miraval", "unbound collection") to
            "https://www.hyatt.com/res/en-US/find",
        listOf(
            "intercontinental", "kimpton", "hotel indigo", "regent hotel", "six senses", "crowne plaza",
            "voco", "holiday inn", "staybridge suites", "candlewood suites", "vignette collection", "even hotel"
        ) to "https://www.ihg.com/hotels/us/en/stay-mgmt/ManageYourStay",
        listOf(
            "raffles", "fairmont", "sofitel", "mondrian hotel", "mövenpick", "movenpick", "pullman hotel",
            "swissôtel", "swissotel", "novotel", "mercure hotel", "ibis", "orient express", "25hours",
            "mama shelter", "the hoxton", "rixos"
        ) to "https://all.accor.com/cancellation/searchForm.action",
        listOf("shangri-la", "kerry hotel", "hotel jen") to
            "https://www.shangri-la.com/corporate/golden-circle/online-services/reservations-query/",
        // Matched by actual property names (only 10 Peninsula hotels worldwide), not the bare word
        // "peninsula" -- too generic on its own (e.g. Solaire Resort & Casino, an unrelated property).
        listOf(
            "the peninsula", "peninsula manila", "peninsula hong kong", "peninsula tokyo", "peninsula shanghai",
            "peninsula beijing", "peninsula paris", "peninsula london", "peninsula chicago",
            "peninsula beverly hills", "peninsula bangkok", "peninsula istanbul"
        ) to "https://www.peninsula.com/en/default",
        listOf("mandarin oriental") to "https://www.mandarinoriental.com/en/fans-of-mo/login",
        listOf("four seasons") to "https://www.fourseasons.com/content/fourseasons/en/booking/find_reservations/",
        listOf("dusit thani", "dusitd2", "dusit princess", "dusit devarana", "asai hotel") to
            "https://www.dusit.com/my-account/",
        listOf("rosewood hotel", "rosewood manor", "new world hotel", "carlyle & co") to
            "https://www.rosewoodhotels.com/en/myaccount",
        listOf("banyan tree", "angsana", "cassia hotel", "dhawa", "garrya") to "https://www.banyantree.com/booking",
        listOf("radisson", "park inn", "park plaza", "country inn & suites") to
            "https://www.radissonhotels.com/en-us/reservation/search",
        listOf(
            "wyndham", "ramada", "days inn", "super 8", "howard johnson", "la quinta", "microtel", "baymont",
            "wingate by wyndham", "hawthorn suites", "tryp by wyndham", "dolce hotel", "dazzler", "travelodge",
            "americinn"
        ) to "https://www.wyndhamhotels.com/find-reservation",
        listOf(
            "comfort inn", "quality inn", "clarion hotel", "sleep inn", "econo lodge", "rodeway inn",
            "cambria hotel", "woodspring suites", "suburban studios", "mainstay suites",
            "ascend hotel collection", "everhome suites"
        ) to "https://www.choicehotels.com/reservations",
        listOf("best western") to "https://www.bestwestern.com/en-us/trips/find-reservation",
        // "sol house" (the actual Meliá sub-brand), not bare "sol" -- too generic on its own.
        listOf("gran meliá", "gran melia", "meliá", "melia", "me by meliá", "me by melia", "innside",
            "sol house", "paradisus", "falcon's resort") to "https://www.melia.com/en/manage-reservation",
        listOf("nh hotel", "nh collection", "nhow") to "https://www.nh-hotels.com/mynh",
        listOf("jumeirah") to "https://www.jumeirah.com/en/stay",
        listOf("taj hotel", "taj mahal palace", "vivanta", "seleqtions", "ginger hotel") to
            "https://www.tajhotels.com/en-in/my-account",
        listOf("centara") to "https://www.centarahotelsresorts.com/centarareserve/user/login",
        listOf("red roof") to "https://www.redroof.com/"
    )

    /** The hotel's own "manage booking" page for a recognized chain, matched against [name]; null if no
     *  chain matches (an independent property, or a brand not on this list). */
    fun manageBookingUrl(name: String): String? {
        val n = name.lowercase()
        return CHAINS.firstOrNull { (keywords, _) -> keywords.any { n.contains(it) } }?.second
    }
}
