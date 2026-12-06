package com.kl.travel.net

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.kl.travel.BuildConfig
import com.kl.travel.data.Prefs

/**
 * Which Google Maps key to use. A key typed into Settings wins; otherwise the one baked in
 * at build time (local.properties). The Routes API and the in-app map both use it, so a
 * second person can install the same APK and bring their own key.
 */
object MapsKey {
    private val FORMAT = Regex("^[A-Za-z0-9_-]{20,}$")

    fun isWellFormed(k: String) = FORMAT.matches(k.trim())

    fun buildKey(): String? = BuildConfig.MAPS_API_KEY.takeIf { it.isNotBlank() && !it.startsWith("PASTE") }

    fun userKey(ctx: Context): String? = Prefs(ctx).mapsKey.takeIf { it.isNotBlank() }

    /** The key to use for web requests (Routes API, JS map), or null if none is set. */
    fun effective(ctx: Context): String? = userKey(ctx) ?: buildKey()

    /**
     * Bumped whenever this app's own Maps key is saved or cleared. A Compose read of [version] (e.g. in
     * PlacePhoto) subscribes that composable to key changes, so pasting a key retries anything that was
     * waiting on one right where it's shown, instead of requiring a trip away from the screen and back.
     */
    var version by mutableIntStateOf(0)
        private set

    fun keyChanged() { version++ }
}
