package app.noiseprofilemasker

import kotlin.math.log2
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sqrt
import kotlin.math.log10

/**
 * The mix is 30 gains, one per 1/3-octave band from 20 Hz to 16 kHz, in dB of spectral density
 * (power per Hz) relative to the loudest band. A flat mix is white noise; -3 dB/octave is pink.
 */
object Bands {
    val CENTRES = doubleArrayOf(
        20.0, 25.0, 31.5, 40.0, 50.0, 63.0, 80.0, 100.0, 125.0, 160.0, 200.0, 250.0, 315.0, 400.0, 500.0,
        630.0, 800.0, 1000.0, 1250.0, 1600.0, 2000.0, 2500.0, 3150.0, 4000.0, 5000.0, 6300.0, 8000.0,
        10000.0, 12500.0, 16000.0,
    )
    val N = CENTRES.size
    const val MIN_DB = -60f

    fun lo(i: Int) = CENTRES[i] * 2.0.pow(-1.0 / 6)
    fun hi(i: Int) = CENTRES[i] * 2.0.pow(1.0 / 6)

    fun label(i: Int): String {
        val f = CENTRES[i]
        return when {
            f >= 1000 -> (f / 1000).let { if (it % 1.0 == 0.0) "${it.toInt()}k" else "${it}k" }
            f % 1.0 == 0.0 -> f.toInt().toString()
            else -> f.toString()
        }
    }

    /** Shift so the loudest band is 0 dB and clamp the rest at MIN_DB. */
    fun normalise(g: FloatArray): FloatArray {
        val m = g.max()
        return FloatArray(g.size) { max(MIN_DB, g[it] - m) }
    }
}

class Preset(val id: String, val name: String, val blurb: String, val gains: FloatArray)

object Colours {
    fun slope(dbPerOctave: Double) =
        Bands.normalise(FloatArray(Bands.N) { (dbPerOctave * log2(Bands.CENTRES[it] / 1000.0)).toFloat() })

    /** IEC 61672 A-weighting in dB. */
    private fun aWeight(f: Double): Double {
        val f2 = f * f
        val ra = 12194.0.pow(2) * f2 * f2 /
            ((f2 + 20.6.pow(2)) * sqrt((f2 + 107.7.pow(2)) * (f2 + 737.9.pow(2))) * (f2 + 12194.0.pow(2)))
        return 20 * log10(ra) + 2.0
    }

    val ALL = listOf(
        Preset("white", "White", "Flat: equal power per Hz. Sounds hissy, because most of the hertz are up high " +
            "(16-20 kHz is as wide as 0-4 kHz).", slope(0.0)),
        Preset("pink", "Pink", "-3 dB per octave: equal power in every octave. Sounds balanced, like steady rain. " +
            "The usual all-round masker.", slope(-3.0)),
        Preset("brown", "Brown", "-6 dB per octave (Brownian, also called red). Deep rumble, like a waterfall heard " +
            "from inside. The usual choice against traffic, bass and other low noise.", slope(-6.0)),
        Preset("grey", "Grey", "Shaped roughly against the ear's sensitivity (inverse A-weighting, softened) so " +
            "all frequencies sound about equally loud. An approximation; there is no single standard.",
            Bands.normalise(FloatArray(Bands.N) { (-0.6 * aWeight(Bands.CENTRES[it])).toFloat() })),
        Preset("blue", "Blue", "+3 dB per octave. Bright and hissy.", slope(3.0)),
        Preset("violet", "Violet", "+6 dB per octave. Very bright; mostly used for tinnitus experiments.", slope(6.0)),
    )

    fun byId(id: String) = ALL.firstOrNull { it.id == id }
}
