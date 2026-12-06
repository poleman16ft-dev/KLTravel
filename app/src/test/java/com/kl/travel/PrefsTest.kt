package com.kl.travel

import androidx.test.core.app.ApplicationProvider
import com.kl.travel.data.Prefs
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class PrefsTest {
    private lateinit var p: Prefs
    @Before fun setup() {
        val ctx = ApplicationProvider.getApplicationContext<android.app.Application>()
        ctx.getSharedPreferences("kltravel", 0).edit().clear().commit()
        p = Prefs(ctx)
    }

    @Test fun fxDefaultToStartsAtUsdAndSticksAfterBeingSet() {
        assertEquals("USD", p.fxDefaultTo)         // nothing saved yet
        p.fxDefaultTo = "eur"
        assertEquals("EUR", p.fxDefaultTo)         // uppercased
    }

    @Test fun fxDefaultToIsTrimmedAndCappedAtThreeLetters() {
        p.fxDefaultTo = "  php4"
        assertEquals("PHP", p.fxDefaultTo)
    }
}
