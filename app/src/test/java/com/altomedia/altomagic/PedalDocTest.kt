package com.altomedia.altomagic

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.altomedia.altomagic.model.PedalDoc
import com.altomedia.altomagic.ui.PedalDocSheet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/**
 * The owner's information page must print the document, all of it: twenty pedals, every
 * potentiometer with its sentence, the master specification and the end marker.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1920dp-h1080dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PedalDocTest {

    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()

    @Test
    fun theDocumentCarriesEveryPedalAndPot() {
        assertEquals("the document names twenty pedals", 20, PedalDoc.pedals.size)
        assertEquals(
            "the pedal numbers run 1..20 in order",
            (1..20).toList(),
            PedalDoc.pedals.map { it.number },
        )
        assertEquals(
            "the printed names are the document's names",
            listOf(
                "COMP", "WAH", "SHELL", "BORVE", "DRST", "DIST", "FUZZ", "PREAMP", "CAB", "EQ",
                "PITCH", "HARM", "CHORUS", "FLANGER", "PHASER", "ZENM", "TREM", "TAPE", "REV", "DELAY",
            ),
            PedalDoc.pedals.map { it.name },
        )
        PedalDoc.pedals.forEach { pedal ->
            assertEquals(
                "${pedal.name} prints the eleven pots of the document",
                PedalDoc.POTS_PER_PEDAL,
                pedal.pots.size,
            )
            pedal.pots.forEach { pot ->
                assertTrue("${pedal.name} ${pot.name} needs a sentence", pot.note.length > 12)
                assertTrue("${pedal.name} ${pot.name} must be uppercase", pot.name == pot.name.uppercase())
            }
        }
        assertEquals("the whole document is 220 pots", 220, PedalDoc.namedPots)
        assertEquals(220, PedalDoc.TOTAL_POTS)
        assertEquals(20, PedalDoc.TOTAL_PEDALS)
    }

    @Test
    fun theMasterSpecificationAndTheEndMarkerAreThere() {
        assertTrue("MASTER SPECIFICATION needs its ten rules", PedalDoc.ketentuan.size == 10)
        assertTrue(
            "the first rule is the eleven pots",
            PedalDoc.ketentuan.first() == "Setiap pedal wajib memiliki 11 potensio.",
        )
        assertTrue(
            "the last rule is the real-signal rule",
            PedalDoc.ketentuan.last() == "Semua kontrol harus bekerja pada sinyal audio sebenarnya.",
        )
        assertEquals("MASTER ACTIVE PEDAL MIXER", PedalDoc.TITLE)
        assertEquals("COMPLETE PEDAL DOCUMENTATION", PedalDoc.SUBTITLE)
    }

    @Test
    fun thePageDrawsAndWritesASnapshot() {
        val view = PedalDocSheet(context).build { }
        view.measure(
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, 1920, 1080)
        val bitmap = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        FileOutputStream(File("/tmp/pedal-doc.png")).use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        // The page is ink on a dark plate: a blank canvas would be a black rectangle.
        var lit = 0
        for (x in 0 until 1920 step 4) {
            for (y in 0 until 1080 step 4) {
                val c = bitmap.getPixel(x, y)
                val lum = (android.graphics.Color.red(c) + android.graphics.Color.green(c) +
                    android.graphics.Color.blue(c)) / 3
                if (lum > 90) lit++
            }
        }
        assertTrue("the page must print its text ($lit lit samples)", lit > 3000)
    }
}
