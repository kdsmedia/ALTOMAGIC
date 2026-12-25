package com.altomedia.altomagic

import android.content.Context
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

/**
 * Keeps the stack trace of the last fatal crash so the next launch can show it. On a
 * phone there is no console to read, and a silent force close leaves nothing to fix.
 */
object CrashLog {
    private const val FILE = "last_crash.txt"
    private const val SOFT_FILE = "soft_errors.txt"
    private const val SESSION_FILE = "session.txt"
    private const val NATIVE_FILE = "native_crash.txt"
    private const val BACKGROUNDED = "backgrounded"
    private const val BACKGROUND_NOTE = "berada di latar belakang (bukan crash)"

    fun install(context: Context) {
        val app = context.applicationContext
        // Native crashes never reach the JVM handler, so the library captures the signal
        // itself and writes the backtrace here.
        runCatching {
            com.altomedia.altomagic.audio.NativeEngine.installCrashHandler(
                File(app.filesDir, NATIVE_FILE).absolutePath,
            )
        }
        // A session marker that outlives the process tells a Java crash (a stack was
        // stored) from a native one (the process simply vanished).
        val marker = File(app.filesDir, SESSION_FILE)
        if (marker.exists() && !File(app.filesDir, FILE).exists() &&
            !File(app.filesDir, NATIVE_FILE).exists()
        ) {
            // A session the system ended while the app sat in the background is not a
            // crash; only a session that ended on screen needs a stack to explain it.
            val backgrounded = runCatching { marker.readText().contains(BACKGROUNDED) }.getOrDefault(false)
            record(
                app,
                if (backgrounded) "latar belakang" else "sesi sebelumnya",
                IllegalStateException(
                    if (backgrounded) {
                        "aplikasi dihentikan sistem saat berada di latar belakang (bukan crash)"
                    } else {
                        "aplikasi berhenti tanpa stack Java saat di depan layar: kemungkinan crash native"
                    },
                ),
            )
        }
        runCatching {
            marker.writeText(
                "ALTOMAGIC ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})\n" +
                    android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL +
                    " / Android " + android.os.Build.VERSION.RELEASE +
                    " / ABI " + android.os.Build.SUPPORTED_ABIS.joinToString() + "\n",
            )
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

    /** The activity went to the background: whatever ends this process now is the system. */
    fun sessionBackgrounded(context: Context) {
        runCatching {
            val marker = File(context.filesDir, SESSION_FILE)
            if (marker.exists()) marker.appendText("\n$BACKGROUNDED\n")
        }
    }

    /** Called when the activity finishes normally, so the marker is not a false alarm. */
    fun sessionEnded(context: Context) {
        runCatching { File(context.filesDir, SESSION_FILE).delete() }
    }

    /** Reads the stored trace once: the report is shown and then forgotten. */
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
        // Being stopped in the background is ordinary Android behaviour, not a fault: the
        // trail keeps the note, the user is not asked to send a report for it.
        if (text != null && text.contains(BACKGROUND_NOTE) && !native.exists() && !fatal.exists()) {
            Trail.line(BACKGROUND_NOTE)
            return null
        }
        return text
    }
}
