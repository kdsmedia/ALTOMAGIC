package com.altomedia.altomagic.audio

/**
 * Minimal RIFF/WAVE reader for cabinet impulses.
 *
 * IR packs ship as plain WAV: 16, 24 or 32-bit integer, or 32/64-bit float, mono or
 * stereo. Android has no public WAV decoder, and `MediaExtractor` refuses these files on
 * some devices, so the header is parsed here - the format has not changed since 1991 and
 * every IR vendor writes it.
 */
object WavFile {

    /** Longest impulse accepted, in seconds. A cab IR is 20-500 ms; 30 s is a mistake. */
    const val MAX_SECONDS = 30

    data class Ir(val samples: FloatArray, val sampleRate: Int, val name: String)

    class BadWave(message: String) : IllegalArgumentException(message)

    /**
     * Decodes [bytes] into mono floats. A stereo impulse is averaged: a cab IR carries the
     * same signal in both channels, and the engine's cab block is mono by design.
     */
    fun decode(bytes: ByteArray, name: String = "IR"): Ir {
        if (bytes.size < 44) throw BadWave("berkas terlalu pendek")
        if (!tag(bytes, 0, "RIFF") || !tag(bytes, 8, "WAVE")) throw BadWave("bukan berkas WAV")

        var format = -1
        var channels = 0
        var rate = 0
        var bits = 0
        var dataAt = -1
        var dataLen = 0

        var pos = 12
        while (pos + 8 <= bytes.size) {
            val id = String(bytes, pos, 4, Charsets.US_ASCII)
            val size = le32(bytes, pos + 4)
            val body = pos + 8
            if (size < 0 || body + size > bytes.size) {
                // A truncated last chunk is common in exports that were cut short; the
                // data chunk is what matters, so only that one is required to be whole.
                if (id == "data") throw BadWave("data WAV terpotong")
                break
            }
            when (id) {
                "fmt " -> {
                    if (size < 16) throw BadWave("fmt WAV rusak")
                    format = le16(bytes, body)
                    channels = le16(bytes, body + 2)
                    rate = le32(bytes, body + 4)
                    bits = le16(bytes, body + 14)
                    if (format == 0xFFFE && size >= 40) {
                        // WAVE_FORMAT_EXTENSIBLE: the real tag is the first two bytes of
                        // the sub-format GUID, which sits after cbSize and the mask.
                        format = le16(bytes, body + 24)
                    }
                }
                "data" -> {
                    dataAt = body
                    dataLen = size
                }
            }
            pos = body + size + (size and 1)
        }

        if (format < 0) throw BadWave("fmt WAV tidak ada")
        if (dataAt < 0 || dataLen <= 0) throw BadWave("data WAV tidak ada")
        if (channels !in 1..8) throw BadWave("jumlah kanal $channels tidak didukung")
        if (rate < 8000 || rate > 192000) throw BadWave("laju sampel $rate Hz tidak didukung")

        val bytesPerSample = when {
            format == 1 && bits == 8 -> 1
            format == 1 && bits == 16 -> 2
            format == 1 && bits == 24 -> 3
            format == 1 && bits == 32 -> 4
            format == 3 && bits == 32 -> 4
            format == 3 && bits == 64 -> 8
            else -> throw BadWave("format $format / $bits bit tidak didukung")
        }
        val frameBytes = bytesPerSample * channels
        if (frameBytes <= 0) throw BadWave("bingkai WAV rusak")
        var frames = dataLen / frameBytes
        val cap = rate * MAX_SECONDS
        if (frames > cap) frames = cap
        // Four frames is the floor here; the engine refuses anything under eight taps, and
        // a real cabinet impulse is thousands. A shorter file is a wrong file.
        if (frames < 4) throw BadWave("impulse terlalu pendek")

        val out = FloatArray(frames)
        var at = dataAt
        for (i in 0 until frames) {
            var sum = 0f
            for (c in 0 until channels) {
                sum += sample(bytes, at, format, bits, bytesPerSample)
                at += bytesPerSample
            }
            val v = sum / channels
            if (!v.isFinite()) throw BadWave("sampel WAV tidak valid")
            // A float IR can be written above full scale; clamping keeps the convolution
            // inside the safety limiter instead of letting one bad file drive it.
            out[i] = v.coerceIn(-8f, 8f)
        }
        return Ir(out, rate, name)
    }

    private fun sample(b: ByteArray, at: Int, format: Int, bits: Int, size: Int): Float = when {
        format == 3 && bits == 32 -> Float.fromBits(le32(b, at))
        format == 3 && bits == 64 -> {
            val l = le32(b, at).toLong() and 0xFFFFFFFFL
            val h = le32(b, at + 4).toLong() and 0xFFFFFFFFL
            java.lang.Double.longBitsToDouble((h shl 32) or l).toFloat()
        }
        bits == 8 -> ((b[at].toInt() and 0xFF) - 128) / 128f
        bits == 16 -> le16(b, at).toShort() / 32768f
        bits == 24 -> {
            val raw = (b[at].toInt() and 0xFF) or
                ((b[at + 1].toInt() and 0xFF) shl 8) or
                ((b[at + 2].toInt() and 0xFF) shl 16)
            val signed = if (raw and 0x800000 != 0) raw - 0x1000000 else raw
            signed / 8388608f
        }
        bits == 32 -> le32(b, at) / 2147483648f
        else -> throw BadWave("format $format / $bits bit tidak didukung")
    }

    private fun tag(b: ByteArray, at: Int, want: String): Boolean {
        if (at + 4 > b.size) return false
        for (i in 0 until 4) if (b[at + i] != want[i].code.toByte()) return false
        return true
    }

    private fun le16(b: ByteArray, at: Int): Int =
        (b[at].toInt() and 0xFF) or ((b[at + 1].toInt() and 0xFF) shl 8)

    private fun le32(b: ByteArray, at: Int): Int =
        (b[at].toInt() and 0xFF) or
            ((b[at + 1].toInt() and 0xFF) shl 8) or
            ((b[at + 2].toInt() and 0xFF) shl 16) or
            ((b[at + 3].toInt() and 0xFF) shl 24)
}
