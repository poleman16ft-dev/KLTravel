package com.kl.travel.planner.net

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import java.security.MessageDigest

/**
 * The running app's own package name and signing-certificate fingerprint, read from the system instead of
 * hardcoded. Planner used to bake in its own package and keystore fingerprint; now that it lives inside KL
 * Travel (one package, and a signing key that differs between a sideloaded build and the Play Store copy
 * that Google re-signs), the only value that's always right is whatever this install actually reports.
 * Used for the Places key's Android restriction and the X-Android-* headers that must match it.
 */
object AppIdentity {
    /** The installed app's package name (the real value, not a build-time guess). */
    @Volatile var packageName: String = com.kl.travel.BuildConfig.APPLICATION_ID
        private set

    /** SHA-1 of the signing certificate, lowercase hex with no colons ("" until [init] has run or when the
     *  system can't report one, e.g. in unit tests). */
    @Volatile var sha1Hex: String = ""
        private set

    /** The same fingerprint as upper-case colon-separated pairs, the form Google Cloud's API Keys API takes. */
    val sha1Colons: String get() = colonize(sha1Hex)

    /** "eed89f3b..." -> "EE:D8:9F:3B:..." (the form `apksigner` prints and Cloud's API Keys API expects). */
    fun colonize(hex: String): String = hex.uppercase().chunked(2).joinToString(":")

    fun init(ctx: Context) {
        packageName = ctx.packageName
        sha1Hex = try {
            val pm = ctx.packageManager
            val sigs = if (Build.VERSION.SDK_INT >= 28) {
                val info = pm.getPackageInfo(ctx.packageName, PackageManager.GET_SIGNING_CERTIFICATES).signingInfo
                if (info == null) emptyArray() else if (info.hasMultipleSigners()) info.apkContentsSigners else info.signingCertificateHistory
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(ctx.packageName, PackageManager.GET_SIGNATURES).signatures ?: emptyArray()
            }
            val first = sigs?.firstOrNull() ?: return
            MessageDigest.getInstance("SHA-1").digest(first.toByteArray()).joinToString("") { "%02x".format(it) }
        } catch (e: Exception) { "" }
    }
}
