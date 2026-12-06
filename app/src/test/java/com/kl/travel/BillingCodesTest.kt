package com.kl.travel

import com.kl.travel.data.GiveawayCode
import org.junit.Assert.*
import org.junit.Test

class BillingCodesTest {
    @Test fun giveawayCodeRoundTripsFromANonce() {
        val code = GiveawayCode.fromNonce("A1B2C3D4E5F6")
        assertTrue(GiveawayCode.isValid(code))
        assertTrue(GiveawayCode.isValid(code.lowercase()))
        assertFalse(GiveawayCode.isValid(code.dropLast(1) + (if (code.last() == '0') '1' else '0')))
    }

    /** Five real codes from tools/gen_giveaway_codes.py's output (not regenerated here) --
     * confirms the Python generator and this Kotlin validator agree on the exact same algorithm. */
    @Test fun validatesCodesFromTheGeneratorScript() {
        val generated = listOf(
            "D80C-1199-6120-034E", "3448-3BD2-A23A-8446", "6C16-294A-62B5-F06C",
            "B27B-4CF0-B896-1353", "7294-E67B-AA4B-CE0D",
        )
        generated.forEach { assertTrue("$it should validate", GiveawayCode.isValid(it)) }
        // A code that merely looks right (same shape, random checksum) must not pass.
        assertFalse(GiveawayCode.isValid("0000-0000-0000-0000"))
    }
}
