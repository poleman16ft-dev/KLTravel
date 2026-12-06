package com.kl.travel

import android.app.Application
import com.kl.travel.work.AlertScheduler
import com.kl.travel.work.Notifier

class KLApp : Application() {
    override fun onCreate() {
        super.onCreate()
        com.kl.travel.data.CrashLog.install(this, BuildConfig.VERSION_NAME)
        Notifier.createChannels(this)
        AlertScheduler.schedule(this)
        // The ads SDK starts from MainActivity once ad consent is settled (see ui/Consent.kt).
    }
}
