package com.kl.travel

import org.junit.Assert.*
import org.junit.Test

class UpdateCheckTest {
    @Test fun versions() {
        assertTrue(UpdateCheck.isNewer("1.1.5", "1.1.4"))
        assertTrue(UpdateCheck.isNewer("1.10", "1.9"))
        assertTrue(UpdateCheck.isNewer("2.0", "1.99.9"))
        assertFalse(UpdateCheck.isNewer("1.11", "1.11.0"))
        assertFalse(UpdateCheck.isNewer("1.6.1", "1.8"))
        assertFalse(UpdateCheck.isNewer("", "1.0"))
    }

    @Test fun onlyKlDownloadsInstall() {
        assertTrue(UpdateCheck.canInstall("https://poleman16ft-dev.github.io/apps/downloads/A_v1.apk"))
        assertTrue(UpdateCheck.canInstall("https://github.com/poleman16ft-dev/x/releases/download/v1/A.apk"))
        assertFalse(UpdateCheck.canInstall("http://poleman16ft-dev.github.io/apps/downloads/A.apk"))
        assertFalse(UpdateCheck.canInstall("https://github.com/someone-else/x/A.apk"))
        assertFalse(UpdateCheck.canInstall("https://poleman16ft-dev.github.io.evil.com/A.apk"))
        assertFalse(UpdateCheck.canInstall("https://play.google.com/store/apps/details?id=x"))
    }
}
