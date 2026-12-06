package com.kl.travel.planner

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.kl.travel.data.Backup
import com.kl.travel.planner.data.Store
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class PlannerBackupTest {
    private val store get() = Store(ApplicationProvider.getApplicationContext())

    @Test fun plannerSettingsRoundTripThroughABackupFile() {
        store.placesKey = "PLACES-1"; store.claudeKey = "CLAUDE-1"; store.claudeModel = "claude-test"; store.searchDays = 365; store.searchMax = 300
        val text = Backup.encode(store.exportBackup(), emptyList(), "3.0.1")
        store.placesKey = ""; store.claudeKey = ""; store.claudeModel = "other"; store.searchDays = 30; store.searchMax = 60
        store.importBackup(Backup.decode(text).prefs)
        assertEquals("PLACES-1", store.placesKey); assertEquals("CLAUDE-1", store.claudeKey)
        assertEquals("claude-test", store.claudeModel)
        assertEquals(365, store.searchDays); assertEquals(300, store.searchMax)
    }

    @Test fun exportNeverContainsMailPasswordsOrTheGoogleAccount() {
        val keys = store.exportBackup().keys
        assertTrue(keys.none { "account" in it.lowercase() || "password" in it.lowercase() })
    }
}
