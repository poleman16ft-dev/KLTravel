package com.kl.travel

import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** 5.15.0 crown logo; 5.16.0 King Louie's new wide "Travel" logo with the crown ("This is the new icon for the app"), full logo option. */
class LauncherIconTest {
    private fun res(path: String) = listOf(File("src/main/res/$path"), File("app/src/main/res/$path")).first { it.exists() }

    @Test fun adaptiveIconIsTheNewForegroundOnWhite() {
        val xml = res("mipmap-anydpi-v26/ic_launcher.xml").readText()
        assertTrue(xml.contains("@android:color/white")); assertTrue(xml.contains("@drawable/ic_launcher_fg"))
    }

    @Test fun foregroundArtworkFitsInsideEveryIconShape() {
        val img = Png.read(res("drawable-nodpi/ic_launcher_fg.png"))
        assertEquals(432, img.width); assertEquals(432, img.height)
        var minX = 432; var minY = 432; var maxX = -1; var maxY = -1; var blue = 0; var gold = 0
        for (y in 0 until 432) for (x in 0 until 432) {
            val p = img.getRGB(x, y); val a = p ushr 24; if (a < 128) continue
            // 5.16.0: the foreground is opaque on the logo's own light grey (247); only real artwork counts.
            if (Math.abs((p shr 16).and(255) - 247) + Math.abs((p shr 8).and(255) - 247) + Math.abs(p.and(255) - 247) < 24) continue
            minX = minOf(minX, x); maxX = maxOf(maxX, x); minY = minOf(minY, y); maxY = maxOf(maxY, y)
            val r = (p shr 16).and(255); val g = (p shr 8).and(255); val b = p.and(255)
            if (b > r + 60 && b > g + 40) blue++
            if (r > 120 && g > 80 && b < g - 30) gold++
        }
        assertTrue("there is artwork", maxX > minX)
        assertTrue("blue Travel letters", blue > 2000)
        assertTrue("gold crown", gold > 120)   // 5.17.2: the crown is smaller, one size on every KL app icon (was 300)
        // Launchers show the middle 72dp of 108dp, cut to a circle at worst: every corner of the artwork must be in it.
        val c = 216.0; val r = 432 * 72.0 / 108 / 2
        for ((x, y) in listOf(minX to minY, maxX to minY, minX to maxY, maxX to maxY))
            assertTrue("($x,$y) inside the round icon", Math.hypot(x - c, y - c) <= r)
    }

    @Test fun inAppLogoIsTheWideTravelLogo() {
        val img = Png.read(res("drawable-nodpi/kl_logo.png"))
        assertTrue("wide, not square", img.width > img.height * 3 / 2)
    }
}

/** Tiny PNG reader for 8-bit RGB/RGBA files (the unit-test JVM has no javax.imageio). getRGB returns ARGB like BufferedImage. */
private class Png(val width: Int, val height: Int, private val px: IntArray) {
    fun getRGB(x: Int, y: Int) = px[y * width + x]
    companion object {
        fun read(f: File): Png {
            val d = java.io.DataInputStream(f.inputStream().buffered()); d.skipBytes(8)
            var w = 0; var h = 0; var type = 0; val idat = java.io.ByteArrayOutputStream()
            while (true) {
                val len = d.readInt(); val t = ByteArray(4).also { d.readFully(it) }.toString(Charsets.US_ASCII)
                val data = ByteArray(len).also { d.readFully(it) }; d.readInt()
                when (t) {
                    "IHDR" -> { val b = java.nio.ByteBuffer.wrap(data); w = b.int; h = b.int; require(data[8].toInt() == 8); type = data[9].toInt() }
                    "IDAT" -> idat.write(data)
                    "IEND" -> break
                }
            }
            val bpp = if (type == 6) 4 else 3
            val raw = java.util.zip.InflaterInputStream(idat.toByteArray().inputStream()).readBytes()
            val stride = w * bpp; val out = IntArray(w * h); var prev = ByteArray(stride); var o = 0
            for (y in 0 until h) {
                val ft = raw[o++].toInt(); val cur = raw.copyOfRange(o, o + stride); o += stride
                for (i in 0 until stride) {
                    val a = if (i >= bpp) cur[i - bpp].toInt().and(255) else 0
                    val b = prev[i].toInt().and(255); val c = if (i >= bpp) prev[i - bpp].toInt().and(255) else 0
                    val add = when (ft) { 1 -> a; 2 -> b; 3 -> (a + b) / 2; 4 -> { val p = a + b - c; val pa = Math.abs(p - a); val pb = Math.abs(p - b); val pc = Math.abs(p - c)
                        if (pa <= pb && pa <= pc) a else if (pb <= pc) b else c }; else -> 0 }
                    cur[i] = (cur[i].toInt() + add).toByte()
                }
                for (x in 0 until w) { val i = x * bpp
                    val r = cur[i].toInt().and(255); val g = cur[i + 1].toInt().and(255); val bl = cur[i + 2].toInt().and(255)
                    val al = if (bpp == 4) cur[i + 3].toInt().and(255) else 255
                    out[y * w + x] = (al shl 24) or (r shl 16) or (g shl 8) or bl }
                prev = cur
            }
            return Png(w, h, out)
        }
    }
}
