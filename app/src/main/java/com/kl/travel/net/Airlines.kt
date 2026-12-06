package com.kl.travel.net

import com.kl.travel.data.Alliance

/** Where to see a booking's seat map: each airline's own manage-booking page. */
object Airlines {
    data class Airline(val name: String, val url: String)

    /**
     * Each airline's own "Manage booking / Manage my trip" page, researched and verified live Oct 2026
     * (see the project's airline-manage-booking-urls-research.md for sources and confidence per airline).
     * Two codes are deliberately left out rather than guessed: OK (Czech Airlines retired this code in
     * 2024, folded into Smartwings/QS) and MF (Xiamen Airlines has no single confident manage-booking URL).
     * Both, and any other unlisted code, fall back to a Google search in [forFlight].
     */
    private val KNOWN = mapOf(
        "BR" to Airline("EVA Air", "https://www.evaair.com/en-us/manage/view-my-booking/"),
        "PR" to Airline("Philippine Airlines", "https://www.philippineairlines.com/us/en/manage-booking.html"),
        "DG" to Airline("Cebgo (Cebu Pacific)", "https://www.cebupacificair.com/manage-booking"),
        "5J" to Airline("Cebu Pacific", "https://www.cebupacificair.com/manage-booking"),
        // Star Alliance
        "UA" to Airline("United Airlines", "https://www.united.com/web/en-US/apps/reservation/default.aspx"),
        "NH" to Airline("ANA (All Nippon Airways)", "https://www.ana.co.jp/en/us/search/int/mybooking.html"),
        "SQ" to Airline("Singapore Airlines", "https://www.singaporeair.com/en_UK/us/plan-travel/your-booking/managebooking/"),
        "LH" to Airline("Lufthansa", "https://www.lufthansa.com/us/en/overview-manage"),
        "LX" to Airline("Swiss", "https://www.swiss.com/xx/en/book-and-manage/overview-manage"),
        "OS" to Airline("Austrian Airlines", "https://www.austrian.com/xx/en/book/overview-manage"),
        "TK" to Airline("Turkish Airlines", "https://www.turkishairlines.com/en-us/flights/manage-booking/"),
        "TG" to Airline("Thai Airways", "https://www.thaiairways.com/en-us/book/my-trips/"),
        "OZ" to Airline("Asiana Airlines", "https://flyasiana.com/C/US/EN/menu/id/CM201802220000728270"),
        "AC" to Airline("Air Canada", "https://www.aircanada.com/us/en/aco/home/book/manage-bookings.html"),
        "CA" to Airline("Air China", "https://www.airchina.us/US/GB/booking/manage-my-trips/"),
        "AV" to Airline("Avianca", "https://www.avianca.com/us/en/your-booking/"),
        "CM" to Airline("Copa Airlines", "https://bookings.copaair.com/CMGS/ReservationSearch.do?lang=en"),
        "A3" to Airline("Aegean Airlines", "https://en.aegeanair.com/travel-information/my-booking/"),
        "AI" to Airline("Air India", "https://www.airindia.com/in/en/manage/booking.html"),
        "NZ" to Airline("Air New Zealand", "https://www.airnewzealand.com/manage-bookings"),
        "SN" to Airline("Brussels Airlines", "https://www.brusselsairlines.com/us/en/my-bookings"),
        "OU" to Airline("Croatia Airlines", "https://www.croatiaairlines.com/check-in"),
        "MS" to Airline("EgyptAir", "https://www.egyptair.com/en/Book/Pages/my-reservations.aspx"),
        "ET" to Airline("Ethiopian Airlines", "https://www.ethiopianairlines.com/book/manage/manage-booking"),
        "AZ" to Airline("ITA Airways", "https://www.ita-airways.com/us/en/manage-my-bookings/manage/view-and-manage-flight"),
        "LO" to Airline("LOT Polish Airlines", "https://www.lot.com/us/en/my-reservation"),
        "ZH" to Airline("Shenzhen Airlines", "https://global.shenzhenair.com/zhair/ibe/profile/searchNologin.do?orderType=TSIF"),
        "SA" to Airline("South African Airways", "https://www.flysaa.com/manage-fly/manage/booking-management"),
        "TP" to Airline("TAP Air Portugal", "https://www.flytap.com/en-us/manage-booking"),
        // oneworld
        "AA" to Airline("American Airlines", "https://www.aa.com/reservation/view/find-your-reservation"),
        "AS" to Airline("Alaska Airlines", "https://www.alaskaair.com/booking/reservation-lookup?lid=vanity-manage"),
        "HA" to Airline("Hawaiian Airlines", "https://www.hawaiianairlines.com/mytrips"),
        "JL" to Airline("Japan Airlines", "https://www.jal.co.jp/en-us/my-booking.html"),
        "CX" to Airline("Cathay Pacific", "https://www.cathaypacific.com/mb/#!/en_US/login"),
        "BA" to Airline("British Airways", "https://www.britishairways.com/travel/managebooking/public/en_gb"),
        "QF" to Airline("Qantas", "https://www.qantas.com/en-us/manage-booking"),
        "QR" to Airline("Qatar Airways", "https://www.qatarairways.com/en-us/manage-booking.html"),
        "MH" to Airline("Malaysia Airlines", "https://www.malaysiaairlines.com/us/en/plan-trip/booking-and-services.html"),
        "IB" to Airline("Iberia", "https://www.iberia.com/ec/gestion-de-reservas/"),
        "AY" to Airline("Finnair", "https://www.finnair.com/en/manage"),
        "FJ" to Airline("Fiji Airways", "https://www.fijiairways.com/en-us/manage/manage-your-bookings"),
        "WY" to Airline("Oman Air", "https://www.omanair.com/en/manage-bookings"),
        "AT" to Airline("Royal Air Maroc", "https://www.royalairmaroc.com/us-en/booking/manage-booking"),
        "RJ" to Airline("Royal Jordanian", "https://fly.rj.com/MyBookings/EN/"),
        "UL" to Airline("SriLankan Airlines", "https://www.srilankan.com/en_uk/plan-and-book/manage-your-booking"),
        // SkyTeam
        "DL" to Airline("Delta Air Lines", "https://www.delta.com/mytrips/upcomingTrips"),
        "CI" to Airline("China Airlines", "https://www.china-airlines.com/us/en/booking/manage-booking/booking-inquiry"),
        "KE" to Airline("Korean Air", "https://www.koreanair.com/booking/search"),
        "AF" to Airline("Air France", "https://wwws.airfrance.fr/en/trip"),
        "KL" to Airline("KLM", "https://www.klm.com/trip"),
        "AM" to Airline("Aeromexico", "https://booking.aeromexico.com/SSW2010/D5EE/mytrips.html"),
        "VN" to Airline("Vietnam Airlines", "https://www.vietnamairlines.com/us/en/buy-tickets-other-products/booking-and-manage-bookings/reservation-management"),
        "MU" to Airline("China Eastern", "https://us.ceair.com/en/manage-booking.html"),
        "GA" to Airline("Garuda Indonesia", "https://www.garuda-indonesia.com/static/en/garuda-indonesia-experience/on-ground/automatic-ticket-changer/index.html"),
        "SK" to Airline("SAS", "https://www.flysas.com/en/my-trips"),
        "AR" to Airline("Aerolíneas Argentinas", "https://www.aerolineas.com.ar/chequea-el-estado-de-tu-reserva-y-vuelo"),
        "UX" to Airline("Air Europa", "https://www.aireuropa.com/us/en/aea/manage-your-booking.html"),
        "KQ" to Airline("Kenya Airways", "https://www.kenya-airways.com/en/book-manage/manage-booking/"),
        "ME" to Airline("Middle East Airlines", "https://www.mea.com.lb/english/plan-and-book/manage-booking"),
        "SV" to Airline("Saudia", "https://www.saudia.com/travel-with-saudia/manage/manage-my-booking"),
        "RO" to Airline("TAROM", "https://www.tarom.ro/en/my-booking"),
        "VS" to Airline("Virgin Atlantic", "https://www.virginatlantic.com/en-US/manage-booking"),
        // No alliance / own lounges only
        "WN" to Airline("Southwest Airlines", "https://www.southwest.com/air/manage-reservation/"),
        "B6" to Airline("JetBlue", "https://www.jetblue.com/manage-trips"),
        "NK" to Airline("Spirit Airlines", "https://www.spirit.com/book"),
        "F9" to Airline("Frontier Airlines", "https://www.flyfrontier.com/travel/my-trips/manage-trip/"),
        "EK" to Airline("Emirates", "https://www.emirates.com/us/english/manage-booking/"),
        "EY" to Airline("Etihad Airways", "https://www.etihad.com/en-us/before-you-fly/manage-my-booking"),
        "LA" to Airline("LATAM", "https://www.latamairlines.com/us/en/my-trips"),
        "AK" to Airline("AirAsia", "https://booking2.airasia.com/bookinglistlogin.aspx?culture=en-GB"),
        "Z2" to Airline("AirAsia Philippines", "https://booking2.airasia.com/bookinglistlogin.aspx?culture=en-GB"),
        "VJ" to Airline("VietJet Air", "https://seo.vietjetair.com/en/my/search-booking"),
        "CZ" to Airline("China Southern", "https://oversea.csair.com/tka/us/en/my/order/"),
        "IT" to Airline("Tigerair Taiwan", "https://manage.tigerairtw.com/en-US/search-order"),
        "JQ" to Airline("Jetstar", "https://booking.jetstar.com/mmb/?pid=subnav%3Ammb"),
        "3K" to Airline("Jetstar Asia", "https://booking.jetstar.com/mmb/?pid=subnav%3Ammb"),
        "UO" to Airline("HK Express", "https://www.hkexpress.com/en/Plan/Guideline/Manage-My-Booking"),
        "QP" to Airline("Akasa Air", "https://www.akasaair.com/manage-booking"),
    )

