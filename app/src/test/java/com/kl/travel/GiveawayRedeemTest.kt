package com.kl.travel

import androidx.test.core.app.ApplicationProvider
import com.kl.travel.data.GiveawayCode
import com.kl.travel.data.GiveawayRedeemer
import com.kl.travel.data.Prefs
import com.kl.travel.data.ProManager
import com.kl.travel.data.RedeemOutcome
import com.kl.travel.data.redeemRejectionMessage
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class GiveawayRedeemTest {
    private lateinit var prefs: Prefs
    private lateinit var proManager: ProManager
    // Explicitly blank regardless of what's actually in local.properties at build time -- these
    // tests must stay deterministic and never touch the real network, whether or not a real
    // GIVEAWAY_REDEEM_URL happens to be configured.
    private val redeemer = GiveawayRedeemer(redeemUrl = "")

    @Before fun setup() {
        val ctx = ApplicationProvider.getApplicationContext<android.app.Application>()
        ctx.getSharedPreferences("kltravel", 0).edit().clear().commit()
        prefs = Prefs(ctx)
        proManager = ProManager(ctx, prefs)
    }

    @Test fun redeemRejectionMessageMapsKnownReasons() {
        assertEquals("That code has already been used.", redeemRejectionMessage("already used"))
        assertTrue(redeemRejectionMessage("not found").contains("isn't on the list"))
        assertTrue(redeemRejectionMessage("").contains("Couldn't verify"))
        assertTrue(redeemRejectionMessage("weird").contains("weird"))
    }

    @Test fun theRetiredCrossAppProCodeShapeIsNowJustInvalid() = runBlocking {
        // 3.0.1 removed the cross-app purchase code (one app now): a 12-hex-digit code is rejected.
        val outcome = proManager.redeemCode("A1B2-C3D4-E5F6", redeemer)
        assertTrue(outcome is RedeemOutcome.Rejected)
        assertFalse(proManager.isPro.value)
    }

    @Test fun aGiveawayCodeWithNoRedeemUrlConfiguredIsRejectedNotSilentlyAccepted() = runBlocking {
        // redeemer here is built with an explicitly blank URL (see field above), so
        // GiveawayRedeemer.redeem() returns null -- redeemCode must treat that as a rejection,
        // never as an accidental unlock.
        val code = GiveawayCode.fromNonce("A1B2C3D4E5F6")
        val outcome = proManager.redeemCode(code, redeemer)
        assertTrue(outcome is RedeemOutcome.Rejected)
        assertFalse(proManager.isPro.value)
    }

    @Test fun garbageIsRejectedWithoutAnyNetworkCall() = runBlocking {
        val outcome = proManager.redeemCode("not-a-real-code", redeemer)
        assertEquals(RedeemOutcome.Rejected("That code isn't valid -- check for typos."), outcome)
    }
}
