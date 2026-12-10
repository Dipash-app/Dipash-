package app.dipash.pipstudio.draw

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import app.dipash.pipstudio.model.Background
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

/* Pencil backgrounds (a port of studio/src/remotion/stage/Backgrounds.tsx): thin light-grey lines on white, with a
 * slight hand wobble, drawn in a 1920 × 1080 space. Seeded, so every frame matches. */

const val FLOOR_Y = 900f
private const val PENCIL = 0xFFB3ADA5.toInt()
private const val PENCIL_LIGHT = 0xFFD3CEC6.toInt()

private class Rng(seed: Int) {
    private var s = seed.toLong() and 0xFFFFFFFFL
    fun next(): Float { s = (s * 1664525L + 1013904223L) and 0xFFFFFFFFL; return (s.toDouble() / 4294967296.0).toFloat() }
}

private class Art(val main: Path = Path(), val light: Path = Path())

private fun Path.pline(r: Rng, x1: Float, y1: Float, x2: Float, y2: Float) {
    val segs = max(2, (hypot(x2 - x1, y2 - y1) / 160).roundToInt())
    fun j() = (r.next() - 0.5f) * 3.2f
    moveTo(x1 + j(), y1 + j())
    for (i in 1..segs) { val t = i.toFloat() / segs; lineTo(x1 + (x2 - x1) * t + j(), y1 + (y2 - y1) * t + j()) }
}

private fun Path.prect(r: Rng, x: Float, y: Float, w: Float, h: Float) {
    pline(r, x, y, x + w, y); pline(r, x + w, y, x + w, y + h); pline(r, x + w, y + h, x, y + h); pline(r, x, y + h, x, y)
}

