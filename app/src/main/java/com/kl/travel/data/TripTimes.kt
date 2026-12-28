package com.kl.travel.data

import com.kl.travel.net.Airports
import java.time.Duration
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * 5.18.0 (King Louie: "Transportation should show how long the trip is. If it has a layover or stop show how long each
 * segment is, the layover, then the total"). Pure logic, unit-tested.
 *
 * Sheet times are local clocks. A flight leaves on its departure airport's clock and lands on the arrival airport's,
 * so with both airport codes known ("BR51 - DFW > TPE") the time zones come from the built-in airport table and the
 * real time in the air is worked out. Other rides (train, bus, boat, drive) are End minus Start.
 */
object TripTimes {
    /** One ride: a flight, train, bus, boat or drive. [minutes] is null when the arrival time isn't known. */
    data class Leg(val item: TripItem, val from: String?, val to: String?, val minutes: Long?) {
        val text get() = minutes?.let { Layovers.durationText(it) } ?: "?"
        val label get() = if (from != null && to != null) "$from → $to" else item.flight.ifBlank { item.title }
    }

    /** Connecting flights with the layovers between them. [total] is null while any leg or layover time is missing. */
    data class Journey(val legs: List<Leg>, val layovers: List<Layover>) {
        val total: Long? get() {
            val parts = legs.map { it.minutes } + layovers.map { it.minutes }
            return if (parts.any { it == null }) null else parts.sumOf { it!! }
        }
        val totalText get() = total?.let { Layovers.durationText(it) } ?: "?"
        val route: String get() = (listOfNotNull(legs.first().from) + legs.mapNotNull { it.to }).joinToString(" → ")
        fun contains(id: String) = legs.any { it.item.id == id }
    }

    /** The longest a single flight is taken to last (the longest nonstops are about 19 hours). */
    private const val MAX_FLIGHT_MIN = 21L * 60
    private const val MAX_RIDE_MIN = 48L * 60

    private fun zone(code: String?): ZoneId? = code?.let { Airports.find(it)?.zone }

    /** How long [i] takes, or null when it isn't a ride or its arrival isn't known. */
    fun leg(i: TripItem): Leg? {
        if (!i.isFlight && !Categories.isTransport(i)) return null
        val from = Layovers.departureAirport(i); val to = Layovers.arrivalAirport(i)
        return Leg(i, from, to, minutes(i, zone(from), zone(to)))
    }

    internal fun minutes(i: TripItem, depZone: ZoneId?, arrZone: ZoneId?): Long? {
        val dep = i.start ?: return null
        val note = if (i.end == null) Layovers.arrivalFromNotes(i.notes, i.date) else null
        val clock = i.end?.toLocalTime() ?: note?.first ?: return null
        if (depZone != null && arrZone != null) {
            val leaves = dep.atZone(depZone)
            fun len(at: LocalDateTime) = Duration.between(leaves, at.atZone(arrZone)).toMinutes()
            // An arrival date in Notes ("arrives 5:25 AM on Feb 23") is used as given.
            note?.second?.let { d -> return len(d.atTime(clock)).takeIf { it in 1..MAX_FLIGHT_MIN } }
            // Otherwise the landing day is the one that gives a real flight length (crossing the date line it can be the day before).
            return (-1L..2L).map { len(dep.toLocalDate().plusDays(it).atTime(clock)) }.filter { it in 1..MAX_FLIGHT_MIN }.minOrNull()
        }
        val arrives = note?.second?.atTime(clock) ?: i.end ?: dep.toLocalDate().atTime(clock)
        var m = Duration.between(dep, arrives).toMinutes()
        // An overnight train or a red-eye with no date: it arrives the next day.
        if (m <= 0 && note?.second == null) m += 24 * 60
        return m.takeIf { it in 1..MAX_RIDE_MIN }
    }

    /**
     * Trips made of two or more connecting flights. A hotel stay in between ends one trip and starts the next, so a
     * two-night Tokyo stopover shows as two trips rather than one 50-hour one. [cached] is the saved live flight status, as for [Layovers.find].
     */
    fun journeys(items: List<TripItem>, cached: (String) -> String? = { null }): List<Journey> {
        val layovers = Layovers.find(items, cached).filter { !it.hotel }
        val after = layovers.associateBy { it.from.id }
        val before = layovers.map { it.to.id }.toSet()
        val out = mutableListOf<Journey>()
        for (first in items.filter { it.isFlight && it.start != null }.sortedBy { it.sortKey }) {
            if (first.id in before) continue
            var cur = first; val legs = mutableListOf(leg(first)!!); val stops = mutableListOf<Layover>()
            while (true) { val l = after[cur.id] ?: break; stops += l; cur = l.to; legs += leg(cur)!! }
            if (legs.size > 1) out += Journey(legs, stops)
        }
        return out
    }
}
