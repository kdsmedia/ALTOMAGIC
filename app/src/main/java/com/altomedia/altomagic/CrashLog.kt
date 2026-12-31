package com.altomedia.altomagic

import android.content.Context
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

/**
 * Keeps the stack trace of the last fatal crash so the next launch can show it. On a
 * phone there is no console to read, and a silent force close leaves nothing to fix.
 *
 * Only evidence of a real crash raises the report: `last_crash.txt` from the JVM handler,
 * or `native_crash.txt` from the signal handler in the NDK. A session that simply vanished
 * is not a crash - Android ends processes for its own reasons (swipe from recents, force
 * stop, memory pressure), and treating every one of those as a crash popped a
 * "kemungkinan crash native" dialog on the next launch, again and again.
 */
object CrashLog {
    private const val FILE = "last_crash.txt"
    private const val SOFT_FILE = "soft_errors.txt"
    private const val NATIVE_FILE = "native_crash.txt"
    private const val SHOWN_FILE = "report_shown.txt"

    fun install(context: Context) {
        val app = context.applicationContext
        // Native crashes never reach the JVM handler, so the library captures the signal
        // itself and writes the backtrace here.
        runCatching {
            com.altomedia.altomagic.audio.NativeEngine.installCrashHandler(
                File(app.filesDir, NATIVE_FILE).absolutePath,
            )
        }
        // Older builds wrote a session marker and, worse, turned a vanished session into a
        // "kemungkinan crash native" block. Neither is evidence, and neither may pop once
        // more after the update, so both are swept away here.
        runCatching { File(app.filesDir, "session.txt").delete() }
        runCatching {
            val soft = File(app.filesDir, SOFT_FILE)
            if (soft.exists()) {
                val blocks = soft.readText().split("--- ").filter { it.isNotBlank() }
                val legacy = blocks.isNotEmpty() && blocks.all {
                    it.startsWith("sesi sebelumnya") || it.startsWith("latar belakang")
                }
                if (legacy) soft.delete()
            }
        }
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                val trace = StringWriter()
                error.printStackTrace(PrintWriter(trace))
                File(app.filesDir, FILE).writeText(
                    "ALTOMAGIC ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})\n" +
                        "${thread.name}\n\n$trace",
                )
            }
            previous?.uncaughtException(thread, error)
        }
    }

    /**
     * Non-fatal failures: a dialog the window manager refused, a draw that threw. They do
     * not kill the process, so without this they would leave no trace at all.
     */
    fun record(context: Context, where: String, error: Throwable) {
        runCatching {
            val trace = StringWriter()
            error.printStackTrace(PrintWriter(trace))
            val block = "--- $where · ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})\n" +
                "$trace\n"
            val file = File(context.filesDir, SOFT_FILE)
            val old = if (file.exists()) file.readText() else ""
            file.writeText((block + old).take(20_000))
        }
    }

    /**
     * Reads the stored trace once: the report is shown and then forgotten. The same text is
     * never shown twice, so a fault that repeats on every launch cannot turn the report
     * into a permanent popup.
     */
    fun take(context: Context): String? {
        val native = File(context.filesDir, NATIVE_FILE)
        val fatal = File(context.filesDir, FILE)
        val soft = File(context.filesDir, SOFT_FILE)
        val file = when {
            native.exists() -> native
            fatal.exists() -> fatal
            else -> soft
        }
        if (!file.exists()) return null
        val text = runCatching { file.readText() }.getOrNull()
        file.delete()
        if (text.isNullOrBlank()) return null
        val fingerprint = fingerprint(text)
        val shown = File(context.filesDir, SHOWN_FILE)
        val last = runCatching { shown.readText() }.getOrNull()
        if (fingerprint == last) return null
        runCatching { shown.writeText(fingerprint) }
        return text
    }

    /**
     * Where the fault happened, what it was and its top frame. Line numbers further down
     * the trace move with every build, so they are not part of the identity: a fault that
     * repeats on each launch keeps the same fingerprint and stays off the screen.
     */
    private fun fingerprint(text: String): String {
        val lines = text.lines().filter { it.isNotBlank() }
        val parts = ArrayList<String>(4)
        parts.addAll(lines.take(2))
        lines.firstOrNull { it.contains("Exception") || it.contains("Error") }?.let { parts.add(it) }
        lines.firstOrNull { it.trimStart().startsWith("at ") }?.let { parts.add(it) }
        val digest = java.security.MessageDigest.getInstance("SHA-256")
            .digest(parts.joinToString("\n").toByteArray())
        return digest.joinToString("") { "%02x".format(it) }
    }
}