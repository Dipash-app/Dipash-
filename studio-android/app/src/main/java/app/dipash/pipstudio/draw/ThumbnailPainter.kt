package app.dipash.pipstudio.draw

import android.graphics.Canvas
import android.graphics.Paint
import app.dipash.pipstudio.model.Background
import app.dipash.pipstudio.model.Character
import app.dipash.pipstudio.model.Expression
import app.dipash.pipstudio.model.Prop
import app.dipash.pipstudio.model.Viseme

/** sketch: the Sci-Loops format (marker title on the left, Pip and the tangle on the right); sketchMirror flips it;
 *  left/right/center: the bold sticker style. */
enum class ThumbLayout { sketch, sketchMirror, left, right, center, photoLeft, photoCentre, photoRight }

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

    fun draw(c: Canvas, text: String, character: Character, expression: Expression, background: Background, prop: Prop,
             layout: ThumbLayout, subtitle: String = "") {
        if (layout == ThumbLayout.sketch || layout == ThumbLayout.sketchMirror) {
            sketch(c, text, subtitle, character, expression, background, prop, layout == ThumbLayout.sketchMirror)
            return
        }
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
        val charX = when (layout) { ThumbLayout.left -> width * 0.25f; ThumbLayout.right -> width * 0.75f; else -> width * 0.5f }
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
            ThumbLayout.left -> { left = width * 0.47f; right = width * 0.96f; top = height * 0.12f; centred = false }
            ThumbLayout.right -> { left = width * 0.04f; right = width * 0.53f; top = height * 0.12f; centred = false }
            else -> { left = width * 0.05f; right = width * 0.95f; top = height * 0.05f; centred = true }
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

    private val swoosh = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }

    /** The Sci-Loops thumbnail: pencil room, a hand-lettered title with the key word in an orange shadow and an orange
     *  swoosh under it, a handwritten question, and the character with the tangle over their head. */
    private fun sketch(c: Canvas, title: String, subtitle: String, character: Character, expression: Expression,
                       background: Background, prop: Prop, mirror: Boolean) {
        val width = W.toFloat(); val height = H.toFloat()
        val ink = Ink(c)
        val orange = 0xFFE8532B.toInt()
        c.drawColor(PAPER)
        ink.group {
            val (s, vx, vy) = Backgrounds.cover(width, height)
            if (mirror) c.scale(-1f, 1f, width / 2, 0f)
            c.scale(s, s); c.translate(-vx, -vy)
            Backgrounds.drawArt(c, background)
        }
        val charX = if (mirror) width * 0.28f else width * 0.72f
        ink.group {
            val h = height * 1.55f
            val k = h / Puppet.BOX_H
            c.translate(charX, height * 1.5f)
            c.scale(if (mirror) -k else k, k)
            c.translate(-Puppet.BOX_W / 2, -Puppet.BOX_H)
            Puppet.draw(ink, character.look, POSES[expression] ?: REST, expression, Viseme.X, 1f)
        }
        val motif = if (prop == Prop.none) Prop.tangle else prop
        ink.group {
            val size = height * 0.36f
            c.translate(charX + if (mirror) -height * 0.38f else height * 0.38f, height * 0.16f)
            c.scale(size / 200f, size / 200f)
            c.translate(-100f, -100f)
            Props.draw(ink, motif, orange, 0.4, Fonts.patrickHand)
        }

        val words = title.trim().uppercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return
        val left = if (mirror) width * 0.5f else width * 0.05f
        val maxW = width * 0.38f
        val key = words.last()
        val lead = words.dropLast(1)
        this.text.typeface = Fonts.marker
        this.text.letterSpacing = 0f
        // size the lead lines and the big key word to fit the column
        var fs = height * 0.15f
        var rows: List<String>
        while (true) {
            this.text.textSize = fs
            val r = mutableListOf<String>()
            var cur = ""
            for (w in lead) {
                val next = if (cur.isEmpty()) w else "$cur $w"
                if (cur.isNotEmpty() && this.text.measureText(next) > maxW) { r += cur; cur = w } else cur = next
            }
            if (cur.isNotEmpty()) r += cur
            rows = r
            this.text.textSize = fs * 1.45f
            val keyW = this.text.measureText(key)
            this.text.textSize = fs
            val leadW = rows.maxOfOrNull { this.text.measureText(it) } ?: 0f
            val total = rows.size * fs * 1.05f + fs * 1.5f + (if (subtitle.isNotBlank()) fs * 0.8f else 0f)
            if ((keyW <= maxW && leadW <= maxW && total < height * 0.82f) || fs < 30) break
            fs *= 0.92f
        }
        var y = height * 0.12f + fs * 0.85f
        this.text.textSize = fs
        this.text.color = INK
        for (r in rows) { c.drawText(r, left, y, this.text); y += fs * 1.05f }
        val big = fs * 1.45f
        this.text.textSize = big
        y += big * 0.12f
        val keyW = this.text.measureText(key)
        this.text.color = orange
        c.drawText(key, left + big * 0.06f, y + big * 0.05f, this.text)
        this.text.color = INK
        c.drawText(key, left, y, this.text)
        swoosh.color = orange
        swoosh.strokeWidth = fs * 0.12f
        val sy = y + big * 0.2f
        val sp = android.graphics.Path().apply { moveTo(left + big * 0.1f, sy + fs * 0.06f); quadTo(left + keyW * 0.5f, sy - fs * 0.08f, left + keyW * 0.95f, sy - fs * 0.02f) }
        c.drawPath(sp, swoosh)
        if (subtitle.isNotBlank()) {
            this.text.typeface = Fonts.kalam
            this.text.textSize = fs * 0.62f
            this.text.color = INK
            c.drawText(subtitle, left + big * 0.15f, sy + fs * 0.85f, this.text)
        }
    }

    /** Faceless thumbnails: one of the video's shots behind bold lettering (last word in yellow), darkened where the text sits. */
    fun drawPhoto(c: Canvas, title: String, subtitle: String, photo: android.graphics.Bitmap?, layout: ThumbLayout) {
        val width = W.toFloat(); val height = H.toFloat()
        c.drawColor(0xFF101010.toInt())
        if (photo != null) {
            val k = maxOf(width / photo.width, height / photo.height) * 1.05f
            val bw = photo.width * k; val bh = photo.height * k
            val x = when (layout) { ThumbLayout.photoLeft -> width - bw; ThumbLayout.photoRight -> 0f; else -> (width - bw) / 2 }
            c.drawBitmap(photo, null, android.graphics.RectF(x, (height - bh) / 2, x + bw, (height + bh) / 2), Paint(Paint.FILTER_BITMAP_FLAG))
        }
        val shade = Paint()
        shade.shader = when (layout) {
            ThumbLayout.photoLeft -> android.graphics.LinearGradient(0f, 0f, width * 0.75f, 0f, 0xE6000000.toInt(), 0x00000000, android.graphics.Shader.TileMode.CLAMP)
            ThumbLayout.photoRight -> android.graphics.LinearGradient(width, 0f, width * 0.25f, 0f, 0xE6000000.toInt(), 0x00000000, android.graphics.Shader.TileMode.CLAMP)
            else -> android.graphics.LinearGradient(0f, height, 0f, height * 0.2f, 0xEE000000.toInt(), 0x00000000, android.graphics.Shader.TileMode.CLAMP)
        }
        c.drawRect(0f, 0f, width, height, shade)
        val words = title.trim().uppercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return
        val left = when (layout) { ThumbLayout.photoRight -> width * 0.5f; else -> width * 0.05f }
        val maxW = if (layout == ThumbLayout.photoCentre) width * 0.9f else width * 0.46f
        this.text.typeface = Fonts.soraExtraBold; this.text.letterSpacing = -0.02f
        var fs = height * 0.16f
        var rows: List<String>
        while (true) {
            this.text.textSize = fs
            val r = mutableListOf<String>(); var cur = ""
            for (w in words) { val n = if (cur.isEmpty()) w else "$cur $w"; if (cur.isNotEmpty() && this.text.measureText(n) > maxW) { r += cur; cur = w } else cur = n }
            if (cur.isNotEmpty()) r += cur
            rows = r
            if ((rows.all { this.text.measureText(it) <= maxW } && rows.size * fs * 1.05f < height * 0.7f) || fs < 30) break
            fs *= 0.92f
        }
        val lh = fs * 1.05f
        val blockH = rows.size * lh + if (subtitle.isNotBlank()) fs * 0.7f else 0f
        var y = if (layout == ThumbLayout.photoCentre) height * 0.92f - blockH + fs * 0.85f else (height - blockH) / 2 + fs * 0.85f
        stroke.typeface = Fonts.soraExtraBold; stroke.textSize = fs; stroke.strokeWidth = fs * 0.1f; stroke.color = 0xFF000000.toInt()
        var wi = 0
        for (r in rows) {
            val rowW = this.text.measureText(r)
            var x = if (layout == ThumbLayout.photoCentre) (width - rowW) / 2 else left
            for (w in r.split(' ')) {
                val last = wi == words.size - 1 && words.size > 1
                c.drawText(w, x, y, stroke)
                this.text.color = if (last) 0xFFFFD166.toInt() else 0xFFFFFFFF.toInt()
                c.drawText(w, x, y, this.text)
                x += this.text.measureText("$w "); wi++
            }
            y += lh
        }
        if (subtitle.isNotBlank()) {
            this.text.typeface = Fonts.kalam; this.text.textSize = fs * 0.5f; this.text.color = 0xFFFFFFFF.toInt()
            val sw = this.text.measureText(subtitle)
            c.drawText(subtitle, if (layout == ThumbLayout.photoCentre) (width - sw) / 2 else left, y - lh + fs * 0.75f, this.text)
        }
    }
}
