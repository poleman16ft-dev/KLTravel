package com.kl.travel

import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import com.kl.travel.ui.AdStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 4.1.1: AdMob approved the account, so the build uses KL Travel's real AdMob IDs (test ads were 3.7.2-4.1.0). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class TestAdsTest {
    private val liveApp = "ca-app-pub-6145060231218214~1651310743"
    private val liveBanner = "ca-app-pub-6145060231218214/8274830359"

    @Test fun buildUsesKlTravelsRealAppIdAndBannerUnit() {
        assertFalse("Real ads: AdMob approved the account", BuildConfig.USE_TEST_ADS)
        assertEquals(liveApp, BuildConfig.ADMOB_APP_ID)
        assertEquals(liveBanner, BuildConfig.ADMOB_BANNER_UNIT_ID)
        // The manifest's AdMob app ID (what the Mobile Ads SDK actually reads) is the real one too.
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val meta = ctx.packageManager.getApplicationInfo(ctx.packageName, PackageManager.GET_META_DATA).metaData
        assertEquals(liveApp, meta.getString("com.google.android.gms.ads.APPLICATION_ID"))
        // No Google test IDs anywhere in the build.
        listOf(BuildConfig.ADMOB_APP_ID, BuildConfig.ADMOB_BANNER_UNIT_ID, meta.getString("com.google.android.gms.ads.APPLICATION_ID"))
            .forEach { assertFalse(it, it!!.startsWith("ca-app-pub-3940256099942544")) }
        // Travel settings' Ad status line no longer says "Test ads".
        assertEquals("Banner loaded (1:05 AM)", AdStatus.label("Banner loaded (1:05 AM)"))
        assertEquals("Test ads · Banner loaded (1:05 AM)", AdStatus.label("Banner loaded (1:05 AM)", testAds = true))
    }
}
