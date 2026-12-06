package com.kl.travel.data

/** The three global airline alliances whose members share lounge access for premium-cabin passengers. */
enum class Alliance(val label: String) {
    STAR_ALLIANCE("Star Alliance"),
    ONEWORLD("oneworld"),
    SKYTEAM("SkyTeam"),
}

/**
 * Lounge memberships the traveller has, and a best-guess match against a lounge's name.
 * Access rules change often (guest limits, same-day-flight rules, capacity), so a match is only ever
 * shown as "may get in", never as a guarantee.
 */
enum class LoungeProgram(val label: String, private val keywords: List<String>) {
    PRIORITY_PASS("Priority Pass", listOf("plaza premium", "escape lounge", "club aspire", "airport dimensions", "no1 lounge", "minute suites", "priority pass")),
    LOUNGEKEY("LoungeKey", listOf("plaza premium", "escape lounge", "club aspire", "airport dimensions", "loungekey")),
    DRAGONPASS("DragonPass", listOf("plaza premium", "club aspire", "dragonpass")),
    PLAZA_PREMIUM("Plaza Premium membership", listOf("plaza premium")),
    AMEX("Amex Platinum / Centurion", listOf("centurion", "sky club", "escape lounge")),
    CAPITAL_ONE("Capital One Venture X", listOf("capital one lounge", "plaza premium", "priority pass")),
    CHASE("Chase Sapphire Reserve", listOf("sapphire lounge", "priority pass", "plaza premium")),
    DINERS("Diners Club", listOf("diners club", "priority pass")),
    AIRLINE_STATUS("Airline status (Star Alliance Gold, oneworld Emerald...)", emptyList()),
    /** Not a saved setting: switched on per flight, automatically when the flight's Cabin is business or first. */
    BUSINESS_TICKET("Business / first class ticket", emptyList());

    fun mayAccept(loungeName: String): Boolean = keywords.any { loungeName.contains(it, ignoreCase = true) }

