package com.altomedia.altomagic

import com.altomedia.altomagic.audio.WavFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * The WAV reader is the only thing between an IR pack and the engine, and a silently
 * wrong decode is worse than a rejected file: the cab would just sound wrong.
 */
class WavFileTest {

    private fun riff(format: Int, channels: Int, rate: Int, bits: Int, data: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        header.put("RIFF".toByteArray())
        header.putInt(36 + data.size)
        header.put("WAVE".toByteArray())
        header.put("fmt ".toByteArray())
        header.putInt(16)
        header.putShort(format.toShort())
        header.putShort(channels.toShort())
        header.putInt(rate)
        header.putInt(rate * channels * bits / 8)
        header.putShort((channels * bits / 8).toShort())
        header.putShort(bits.toShort())
        header.put("data".toByteArray())
        header.putInt(data.size)
        out.write(header.array())
        out.write(data)
        return out.toByteArray()
    }

    private fun pcm16(vararg values: Int): ByteArray {
        val b = ByteBuffer.allocate(values.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        values.forEach { b.putShort(it.toShort()) }
        return b.array()
    }

    @Test
    fun aSixteenBitMonoImpulseDecodesToTheRightSamples() {
        val bytes = riff(1, 1, 48000, 16, pcm16(0, 16384, -16384, 32767, -32768))
        val ir = WavFile.decode(bytes, "test.wav")
        assertEquals(48000, ir.sampleRate)
        assertEquals(5, ir.samples.size)
        assertEquals(0f, ir.samples[0], 1e-6f)
        assertEquals(0.5f, ir.samples[1], 1e-4f)
        assertEquals(-0.5f, ir.samples[2], 1e-4f)
        assertEquals(1f, ir.samples[3], 1e-4f)
        assertEquals(-1f, ir.samples[4], 1e-4f)
        assertEquals("test.wav", ir.name)
    }

    @Test
    fun aStereoImpulseIsMixedToMonoWithoutLosingLevel() {
        // Left 0.5 / right -0.5 averages to silence; the reader must not keep one side.
        val bytes = riff(1, 2, 44100, 16, pcm16(16384, -16384, 16384, 16384, 0, 0, 8192, 8192))
        val ir = WavFile.decode(bytes)
        assertEquals(44100, ir.sampleRate)
        assertEquals(4, ir.samples.size)
        assertEquals(0f, ir.samples[0], 1e-4f)
        assertEquals(0.5f, ir.samples[1], 1e-4f)
        assertEquals(0.25f, ir.samples[3], 1e-4f)
    }

    @Test
    fun twentyFourBitSamplesSignExtend() {
        val data = byteArrayOf(
            0x00, 0x00, 0x00,          // 0
            0x00, 0x00, 0x40,          // +0.5
            0x00, 0x00, 0xC0.toByte(), // -0.5
            0xFF.toByte(), 0xFF.toByte(), 0x7F, // full scale
        )
        val ir = WavFile.decode(riff(1, 1, 48000, 24, data))
        assertEquals(0f, ir.samples[0], 1e-6f)
        assertEquals(0.5f, ir.samples[1], 1e-4f)
        assertEquals(-0.5f, ir.samples[2], 1e-4f)
        assertTrue(ir.samples[3] > 0.99f)
    }

    @Test
    fun floatSamplesAreReadBitForBit() {
        val b = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN)
        b.putFloat(0.25f); b.putFloat(-0.75f); b.putFloat(1.5f); b.putFloat(0f)
        val ir = WavFile.decode(riff(3, 1, 96000, 32, b.array()))
        assertEquals(96000, ir.sampleRate)
        assertEquals(0.25f, ir.samples[0], 1e-6f)
        assertEquals(-0.75f, ir.samples[1], 1e-6f)
        // A float IR can be written above full scale; it is clamped, not wrapped.
        assertEquals(1.5f, ir.samples[2], 1e-6f)
    }

    @Test
    fun eightBitSamplesAreUnsigned() {
        val data = byteArrayOf(0x80.toByte(), 0x00, 0xFF.toByte(), 0xC0.toByte())
        val ir = WavFile.decode(riff(1, 1, 22050, 8, data))
        assertEquals(0f, ir.samples[0], 1e-6f)
        assertEquals(-1f, ir.samples[1], 1e-4f)
        assertTrue(ir.samples[2] > 0.99f)
        // 8-bit WAV is unsigned: 0x80 is silence, 0xC0 is +0.5, not -0.5.
        assertEquals(0.5f, ir.samples[3], 1e-4f)
    }

    @Test
    fun aTruncatedDataChunkIsRejectedInsteadOfReadPastTheEnd() {
        val bytes = riff(1, 1, 48000, 16, pcm16(1, 2, 3, 4))
        val cut = bytes.copyOf(bytes.size - 4)
        val failed = runCatching { WavFile.decode(cut) }.isFailure
        assertTrue("a truncated WAV must be refused", failed)
    }

    @Test
    fun anHtmlErrorPageIsNotAWaveFile() {
        val html = "<!doctype html><html><body>404</body></html>".toByteArray()
        assertTrue(runCatching { WavFile.decode(html) }.isFailure)
        val notWave = "RIFF".toByteArray() + ByteArray(40)
        assertTrue(runCatching { WavFile.decode(notWave) }.isFailure)
    }

    @Test
    fun anImpulseThatIsTooShortIsRejected() {
        val bytes = riff(1, 1, 48000, 16, pcm16(100, 200))
        assertTrue(runCatching { WavFile.decode(bytes) }.isFailure)
    }

    @Test
    fun anAbsurdSampleRateIsRejected() {
        val bytes = riff(1, 1, 20, 16, pcm16(0, 0, 0, 0, 0, 0, 0, 0))
        assertTrue(runCatching { WavFile.decode(bytes) }.isFailure)
    }
}
