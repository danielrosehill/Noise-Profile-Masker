package app.noiseprofilemasker

import kotlin.math.*

/**
 * Welch power spectrum (8192-point Hann, 50 % overlap) of a mono recording, reduced to the 30 bands as mean
 * spectral density in dB (re full scale, per Hz). Density, not band energy, so a recording of white noise
 * reads flat, on the same axis as the mix.
 */
object Analyzer {
    class Result(val density: FloatArray, val rmsDbfs: Float)

    fun analyse(x: ShortArray, sr: Int): Result {
        val n = 8192; val hop = n / 2
        val win = DoubleArray(n) { 0.5 - 0.5 * cos(2 * PI * it / (n - 1)) }
        val wss = win.sumOf { it * it }
        val psd = DoubleArray(n / 2 + 1)
        val re = DoubleArray(n); val im = DoubleArray(n)
        var frames = 0; var start = 0
        while (start + n <= x.size) {
            for (i in 0 until n) { re[i] = x[start + i] / 32768.0 * win[i]; im[i] = 0.0 }
            Fft.transform(re, im, -1)
            for (k in 0..n / 2) psd[k] += re[k] * re[k] + im[k] * im[k]
            frames++; start += hop
        }
        var ss = 0.0
        for (s in x) ss += s.toDouble() * s
        val rms = (10 * log10(ss / max(1, x.size) / (32768.0 * 32768.0) + 1e-12)).toFloat()
        if (frames == 0) return Result(FloatArray(Bands.N) { -120f }, rms)
        val df = sr.toDouble() / n
        val norm = 2.0 / (frames * sr * wss)
        val density = FloatArray(Bands.N) { b ->
            val k0 = max(1, ceil(Bands.lo(b) / df).toInt())
            val k1 = min(n / 2, floor(Bands.hi(b) / df).toInt())
            var s = 0.0; var cnt = 0
            for (k in k0..k1) { s += psd[k]; cnt++ }
            if (cnt == 0) { s = psd[(Bands.CENTRES[b] / df).roundToInt().coerceIn(1, n / 2)]; cnt = 1 }
            (10 * log10(s / cnt * norm + 1e-20)).toFloat()
        }
        return Result(density, rms)
    }
}

/**
 * Suggests a masking mix from a noise profile. Heuristic, see docs/masking-algorithm.md:
 * 1. Spread each noise band into its neighbours. Masking spreads upward in frequency, so a masker below a noise
 *    band still helps (skirt 9 dB/octave) while one above it helps little (18 dB/octave).
 * 2. Lay a pink bed 24 dB under the peak so the result sounds like broadband noise rather than a hum.
 * 3. Normalise to 0 dB at the loudest band, round to whole dB.
 */
object Masking {
    fun suggest(noise: FloatArray): FloatArray {
        val n = Bands.N
        val env = FloatArray(n) { b ->
            var m = -300f
            for (j in 0 until n) {
                val d = b - j
                val skirt = if (d < 0) 3f * -d else 6f * d
                m = max(m, noise[j] - skirt)
            }
            m
        }
        val top = env.max()
        val pink = Colours.slope(-3.0)
        val out = Bands.normalise(FloatArray(n) { max(env[it], top - 24f + pink[it]) })
        return FloatArray(n) { out[it].roundToInt().toFloat() }
    }

    /** The bands carrying the most energy (density + bandwidth), for display. */
    fun loudest(noise: FloatArray, count: Int = 3): List<Int> =
        noise.indices.sortedByDescending { noise[it] + 10 * log10(Bands.hi(it) - Bands.lo(it)) }.take(count)
}
