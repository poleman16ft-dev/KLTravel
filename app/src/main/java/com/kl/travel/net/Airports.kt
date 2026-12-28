package com.kl.travel.net

/**
 * 5.17.1: airport codes to exact coordinates, so routes to "DFW", "LAS airport" or "Taoyuan Airport (TPE)" never
 * depend on a geocoder's guess (Geoapify sent "LAS airport" to Las Trancas Airport, California, and "TPE" to Tajikistan).
 * Table: the 4,009 airports with scheduled service and an IATA code, from OurAirports (public domain,
 * https://ourairports.com/data/), with time zones from mwgg/Airports (MIT). Shipped as a Java resource so it works in the app and in plain unit tests.
 */
object Airports {
    data class Airport(val code: String, val lat: Double, val lng: Double, val name: String, val city: String, val country: String,
                       /** 5.18.0: the airport's time zone (mwgg/Airports, MIT), so flight times across zones come out right. */
                       val timeZone: String = "") {
        val zone: java.time.ZoneId? get() = timeZone.takeIf { it.isNotBlank() }?.let { runCatching { java.time.ZoneId.of(it) }.getOrNull() }
    }

    private val table: Map<String, Airport> by lazy {
        val text = Airports::class.java.getResourceAsStream("/airports_iata.csv")?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        text.lineSequence().filter { it.isNotBlank() && !it.startsWith("#") }.mapNotNull { line ->
            val f = line.split(",")
            if (f.size < 6) null else Airport(f[0], f[1].toDouble(), f[2].toDouble(), f[3], f[4], f[5], f.getOrElse(6) { "" })
        }.associateBy { it.code }
    }

    val size: Int get() = table.size
    fun find(code: String): Airport? = table[code.trim().uppercase()]

    private val AIRPORT_WORD = Regex("airport|机场|機場|空港", RegexOption.IGNORE_CASE)
    private val BARE = Regex("^\\s*\\(?([A-Z]{3})\\)?\\s*$")                          // "DFW", "(TPE)" - capitals only
    private val BEFORE = Regex("\\b([A-Za-z]{3})\\s+(?:international\\s+)?airport\\b", RegexOption.IGNORE_CASE) // "LAS airport", "dfw Airport"
    private val CAPS = Regex("\\b([A-Z]{3})\\b")                                       // "Taoyuan Airport (TPE)"

    /** The airport a place's text names by its code, or null when the text doesn't name one. */
    fun inText(text: String): Airport? {
        BARE.find(text)?.let { return find(it.groupValues[1]) }
        if (!AIRPORT_WORD.containsMatchIn(text)) return null
        BEFORE.findAll(text).mapNotNull { find(it.groupValues[1]) }.firstOrNull()?.let { return it }
        return CAPS.findAll(text).mapNotNull { find(it.groupValues[1]) }.firstOrNull()
    }
}
