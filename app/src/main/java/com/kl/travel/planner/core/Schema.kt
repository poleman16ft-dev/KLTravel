package com.kl.travel.planner.core

/** Column layout of the "KL Travel - New Trip Template" sheet. Do not reorder. */
object Schema {
    const val TEMPLATE_ID = "1MJ4WKVJwA5wH8YEtU49SzjKEl8cdId8kQz94jEKgKLo"
    const val TEMPLATE_VERSION = "3.0"

    const val TAB_EVENTS = "Events"
    const val TAB_LODGING = "Lodging"

    val EVENT_HEADERS = listOf(
        "Date", "Start Time", "End Time", "Type", "Title", "Location", "Address", "Flight #",
        "Confirmation #", "Cost", "Transport", "Notes", "Seat", "Aircraft", "Cabin", "Currency", "Paid", "Status"
    )
    // v3.0 (2026-10) added "Website" to the shared template itself, for KL Travel's "Manage booking" button.
    // "Type" (KL Planner's own column, unknown to the template) now comes after it -- see
    // SheetClient.LODGING_HEADERS' doc comment for how an older trip sheet gets upgraded to this.
    val LODGING_HEADERS = listOf(
        "Lodging Name", "Address", "Check-In Date", "Check-In Time", "Check-Out Date",
        "Check-Out Time", "Confirmation #", "Phone", "Cost", "Notes", "Website", "Type", "Currency", "Paid"
    )

    val TYPES = listOf(
        "Flight", "Transport", "Boat", "Ferry", "Train", "Bus", "Drive", "Lodging",
        "Meal", "Activity", "Tour", "Wedding", "Event", "Other"
    )
    /** Types offered on the Activity form (things you do, as opposed to getting there). */
    val ACTIVITY_TYPES = listOf("Activity", "Tour", "Meal", "Wedding", "Event", "Other")
    /** Types that belong on the Flight / transport form. */
    val TRAVEL_TYPES = listOf("Flight", "Transport", "Boat", "Ferry", "Train", "Bus", "Drive")
    fun isTravelType(type: String) = TRAVEL_TYPES.any { it.equals(type, ignoreCase = true) }
    /** Kinds of place to stay, shown as a dropdown on the Lodging form. */
    val LODGING_TYPES = listOf(
        "Hotel", "Motel", "Resort", "Airbnb", "Vrbo", "Bed & Breakfast", "Hostel",
        "Campground", "RV Park", "Cabin", "Timeshare", "Friends/Family", "Other"
    )
    val CABINS =listOf("Economy", "Premium Economy", "Business", "First")
    val TRANSPORTS = listOf("Drive", "Rideshare", "Transit", "Walk")
}
