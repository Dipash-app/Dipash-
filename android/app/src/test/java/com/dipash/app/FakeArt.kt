package com.dipash.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import java.io.File

/**
 * Stand-in artwork drawn on the spot for the TV screenshots (the test sandbox can't reach the artwork servers):
 * posters with a sky, a sun, hills and the title; landscape pictures without words; and simple portraits. Each is a
 * PNG in a temporary folder, given as a file URI that Coil loads like any other picture. Colours come from [seed].
 */
object FakeArt {
    private val dir: File by lazy { File(System.getProperty("java.io.tmpdir"), "dipash-fake-art").apply { mkdirs() } }
    private val made = HashMap<String, String>()

    private val palettes = listOf(
        intArrayOf(0xFFE8743B.toInt(), 0xFFB0324A.toInt(), 0xFF2A1640.toInt()),
        intArrayOf(0xFF5FB3C9.toInt(), 0xFF2D5D8C.toInt(), 0xFF0E1A33.toInt()),
        intArrayOf(0xFFE9C46A.toInt(), 0xFF7A8F3A.toInt(), 0xFF1E2A14.toInt()),
        intArrayOf(0xFFB38BD9.toInt(), 0xFF5B3A8F.toInt(), 0xFF170F2B.toInt()),
        intArrayOf(0xFFF2A2A2.toInt(), 0xFF9C3D54.toInt(), 0xFF2B0F1A.toInt()),
        intArrayOf(0xFF8FD6B4.toInt(), 0xFF2F7F6B.toInt(), 0xFF0B231E.toInt()),
        intArrayOf(0xFFF4D35E.toInt(), 0xFFEE964B.toInt(), 0xFF3D1F0F.toInt()),
        intArrayOf(0xFF9FB8E8.toInt(), 0xFF4A5A9C.toInt(), 0xFF141A35.toInt()),
    )

    fun poster(title: String, seed: Int) = make("poster-$seed-${title.hashCode()}", 400, 600) { c, w, h -> scene(c, w, h, seed, title) }
    fun backdrop(seed: Int) = make("backdrop-$seed", 1280, 720) { c, w, h -> scene(c, w, h, seed, null) }
    fun thumb(seed: Int) = make("thumb-$seed", 640, 360) { c, w, h -> scene(c, w, h, seed + 3, null) }
    fun face(seed: Int) = make("face-$seed", 300, 300) { c, w, h -> portrait(c, w, h, seed) }

    private fun make(key: String, w: Int, h: Int, draw: (Canvas, Float, Float) -> Unit): String = made.getOrPut(key) {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        draw(Canvas(bmp), w.toFloat(), h.toFloat())
        val f = File(dir, "$key.png")
        f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        Uri.fromFile(f).toString()
    }

    private fun scene(c: Canvas, w: Float, h: Float, seed: Int, title: String?) {
        val p = palettes[Math.floorMod(seed, palettes.size)]
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = LinearGradient(0f, 0f, 0f, h, p, floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, paint)
        // The sun, a soft glow around it.
        val sx = w * (0.3f + 0.4f * ((seed * 37) % 10) / 10f); val sy = h * 0.42f; val r = minOf(w, h) * 0.16f
        paint.shader = RadialGradient(sx, sy, r * 3f, intArrayOf(0x66FFF3D6, 0x00FFF3D6), null, Shader.TileMode.CLAMP)
        c.drawCircle(sx, sy, r * 3f, paint)
        paint.shader = null; paint.color = 0xFFFFF1D0.toInt()
        c.drawCircle(sx, sy, r, paint)
        // Two layers of hills.
        fun hills(y: Float, amp: Float, color: Int, phase: Int) {
            val path = Path().apply {
                moveTo(0f, h)
                lineTo(0f, y)
                var x = 0f
                var i = phase
                while (x < w) {
                    val nx = x + w / 4
                    quadTo(x + w / 8, y - amp * (if (i % 2 == 0) 1f else -0.4f), nx, y)
                    x = nx; i++
                }
                lineTo(w, h); close()
            }
            paint.color = color
            c.drawPath(path, paint)
        }
        hills(h * 0.68f, h * 0.12f, (p[2] and 0x00FFFFFF) or 0xCC000000.toInt(), seed)
        hills(h * 0.8f, h * 0.08f, p[2], seed + 1)
        if (title != null) {
            paint.color = Color.WHITE
            paint.typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
            paint.textAlign = Paint.Align.CENTER
            paint.textSize = w * 0.12f
            paint.setShadowLayer(8f, 0f, 2f, 0x99000000.toInt())
            val words = title.uppercase().split(' ')
            val lines = mutableListOf<String>()
            var line = ""
            words.forEach { word -> val next = if (line.isEmpty()) word else "$line $word"; if (paint.measureText(next) > w * 0.86f && line.isNotEmpty()) { lines += line; line = word } else line = next }
            if (line.isNotEmpty()) lines += line
            lines.forEachIndexed { i, l -> c.drawText(l, w / 2, h * 0.86f + (i - lines.size + 1) * paint.textSize * 1.05f, paint) }
        }
    }

    private fun portrait(c: Canvas, w: Float, h: Float, seed: Int) {
        val p = palettes[Math.floorMod(seed + 2, palettes.size)]
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = LinearGradient(0f, 0f, w, h, p[1], p[2], Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, paint)
        paint.shader = null
        val skins = intArrayOf(0xFFE0B392.toInt(), 0xFFC68A62.toInt(), 0xFF8D5A3B.toInt(), 0xFFF1C9A5.toInt())
        paint.color = 0xFF2B2B33.toInt()
        c.drawOval(w * 0.12f, h * 0.7f, w * 0.88f, h * 1.25f, paint)
        paint.color = skins[Math.floorMod(seed, skins.size)]
        c.drawCircle(w / 2, h * 0.42f, w * 0.2f, paint)
        paint.color = 0xFF1C1410.toInt()
        c.drawArc(w * 0.29f, h * 0.18f, w * 0.71f, h * 0.5f, 180f, 180f, true, paint)
    }
}
