package com.kl.travel.data

import android.content.Context
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.time.ZonedDateTime

/**
 * Crash reports without any outside service: when the app crashes, the error is written to a file in the app's
 * private storage and Android's normal crash handling continues. Settings > About then offers to share it (the
 * person picks the app: email, Messages, Drive...) or delete it. Nothing is ever sent automatically.
 */
object CrashLog {
    private const val FILE = "last_crash.txt"

    fun file(ctx: Context) = File(ctx.filesDir, FILE)

    fun install(ctx: Context, version: String) {
        val app = ctx.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching { file(app).writeText(format(version, t.name, e)) }
            previous?.uncaughtException(t, e)
        }
    }

    fun format(version: String, thread: String, e: Throwable, now: ZonedDateTime = ZonedDateTime.now()): String {
        val sw = StringWriter(); e.printStackTrace(PrintWriter(sw))
        val trace = sw.toString().lines().take(80).joinToString("\n")
        return buildString {
            appendLine("KL Travel crash report")
            appendLine("When: $now")
            appendLine("App: v$version")
            appendLine("Phone: ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
            appendLine("Thread: $thread")
            appendLine()
            append(trace)
        }
    }

    fun read(ctx: Context): String? = file(ctx).takeIf { it.exists() }?.readText()
    fun clear(ctx: Context) { file(ctx).delete() }
}
