package com.kl.travel

import com.kl.travel.data.ItemKind
import com.kl.travel.data.TripItem
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * Every row with somewhere to go should offer directions -- even a hotel checkout, which skips the full
 * "getting there" route/leave-by card (needsTravel) because you're already there, but whose address is
 * exactly what's needed for directions BACK to it later (e.g. from dinner).
 */
class TripItemTest {
    private fun item(kind: ItemKind = ItemKind.EVENT, address: String = "") = TripItem(
        id = "x", kind = kind, type = "Lodging", title = "t", location = "", address = address, date = LocalDate.of(2027, 3, 1),
        start = null, end = null, flight = "", confirmation = "", phone = "", cost = null, transport = "", notes = "",
    )

    @Test fun aHotelCheckoutWithAnAddressWantsADirectionsButton() {
        val checkout = item(ItemKind.HOTEL_OUT, address = "1 Rizal Park Dr, Manila")
        assertFalse(checkout.needsTravel)          // no full route card...
        assertTrue(checkout.wantsDirectionsButton) // ...but still a way back there
    }

    @Test fun aHotelCheckoutWithNoAddressWantsNothing() {
        val checkout = item(ItemKind.HOTEL_OUT, address = "")
        assertFalse(checkout.wantsDirectionsButton)
    }

    @Test fun anythingThatAlreadyGetsTheFullRouteCardDoesNotAlsoGetTheBareButton() {
        val flight = item(ItemKind.FLIGHT, address = "Terminal 3")
        assertTrue(flight.needsTravel)
        assertFalse(flight.wantsDirectionsButton)  // TravelCard already covers it
    }

    @Test fun somethingWithNoAddressAtAllWantsNeither() {
        val event = item(ItemKind.EVENT, address = "")
        assertFalse(event.needsTravel)
        assertFalse(event.wantsDirectionsButton)
    }
}
