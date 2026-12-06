package com.kl.travel

import com.kl.travel.data.Changelog
import org.junit.Assert.*
import org.junit.Test

class ChangelogTest {
    private val sample = """
        # KL Travel changelog

        Every change gets a new number.

        ## App 1.2.0 - 2026-01-02
        - First bullet
        - Second bullet

        ## Template 2.0 - 2026-01-01
        - Template bullet
    """.trimIndent()

    @Test fun parsesEntriesInFileOrder() {
        val entries = Changelog.parse(sample)
        assertEquals(2, entries.size)
        assertEquals("App 1.2.0", entries[0].title); assertEquals("2026-01-02", entries[0].date)
        assertEquals(listOf("First bullet", "Second bullet"), entries[0].lines)
        assertEquals("Template 2.0", entries[1].title); assertEquals("2026-01-01", entries[1].date)
        assertEquals(listOf("Template bullet"), entries[1].lines)
    }

    @Test fun ignoresTextBeforeTheFirstHeaderAndTheIntroLine() {
        val entries = Changelog.parse(sample)
        assertTrue(entries.none { it.title.contains("changelog") })
    }

    @Test fun handlesATitleWithNoDate() {
        val entries = Changelog.parse("## Just a title\n- one bullet")
        assertEquals("Just a title", entries[0].title)
        assertEquals("", entries[0].date)
        assertEquals(listOf("one bullet"), entries[0].lines)
    }

    @Test fun emptyInputGivesNoEntries() {
        assertTrue(Changelog.parse("").isEmpty())
    }
}
