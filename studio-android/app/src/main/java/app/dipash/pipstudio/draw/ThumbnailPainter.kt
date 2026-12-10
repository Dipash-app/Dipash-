package app.dipash.pipstudio.draw

import android.graphics.Canvas
import android.graphics.Paint
import app.dipash.pipstudio.model.Background
import app.dipash.pipstudio.model.Character
import app.dipash.pipstudio.model.Expression
import app.dipash.pipstudio.model.Prop
import app.dipash.pipstudio.model.Viseme

enum class ThumbLayout { left, right, center }

/** YouTube thumbnail (a port of Thumbnail.tsx): the character big, bold readable text, one accent colour. */
object ThumbnailPainter {
    const val W = 1280
    const val H = 720

    private val POSES: Map<Expression, Pose> = mapOf(
        Expression.surprised to REST.copy(lArmRaise = 118f, lArmBend = 34f, rArmRaise = 118f, rArmBend = 34f),
        Expression.happy to REST.copy(rArmRaise = 112f, rArmBend = 58f),
        Expression.laughing to REST.copy(lArmRaise = -6f, lArmBend = -82f, rArmRaise = -6f, rArmBend = -82f),
        Expression.thinking to REST.copy(rArmRaise = -12f, rArmBend = 200f, lArmRaise = -14f, lArmBend = -78f, rHand = Hand.fist, lookY = -0.8f, lookX = -0.5f, headTilt = 7f),
        Expression.curious to REST.copy(rArmRaise = 100f, rArmBend = -6f, rHand = Hand.point, lookX = 0.8f),
        Expression.worried to REST.copy(lArmRaise = 60f, lArmBend = 75f, rArmRaise = 60f, rArmBend = 75f, headTilt = 8f),
    )

    private val text = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND; color = INK }

    fun draw(c: Canvas, text: String, character: Character, expression: Expression, background: Background, prop: Prop, layout: ThumbLayout) {
        val width = W.toFloat(); val height = H.toFloat()
        val ink = Ink(c)
        val accent = parseColor(character.look.accent, 0xFFE8532B.toInt())
        c.drawColor(PAPER)
        // background zoomed 1.3× from the bottom centre, a little faded
        ink.group {
            c.scale(1.3f, 1.3f, width / 2, height)
            val (s, vx, vy) = Backgrounds.cover(width, height)
            c.scale(s, s); c.translate(-vx, -vy)
            Backgrounds.drawArt(c, background)
        }
        c.drawColor(0x26FFFFFF)
        val charX = when (layout) { ThumbLayout.left -> width * 0.25f; ThumbLayout.right -> width * 0.75f; ThumbLayout.center -> width * 0.5f }
        ink.circle(charX, height * 0.55f, height * 0.42f, accent, 6f)

        val h = height * 1.35f
        val k = h / Puppet.BOX_H
        ink.group {
            c.translate(charX - Puppet.BOX_W * k / 2, height * if (layout == ThumbLayout.center) 0.28f else 0.08f)
            c.scale(k, k)
            Puppet.draw(ink, character.look, POSES[expression] ?: REST, expression, Viseme.X, 1f)
        }
        if (prop != Prop.none) ink.group {
            val size = height * 0.26f
            c.translate(charX + if (layout == ThumbLayout.left) -height * 0.42f else height * 0.22f, height * 0.04f)
            c.scale(size / 200f, size / 200f)
            Props.draw(ink, prop, accent, 0.3, Fonts.patrickHand)
        }

        // the title: bold, uppercase, thick outline, last word yellow
        val words = text.trim().uppercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return
        val big = if (words.size <= 3) 1.25f else if (words.size <= 5) 1f else 0.8f
        var fs = height * 0.15f * big
        val left: Float; val right: Float; val top: Float; val centred: Boolean
        when (layout) {
            ThumbLayout.center -> { left = width * 0.05f; right = width * 0.95f; top = height * 0.05f; centred = true }
            ThumbLayout.left -> { left = width * 0.47f; right = width * 0.96f; top = height * 0.12f; centred = false }
            ThumbLayout.right -> { left = width * 0.04f; right = width * 0.53f; top = height * 0.12f; centred = false }
        }
        this.text.typeface = Fonts.soraExtraBold
        this.text.letterSpacing = -0.02f
        stroke.typeface = Fonts.soraExtraBold
        stroke.letterSpacing = -0.02f
        // shrink until every word fits on a row and the block fits in the frame
        var rows: List<List<String>>
        while (true) {
            this.text.textSize = fs
            val space = this.text.measureText(" ")
            val maxW = right - left
            val r = mutableListOf(mutableListOf<String>())
            var w = 0f
            var fits = true
            for (wd in words) {
                val ww = this.text.measureText(wd)
                if (ww > maxW) fits = false
                if (r.last().isNotEmpty() && w + space + ww > maxW) { r += mutableListOf(wd); w = ww }
                else { w += if (r.last().isEmpty()) ww else space + ww; r.last() += wd }
            }
            rows = r
            if ((fits && top + rows.size * fs * 1.02f < height * 0.95f) || fs < 30) break
            fs *= 0.9f
        }
        val space = this.text.measureText(" ")
        stroke.textSize = fs
        stroke.strokeWidth = fs * 0.12f
        val lineH = fs * 1.02f
        var wi = 0
        rows.forEachIndexed { ri, row ->
            val rowW = row.sumOf { this.text.measureText(it).toDouble() }.toFloat() + space * (row.size - 1)
            var x = if (centred) (left + right) / 2 - rowW / 2 else left
            val y = top + ri * lineH + fs * 0.85f
            for (wd in row) {
                val last = wi == words.size - 1 && words.size > 1
                c.drawText(wd, x, y + fs * 0.06f, stroke) // drop shadow
                c.drawText(wd, x, y, stroke)
                this.text.color = if (last) 0xFFFFD166.toInt() else PAPER
                c.drawText(wd, x, y, this.text)
                x += this.text.measureText(wd) + space
                wi++
            }
        }
    }
}
