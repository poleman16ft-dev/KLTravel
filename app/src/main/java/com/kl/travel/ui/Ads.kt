package com.kl.travel.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.LoadAdError
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import com.kl.travel.BuildConfig

/** What the last banner request returned, shown in More > KL Travel Pro so a blank banner can be explained. */
object AdStatus {
    private val _text = MutableStateFlow("Banner not requested yet")
    val text: StateFlow<String> = _text
    fun set(t: String) { _text.value = t }
    /** What Travel settings shows. While BuildConfig.USE_TEST_ADS is on (3.7.2) it starts with "Test ads", so it's
     *  clear the banner is Google's sample ad, not a real one. */
    fun label(raw: String, testAds: Boolean = com.kl.travel.BuildConfig.USE_TEST_ADS): String = if (testAds) "Test ads · $raw" else raw
}

/**
 * A banner ad pinned above the bottom nav for free-tier users; renders nothing (and does no ad
 * work at all) once Pro is active. The ad unit id comes from BuildConfig.ADMOB_BANNER_UNIT_ID: Google's test
 * unit while USE_TEST_ADS is on (app/build.gradle.kts, 3.7.2), KL Travel's real unit once it's switched off.
 */
@Composable
fun ProBanner(isPro: Boolean) {
    if (isPro) return
    val canRequest by Consent.canRequestAds.collectAsState()
    if (!canRequest) { androidx.compose.runtime.SideEffect { AdStatus.set("Waiting for ad consent") }; return }
    val ctx = LocalContext.current
    AndroidView(
        modifier = Modifier.fillMaxWidth(),
        factory = {
            AdView(it).apply {
                setAdSize(AdSize.BANNER)
                adUnitId = BuildConfig.ADMOB_BANNER_UNIT_ID
                adListener = object : AdListener() {
                    override fun onAdLoaded() { AdStatus.set("Banner loaded (${java.text.SimpleDateFormat("h:mm a", java.util.Locale.US).format(java.util.Date())})") }
                    override fun onAdFailedToLoad(e: LoadAdError) { AdStatus.set("Banner failed: ${e.message} (code ${e.code})") }
                }
                AdStatus.set("Banner requested...")
                loadAd(AdRequest.Builder().build())
            }
        },
        onRelease = { it.destroy() },
    )
}
