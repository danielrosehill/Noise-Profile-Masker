package app.noiseprofilemasker

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.MotionEvent
import android.view.View
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The mix editor: one draggable point per 1/3-octave band (amber), over the profiled noise (red bars, shifted so
 * its loudest band sits at 0 dB). Drag across bands to draw a curve.
 */
class SpectrumView(ctx: Context) : View(ctx) {
    var gains = FloatArray(Bands.N)
    var noise: FloatArray? = null
    var onEdit: (() -> Unit)? = null
    var onCommit: (() -> Unit)? = null

    private val d = resources.displayMetrics.density
    private val padL = 34 * d; private val padR = 8 * d; private val padT = 10 * d; private val padB = 22 * d
    private val grid = Paint().apply { color = 0x33FFFFFF; strokeWidth = d }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x99FFFFFF.toInt(); textSize = 10 * d }
    private val noisePaint = Paint().apply { color = 0x66E05050 }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFE0A040.toInt(); style = Paint.Style.STROKE; strokeWidth = 2.5f * d
    }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFE0A040.toInt() }
    private val labelled = intArrayOf(0, 4, 7, 10, 14, 17, 20, 24, 27)
    private var lastBand = -1
    private var lastDb = 0f

    private fun plotW() = width - padL - padR
    private fun plotH() = height - padT - padB
    private fun x(i: Int) = padL + (i + 0.5f) * plotW() / Bands.N
    private fun y(db: Float) = padT + db / Bands.MIN_DB * plotH()

    override fun onDraw(c: Canvas) {
        text.textAlign = Paint.Align.RIGHT
        var db = 0
        while (db >= Bands.MIN_DB) {
            val yy = y(db.toFloat())
            c.drawLine(padL, yy, width - padR, yy, grid)
            c.drawText("$db", padL - 4 * d, yy + 3.5f * d, text)
            db -= 12
        }
        text.textAlign = Paint.Align.CENTER
        for (i in labelled) c.drawText(Bands.label(i), x(i), height - 6 * d, text)
        noise?.let { n ->
            val bw = plotW() / Bands.N * 0.8f
            for (i in n.indices) c.drawRect(x(i) - bw / 2, y(max(n[i], Bands.MIN_DB)), x(i) + bw / 2, y(Bands.MIN_DB), noisePaint)
        }
        val p = Path()
        for (i in gains.indices) if (i == 0) p.moveTo(x(i), y(gains[i])) else p.lineTo(x(i), y(gains[i]))
        c.drawPath(p, line)
        for (i in gains.indices) c.drawCircle(x(i), y(gains[i]), 3.5f * d, dot)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { parent?.requestDisallowInterceptTouchEvent(true); lastBand = -1; touch(e.x, e.y) }
            MotionEvent.ACTION_MOVE -> touch(e.x, e.y)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { lastBand = -1; onCommit?.invoke() }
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
        lastBand = b; lastDb = db
        invalidate()
        onEdit?.invoke()
    }
}
