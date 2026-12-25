package com.altomedia.altomagic

import android.content.Context
import android.os.Debug
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * A rolling record of what the app was doing, plus the memory it held, because a process
 * that is killed by the system leaves nothing behind: no Java stack, no native signal, just
 * an empty launch. The last lines survive in a file and are shown with the next report.
 */
object Trail {
    private const val FILE = "trail.txt"
    private const val MAX_CHARS = 12_000
    private const val SESSION_MARK = "=== sesi baru"
    private const val MEMORY_EVERY_MS = 15_000L
    private const val STALL_MS = 6_000L

    private val clock = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
    private var app: Context? = null
    private var lastMemoryAt = 0L
    private var lastTick = 0L
    private var stallRecorded = false
    private var watchdog: Thread? = null

    fun start(context: Context) {
        app = context.applicationContext
        lastTick = SystemClock.uptimeMillis()
        // The previous session stays in the file: it is the only record of what the app was
        // doing when the system ended it, and the report prints it.
        line("$SESSION_MARK v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
        sample()
        startWatchdog()
    }

    /** Everything the file held before this session began. */
    fun previous(context: Context): String? {
        val text = read(context) ?: return null
        val cut = text.lastIndexOf(SESSION_MARK)
        if (cut <= 0) return null
        return text.substring(0, cut).trim().ifEmpty { null }
    }

    /** Called once the report has been shown, so the file cannot grow for ever. */
    fun dropPrevious(context: Context) {
        runCatching {
            val file = File(context.filesDir, FILE)
            if (!file.exists()) return
            val text = file.readText()
            val cut = text.lastIndexOf(SESSION_MARK)
            if (cut > 0) file.writeText(text.substring(cut).takeLast(MAX_CHARS))
        }
    }

    fun line(tag: String) {
        val context = app ?: return
        runCatching {
            val file = File(context.filesDir, FILE)
            val text = (if (file.exists()) file.readText() else "") +
                clock.format(Date()) + "  " + tag + "\n"
            file.writeText(text.takeLast(MAX_CHARS))
        }
    }

    /** Memory and engine state, so a kill under pressure is visible in the trail. */
    fun sample() {
        val now = SystemClock.uptimeMillis()
        if (now - lastMemoryAt < MEMORY_EVERY_MS) return
        lastMemoryAt = now
        runCatching {
            val native = Debug.getNativeHeapAllocatedSize() / (1024 * 1024)
            val java = Runtime.getRuntime().let { (it.totalMemory() - it.freeMemory()) / (1024 * 1024) }
            line("memori native=${native}MB java=${java}MB thread=${Thread.activeCount()} audio=${AudioState.describe()}")
        }
    }

    fun read(context: Context): String? {
        val file = File(context.filesDir, FILE)
        return if (file.exists()) runCatching { file.readText() }.getOrNull() else null
    }

    fun clear(context: Context) {
        runCatching { File(context.filesDir, FILE).delete() }
    }

    /**
     * A foreground process that the system kills for "not responding" never reports it.
     * Watching how long the main thread takes to answer a ping does: if the app stalls and
     * then disappears, the trail says so.
     */
    private fun startWatchdog() {
        if (watchdog != null) return
        val handler = Handler(Looper.getMainLooper())
        val ping = Runnable {
            lastTick = SystemClock.uptimeMillis()
            stallRecorded = false
        }
        watchdog = Thread {
            while (true) {
                handler.post(ping)
                Thread.sleep(1000)
                val silentMs = SystemClock.uptimeMillis() - lastTick
                if (silentMs > STALL_MS && !stallRecorded) {
                    stallRecorded = true
                    line("main thread tidak merespons ${silentMs / 1000} detik")
                }
            }
        }.apply {
            isDaemon = true
            name = "altomagic-watchdog"
            start()
        }
    }
}

/** What the audio engine looked like at sampling time, without pulling the whole facade. */
private object AudioState {
    fun describe(): String = runCatching {
        val engine = com.altomedia.altomagic.audio.AudioEngine
        "run=${engine.running} in=${engine.hasInput} sr=${engine.sampleRate} xruns=${engine.xruns}"
    }.getOrDefault("n/a")
}
