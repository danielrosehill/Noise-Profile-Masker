package app.noiseprofilemasker

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.max
import kotlin.math.min

/**
 * Mixes the masking loop (stereo) and, optionally, the recorded noise sample (mono, looped) into one AudioTrack.
 * Playing both lets you hear whether the mix covers the noise. A new masking loop crossfades in over 100 ms.
 */
object Engine {
    @Volatile var maskerOn = true
    @Volatile var noiseOn = false
    @Volatile var maskerVol = 0.5f
    @Volatile var noiseVol = 0.5f
    @Volatile var noise: ShortArray? = null
    @Volatile var masker: ShortArray? = null
        private set
    @Volatile private var pending: ShortArray? = null
    @Volatile var playing = false
        private set
    private var track: AudioTrack? = null
    private var thread: Thread? = null

    fun setMasker(b: ShortArray) {
        if (playing && masker != null) pending = b else { masker = b; pending = null }
    }

    private fun approach(g: Float, t: Float) = if (g < t) min(t, g + 0.05f) else max(t, g - 0.05f)

    @Synchronized fun start() {
        if (playing) return
        pending?.let { masker = it; pending = null }
        val sr = Synth.SR
        val minBuf = AudioTrack.getMinBufferSize(sr, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT)
        val t = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
            )
            .setAudioFormat(
                AudioFormat.Builder().setSampleRate(sr)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build()
            )
            .setBufferSizeInBytes(max(minBuf, sr * 2))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        t.play()
        track = t
        playing = true
        thread = Thread {
            val frames = 2048
            val out = ShortArray(frames * 2)
            val fadeLen = sr / 10
            var mPos = 0; var nPos = 0
            var gm = 0f; var gn = 0f
            var old: ShortArray? = null; var fade = 0
            while (playing) {
                val p = pending
                if (p != null && old == null) { old = masker; masker = p; pending = null; fade = fadeLen }
                val m = masker; val o = old; val nz = noise
                val tm = if (maskerOn) maskerVol * maskerVol else 0f
                val tn = if (noiseOn) noiseVol * noiseVol else 0f
                val gm0 = gm; val gn0 = gn
                gm = approach(gm, tm); gn = approach(gn, tn)
                for (i in 0 until frames) {
                    val f = i.toFloat() / frames
                    val a = gm0 + (gm - gm0) * f
                    val b = gn0 + (gn - gn0) * f
                    var l = 0f; var r = 0f
                    if (m != null && m.size >= 2) {
                        if (mPos + 1 >= m.size) mPos = 0
                        var ml = m[mPos].toFloat(); var mr = m[mPos + 1].toFloat()
                        if (o != null && fade > 0) {
                            val x = fade.toFloat() / fadeLen
                            val op = if (mPos + 1 < o.size) mPos else 0
                            ml = ml * (1 - x) + o[op] * x; mr = mr * (1 - x) + o[op + 1] * x
                            fade--
                        }
                        l += ml * a; r += mr * a
                        mPos += 2
                    }
                    if (nz != null && nz.isNotEmpty()) {
                        if (nPos >= nz.size) nPos = 0
                        val s = nz[nPos] * b
                        l += s; r += s
                        nPos++
                    }
                    out[2 * i] = l.coerceIn(-32768f, 32767f).toInt().toShort()
                    out[2 * i + 1] = r.coerceIn(-32768f, 32767f).toInt().toShort()
                }
                if (fade <= 0) old = null
                if (t.write(out, 0, out.size) < 0) break
            }
        }.also { it.start() }
    }

    @Synchronized fun stop() {
        if (!playing) return
        playing = false
        thread?.join(1000)
        thread = null
        track?.let { runCatching { it.stop() }; it.release() }
        track = null
    }
}
