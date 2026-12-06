package com.kl.travel.net

import android.content.Context
import com.kl.travel.data.EventEntity
import com.kl.travel.data.HotelEntity
import com.kl.travel.data.Prefs
import com.kl.travel.data.TripBuilder
import com.kl.travel.data.TripItem

/**
 * 3.9.1: how long it takes to get from the hotel to the airport on a check-out-and-fly day, by the way you're going
 * to the airport (the flight's travel mode: what you picked on the flight's screen, else the Transport column, else
 * your default). Looked up with the Routes API and saved, so the timeline, the widget and the alerts all show the
 * same "leave the hotel by" time. Without a Maps key the timeline uses an estimate (TripBuilder.ESTIMATE_TRAVEL_MIN).
 */
object CheckoutTravel {
    fun mode(prefs: Prefs, flight: TripItem): TravelMode =
        TravelMode.from(prefs.savedMode(flight.id) ?: TravelMode.hint(flight.transport)?.name ?: prefs.defaultMode)

    fun key(out: TripItem, flight: TripItem, mode: TravelMode) =
        "cotravel_${out.id}|${flight.id}|${mode.name}|" + Integer.toHexString("${out.address}>${flight.address}".hashCode())

    /** What TripBuilder.build needs: the saved travel time for a check-out and its flight, or null. */
    fun lookup(prefs: Prefs): (TripItem, TripItem) -> TripBuilder.Travel? = { out, flight ->
        val m = mode(prefs, flight)
        prefs.getLong(key(out, flight, m)).takeIf { it > 0 }?.let { TripBuilder.Travel(it, m.label) }
    }

    fun build(prefs: Prefs, events: List<EventEntity>, hotels: List<HotelEntity>): List<TripItem> =
        TripBuilder.build(events, hotels, prefs.airportBufferMin, lookup(prefs))

    /** Looks up the hotel-to-airport times that are missing. True when one was saved (so the timeline should refresh). */
    suspend fun refresh(ctx: Context, prefs: Prefs, events: List<EventEntity>, hotels: List<HotelEntity>): Boolean {
        if (prefs.mapsKey.isBlank()) return false
        var changed = false
        val raw = TripBuilder.build(events, hotels, adjustCheckouts = false)
        for ((out, flight) in TripBuilder.checkoutFlightPairs(raw)) {
            if (out.address.isBlank() || flight.address.isBlank()) continue
            val m = mode(prefs, flight)
            val k = key(out, flight, m)
            if (prefs.getLong(k) > 0) continue
            // Arrival-time traffic: ask for the trip as it would be when you need to leave.
            val r = RoutesClient.compute(ctx, Place.Address(out.address), Place.Address(flight.address), m, flight.start).getOrNull() ?: continue
            if (r.durationSec > 0) { prefs.putLong(k, r.durationSec); changed = true }
        }
        return changed
    }
}
