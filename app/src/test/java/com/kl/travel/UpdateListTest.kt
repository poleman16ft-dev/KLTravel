package com.kl.travel

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [34], application = android.app.Application::class)
class UpdateListTest {
    @Test fun usesTheDirectApkWhenTheListingPointsAtTheStore() {
        val json = """{"apps":[{"name":"KL Travel","android":{"url":"https://play.google.com/store/apps/details?id=com.kl.travel","version":"5.17.1","apk":"https://poleman16ft-dev.github.io/apps/downloads/KLTravel_v9.apk","apkVersion":"9.0.0"}}]}"""
        val u = UpdateCheck.find(json, "KL Travel", "5.17.3")!!
        assertEquals("9.0.0", u.version)
        assertTrue(UpdateCheck.canInstall(u.url))
        assertNull(UpdateCheck.find(json, "KL Travel", "9.0.0"))
    }
}
