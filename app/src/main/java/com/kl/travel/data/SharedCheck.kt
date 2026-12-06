package com.kl.travel.data

/**
 * 4.1.0 (King Louie: "Add an option to change how often the app checks someone else's sheet"): how often trips
 * someone shared with you are re-read from their sheet. 0 = only when you open the app or pull down to refresh.
 */
object SharedCheck {
    const val DEFAULT_MIN = 3
    /** King Louie's choices: 3 min, 15 min, 30 min, 1 hr, 6 hr, 12 hr, once a day. */
    val OPTIONS = listOf(3, 15, 30, 60, 360, 720, 1440)
    /** Android runs background work about every 15 minutes at most. */
    const val BACKGROUND_FLOOR_MIN = 15

    /** A saved value that isn't one of [OPTIONS] (from a test build) uses the nearest one. */
    fun normalize(min: Int): Int = OPTIONS.minByOrNull { kotlin.math.abs(it - min) } ?: DEFAULT_MIN

    fun label(min: Int): String = when (min) {
        60 -> "Every hour"
        1440 -> "Once a day"
        in 61..1439 -> "Every ${min / 60} hours"
        else -> "Every $min min"
    }

    /** What the choice means, shown under the options. */
    fun explain(min: Int): String = when {
        min < BACKGROUND_FLOOR_MIN -> "While the app is open: ${label(min).lowercase()}. In the background Android allows about every $BACKGROUND_FLOOR_MIN min, so that's as often as it checks (and notifies you) then. Opening the app or pulling down on the Timeline always checks right away."
        else -> "${label(min)}, both while the app is open and in the background (you get a notification when something changes). Opening the app or pulling down on the Timeline always checks right away."
    }

    /** Should the background worker re-read shared trips now? (It runs about every 15 minutes.) */
    fun backgroundDue(prefs: Prefs, now: Long = System.currentTimeMillis()): Boolean {
        val min = prefs.sharedCheckMin
        // A minute of slack so a 30-minute setting isn't missed by a worker that runs a few seconds early.
        return now - prefs.getLong(LAST_BG) >= maxOf(min, BACKGROUND_FLOOR_MIN) * 60_000L - 60_000L
    }

    fun markBackground(prefs: Prefs, now: Long = System.currentTimeMillis()) = prefs.putLong(LAST_BG, now)
    private const val LAST_BG = "sharedBgLast"
}
