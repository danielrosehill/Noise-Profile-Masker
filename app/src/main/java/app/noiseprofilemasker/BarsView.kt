package app.noiseprofilemasker

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.view.MotionEvent
import android.view.View
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The mix editor: one vertical bar per 1/3-octave band (amber), drawn from the floor up. The y axis is labelled
 * relative to the loudest band ("0"), with [Bands.HEAD] dB of headroom above it so any band can be raised past the
 * current loudest; on release the owner re-fits the curve (Bands.fit), so the new loudest band becomes 0. Only the
 * shape is heard: playback level is set by the volume slider. The profiled noise, if any, is a red line, shifted so
 * its loudest band also sits at 0. Touch or drag across bars to set them.
 */
class BarsView(ctx: Context) : View(ctx) {
    var gains = FloatArray(Bands.N)
    var noise: FloatArray? = null
    var onCommit: (() -> Unit)? = null

    private val d = resources.displayMetrics.density
    private val padL = 30 * d; private val padR = 6 * d; private val padT = 22 * d; private val padB = 20 * d
    private val grid = Paint().apply { color = 0x26FFFFFF; strokeWidth = d }
    private val zero = Paint().apply {
        color = 0x88FFFFFF.toInt(); strokeWidth = d; style = Paint.Style.STROKE
        pathEffect = DashPathEffect(floatArrayOf(6 * d, 4 * d), 0f)
    }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x99FFFFFF.toInt(); textSize = 10 * d }
    private val readout = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFE0A040.toInt(); textSize = 13 * d }
    private val bar = Paint().apply { color = 0xCCE0A040.toInt() }
    private val barHot = Paint().apply { color = 0xFFFFC870.toInt() }
    private val noisePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFE05050.toInt(); style = Paint.Style.STROKE; strokeWidth = 2 * d
    }
    private val labelled = intArrayOf(0, 4, 7, 10, 14, 17, 20, 24, 27)
    private var lastBand = -1
    private var lastDb = 0f
    private var hot = -1

    private fun plotW() = width - padL - padR
    private fun plotH() = height - padT - padB
    private fun x(i: Int) = padL + (i + 0.5f) * plotW() / Bands.N
    private fun y(db: Float) = padT + db / Bands.MIN_DB * plotH()

    override fun onDraw(c: Canvas) {
        text.textAlign = Paint.Align.RIGHT
        var db = 0
        while (db >= Bands.MIN_DB) {
            val yy = y(db.toFloat())
            val rel = db + Bands.HEAD.toInt()
            if (rel == 0) c.drawLine(padL, yy, width - padR, yy, zero) else c.drawLine(padL, yy, width - padR, yy, grid)
            c.drawText(if (rel > 0) "+$rel" else "$rel", padL - 4 * d, yy + 3.5f * d, text)
            db -= 12
        }
        text.textAlign = Paint.Align.CENTER
        for (i in labelled) c.drawText(Bands.label(i), x(i), height - 5 * d, text)
        val bw = plotW() / Bands.N * 0.72f
        for (i in gains.indices) {
            c.drawRect(x(i) - bw / 2, y(gains[i]), x(i) + bw / 2, y(Bands.MIN_DB), if (i == hot) barHot else bar)
        }
        noise?.let { n ->
            val m = n.max()
            val p = Path()
            for (i in n.indices) {
                val yy = y(max(Bands.MIN_DB, n[i] - m - Bands.HEAD))
                if (i == 0) p.moveTo(x(i), yy) else p.lineTo(x(i), yy)
            }
            c.drawPath(p, noisePaint)
        }
        if (hot >= 0) {
            readout.textAlign = Paint.Align.LEFT
            val rel = (gains[hot] + Bands.HEAD).roundToInt()
            c.drawText(String.format(Locale.US, "%s Hz   %+d dB", Bands.label(hot), rel), padL, 15 * d, readout)
        }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { parent?.requestDisallowInterceptTouchEvent(true); lastBand = -1; touch(e.x, e.y) }
            MotionEvent.ACTION_MOVE -> touch(e.x, e.y)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { lastBand = -1; hot = -1; onCommit?.invoke(); invalidate() }
        }
        return true
    }

    private fun touch(px: Float, py: Float) {
        val b = ((px - padL) / plotW() * Bands.N).toInt().coerceIn(0, Bands.N - 1)
        val db = ((py - padT) / plotH() * Bands.MIN_DB).coerceIn(Bands.MIN_DB, 0f).roundToInt().toFloat()
        if (lastBand < 0 || lastBand == b) gains[b] = db
        else for (i in min(lastBand, b)..max(lastBand, b)) {
            val t = (i - lastBand).toFloat() / (b - lastBand)
            gains[i] = (lastDb + t * (db - lastDb)).roundToInt().toFloat()
        }
        lastBand = b; lastDb = db; hot = b
        invalidate()
    }
}
