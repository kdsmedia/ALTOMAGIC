package com.altomedia.altomagic.audio

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Keeps one user cabinet impulse on disk and hands it to the engine.
 *
 * The decoded floats are cached as raw little-endian float32 next to the app's files, so a
 * launch does not have to re-read the WAV the user picked (the SAF grant is not persisted
 * anyway). One IR at a time is deliberate: the cab block is a single slot on the panel, and
 * a library of IRs belongs in a pack, not in a hidden folder.
 */
object IrStore {
    private const val PREFS = "altomagic"
    private const val KEY_NAME = "cab_ir_name"
    private const val KEY_RATE = "cab_ir_rate"
    private const val KEY_ON = "cab_ir_on"
    private const val FILE_NAME = "cab_ir.f32"
    /** The engine accepts at most 32768 taps; anything longer is trimmed, not rejected. */
    private const val MAX_TAPS = 32768

    class Failure(message: String) : IOException(message)

    fun fileName(context: Context): String? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_NAME, null)

    fun enabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ON, true)

    fun cached(context: Context): WavFile.Ir? {
        val file = File(context.filesDir, FILE_NAME)
        if (!file.isFile || file.length() < 32) return null
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val rate = prefs.getInt(KEY_RATE, 48000)
        return try {
            val bytes = file.readBytes()
            val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            val count = bytes.size / 4
            val taps = FloatArray(count)
            for (i in 0 until count) taps[i] = buffer.getFloat(i * 4)
            WavFile.Ir(taps, rate, prefs.getString(KEY_NAME, null) ?: "IR")
        } catch (e: Exception) {
            null
        }
    }

    /** Decodes [uri], stores it, and turns the cab's IR on. Throws [Failure] when unusable. */
    fun install(context: Context, uri: Uri, displayName: String?): WavFile.Ir {
        val bytes = try {
            context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        } catch (e: Exception) {
            null
        } ?: throw Failure("berkas tidak bisa dibaca")
        if (bytes.isEmpty()) throw Failure("berkas kosong")
        val label = displayName?.substringAfterLast('/')?.take(60)
            ?: uri.lastPathSegment?.take(60)
            ?: "IR"
        val ir = try {
            WavFile.decode(bytes, label)
        } catch (e: WavFile.BadWave) {
            throw Failure(e.message ?: "WAV tidak valid")
        }
        val taps = if (ir.samples.size > MAX_TAPS) ir.samples.copyOf(MAX_TAPS) else ir.samples
        val buffer = ByteBuffer.allocate(taps.size * 4).order(ByteOrder.LITTLE_ENDIAN)
        for (v in taps) buffer.putFloat(v)
        val file = File(context.filesDir, FILE_NAME)
        file.writeBytes(buffer.array())
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_NAME, label)
            .putInt(KEY_RATE, ir.sampleRate)
            .putBoolean(KEY_ON, true)
            .apply()
        return WavFile.Ir(taps, ir.sampleRate, label)
    }

    fun clear(context: Context) {
        File(context.filesDir, FILE_NAME).delete()
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .remove(KEY_NAME)
            .remove(KEY_RATE)
            .putBoolean(KEY_ON, false)
            .apply()
    }

    fun setEnabled(context: Context, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_ON, on)
            .apply()
    }

    /**
     * Pushes the stored impulse into a running engine. Called on every engine start: the
     * native chain is rebuilt with the streams, so the impulse has to be handed over again.
     */
    fun apply(engine: AudioEngine, context: Context): Boolean {
        val ir = cached(context) ?: return false
        val ok = engine.setCabIr(ir.samples, ir.sampleRate.toFloat())
        engine.setCabIrEnabled(ok && enabled(context))
        return ok
    }
}
