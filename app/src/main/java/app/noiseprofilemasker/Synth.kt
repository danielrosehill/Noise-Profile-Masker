package app.noiseprofilemasker

import kotlin.math.*
import kotlin.random.Random

/**
 * Frequency-domain noise: each FFT bin gets the mix gain (dB, interpolated over log-frequency between band
 * centres) and a random phase; one inverse FFT gives a loop that is periodic by construction, so it repeats
 * with no seam. Left and right are independent noises packed into one complex IFFT. Interleaved 16-bit stereo,
 * normalised to -20 dBFS RMS so every mix plays at a similar loudness.
 */
object Synth {
    const val SR = 48000
    const val N = 1 shl 20 // ~21.8 s loop

    private fun gainDb(f: Double, g: FloatArray): Double {
        val c = Bands.CENTRES
        val lf = log2(f)
        return when {
            f <= c[0] -> g[0] - 24 * (log2(c[0]) - lf)
            f >= c.last() -> g.last() - 24 * (lf - log2(c.last()))
            else -> {
                var i = 0
                while (c[i + 1] < f) i++
                val t = (lf - log2(c[i])) / (log2(c[i + 1]) - log2(c[i]))
                g[i] + t * (g[i + 1] - g[i])
            }
        }
    }

    fun make(g: FloatArray): ShortArray {
        val re = DoubleArray(N); val im = DoubleArray(N)
        val rnd = Random(System.nanoTime())
        for (k in 1 until N / 2) {
            val f = k.toDouble() * SR / N
            if (f < 10 || f > 20000) continue
            val db = gainDb(f, g)
            if (db < -100) continue
            val m = 10.0.pow(db / 20)
            val pa = 2 * PI * rnd.nextDouble(); val pb = 2 * PI * rnd.nextDouble()
            val ar = m * cos(pa); val ai = m * sin(pa); val br = m * cos(pb); val bi = m * sin(pb)
            re[k] = ar - bi; im[k] = ai + br
            re[N - k] = ar + bi; im[N - k] = -ai + br
        }
        Fft.transform(re, im, 1)
        var ss = 0.0; var pk = 0.0
        for (i in 0 until N) {
            ss += re[i] * re[i] + im[i] * im[i]
            pk = max(pk, max(abs(re[i]), abs(im[i])))
        }
        val rms = sqrt(ss / (2.0 * N)).takeIf { it > 0 } ?: 1.0
        val scale = min(0.1 / rms, 0.95 / max(pk, 1e-12)) * 32767
        val out = ShortArray(2 * N)
        for (i in 0 until N) {
            out[2 * i] = (re[i] * scale).roundToInt().toShort()
            out[2 * i + 1] = (im[i] * scale).roundToInt().toShort()
        }
        return out
    }
}
