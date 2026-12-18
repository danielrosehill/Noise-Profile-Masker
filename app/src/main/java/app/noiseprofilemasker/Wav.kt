package app.noiseprofilemasker

import android.content.ContentValues
import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import java.io.BufferedOutputStream
import java.io.File
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

object Wav {
    fun write(os: OutputStream, pcm: ShortArray, sr: Int, ch: Int) {
        val out = BufferedOutputStream(os, 1 shl 16)
        val dataLen = pcm.size * 2
        val h = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        h.put("RIFF".toByteArray()); h.putInt(36 + dataLen); h.put("WAVE".toByteArray())
        h.put("fmt ".toByteArray()); h.putInt(16); h.putShort(1); h.putShort(ch.toShort())
        h.putInt(sr); h.putInt(sr * ch * 2); h.putShort((ch * 2).toShort()); h.putShort(16)
        h.put("data".toByteArray()); h.putInt(dataLen)
        out.write(h.array())
        val buf = ByteBuffer.allocate(16384).order(ByteOrder.LITTLE_ENDIAN)
        var i = 0
        while (i < pcm.size) {
            buf.clear()
            val end = min(pcm.size, i + 8192)
            while (i < end) buf.putShort(pcm[i++])
            out.write(buf.array(), 0, buf.position())
        }
        out.flush()
    }

    fun write(file: File, pcm: ShortArray, sr: Int, ch: Int) = file.outputStream().use { write(it, pcm, sr, ch) }

    /** Reads 16-bit PCM from a WAV this app wrote (walks the chunks to find "data"). */
    fun read(file: File): ShortArray {
        val bb = ByteBuffer.wrap(file.readBytes()).order(ByteOrder.LITTLE_ENDIAN)
        var p = 12
        while (p + 8 <= bb.limit()) {
            val id = String(ByteArray(4) { bb.get(p + it) })
            val len = bb.getInt(p + 4)
            if (id == "data") {
                val n = min(len, bb.limit() - p - 8) / 2
                return ShortArray(n) { bb.getShort(p + 8 + 2 * it) }
            }
            p += 8 + len + (len and 1)
        }
        return ShortArray(0)
    }

    /** Copy of [pcm] scaled to -20 dBFS RMS (peak-limited), so a quiet recording is audible on playback. */
    fun levelled(pcm: ShortArray): ShortArray {
        if (pcm.isEmpty()) return pcm
        var ss = 0.0; var pk = 1
        for (s in pcm) { ss += s.toDouble() * s; pk = max(pk, kotlin.math.abs(s.toInt())) }
        val rms = sqrt(ss / pcm.size).coerceAtLeast(1.0)
        val k = min(0.1 * 32768 / rms, 32000.0 / pk)
        return ShortArray(pcm.size) { (pcm[it] * k).toInt().coerceIn(-32768, 32767).toShort() }
    }
}

/** Saves into the shared Music/Noise Profile Masker folder via MediaStore (no storage permission needed). */
object Exporter {
    const val FOLDER = "Noise Profile Masker"

    fun save(ctx: Context, fileName: String, write: (OutputStream) -> Unit) {
        val r = ctx.contentResolver
        val v = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, "audio/wav")
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_MUSIC + "/" + FOLDER)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = r.insert(MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), v)
            ?: error("could not create $fileName")
        try {
            r.openOutputStream(uri)!!.use(write)
        } catch (e: Exception) {
            r.delete(uri, null, null); throw e
        }
        v.clear(); v.put(MediaStore.MediaColumns.IS_PENDING, 0)
        r.update(uri, v, null, null)
    }
}
