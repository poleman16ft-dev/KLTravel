package com.kl.travel.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

/**
 * 5.5.0 (King Louie: "have the option to add screen shots of conformations to anything that could have one"):
 * screenshots of booking confirmations, boarding passes, tickets and QR codes, attached to any event or stay.
 *
 * They stay on this phone only, in the app's private storage: never written to the sheet, never in a trip share,
 * the web link or a backup file, and deleted with the trip.
 *
 * Kept per trip, under a key that survives the sheet row being edited: the confirmation number when the row has one
 * (so a hotel's check-in and check-out, or two legs on one booking, share the same screenshots), else the row's id.
 *
 *   filesDir/confirm_shots/<trip id>/<key>/<time>.jpg
 */
object ConfirmShots {
    const val MAX_PER_ITEM = 10
    /** Long side kept: enough to zoom in on a QR code or small print, small enough to stay light. */
    const val MAX_PX = 2560
    private const val DIR = "confirm_shots"

    /** The storage key for a row: its confirmation number if it has a usable one, else its id (hotel in/out share one). */
    fun key(confirmation: String, itemId: String): String {
        val conf = confirmation.uppercase().filter { it.isLetterOrDigit() }
        val base = if (conf.length >= 4) "c:$conf" else "i:" + itemId.removeSuffix("_in").removeSuffix("_out")
        return MessageDigest.getInstance("SHA-1").digest(base.toByteArray()).joinToString("") { "%02x".format(it) }.take(20)
    }

    fun key(item: TripItem) = key(item.confirmation, item.id)
    fun key(h: HotelEntity) = key(h.confirmation, h.id)

    private fun root(ctx: Context) = File(ctx.filesDir, DIR)
    private fun tripDir(ctx: Context, tripId: Long) = File(root(ctx), tripId.toString())
    fun dir(ctx: Context, tripId: Long, key: String) = File(tripDir(ctx, tripId), key)

    fun list(ctx: Context, tripId: Long, key: String): List<File> =
        dir(ctx, tripId, key).listFiles { f -> f.isFile && f.name.endsWith(".jpg") && f.length() > 0 }?.sortedBy { it.name }.orEmpty()

    fun count(ctx: Context, tripId: Long, key: String) = list(ctx, tripId, key).size

    /** Every key with at least one screenshot on this trip (for the little marker on timeline rows). */
    fun keysWithShots(ctx: Context, tripId: Long): Set<String> =
        tripDir(ctx, tripId).listFiles { f -> f.isDirectory }?.filter { d -> d.listFiles()?.any { it.name.endsWith(".jpg") && it.length() > 0 } == true }
            ?.map { it.name }?.toSet().orEmpty()

    /** Saves the picked images (upright, scaled to [MAX_PX]). Returns how many were added; stops at [MAX_PER_ITEM]. */
    suspend fun add(ctx: Context, tripId: Long, key: String, uris: List<Uri>): Int = withContext(Dispatchers.IO) {
        val d = dir(ctx, tripId, key).apply { mkdirs() }
        var added = 0
        for (u in uris) {
            if (list(ctx, tripId, key).size >= MAX_PER_ITEM) break
            val bmp = decode(ctx, u) ?: continue
            val name = System.currentTimeMillis().toString().padStart(14, '0') + "_" + added + ".jpg"
            val tmp = File(d, "$name.tmp")
            val ok = runCatching { tmp.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 92, it) } }.getOrDefault(false)
            if (ok && tmp.length() > 0 && tmp.renameTo(File(d, name))) added++ else tmp.delete()
        }
        added
    }

    fun delete(f: File, ctx: Context): Boolean {
        // Only ever delete inside our own folder.
        val inside = f.canonicalPath.startsWith(root(ctx).canonicalPath + File.separator)
        return inside && f.delete().also { f.parentFile?.takeIf { it.listFiles()?.isEmpty() == true }?.delete() }
    }

    fun deleteTrip(ctx: Context, tripId: Long) { tripDir(ctx, tripId).deleteRecursively() }

    /** A smaller copy for thumbnails. */
    fun thumb(f: File, maxPx: Int = 480): Bitmap? = runCatching {
        val b = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, b)
        var s = 1; while (maxOf(b.outWidth, b.outHeight) / (s * 2) >= maxPx) s *= 2
        BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = s })
    }.getOrNull()

    private fun decode(ctx: Context, src: Uri): Bitmap? = runCatching {
        val cr = ctx.contentResolver
        val b = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        cr.openInputStream(src)?.use { BitmapFactory.decodeStream(it, null, b) }
        if (b.outWidth <= 0 || b.outHeight <= 0) return null
        var s = 1; while (maxOf(b.outWidth, b.outHeight) / (s * 2) >= MAX_PX) s *= 2
        var bmp = cr.openInputStream(src)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = s }) } ?: return null
        val rot = runCatching { cr.openInputStream(src)?.use { ExifInterface(it).rotationDegrees } ?: 0 }.getOrDefault(0)
        val long = maxOf(bmp.width, bmp.height)
        val m = Matrix()
        if (long > MAX_PX) m.postScale(MAX_PX.toFloat() / long, MAX_PX.toFloat() / long)
        if (rot != 0) m.postRotate(rot.toFloat())
        if (!m.isIdentity) bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
        bmp
    }.getOrNull()
}
