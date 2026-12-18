package app.noiseprofilemasker

import kotlin.math.log2
import kotlin.math.max
import kotlin.math.pow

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

    /** Headroom above the loudest band in the editor, so any band can be pushed up. */
    const val HEAD = 12f

    /** Editor frame: loudest band at -HEAD (shown as "0"), the rest clamped at MIN_DB. Only the shape is heard. */
    fun fit(g: FloatArray): FloatArray {
        val m = g.max()
        return FloatArray(g.size) { max(MIN_DB, Math.round(g[it] - m - HEAD).toFloat()) }
    }

    /** Shift so the loudest band is 0 dB and clamp the rest at MIN_DB. */
    fun normalise(g: FloatArray): FloatArray {
        val m = g.max()
        return FloatArray(g.size) { max(MIN_DB, g[it] - m) }
    }
}

/** A ready-made starting curve. Picking one replaces the mix; presets never stack. */
class Preset(val id: String, val name: String, val blurb: String, val gains: FloatArray)

object Colours {
    fun slope(dbPerOctave: Double) =
        Bands.normalise(FloatArray(Bands.N) { (dbPerOctave * log2(Bands.CENTRES[it] / 1000.0)).toFloat() })
}

/**
 * Built-in starting curves. The first three were measured by the author (window shut, 28-29 Nov 2026, AT2020 +
 * Behringer UM2, uncalibrated: frequencies reliable, absolute levels not) and ported from the older app
 * (private repo Noise-Masking-Profiles, Profiles.kt). That app stored 15 bands 20-500 Hz plus one "> 500 Hz"
 * value at 630 Hz falling 6 dB/octave above; [measured] expands that to the 30 bands here. Same units
 * (dB of spectral density), so values carry over unchanged.
 */
object Presets {
    private fun measured(v: IntArray) = Bands.normalise(FloatArray(Bands.N) {
        val f = Bands.CENTRES[it]
        if (it < 15) v[it].toFloat() else (v[15] - 6 * log2(f / 630.0)).toFloat()
    })

    val ALL = listOf(
        Preset("construction", "Construction",
            "Measured construction noise (rock breaking) through a shut window: it leaks at 31-63 Hz, strongest at " +
                "50 Hz. Deep rumble focused there, falling away above 100 Hz.",
            measured(intArrayOf(-12, -6, 0, 0, 0, -2, -8, -12, -16, -18, -18, -24, -28, -32, -36, -42))),
        Preset("bar", "Bar bass",
            "Measured late-night bar music through a shut window: kick drum at 100 Hz, peaks 80-125 Hz, " +
                "leaking at 50-160 Hz. Masking focused there.",
            measured(intArrayOf(-30, -26, -20, -16, -8, -3, 0, 0, 0, -4, -12, -18, -24, -28, -32, -40))),
        Preset("both", "Construction + bar",
            "Covers both measured leak bands, 31-160 Hz, for when either noise may be on.",
            measured(intArrayOf(-12, -6, 0, 0, 0, 0, 0, 0, -1, -4, -10, -16, -22, -27, -32, -40))),
        Preset("brown", "Brown",
            "Falls 6 dB per octave. Deep rumble; the usual choice against traffic, bass and other low noise.",
            Colours.slope(-6.0)),
        Preset("pink", "Pink",
            "Falls 3 dB per octave: equal power in every octave. Balanced, like steady rain.", Colours.slope(-3.0)),
        Preset("white", "White",
            "Flat per Hz. Hissy, because most of the hertz are up high.", Colours.slope(0.0)),
    )

    fun byId(id: String) = ALL.firstOrNull { it.id == id }
}
