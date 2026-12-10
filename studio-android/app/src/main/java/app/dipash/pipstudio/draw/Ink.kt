package app.dipash.pipstudio.draw

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.core.graphics.PathParser

/** Warm ink on cream paper with one red-orange accent: the Sci-Loops look of every drawing in the studio. */
const val INK = 0xFF231A17.toInt()
const val PAPER = 0xFFFAF7F0.toInt()
const val DARK = 0xFF2A201C.toInt()
const val GREY = 0xFF8A8580.toInt()
const val LINE_W = 4.2f

fun parseColor(hex: String, fallback: Int = INK): Int = runCatching { Color.parseColor(hex) }.getOrDefault(fallback)

/** Small SVG-like drawing helpers over a Canvas. Path strings are parsed once and cached. */
class Ink(var canvas: Canvas) {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; color = INK
    }
    private val rect = RectF()

    /** Global opacity multiplier (for background line art). */
    var alpha = 255

    private fun fillPaint(c: Int) = fill.apply { color = c; if (alpha < 255) setAlpha(Color.alpha(c) * alpha / 255) }
    private fun strokePaint(w: Float, c: Int) = stroke.apply { strokeWidth = w; color = c; if (alpha < 255) setAlpha(Color.alpha(c) * alpha / 255) }

    fun path(d: String, fillColor: Int? = PAPER, w: Float = LINE_W, strokeColor: Int? = INK) = path(cached(d), fillColor, w, strokeColor)

    fun path(p: Path, fillColor: Int? = PAPER, w: Float = LINE_W, strokeColor: Int? = INK) {
        if (fillColor != null) canvas.drawPath(p, fillPaint(fillColor))
        if (strokeColor != null && w > 0) canvas.drawPath(p, strokePaint(w, strokeColor))
    }

    fun line(x1: Float, y1: Float, x2: Float, y2: Float, w: Float = LINE_W, color: Int = INK) =
        canvas.drawLine(x1, y1, x2, y2, strokePaint(w, color))

    fun circle(cx: Float, cy: Float, r: Float, fillColor: Int? = PAPER, w: Float = LINE_W, strokeColor: Int? = INK) {
        if (fillColor != null) canvas.drawCircle(cx, cy, r, fillPaint(fillColor))
        if (strokeColor != null && w > 0) canvas.drawCircle(cx, cy, r, strokePaint(w, strokeColor))
    }

    fun ellipse(cx: Float, cy: Float, rx: Float, ry: Float, fillColor: Int? = PAPER, w: Float = LINE_W, strokeColor: Int? = INK) {
        rect.set(cx - rx, cy - ry, cx + rx, cy + ry)
        if (fillColor != null) canvas.drawOval(rect, fillPaint(fillColor))
        if (strokeColor != null && w > 0) canvas.drawOval(rect, strokePaint(w, strokeColor))
    }

    fun rect(x: Float, y: Float, w: Float, h: Float, r: Float = 0f, fillColor: Int? = PAPER, sw: Float = LINE_W, strokeColor: Int? = INK) {
        rect.set(x, y, x + w, y + h)
        if (fillColor != null) canvas.drawRoundRect(rect, r, r, fillPaint(fillColor))
        if (strokeColor != null && sw > 0) canvas.drawRoundRect(rect, r, r, strokePaint(sw, strokeColor))
    }

    inline fun group(block: () -> Unit) {
        val c = canvas.save()
        try { block() } finally { canvas.restoreToCount(c) }
    }

    fun translate(x: Float, y: Float) = canvas.translate(x, y)
    fun rotate(deg: Float, px: Float = 0f, py: Float = 0f) = canvas.rotate(deg, px, py)
    fun scale(sx: Float, sy: Float = sx) = canvas.scale(sx, sy)

    companion object {
        private val cache = object : LinkedHashMap<String, Path>(256, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Path>?) = size > 2000
        }
        fun cached(d: String): Path = synchronized(cache) { cache.getOrPut(d) { PathParser.createPathFromPathData(d) } }
    }
}