    /** Airline name for image searches ("EVA Air", "Cebgo"), or the two-letter code when the airline isn't in the list. */
    private val PHOTO_NAMES = mapOf(
        "BR" to "EVA Air", "PR" to "Philippine Airlines", "DG" to "Cebgo", "5J" to "Cebu Pacific", "AA" to "American Airlines",
        "DL" to "Delta Air Lines", "UA" to "United Airlines", "WN" to "Southwest Airlines", "AS" to "Alaska Airlines", "B6" to "JetBlue",
        "NK" to "Spirit Airlines", "F9" to "Frontier Airlines", "HA" to "Hawaiian Airlines", "AC" to "Air Canada", "NH" to "All Nippon Airways",
        "JL" to "Japan Airlines", "CI" to "China Airlines", "CX" to "Cathay Pacific", "SQ" to "Singapore Airlines", "KE" to "Korean Air",
        "OZ" to "Asiana Airlines", "TG" to "Thai Airways", "MH" to "Malaysia Airlines", "GA" to "Garuda Indonesia", "QF" to "Qantas",
        "EK" to "Emirates", "QR" to "Qatar Airways", "EY" to "Etihad Airways", "TK" to "Turkish Airlines", "LH" to "Lufthansa",
        "BA" to "British Airways", "AF" to "Air France", "KL" to "KLM", "AM" to "Aeromexico", "LA" to "LATAM", "AK" to "AirAsia",
        "Z2" to "AirAsia Philippines", "VJ" to "VietJet Air", "VN" to "Vietnam Airlines", "MU" to "China Eastern", "CA" to "Air China",
        "CZ" to "China Southern", "IT" to "Tigerair Taiwan", "JQ" to "Jetstar", "3K" to "Jetstar Asia", "UO" to "HK Express", "CM" to "Copa Airlines",
        "AV" to "Avianca", "IB" to "Iberia", "AY" to "Finnair", "SK" to "SAS", "LX" to "Swiss", "OS" to "Austrian Airlines", "QP" to "Akasa Air",
        "A3" to "Aegean Airlines", "AI" to "Air India", "NZ" to "Air New Zealand", "SN" to "Brussels Airlines", "OU" to "Croatia Airlines",
        "MS" to "EgyptAir", "ET" to "Ethiopian Airlines", "AZ" to "ITA Airways", "LO" to "LOT Polish Airlines", "ZH" to "Shenzhen Airlines",
        "SA" to "South African Airways", "TP" to "TAP Air Portugal", "FJ" to "Fiji Airways", "WY" to "Oman Air", "AT" to "Royal Air Maroc",
        "RJ" to "Royal Jordanian", "UL" to "SriLankan Airlines", "AR" to "Aerolíneas Argentinas", "UX" to "Air Europa", "OK" to "Czech Airlines",
        "KQ" to "Kenya Airways", "ME" to "Middle East Airlines", "SV" to "Saudia", "RO" to "TAROM", "VS" to "Virgin Atlantic", "MF" to "Xiamen Airlines",
    )

