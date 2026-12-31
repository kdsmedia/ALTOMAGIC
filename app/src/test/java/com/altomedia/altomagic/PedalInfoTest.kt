package com.altomedia.altomagic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PedalInfoTest {
    @Test
    fun theDocumentIsComplete() {
        val text = File("src/main/assets/pedal_info.txt").readText()
        val blocks = text.substringBefore("@MASTER").split("# ").filter { it.isNotBlank() }
        assertEquals(20, blocks.size)
        blocks.forEach { assertEquals(it.lines().first(), 11, it.trim().lines().size - 1) }
        assertTrue(text.contains("MASTER SPECIFICATION") && text.trim().endsWith("END OF SPEC"))
    }
}
