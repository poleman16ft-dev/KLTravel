package com.kl.travel.planner

import com.kl.travel.planner.net.DebugLog
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DebugLogTest {

    @After
    fun cleanup() {
        DebugLog.clear()
    }

    @Test
    fun textSaysSoWhenNothingHasBeenLoggedYet() {
        assertTrue(DebugLog.text().contains("nothing logged yet"))
    }

    @Test
    fun logAddsATimestampedLineAndTextJoinsThemInOrder() {
        DebugLog.log("first event")
        DebugLog.log("second event")
        val text = DebugLog.text()
        assertTrue(text.contains("first event"))
        assertTrue(text.contains("second event"))
        assertTrue(text.indexOf("first event") < text.indexOf("second event"))
        // line 0 is the "App vX.Y.Z (build N)" version header; each log line follows with an HH:mm:ss.SSS prefix
        assertTrue(text.lines()[0].matches(Regex("""App v.+\(build \d+\)""")))
        assertTrue(text.lines()[1].matches(Regex("""\d{2}:\d{2}:\d{2}\.\d{3}\s{2}first event""")))
    }

    @Test
    fun clearEmptiesTheLog() {
        DebugLog.log("something")
        DebugLog.clear()
        assertTrue(DebugLog.text().contains("nothing logged yet"))
    }

    @Test
    fun logCapsAtMaxLinesDroppingTheOldest() {
        repeat(410) { i -> DebugLog.log("line $i") }
        val text = DebugLog.text()
        assertTrue(!text.contains("line 0\n") && !text.contains("line 9 "))
        assertTrue(text.contains("line 409"))
        // +1 for the version header line that's prepended to the 400 capped log lines
        assertEquals(401, text.lines().size)
    }

    @Test
    fun maskHidesTheMiddleOfALongSecretButKeepsBothEnds() {
        val masked = DebugLog.mask("abcdefghijklmnop")
        assertTrue(masked.startsWith("abcd"))
        assertTrue(masked.contains("mnop"))
        assertTrue(masked.contains("16 chars"))
        assertTrue(!masked.contains("efgh"))
    }

    @Test
    fun maskFullyHidesAShortSecret() {
        assertEquals("*****", DebugLog.mask("abcde"))
    }
}
