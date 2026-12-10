package app.dipash.pipstudio.draw

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import app.dipash.pipstudio.model.CaptionFont
import app.dipash.pipstudio.model.CaptionKind
import app.dipash.pipstudio.model.CaptionPosition
import app.dipash.pipstudio.model.Word
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min

/** Captions synced to the word timings (a port of Captions.tsx). Styles: sentence, word highlight, karaoke, pop. */
object CaptionPainter {
    private val text = Paint(Paint.ANTI_ALIAS_FLAG)
    private val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND; color = INK }
    private val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xC70C0E1E.toInt() }
    private val rect = RectF()

    private class Item(val word: Word, val label: String, val width: Float)

    fun draw(c: Canvas, d: EpisodeData, t: Double) {
        val style = d.captions
        if (style.kind == CaptionKind.off || d.words.isEmpty()) return
        val line = d.lines.firstOrNull { t >= it.start - 0.05 && t <= it.end + 0.15 } ?: return
        val width = d.width.toFloat(); val height = d.height.toFloat()
        val k = min(width, height) / 1080f
        var fontSize = style.size * k
        val base = parseColor(style.color, PAPER)
        val speakerColor = if (style.speakerColors) d.characters[line.speaker]?.captionColor else null
        val hi = parseColor(speakerColor ?: style.highlight, 0xFFFFD166.toInt())
        text.typeface = Fonts.caption(style.font)
        text.isFakeBoldText = false

        var words = line.words
        var upper = false
        var activeIdx = -1
        if (style.kind == CaptionKind.pop) {
            val i = line.words.indexOfFirst { t < it.end + 0.05 }
            val cur = if (i < 0) line.words.size - 1 else i
            val g0 = cur / 3 * 3
            words = line.words.subList(g0, min(line.words.size, g0 + 3))
            activeIdx = cur - g0
            fontSize *= 1.45f
            upper = true
        }
        text.textSize = fontSize
        val space = text.measureText(" ") + 0.1f * fontSize
        val items = words.map { w -> val l = if (upper) w.text.uppercase() else w.text; Item(w, l, text.measureText(l)) }

        // wrap into rows inside 88 % of the width
        val boxed = style.box && style.kind != CaptionKind.pop
        val padX = if (boxed) 0.5f * fontSize else 0f
        val padY = if (boxed) 0.22f * fontSize else 0f
        val maxRow = width * 0.88f - 2 * padX
        val rows = mutableListOf<MutableList<Item>>(mutableListOf())
        var rowW = 0f
        for (it in items) {
            val add = if (rows.last().isEmpty()) it.width else space + it.width
            if (rows.last().isNotEmpty() && rowW + add > maxRow) { rows += mutableListOf(it); rowW = it.width } else { rows.last() += it; rowW += add }
        }
        val lineH = fontSize * 1.25f
        val rowWidths = rows.map { r -> r.sumOf { it.width.toDouble() }.toFloat() + space * (r.size - 1).coerceAtLeast(0) }
        val boxW = (rowWidths.maxOrNull() ?: 0f) + 2 * padX
        val boxH = lineH * rows.size + 2 * padY
        val top = when (style.position) {
            CaptionPosition.top -> height * 0.07f
            CaptionPosition.middle -> height * (if (d.portrait) 0.5f else 0.42f)
            CaptionPosition.bottom -> height - height * (if (d.portrait) 0.2f else 0.07f) - boxH
        }
        if (boxed) {
            rect.set(width / 2 - boxW / 2, top, width / 2 + boxW / 2, top + boxH)
            c.drawRoundRect(rect, 18 * k, 18 * k, boxPaint)
        }
        val fm = text.fontMetrics
        val ascentFix = (lineH - (fm.descent - fm.ascent)) / 2 - fm.ascent
        val strokeW = fontSize * if (style.kind == CaptionKind.pop) 0.16f else 0.12f
        rows.forEachIndexed { ri, row ->
            var x = width / 2 - rowWidths[ri] / 2
            val y = top + padY + ri * lineH + ascentFix
            for (it in row) {
                val w = it.word
                val idx = words.indexOf(w)
                val active = if (style.kind == CaptionKind.pop) idx == activeIdx else t >= w.start - 0.03 && t < w.end + 0.03
                val done = t >= w.end
                var color = base
                var scale = 1f
                var gradient: Shader? = null
                when (style.kind) {
                    CaptionKind.word -> if (active) { color = hi; scale = 1.08f }
                    CaptionKind.karaoke -> if (done) color = hi else if (active) {
                        val p = ((t - w.start) / max(0.05, w.end - w.start)).toFloat().coerceIn(0f, 1f)
                        gradient = LinearGradient(x, 0f, x + it.width, 0f, intArrayOf(hi, hi, base, base),
                            floatArrayOf(0f, p, p, 1f), Shader.TileMode.CLAMP)
                    }
                    CaptionKind.pop -> if (active) { color = hi; scale = 1 + 0.18f * exp(-max(0.0, t - w.start) * 14).toFloat() }
                    else -> {}
                }
                val save = c.save()
                if (scale != 1f) c.scale(scale, scale, x + it.width / 2, y - fontSize * 0.35f)
                if (!boxed) {
                    outline.typeface = text.typeface; outline.textSize = fontSize; outline.strokeWidth = strokeW
                    c.drawText(it.label, x, y, outline)
                }
                text.color = color
                text.shader = gradient
                c.drawText(it.label, x, y, text)
                text.shader = null
                c.restoreToCount(save)
                x += it.width + space
            }
        }
    }

    /** Hand font names for the UI. */
    fun label(f: CaptionFont) = when (f) {
        CaptionFont.Sora -> "Sora"; CaptionFont.Inter -> "Inter"; CaptionFont.Poppins -> "Poppins"
        CaptionFont.PatrickHand -> "Hand-drawn"; CaptionFont.Kalam -> "Handwriting"
    }
}
