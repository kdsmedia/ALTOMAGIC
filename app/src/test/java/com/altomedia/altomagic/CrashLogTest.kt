package com.altomedia.altomagic

import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CrashLogTest {
    private val context: android.content.Context
        get() = ApplicationProvider.getApplicationContext()

    private fun file(name: String) = File(context.filesDir, name)

    @Test
    fun theStoredTraceIsShownOnceAndThenForgotten() {
        CrashLog.install(context)
        assertNull("no report when nothing crashed", CrashLog.take(context))

        file("last_crash.txt").writeText("java.lang.IllegalStateException: boom")
        val trace = CrashLog.take(context)
        assertTrue("the stored trace comes back", trace!!.contains("boom"))
        assertNull("and it is only shown once", CrashLog.take(context))
    }

    @Test
    fun aSoftFailureIsKeptUntilItIsRead() {
        CrashLog.record(context, "ModuleSheet", IllegalStateException("BadTokenException stand-in"))
        val report = CrashLog.take(context)
        assertTrue("the failing sheet is named", report!!.contains("ModuleSheet"))
        assertTrue("and the cause is kept", report.contains("BadTokenException stand-in"))
        assertNull("only once", CrashLog.take(context))
    }

    /**
     * The owner's report: a "sesi sebelumnya · kemungkinan crash native" dialog on every
     * launch. The session marker outlived the process because Android ended it (recents
     * swipe, force stop, memory pressure), which is not a crash, and every launch rewrote
     * the marker, so the report came back forever.
     */
    @Test
    fun aSessionThatVanishedIsNotACrash() {
        file("session.txt").writeText("ALTOMAGIC 1.6.21 (101)\nXiaomi Redmi / Android 14\n")
        CrashLog.install(context)
        CrashLog.install(context)
        assertNull("a marker without a stack is not a report", CrashLog.take(context))
        assertNull("and it never becomes one", CrashLog.take(context))
    }

    private fun repeatedFault() = IllegalStateException("same fault")

    @Test
    fun theSameReportIsNeverShownTwice() {
        CrashLog.record(context, "onDraw", repeatedFault())
        assertNotNull("the first copy is reported", CrashLog.take(context))
        CrashLog.record(context, "onDraw", repeatedFault())
        assertNull("a fault that repeats every launch stays off screen", CrashLog.take(context))
    }

    @Test
    fun aLegacySessionBlockIsSweptAwayByTheUpdate() {
        file("session.txt").writeText("ALTOMAGIC 1.6.21 (101)\n")
        file("soft_errors.txt").writeText(
            "--- sesi sebelumnya · 1.6.21 (101)\n" +
                "java.lang.IllegalStateException: aplikasi berhenti tanpa stack Java\n\n",
        )
        CrashLog.install(context)
        assertNull("the old false alarm never pops again", CrashLog.take(context))
    }

    @Test
    fun aLegacySoftFaultIsStillReported() {
        file("soft_errors.txt").writeText(
            "--- ModuleSheet · 1.6.21 (101)\njava.lang.IllegalStateException: BadTokenException\n\n",
        )
        CrashLog.install(context)
        assertNotNull("a real fault written by an older build is kept", CrashLog.take(context))
    }

    @Test
    fun theNativeTraceWinsOverTheJavaOne() {
        file("last_crash.txt").writeText("java.lang.RuntimeException: java side")
        file("native_crash.txt").writeText("SIGSEGV libaltomagic.so+0x1a58")
        val report = CrashLog.take(context)
        assertTrue("the signal trace is the one shown", report!!.contains("SIGSEGV"))
    }
}