    fun photoName(flight: String): String? = code(flight)?.let { PHOTO_NAMES[it] ?: it }

    /** "BR49" -> "BR", "5J521" -> "5J". */
    fun code(flight: String): String? = Regex("^([A-Z0-9]{2})\\d{1,4}[A-Z]?$").find(flight.trim().uppercase())?.groupValues?.get(1)

    /**
     * Current (2026) global alliance membership, per IATA code. Airlines left out fly with no alliance
     * (Emirates, Etihad, most budget carriers) or no longer/not yet belong to one of these three:
     * Philippine Airlines accepted a oneworld invite in June 2026 but isn't an active member yet, so it's
     * deliberately left unmapped here rather than marked oneworld.
     */
    private val ALLIANCE: Map<String, Alliance> = mapOf(
        // Star Alliance
        "BR" to Alliance.STAR_ALLIANCE, "UA" to Alliance.STAR_ALLIANCE, "NH" to Alliance.STAR_ALLIANCE, "SQ" to Alliance.STAR_ALLIANCE,
        "LH" to Alliance.STAR_ALLIANCE, "LX" to Alliance.STAR_ALLIANCE, "OS" to Alliance.STAR_ALLIANCE, "TK" to Alliance.STAR_ALLIANCE,
        "TG" to Alliance.STAR_ALLIANCE, "OZ" to Alliance.STAR_ALLIANCE, "AC" to Alliance.STAR_ALLIANCE, "CA" to Alliance.STAR_ALLIANCE,
        "AV" to Alliance.STAR_ALLIANCE, "CM" to Alliance.STAR_ALLIANCE, "A3" to Alliance.STAR_ALLIANCE, "AI" to Alliance.STAR_ALLIANCE,
        "NZ" to Alliance.STAR_ALLIANCE, "SN" to Alliance.STAR_ALLIANCE, "OU" to Alliance.STAR_ALLIANCE, "MS" to Alliance.STAR_ALLIANCE,
        "ET" to Alliance.STAR_ALLIANCE, "AZ" to Alliance.STAR_ALLIANCE, "LO" to Alliance.STAR_ALLIANCE, "ZH" to Alliance.STAR_ALLIANCE,
        "SA" to Alliance.STAR_ALLIANCE, "TP" to Alliance.STAR_ALLIANCE,
        // oneworld
        "AA" to Alliance.ONEWORLD, "AS" to Alliance.ONEWORLD, "HA" to Alliance.ONEWORLD, "JL" to Alliance.ONEWORLD,
        "CX" to Alliance.ONEWORLD, "BA" to Alliance.ONEWORLD, "QF" to Alliance.ONEWORLD, "QR" to Alliance.ONEWORLD,
        "MH" to Alliance.ONEWORLD, "IB" to Alliance.ONEWORLD, "AY" to Alliance.ONEWORLD, "FJ" to Alliance.ONEWORLD,
        "WY" to Alliance.ONEWORLD, "AT" to Alliance.ONEWORLD, "RJ" to Alliance.ONEWORLD, "UL" to Alliance.ONEWORLD,
        // SkyTeam
        "DL" to Alliance.SKYTEAM, "CI" to Alliance.SKYTEAM, "KE" to Alliance.SKYTEAM, "AF" to Alliance.SKYTEAM,
        "KL" to Alliance.SKYTEAM, "AM" to Alliance.SKYTEAM, "VN" to Alliance.SKYTEAM, "MU" to Alliance.SKYTEAM,
        "GA" to Alliance.SKYTEAM, "SK" to Alliance.SKYTEAM, "AR" to Alliance.SKYTEAM, "UX" to Alliance.SKYTEAM,
        "OK" to Alliance.SKYTEAM, "KQ" to Alliance.SKYTEAM, "ME" to Alliance.SKYTEAM, "SV" to Alliance.SKYTEAM,
        "RO" to Alliance.SKYTEAM, "VS" to Alliance.SKYTEAM, "MF" to Alliance.SKYTEAM,
    )