private fun Path.pcircle(r: Rng, cx: Float, cy: Float, rad: Float) {
    val n = 18
    for (i in 0..n) {
        val a = i.toDouble() / n * PI * 2
        val rr = rad + (r.next() - 0.5f) * 2.4f
        val x = cx + (cos(a) * rr).toFloat(); val y = cy + (sin(a) * rr).toFloat()
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
}

private fun build(kind: Background): Art {
    val r = Rng(kind.name.length * 977 + kind.name[0].code)
    val a = Art()
    val m = a.main; val l = a.light
    fun floor() { m.pline(r, 0f, FLOOR_Y, 1920f, FLOOR_Y); l.pline(r, 0f, FLOOR_Y + 60, 1920f, FLOOR_Y + 66) }
    when (kind) {
        Background.bedroom -> {
            floor()
            m.prect(r, 1180f, 170f, 300f, 260f); m.pline(r, 1330f, 170f, 1330f, 430f); m.pline(r, 1180f, 300f, 1480f, 300f)
            m.pcircle(r, 1400f, 230f, 34f)
            m.prect(r, 1240f, 660f, 520f, 140f); m.prect(r, 1240f, 600f, 120f, 60f); m.pline(r, 1240f, 800f, 1240f, 900f); m.pline(r, 1760f, 800f, 1760f, 900f)
            m.prect(r, 1560f, 520f, 90f, 140f); m.pline(r, 1605f, 520f, 1605f, 470f); m.pline(r, 1570f, 470f, 1640f, 470f)
            for (i in 0 until 9) l.pline(r, 1250f + i * 56, 700f, 1270f + i * 56, 790f)
        }
        Background.street -> {
            floor()
            for (row in 0 until 7) for (col in 0 until 12) {
                val x = col * 170f + (row % 2) * 85f; val y = 220f + row * 70
                if (x > 1500 && row < 3) continue
                l.prect(r, x, y, 150f, 56f)
            }
            m.pline(r, 0f, 210f, 1920f, 210f)
            m.pline(r, 1560f, FLOOR_Y, 1560f, 300f); m.pline(r, 1560f, 300f, 1640f, 300f); m.prect(r, 1620f, 300f, 50f, 70f)
            for (i in 0 until 20) l.pline(r, i * 100f, FLOOR_Y + 20, i * 100f + 70, FLOOR_Y + 22)
        }
        Background.classroom -> {
            floor()
            m.prect(r, 980f, 160f, 800f, 440f); m.prect(r, 1000f, 180f, 760f, 400f)
            l.pline(r, 1060f, 260f, 1400f, 255f); l.pline(r, 1060f, 330f, 1560f, 325f); l.pline(r, 1060f, 400f, 1300f, 398f)
            m.prect(r, 1350f, 700f, 420f, 40f); m.pline(r, 1380f, 740f, 1380f, 900f); m.pline(r, 1740f, 740f, 1740f, 900f)
            m.pcircle(r, 300f, 230f, 70f); m.pline(r, 300f, 230f, 300f, 185f); m.pline(r, 300f, 230f, 335f, 250f)
        }
        Background.park -> {
            m.pline(r, 0f, FLOOR_Y, 1920f, FLOOR_Y - 20)
            m.pcircle(r, 1640f, 200f, 80f)
            for (i in 0 until 12) {
                val an = i / 12.0 * PI * 2
                l.pline(r, 1640 + (cos(an) * 110).toFloat(), 200 + (sin(an) * 110).toFloat(), 1640 + (cos(an) * 150).toFloat(), 200 + (sin(an) * 150).toFloat())
            }
            m.pline(r, 1350f, FLOOR_Y - 10, 1350f, 560f); m.pline(r, 1400f, FLOOR_Y - 12, 1400f, 560f); m.pcircle(r, 1375f, 470f, 140f)
            l.pcircle(r, 1300f, 430f, 50f); l.pcircle(r, 1440f, 500f, 60f)
            l.addPath(Ink.cached("M 900 180 q 40 -50 90 -10 q 50 -40 90 10 q 40 30 -10 50 l -150 0 q -50 -20 -20 -50"))
            for (i in 0 until 30) { val x = r.next() * 1920; l.pline(r, x, FLOOR_Y + 30 + r.next() * 120, x + 8, FLOOR_Y + 14 + r.next() * 120) }
        }
        Background.desk -> {
            floor()
            m.prect(r, 1150f, 640f, 650f, 36f); m.pline(r, 1180f, 676f, 1180f, 900f); m.pline(r, 1770f, 676f, 1770f, 900f)
            m.prect(r, 1240f, 470f, 260f, 170f); m.pline(r, 1370f, 640f, 1370f, 600f)
            m.prect(r, 1580f, 560f, 60f, 80f); m.pline(r, 1640f, 580f, 1665f, 600f); m.pline(r, 1665f, 600f, 1640f, 620f)
            m.prect(r, 280f, 160f, 300f, 380f); m.pline(r, 430f, 160f, 430f, 540f)
            for (i in 0 until 6) l.pline(r, 1180f + i * 20, 200f + i * 6, 1500f, 200f + i * 6)
            l.prect(r, 1170f, 180f, 360f, 110f)
        }
        Background.kitchen -> {
            floor()
            m.pline(r, 0f, 620f, 1920f, 620f); m.prect(r, 1000f, 620f, 900f, 280f)
            for (i in 0 until 5) m.prect(r, 1020f + i * 176, 660f, 160f, 220f)
            m.prect(r, 1100f, 180f, 300f, 260f); m.prect(r, 1460f, 180f, 300f, 260f)
            m.pcircle(r, 1250f, 590f, 30f); m.pline(r, 1220f, 560f, 1280f, 560f)
            var y = 460f
            while (y < 620) { l.pline(r, 1000f, y, 1900f, y); y += 40 }
        }
        Background.space -> {
            for (i in 0 until 90) {
                val x = r.next() * 1920; val y = r.next() * 1080; val s = 4 + r.next() * 8
                val p = if (i % 3 != 0) l else m
                p.pline(r, x - s, y, x + s, y); p.pline(r, x, y - s, x, y + s)
            }
            m.pcircle(r, 1550f, 300f, 150f); m.pline(r, 1330f, 340f, 1770f, 250f); m.pline(r, 1340f, 360f, 1780f, 270f)
            m.pline(r, 0f, FLOOR_Y + 40, 1920f, FLOOR_Y + 30)
        }
        Background.stage -> {
            floor()
            m.pline(r, 120f, 80f, 120f, FLOOR_Y); m.pline(r, 1800f, 80f, 1800f, FLOOR_Y); m.pline(r, 120f, 80f, 1800f, 80f)
            for (i in 0 until 6) {
                l.moveTo(130f + i * 40, 90f); l.quadTo(160f + i * 40, 500f, 130f + i * 40, FLOOR_Y)
                l.moveTo(1790f - i * 40, 90f); l.quadTo(1760f - i * 40, 500f, 1790f - i * 40, FLOOR_Y)
            }
            l.pcircle(r, 1450f, 330f, 150f); l.pcircle(r, 1450f, 330f, 110f)
        }
        Background.room -> {
            // an empty room seen from inside: back wall and the edges running out to the corners
            m.prect(r, 400f, 140f, 1120f, 600f)
            m.pline(r, 400f, 140f, 0f, -60f); m.pline(r, 1520f, 140f, 1920f, -60f)
            m.pline(r, 400f, 740f, 0f, 1000f); m.pline(r, 1520f, 740f, 1920f, 1000f)
        }
        Background.plain -> {
            m.pline(r, 0f, FLOOR_Y, 1920f, FLOOR_Y)
            l.pline(r, 0f, FLOOR_Y - 40, 1920f, FLOOR_Y - 40)
        }
    }
    return a
}

object Backgrounds {
    private val cache = HashMap<Background, Art>()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }

    /** Draw in the 1920 × 1080 art space (the caller sets up the transform). */
    fun drawArt(canvas: Canvas, kind: Background) {
        val art = synchronized(cache) { cache.getOrPut(kind) { build(kind) } }
        canvas.drawColor(PAPER)
        paint.color = PENCIL_LIGHT; paint.strokeWidth = 2f
        canvas.drawPath(art.light, paint)
        paint.color = PENCIL; paint.strokeWidth = 2.6f
        canvas.drawPath(art.main, paint)
    }

    /**
     * The view of the 1920 × 1080 art that covers a [width] × [height] frame, anchored to the floor.
     * Returns (scale, artX, artY): frame = (art - (artX, artY)) * scale.
     */
    fun cover(width: Float, height: Float): Triple<Float, Float, Float> {
        val scale = max(width / 1920f, height / 1080f)
        val vbW = width / scale; val vbH = height / scale
        val vx = (1920 - vbW) / 2 + if (width < height) 300f else 0f
        val vy = 1080 - vbH
        return Triple(scale, vx, vy)
    }
}
