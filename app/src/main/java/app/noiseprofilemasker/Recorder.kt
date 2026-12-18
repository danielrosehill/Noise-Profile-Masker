package app.noiseprofilemasker

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min

object Recorder {
    class Result(val pcm: ShortArray, val source: String)

    /**
     * Records [seconds] of mono 48 kHz audio. Uses the UNPROCESSED source when the phone supports it (no AGC,
     * noise suppression or high-pass), otherwise VOICE_RECOGNITION, which has the least processing of the rest.
     * Drops the first 0.5 s while the input settles. Returns null if cancelled.
     */
    @SuppressLint("MissingPermission")
    fun record(ctx: Context, seconds: Int, onProgress: (Float, Float) -> Unit, cancelled: () -> Boolean): Result? {
        val am = ctx.getSystemService(AudioManager::class.java)
        val unprocessed = am.getProperty(AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED) == "true"
        val src = if (unprocessed) MediaRecorder.AudioSource.UNPROCESSED else MediaRecorder.AudioSource.VOICE_RECOGNITION
        val name = if (unprocessed) "unprocessed" else "voice recognition"
        val sr = Synth.SR
        val minBuf = AudioRecord.getMinBufferSize(sr, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val rec = AudioRecord(src, sr, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, max(minBuf, sr))
        if (rec.state != AudioRecord.STATE_INITIALIZED) { rec.release(); error("microphone unavailable") }
        val total = sr * seconds
        val out = ShortArray(total)
        val chunk = ShortArray(2400)
        var n = 0; var skipped = 0
        rec.startRecording()
        try {
            while (n < total) {
                if (cancelled()) return null
                val r = rec.read(chunk, 0, chunk.size)
                if (r <= 0) error("microphone read failed ($r)")
                if (skipped < sr / 2) { skipped += r; continue }
                val m = min(r, total - n)
                System.arraycopy(chunk, 0, out, n, m)
                n += m
                var ss = 0.0
                for (i in 0 until r) ss += chunk[i].toDouble() * chunk[i]
                onProgress(n.toFloat() / total, (10 * log10(ss / r / (32768.0 * 32768.0) + 1e-12)).toFloat())
            }
        } finally {
            runCatching { rec.stop() }
            rec.release()
        }
        return Result(out, name)
    }
}