    companion object {
        /** Lounge-name keyword -> the alliance whose members' premium-cabin tickets should get reciprocal access there. */
        private val ALLIANCE_WORDS: Map<String, Alliance> = mapOf(
            // Star Alliance
            "eva" to Alliance.STAR_ALLIANCE, "infinity" to Alliance.STAR_ALLIANCE, "the star" to Alliance.STAR_ALLIANCE,
            "star alliance" to Alliance.STAR_ALLIANCE, "ana " to Alliance.STAR_ALLIANCE, "united" to Alliance.STAR_ALLIANCE,
            "singapore" to Alliance.STAR_ALLIANCE, "lufthansa" to Alliance.STAR_ALLIANCE, "swiss" to Alliance.STAR_ALLIANCE,
            "austrian" to Alliance.STAR_ALLIANCE, "turkish" to Alliance.STAR_ALLIANCE, "thai" to Alliance.STAR_ALLIANCE,
            "asiana" to Alliance.STAR_ALLIANCE, "air canada" to Alliance.STAR_ALLIANCE, "air china" to Alliance.STAR_ALLIANCE,
            "avianca" to Alliance.STAR_ALLIANCE, "copa" to Alliance.STAR_ALLIANCE,
            // oneworld
            "oneworld" to Alliance.ONEWORLD, "american" to Alliance.ONEWORLD, "admirals" to Alliance.ONEWORLD,
            "cathay" to Alliance.ONEWORLD, "british airways" to Alliance.ONEWORLD, "qantas" to Alliance.ONEWORLD,
            "qatar" to Alliance.ONEWORLD, "jal " to Alliance.ONEWORLD, "sakura" to Alliance.ONEWORLD,
            "malaysia airlines" to Alliance.ONEWORLD, "alaska" to Alliance.ONEWORLD, "finnair" to Alliance.ONEWORLD,
            "iberia" to Alliance.ONEWORLD, "hawaiian" to Alliance.ONEWORLD,
            // SkyTeam
            "skyteam" to Alliance.SKYTEAM, "delta" to Alliance.SKYTEAM, "korean air" to Alliance.SKYTEAM,
            "china airlines" to Alliance.SKYTEAM, "china eastern" to Alliance.SKYTEAM, "air france" to Alliance.SKYTEAM,
            "klm" to Alliance.SKYTEAM, "aeromexico" to Alliance.SKYTEAM, "vietnam airlines" to Alliance.SKYTEAM,
            "garuda" to Alliance.SKYTEAM, "sas " to Alliance.SKYTEAM,
        )

        /** Airline-branded lounges that aren't part of any alliance's reciprocal network — own ticket/status only. */
        private val OTHER_AIRLINE_WORDS = listOf("philippine airlines", "mabuhay", "cebu pacific", "emirates", "etihad")

        /**
         * Flagship/"ultra-premium" lounges that 2026 alliance rules carve out of reciprocal access, even for
         * First Class ticket holders on other member airlines: United Polaris, Lufthansa HON Circle/First,
         * SWISS First, Austrian First, Thai Royal Orchid Spa, Singapore Private Room, BA Concorde Room,
         * Hawaiian Premier Clubs, American's Chelsea Lounge at JFK.
         */
        private val ULTRA_PREMIUM = listOf(
            "polaris", "hon circle", "first class terminal", "swiss first", "austrian first",
            "royal orchid spa", "private room", "concorde room", "premier club", "chelsea lounge",
        )

        fun isAirlineLounge(name: String) =
            ALLIANCE_WORDS.keys.any { name.contains(it, ignoreCase = true) } || OTHER_AIRLINE_WORDS.any { name.contains(it, ignoreCase = true) }

        /** The alliance this lounge belongs to, if its name matches a known member's branding. */
        fun allianceOfLounge(name: String): Alliance? = ALLIANCE_WORDS.entries.firstOrNull { (k, _) -> name.contains(k, ignoreCase = true) }?.value

        fun isUltraPremiumLounge(name: String) = ULTRA_PREMIUM.any { name.contains(it, ignoreCase = true) }

        /**
         * Programs from [mine] that commonly get into this lounge (empty = unknown or not covered).
         * [flightAlliance] is the alliance of the airline being flown (see [com.kl.travel.net.Airlines.allianceOf]
         * in the app module) — Airline status / a business-or-first ticket only count as a match when the lounge
         * belongs to that same alliance (not just any airline-branded lounge), and never for an ultra-premium
         * lounge carved out of reciprocal access. [statusAlliance] is which alliance your ticked Airline status
         * is actually in (Settings > Lounge access); left unset, Airline status is assumed to apply to whichever
         * alliance the flight happens to be in, same as a ticket would.
         */
        fun matches(loungeName: String, mine: Set<LoungeProgram>, flightAlliance: Alliance? = null, statusAlliance: Alliance? = null): List<LoungeProgram> {
            val nonAirline = mine.filter { it != AIRLINE_STATUS && it != BUSINESS_TICKET && it.mayAccept(loungeName) }
            val sameAlliance = flightAlliance != null && allianceOfLounge(loungeName) == flightAlliance && !isUltraPremiumLounge(loungeName)
            val ticket = sameAlliance && BUSINESS_TICKET in mine
            val status = sameAlliance && AIRLINE_STATUS in mine && (statusAlliance == null || statusAlliance == flightAlliance)
            val airline = listOfNotNull(AIRLINE_STATUS.takeIf { status }, BUSINESS_TICKET.takeIf { ticket })
            return nonAirline + airline
        }

        /** True for Cabin text like "Business", "First", "Royal Laurel"; not for "Premium Economy" or "Economy". */
        fun isBusinessCabin(cabin: String): Boolean {
            val c = cabin.lowercase()
            if (c.isBlank() || "premium" in c || "economy" in c) return false
            return listOf("business", "first", "royal laurel", "upper class", "club world", "suite").any { it in c }
        }

        /** [saved] plus Business ticket, automatically, when [cabin] is business or first class (never saved to Settings). */
        fun effective(saved: Set<LoungeProgram>, cabin: String): Set<LoungeProgram> =
            if (isBusinessCabin(cabin)) saved + BUSINESS_TICKET else saved

        /** Settings are saved by name; the old single "AIRLINE" chip becomes Airline status. */
        fun decode(csv: String): Set<LoungeProgram> = csv.split(",").mapNotNull { n ->
            val name = n.trim().let { if (it == "AIRLINE") "AIRLINE_STATUS" else it }
            entries.firstOrNull { it.name == name && it != BUSINESS_TICKET }
        }.toSet()
        fun encode(s: Set<LoungeProgram>) = s.filter { it != BUSINESS_TICKET }.joinToString(",") { it.name }
    }
}