    /** The global alliance this flight's operating airline belongs to, or null (no alliance, or not yet active). */
    fun allianceOf(flight: String): Alliance? = code(flight)?.let { ALLIANCE[it] }

    fun forFlight(flight: String): Airline {
        val c = code(flight)
        return KNOWN[c] ?: Airline(c ?: "the airline", "https://www.google.com/search?q=" + java.net.URLEncoder.encode("${c ?: flight} airline manage booking seat map", "UTF-8"))
    }

    /** seatmaps.com airline pages and the plane pages that exist on them (checked live). Order matters: longer names first. */
    private class SeatMapsAirline(val slug: String, val planes: List<Pair<String, String>>)

    private val SEATMAPS = mapOf(
        "BR" to SeatMapsAirline("br-eva-air", listOf("777-300" to "boeing-777-300er", "787-10" to "boeing-787-10", "787-9" to "boeing-787-9",
            "a321" to "airbus-a321", "a330-300" to "airbus-a330-300", "a330" to "airbus-a330-300")),
        "PR" to SeatMapsAirline("pr-pal", listOf("777-300" to "boeing-777-300er", "a321neo" to "airbus-a321neo", "a321" to "airbus-a321", "a320" to "airbus-a320",
            "a330" to "airbus-a330-300", "a350-1000" to "airbus-a350-1000", "a350" to "airbus-a350-900", "dash8" to "de-havilland-dash-8-q400", "q400" to "de-havilland-dash-8-q400")),
        "5J" to SeatMapsAirline("5j-cebu-pacific-air", listOf("a320neo" to "airbus-a320neo", "a320" to "airbus-a320", "a321neo" to "airbus-a321neo", "a321" to "airbus-a321",
            "a330-900" to "airbus-a330-900neo", "a330" to "airbus-a330-300", "atr72" to "atr-72-600")),
        "DG" to SeatMapsAirline("dg-cebgo", listOf("atr72" to "atr-72-600")),
    )

