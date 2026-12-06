package com.kl.travel.ui

import android.app.Activity
import com.google.android.gms.ads.MobileAds
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Ad consent (Google's UMP SDK). AdMob requires a consent form for people in the EU, UK and Switzerland
 * before any ad is requested. On every launch [gather] asks Google whether this person needs one, shows it
 * if so, and only then starts the ads SDK. Everyone else goes straight through without seeing anything.
 * The form's wording is the GDPR message set up in AdMob > Privacy & messaging.
 */
object Consent {
    private val adsStarted = AtomicBoolean(false)
    private val _canRequestAds = MutableStateFlow(false)
    /** True once ads may be requested (consent given, or not needed where this person is). ProBanner waits for it. */
    val canRequestAds: StateFlow<Boolean> = _canRequestAds
    private val _privacyOptionsRequired = MutableStateFlow(false)
    /** True when this person must be able to change their choice later: Settings then shows "Privacy choices". */
    val privacyOptionsRequired: StateFlow<Boolean> = _privacyOptionsRequired

    fun gather(activity: Activity) {
        val info = UserMessagingPlatform.getConsentInformation(activity)
        val params = ConsentRequestParameters.Builder().build()
        info.requestConsentInfoUpdate(activity, params, {
            UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) { err ->
                if (err != null) AdStatus.set("Consent form: ${err.message}")
                update(activity, info)
            }
        }, { err ->
            AdStatus.set("Consent check failed: ${err.message}")
            update(activity, info)
        })
        // A choice made on an earlier launch counts straight away; no need to wait for the network.
        update(activity, info)
    }

    private fun update(activity: Activity, info: ConsentInformation) {
        _privacyOptionsRequired.value =
            info.privacyOptionsRequirementStatus == ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED
        if (info.canRequestAds()) {
            if (adsStarted.compareAndSet(false, true)) MobileAds.initialize(activity.applicationContext)
            _canRequestAds.value = true
        }
    }

    /** Settings > "Privacy choices": reopens the consent form so the choice can be changed. */
    fun showPrivacyOptions(activity: Activity, onDone: (String?) -> Unit) {
        UserMessagingPlatform.showPrivacyOptionsForm(activity) { err -> onDone(err?.message) }
    }

    /** Test seam. */
    internal fun setForTest(canRequest: Boolean, optionsRequired: Boolean) {
        _canRequestAds.value = canRequest; _privacyOptionsRequired.value = optionsRequired
    }
}
