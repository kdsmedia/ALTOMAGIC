package com.altomedia.altomagic

import androidx.test.core.app.ApplicationProvider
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
    @Test
    fun theStoredTraceIsShownOnceAndThenForgotten() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        CrashLog.install(context)
        assertNull("no report when nothing crashed", CrashLog.take(context))

        File(context.filesDir, "last_crash.txt").writeText("java.lang.IllegalStateException: boom")
        val trace = CrashLog.take(context)
        assertTrue("the stored trace comes back", trace!!.contains("boom"))
        assertNull("and it is only shown once", CrashLog.take(context))
    }

    @Test
    fun aSoftFailureIsKeptUntilItIsRead() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        CrashLog.record(context, "ModuleSheet", IllegalStateException("BadTokenException stand-in"))
        val report = CrashLog.take(context)
        assertTrue("the failing sheet is named", report!!.contains("ModuleSheet"))
        assertTrue("and the cause is kept", report.contains("BadTokenException stand-in"))
        assertNull("only once", CrashLog.take(context))
    }
}