    /**
     * Direct seatmaps.com page (no search). Known plane: its own seat map. Unknown plane: that airline's seatmaps.com page,
     * which lists its planes. Unknown airline: the seatmaps.com home page. Addresses were checked on seatmaps.com.
     */
    fun seatMapsUrl(flight: String, aircraft: String): String {
        val home = "https://seatmaps.com"
        val a = SEATMAPS[code(flight)] ?: return "$home/"
        val plane = aircraft.lowercase().replace(Regex("[\\s_]"), "")
        val page = a.planes.firstOrNull { plane.contains(it.first) }?.second
        return "$home/airlines/${a.slug}/" + (page?.let { "$it/" } ?: "")
    }

    /** Name fragments of lounges run by the flight's own airline, so they can be listed first for a business ticket. */
    fun ownLoungeWords(flight: String): List<String> = when (code(flight)) {
        "BR" -> listOf("eva", "infinity", "the star")
        "PR" -> listOf("philippine", "mabuhay")
        "DG", "5J" -> listOf("cebu pacific")
        else -> emptyList()
    }

    /** First booking reference in text like "DQZUUS (Luis) / C2YF3G (Sabrina)". */
    fun firstReference(confirmation: String): String? = Regex("\\b[A-Z0-9]{6}\\b").find(confirmation.uppercase())?.value
}
