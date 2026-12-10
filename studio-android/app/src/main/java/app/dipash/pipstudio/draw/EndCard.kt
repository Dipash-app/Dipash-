package app.dipash.pipstudio.draw

import android.graphics.Paint
import app.dipash.pipstudio.model.Brand
import app.dipash.pipstudio.model.Character
import app.dipash.pipstudio.model.Expression
import app.dipash.pipstudio.model.Viseme
import kotlin.math.min

/** The channel end card, laid out like the Sci-Loops banner: Pip, the name, the tagline, the tangle. */
object EndCard {
    private val text = Paint(Paint.ANTI_ALIAS_FLAG)
    private const val ORANGE = 0xFFE8532B.toInt()

    /** [t] is seconds since the card started; it fades in over half a second. */
    fun draw(ink: Ink, width: Float, height: Float, brand: Brand, host: Character?, t: Double) {
        val c = ink.canvas
        c.drawColor(PAPER)
        val k = min(width / 1920f, height / 1080f) * if (height > width) 1.6f else 1f
        val fade = (t / 0.5).coerceIn(0.0, 1.0).toFloat()
        val portrait = height > width
        val cx = width / 2; val cy = height / 2

        // name: the part up to and including the hyphen in orange, the rest in ink ("Sci-" + "Loops")
        val cut = brand.name.indexOf('-').let { if (it >= 0) it + 1 else 0 }
        val first = brand.name.substring(0, cut); val rest = brand.name.substring(cut)
        text.typeface = Fonts.poppinsBold
        text.textSize = 150 * k
        text.letterSpacing = -0.01f
        val w1 = text.measureText(first); val w2 = text.measureText(rest)
        val nameY = if (portrait) cy + 40 * k else cy + 30 * k
        var x = cx - (w1 + w2) / 2
        text.alpha = 255
        text.color = ORANGE; text.alpha = (255 * fade).toInt(); c.drawText(first, x, nameY, text)
        x += w1
        text.color = INK; text.alpha = (255 * fade).toInt(); c.drawText(rest, x, nameY, text)

        text.typeface = Fonts.poppinsSemi
        text.textSize = 52 * k
        text.color = 0xFF4A4542.toInt(); text.alpha = (255 * fade).toInt()
        val tw = text.measureText(brand.tagline)
        c.drawText(brand.tagline, cx - tw / 2, nameY + 90 * k, text)

        val side = (w1 + w2) / 2 + 60 * k
        val bob = (kotlin.math.sin(t * 2.2) * 6 * k).toFloat()
        // Pip, worried, at the left (above the name in portrait)
        if (host != null) ink.group {
            val h = 520 * k
            val s = h / Puppet.BOX_H
            val px = if (portrait) cx - 230 * k else cx - side - 170 * k
            val py = if (portrait) cy - 260 * k else cy + 250 * k
            c.translate(px, py + bob)
            c.scale(s, s)
            c.translate(-Puppet.BOX_W / 2, -Puppet.BOX_H)
            Puppet.draw(ink, host.look, REST.copy(lArmRaise = 6f, rArmRaise = 6f), Expression.worried, Viseme.X, blink(t + 1, 2.0))
        }
        // the tangle at the right
        ink.group {
            val size = 300 * k
            val tx = if (portrait) cx + 230 * k else cx + side + 170 * k
            val ty = if (portrait) cy - 420 * k else cy - 10 * k
            c.translate(tx - size / 2, ty - size / 2)
            c.scale(size / 200f, size / 200f)
            Props.tangle(ink, ORANGE, t, 0.6f)
        }
    }
}
