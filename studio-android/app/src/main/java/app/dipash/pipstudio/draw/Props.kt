package app.dipash.pipstudio.draw

import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import app.dipash.pipstudio.model.Prop
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Props pop in to support the narration (a port of Props.tsx). Drawn in a 200 × 200 box. */
object Props {
    /** Props that belong above a character's head (thoughts and reactions). */
    val HEAD_PROPS = setOf(Prop.tangle, Prop.thought, Prop.speech, Prop.lightbulb, Prop.question, Prop.exclaim, Prop.spiral, Prop.zzz, Prop.heart)

    /** The Sci-Loops tangle: a ball of scribbled loops around a red-orange core, slowly churning. */
    private val tangleLoops: List<FloatArray> by lazy {
        val r = java.util.Random(7)
        List(46) { floatArrayOf(100 + (r.nextFloat() - 0.5f) * 26, 100 + (r.nextFloat() - 0.5f) * 26,
            34 + r.nextFloat() * 40, 22 + r.nextFloat() * 34, r.nextFloat() * 180, if (r.nextBoolean()) 1f else -1f) }
    }
    private val tanglePath = Path()

    fun tangle(ink: Ink, accent: Int, t: Double, energy: Float = 1f) {
        ink.circle(100f, 100f, 15f, accent, 0f, null)
        tanglePath.reset()
        val rect = android.graphics.RectF()
        val m = android.graphics.Matrix()
        val loop = Path()
        for (l in tangleLoops) {
            loop.reset()
            rect.set(l[0] - l[2], l[1] - l[3], l[0] + l[2], l[1] + l[3])
            loop.addOval(rect, Path.Direction.CW)
            m.setRotate(l[4] + l[5] * (t * 22 * energy).toFloat(), 100f, 100f)
            loop.transform(m)
            tanglePath.addPath(loop)
        }
        ink.path(tanglePath, null, 2.3f)
    }

    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.DEFAULT_BOLD }

    fun draw(ink: Ink, kind: Prop, accent: Int, t: Double, hand: Typeface? = null) {
        val wob = (sin(t * 2.4) * 4).toFloat()
        val w = 6f
        when (kind) {
            Prop.tangle -> ink.group {
                val k = (1 + sin(t * 3) * 0.03).toFloat()
                ink.translate(100f, 100f); ink.scale(k); ink.translate(-100f, -100f)
                tangle(ink, accent, t)
            }
            Prop.thought -> {
                ink.path("M 44 112 C 20 108 18 74 44 70 C 42 40 82 30 98 48 C 112 22 158 30 156 62 C 184 66 184 108 156 110 " +
                    "C 150 132 112 134 102 118 C 86 136 50 132 44 112 Z", PAPER, 4f)
                ink.circle(58f, 146f, 9f, PAPER, 3.5f)
                ink.circle(42f, 168f, 5.5f, PAPER, 3f)
                ink.path("M 66 84 q 8 -10 16 0 t 16 0 M 104 72 q 6 8 14 2 M 112 96 q 10 -8 20 0", null, 3f)
                ink.path("M 150 74 C 160 82 160 96 150 104", null, 3.5f, accent)
            }
            Prop.speech -> {
                ink.path("M 100 34 C 150 34 176 60 176 90 C 176 122 148 146 104 146 C 92 146 82 144 74 140 L 50 164 L 58 132 " +
                    "C 36 120 24 104 24 90 C 24 58 54 34 100 34 Z", null, 5f, accent)
            }
            Prop.journal -> ink.group {
                ink.rotate(-6f + wob * 0.4f, 100f, 100f)
                ink.rect(52f, 30f, 96f, 136f, 8f, DARK, 4f)
                ink.rect(126f, 30f, 9f, 136f, 0f, accent, 0f, null)
                ink.path("M 110 166 L 110 190 L 117 182 L 124 190 L 124 166 Z", accent, 2.5f)
                ink.path("M 64 46 L 120 46 M 64 58 L 112 58", null, 1.5f, GREY)
            }
            Prop.phone -> ink.group {
                val shake = (sin(t * 40) * 3 * (if ((t % 1.2) < 0.6) 1 else 0)).toFloat()
                ink.rotate(shake, 100f, 140f)
                ink.path("M 40 168 C 40 120 70 104 100 104 C 130 104 160 120 160 168 Z", PAPER, 4.5f)
                ink.circle(100f, 140f, 20f, PAPER, 3.5f)
                ink.circle(100f, 140f, 6f, accent, 0f, null)
                ink.path("M 30 84 C 30 62 170 62 170 84 C 170 96 150 98 146 88 L 140 80 C 120 74 80 74 60 80 L 54 88 C 50 98 30 96 30 84 Z", PAPER, 4.5f)
                if (shake != 0f) ink.path("M 22 60 q -8 10 0 20 M 178 60 q 8 10 0 20", null, 3f)
            }
            Prop.lightbulb -> {
                ink.path("M 100 30 C 55 30 40 70 52 100 C 60 120 75 128 76 150 L 124 150 C 125 128 140 120 148 100 C 160 70 145 30 100 30 Z", PAPER, w)
                ink.path("M 80 162 L 120 162 M 84 176 L 116 176", null, w)
                ink.path("M 88 120 L 100 90 L 112 120", null, w, accent)
                for (i in 0 until 5) {
                    val a = -PI * (0.1 + i * 0.2)
                    ink.line(100 + (cos(a) * 82).toFloat(), 85 + (sin(a) * 82).toFloat(),
                        100 + (cos(a) * (96 + wob)).toFloat(), 85 + (sin(a) * (96 + wob)).toFloat(), 5f)
                }
            }
            Prop.question -> ink.path("M 70 70 C 70 30 135 25 135 68 C 135 98 100 100 100 130 M 100 162 L 100 166", null, 14f, accent)
            Prop.exclaim -> ink.path("M 100 30 L 100 125 M 100 160 L 100 164", null, 16f, accent)
            Prop.spiral -> {
                val p = Path()
                p.moveTo(100f, 100f)
                for (i in 0 until 60) {
                    val a = i * 0.42 + t * 3; val r = i * 1.4
                    p.lineTo(100 + (cos(a) * r).toFloat(), 100 + (sin(a) * r).toFloat())
                }
                ink.path(p, null, 5f, accent)
            }
            Prop.clock -> {
                ink.circle(100f, 105f, 70f, PAPER, w)
                ink.path("M 52 40 L 70 52 M 148 40 L 130 52", null, w)
                ink.line(100f, 105f, 100f, 62f, w)
                ink.line(100f, 105f, 100 + (cos(t * 2) * 48).toFloat(), 105 + (sin(t * 2) * 48).toFloat(), w, accent)
            }
            Prop.mug -> {
                ink.path("M 55 70 L 60 165 Q 100 178 140 165 L 145 70 Z", PAPER, w)
                ink.path("M 145 90 Q 180 95 172 125 Q 165 145 142 142", null, w)
                val p = Path()
                for ((x, y) in listOf(80f to 55 + wob, 105f to 50 - wob, 130f to 55 + wob)) { p.moveTo(x, y); p.rQuadTo(10f, -15f, 0f, -30f) }
                ink.path(p, null, 4f, accent)
            }
            Prop.book -> {
                ink.path("M 100 60 Q 60 40 25 55 L 25 160 Q 60 145 100 165 Q 140 145 175 160 L 175 55 Q 140 40 100 60 Z", PAPER, w)
                ink.line(100f, 60f, 100f, 165f, w)
                ink.path("M 45 85 L 80 90 M 45 110 L 80 114 M 120 90 L 155 85 M 120 114 L 155 110", null, 3.5f, accent)
            }
            Prop.heart -> ink.group {
                val k = (1 + sin(t * 6) * 0.06).toFloat()
                ink.translate(100f, 100f); ink.scale(k); ink.translate(-100f, -100f)
                ink.path("M 100 165 C 20 110 30 45 75 45 C 92 45 100 60 100 70 C 100 60 108 45 125 45 C 170 45 180 110 100 165 Z", accent, w)
            }
            Prop.star -> ink.group {
                ink.rotate(wob * 2, 100f, 100f)
                ink.path("M 100 25 L 120 78 L 176 80 L 132 114 L 148 170 L 100 138 L 52 170 L 68 114 L 24 80 L 80 78 Z", accent, w)
            }
            Prop.coin -> {
                val rx = (70 * abs(cos(t * 2)) + 8).toFloat()
                ink.ellipse(100f, 100f, rx, 70f, accent, w)
                ink.ellipse(100f, 100f, rx * 0.7f, 50f, null, 4f)
            }
            Prop.globe -> {
                ink.circle(100f, 100f, 72f, PAPER, w)
                ink.ellipse(100f, 100f, 30f, 72f, null, 4f)
                ink.path("M 30 80 L 170 80 M 30 120 L 170 120", null, 4f)
                ink.path("M 70 60 q 20 -10 30 10 q -10 20 -30 10 Z", accent, 4f)
            }
            Prop.rain -> {
                ink.path("M 40 90 q 0 -40 40 -40 q 15 -30 50 -15 q 35 0 35 35 q 20 10 5 25 l -125 0 q -15 -5 -5 -5", PAPER, w)
                listOf(50f, 80f, 110f, 140f).forEachIndexed { i, x ->
                    val d = ((t * 120 + i * 17) % 50).toFloat()
                    ink.line(x, 115 + d, x - 8, 135 + d, 5f, accent)
                }
            }
            Prop.zzz -> {
                text.color = accent
                text.typeface = hand ?: Typeface.DEFAULT_BOLD
                for ((x, y, size) in listOf(Triple(40f, 150 + wob, 60f), Triple(85f, 110 - wob, 80f), Triple(135f, 60 + wob, 100f))) {
                    text.textSize = size
                    ink.canvas.drawText("z", x, y, text)
                }
            }
            Prop.none -> {}
        }
    }
}
