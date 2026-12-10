package app.dipash.pipstudio.edit

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import app.dipash.pipstudio.core.emotionOf
import app.dipash.pipstudio.draw.CaptionPainter
import app.dipash.pipstudio.draw.EndCard
import app.dipash.pipstudio.draw.EpisodeData
import app.dipash.pipstudio.draw.Fonts
import app.dipash.pipstudio.draw.Ink
import app.dipash.pipstudio.draw.PAPER
import app.dipash.pipstudio.draw.ease
import app.dipash.pipstudio.draw.parseColor
import app.dipash.pipstudio.draw.videoSize
import app.dipash.pipstudio.model.Aspect
import app.dipash.pipstudio.model.Brand
import app.dipash.pipstudio.model.Character
import app.dipash.pipstudio.model.Expression
import app.dipash.pipstudio.model.Project
import app.dipash.pipstudio.render.FrameSource
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Timing of one shot on the narration. */
class ShotTime(val shot: Shot, val start: Double, val end: Double, val text: String, val index: Int) { val length get() = end - start }

/** When each shot, overlay and music item plays, worked out from the narration words. */
object EditTiming {
    fun wordTime(p: Project, w: Int): Double = p.words.getOrNull(w)?.start ?: if (w <= 0) 0.0 else p.duration
    fun wordEnd(p: Project, w: Int): Double = p.words.getOrNull(w)?.end ?: p.duration

    fun shots(p: Project): List<ShotTime> {
        val s = p.edit.shots
        val content = max(p.duration, p.words.lastOrNull()?.end ?: 0.0)
        return s.mapIndexed { i, sh ->
            val start = if (i == 0) 0.0 else wordTime(p, sh.firstWord)
            val end = if (i < s.size - 1) wordTime(p, s[i + 1].firstWord) else content
            val lastWord = (s.getOrNull(i + 1)?.firstWord ?: p.words.size) - 1
            val text = p.words.subList(sh.firstWord.coerceIn(0, p.words.size), (lastWord + 1).coerceIn(sh.firstWord.coerceIn(0, p.words.size), p.words.size))
                .joinToString(" ") { it.text }
            ShotTime(sh, start, max(start + 0.2, end), text, i)
        }
    }
}

/** Draws any frame of a Faceless Studio video. Also used for the live preview. */
class EditFrame(
    private val p: Project,
    projectDir: File,
    aspect: Aspect,
    height: Int,
    forExport: Boolean,
    private val brand: Brand?,
    private val host: Character?,
) : FrameSource {
    override val width: Int
    override val height: Int
    private val content = max(p.duration, p.words.lastOrNull()?.end ?: 0.0).coerceAtLeast(1.0)
    override val duration: Double = content + if (brand != null && p.endCard) EpisodeData.END_CARD_SECONDS else 0.0
    private val shots = EditTiming.shots(p)
    private val media: Media
    private val captions: EpisodeData

    init {
        val (w, h) = videoSize(aspect, height)
        width = w; this.height = h
        media = Media(projectDir, w, forExport)
        captions = EpisodeData(w, h, p.words, emptyList(), emptyList(), emptyMap(), p.captions, content)
    }

    private val bmpPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG)
    private val grain: Bitmap by lazy {
        val b = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888)
        val r = java.util.Random(3)
        val px = IntArray(256 * 256) { val v = r.nextInt(256); val a = 14 + r.nextInt(18); (a shl 24) or (v shl 16) or (v shl 8) or v }
        b.setPixels(px, 0, 256, 0, 0, 256, 256); b
    }

    override fun close() = media.close()

    fun shotAt(t: Double): Int = shots.indexOfLast { t >= it.start }.coerceAtLeast(0)

    override fun draw(ink: Ink, t: Double) {
        val c = ink.canvas
        c.drawColor(0xFF000000.toInt())
        if (brand != null && p.endCard && t >= content) {
            EndCard.draw(ink, width.toFloat(), height.toFloat(), brand, host, t - content)
            return
        }
        if (shots.isEmpty()) { c.drawColor(PAPER); CaptionPainter.draw(c, captions, t); return }
        val i = shotAt(t)
        val cur = shots[i]
        val next = shots.getOrNull(i + 1)
        val tr = next?.shot?.transition ?: Transition.cut
        val tLen = min(0.5, (next?.length ?: 1.0) / 3)
        val into = if (next != null && tr != Transition.cut) ((t - (next.start - tLen)) / tLen).coerceIn(0.0, 1.0).toFloat() else 0f
        when {
            into <= 0f -> drawShot(c, cur, t)
            tr == Transition.fade -> { drawShot(c, cur, t); drawShot(c, next!!, t, alpha = into) }
            tr == Transition.dip -> {
                if (into < 0.5f) { drawShot(c, cur, t); fill.color = 0xFF000000.toInt(); fill.alpha = (into * 2 * 255).toInt(); c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fill) }
                else { drawShot(c, next!!, t); fill.color = 0xFF000000.toInt(); fill.alpha = ((1 - into) * 2 * 255).toInt(); c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fill) }
            }
            tr == Transition.slide -> {
                val k = ease(into.toDouble()).toFloat()
                c.save(); c.translate(-k * width, 0f); drawShot(c, cur, t); c.restore()
                c.save(); c.translate((1 - k) * width, 0f); drawShot(c, next!!, t); c.restore()
            }
            tr == Transition.zoom -> {
                val k = ease(into.toDouble()).toFloat()
                c.save(); c.scale(1 + k * 0.6f, 1 + k * 0.6f, width / 2f, height / 2f); drawShot(c, cur, t); c.restore()
                drawShot(c, next!!, t, alpha = k)
            }
            tr == Transition.flash -> {
                drawShot(c, if (into < 0.5f) cur else next!!, t)
                fill.color = 0xFFFFFFFF.toInt(); fill.alpha = ((1 - kotlin.math.abs(into - 0.5f) * 2) * 255).toInt()
                c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fill)
            }
            else -> drawShot(c, cur, t)
        }
        drawOverlays(c, t)
        CaptionPainter.draw(c, captions, t)
    }

    /** The motion a shot actually uses ("Auto" follows the mood of its words; clips stay still). */
    fun motionOf(st: ShotTime, isVideo: Boolean): Motion {
        if (st.shot.motion != Motion.auto) return st.shot.motion
        if (isVideo) return Motion.none
        return when (emotionOf(st.text)) {
            Expression.worried, Expression.sad, Expression.thinking, Expression.curious -> Motion.pushIn
            Expression.happy, Expression.surprised, Expression.laughing -> Motion.pullOut
            else -> listOf(Motion.pushIn, Motion.panRight, Motion.pullOut, Motion.panLeft)[st.index % 4]
        }
    }

    private fun drawShot(c: Canvas, st: ShotTime, t: Double, alpha: Float = 1f) {
        val asset = p.edit.asset(st.shot.assetId)
        val local = (t - st.start).coerceAtLeast(0.0)
        val bmp: Bitmap? = asset?.file?.let { f ->
            if (asset.kind == AssetKind.video) media.clipFrame(f, st.shot.clipIn + local * st.shot.speed) else media.image(f)
        }
        val save = c.save()
        c.clipRect(0f, 0f, width.toFloat(), height.toFloat())
        if (bmp == null) {
            // no visual yet: a calm placeholder with the words, so gaps are obvious in the preview
            fill.shader = LinearGradient(0f, 0f, 0f, height.toFloat(), 0xFF1D2340.toInt(), 0xFF0B1020.toInt(), Shader.TileMode.CLAMP)
            fill.alpha = (alpha * 255).toInt()
            c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fill)
            fill.shader = null
            c.restoreToCount(save); return
        }
        val p01 = (local / st.length.coerceAtLeast(0.5)).coerceIn(0.0, 1.0).toFloat()
        val e = ease(p01.toDouble()).toFloat()
        var zoom = st.shot.zoom.coerceIn(1f, 3f); var dx = 0f; var dy = 0f
        when (motionOf(st, asset!!.kind == AssetKind.video)) {
            Motion.pushIn -> zoom *= 1f + 0.12f * e
            Motion.pullOut -> zoom *= 1.12f - 0.12f * e
            Motion.panLeft -> { zoom *= 1.12f; dx = (0.5f - e) * 0.08f }
            Motion.panRight -> { zoom *= 1.12f; dx = (e - 0.5f) * 0.08f }
            Motion.tiltUp -> { zoom *= 1.12f; dy = (0.5f - e) * 0.08f }
            Motion.tiltDown -> { zoom *= 1.12f; dy = (e - 0.5f) * 0.08f }
            Motion.punch -> zoom *= 1f + 0.1f * ease((local / 0.25).coerceIn(0.0, 1.0)).toFloat()
            Motion.none, Motion.auto -> {}
        }
        // cover the frame, then zoom around the chosen centre
        val k = max(width / bmp.width.toFloat(), height / bmp.height.toFloat()) * zoom
        val bw = bmp.width * k; val bh = bmp.height * k
        val spareX = (bw - width) / 2; val spareY = (bh - height) / 2
        val ox = width / 2f - bw / 2 - (st.shot.cx * spareX) + dx * width
        val oy = height / 2f - bh / 2 - (st.shot.cy * spareY) + dy * height
        bmpPaint.alpha = (alpha * 255).toInt()
        bmpPaint.colorFilter = filterFor(st.shot.look)
        c.translate(ox.coerceIn(min(width - bw, 0f), 0f), oy.coerceIn(min(height - bh, 0f), 0f))
        c.scale(k, k)
        c.drawBitmap(bmp, 0f, 0f, bmpPaint)
        c.restoreToCount(save)
        bmpPaint.colorFilter = null
        finishLook(c, st.shot.look, t, alpha)
    }

    private val filters = HashMap<Look, ColorMatrixColorFilter?>()
    private fun filterFor(look: Look): ColorMatrixColorFilter? = filters.getOrPut(look) {
        val m = ColorMatrix()
        when (look) {
            Look.none -> return@getOrPut null
            Look.blackWhite -> m.setSaturation(0f)
            Look.archive -> { m.setSaturation(0f); m.postConcat(ColorMatrix(floatArrayOf(1.07f, 0f, 0f, 0f, 12f, 0f, 0.95f, 0f, 0f, 6f, 0f, 0f, 0.78f, 0f, -6f, 0f, 0f, 0f, 1f, 0f))) }
            Look.warm -> m.set(floatArrayOf(1.08f, 0f, 0f, 0f, 8f, 0f, 1.02f, 0f, 0f, 2f, 0f, 0f, 0.9f, 0f, -6f, 0f, 0f, 0f, 1f, 0f))
            Look.cool -> m.set(floatArrayOf(0.92f, 0f, 0f, 0f, -4f, 0f, 1f, 0f, 0f, 0f, 0f, 0f, 1.1f, 0f, 8f, 0f, 0f, 0f, 1f, 0f))
            Look.muted -> m.setSaturation(0.45f)
            Look.paper -> { m.setSaturation(0.15f); m.postConcat(ColorMatrix(floatArrayOf(0.8f, 0f, 0f, 0f, 48f, 0f, 0.78f, 0f, 0f, 46f, 0f, 0f, 0.72f, 0f, 40f, 0f, 0f, 0f, 1f, 0f))) }
            Look.cinematic -> { m.setSaturation(0.85f); val k = 1.15f; m.postConcat(ColorMatrix(floatArrayOf(k, 0f, 0f, 0f, -18f, 0f, k, 0f, 0f, -18f, 0f, 0f, k, 0f, -12f, 0f, 0f, 0f, 1f, 0f))) }
        }
        ColorMatrixColorFilter(m)
    }

    private fun finishLook(c: Canvas, look: Look, t: Double, alpha: Float) {
        if (look == Look.archive || look == Look.cinematic) {
            fill.shader = RadialGradient(width / 2f, height / 2f, max(width, height) * 0.7f, intArrayOf(0x00000000, 0x00000000, 0x99000000.toInt()),
                floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
            fill.alpha = (alpha * 255).toInt()
            c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fill)
            fill.shader = null
        }
        if (look == Look.archive) {
            // moving film grain
            val m = android.graphics.Matrix().apply { setTranslate(((t * 97) % 256).toFloat(), ((t * 61) % 256).toFloat()) }
            fill.shader = android.graphics.BitmapShader(grain, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT).apply { setLocalMatrix(m) }
            fill.alpha = (alpha * 255).toInt()
            c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fill)
            fill.shader = null
        }
    }

    private fun drawOverlays(c: Canvas, t: Double) {
        val k = min(width, height) / 1080f
        for (o in p.edit.overlays) {
            val a = EditTiming.wordTime(p, o.firstWord); val b = EditTiming.wordEnd(p, o.lastWord) + 0.3
            if (t < a || t > b) continue
            val inK = ease(((t - a) / 0.35).coerceIn(0.0, 1.0)).toFloat() * ease(((b - t) / 0.3).coerceIn(0.0, 1.0)).toFloat()
            val col = parseColor(o.color, 0xFFFFFFFF.toInt())
            when (o.kind) {
                OverlayKind.title -> {
                    fill.color = 0xFF000000.toInt(); fill.alpha = (inK * 170).toInt()
                    c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fill)
                    text.typeface = Fonts.poppinsBold; text.textSize = 110 * k; text.color = col; text.alpha = (inK * 255).toInt()
                    drawCentred(c, o.text, height / 2f + 30 * k, width * 0.86f)
                }
                OverlayKind.text -> {
                    text.typeface = Fonts.poppinsSemi; text.textSize = 54 * k
                    val tw = min(text.measureText(o.text), width * 0.8f)
                    val (x, y) = anchor(o.pos, tw + 60 * k, 100 * k)
                    fill.color = 0xD90B1020.toInt(); fill.alpha = (inK * 217).toInt()
                    c.drawRoundRect(RectF(x, y, x + tw + 60 * k, y + 100 * k), 18 * k, 18 * k, fill)
                    fill.color = 0xFFE8532B.toInt(); fill.alpha = (inK * 255).toInt()
                    c.drawRect(x, y + 18 * k, x + 8 * k, y + 82 * k, fill)
                    text.color = col; text.alpha = (inK * 255).toInt()
                    c.drawText(o.text, x + 34 * k, y + 68 * k, text)
                }
                OverlayKind.picture -> {
                    val f = p.edit.asset(o.assetId)?.file ?: continue
                    val bmp = media.image(f) ?: continue
                    val w = width * 0.32f; val h = w * bmp.height / bmp.width
                    val (x, y) = anchor(o.pos, w, h)
                    val save = c.save()
                    c.translate(x, y + (1 - inK) * 40 * k)
                    fill.color = 0xFFFFFFFF.toInt(); fill.alpha = (inK * 255).toInt()
                    c.drawRoundRect(RectF(-8 * k, -8 * k, w + 8 * k, h + 8 * k), 12 * k, 12 * k, fill)
                    bmpPaint.alpha = (inK * 255).toInt()
                    c.drawBitmap(bmp, null, RectF(0f, 0f, w, h), bmpPaint)
                    c.restoreToCount(save)
                }
                OverlayKind.arrow, OverlayKind.circle -> {
                    val (x, y) = anchor(o.pos, 260 * k, 260 * k)
                    val ink = Ink(c); ink.alpha = (inK * 255).toInt()
                    val save = c.save(); c.translate(x, y); c.scale(1.3f * k, 1.3f * k)
                    if (o.kind == OverlayKind.circle) ink.path("M 100 18 C 170 14 196 70 186 112 C 174 168 96 186 46 160 C 6 138 4 70 46 40 C 70 22 110 20 140 30", null, 9f, col)
                    else ink.path("M 20 170 C 60 120 110 90 170 70 M 170 70 L 128 64 M 170 70 L 150 108", null, 10f, col)
                    c.restoreToCount(save)
                }
            }
        }
    }

    private fun drawCentred(c: Canvas, s: String, y: Float, maxW: Float) {
        val words = s.split(' ')
        val lines = mutableListOf("")
        for (w in words) { val tryL = (lines.last() + " " + w).trim(); if (text.measureText(tryL) > maxW && lines.last().isNotEmpty()) lines += w else lines[lines.size - 1] = tryL }
        val lh = text.textSize * 1.15f
        lines.forEachIndexed { i, l -> c.drawText(l, width / 2f - text.measureText(l) / 2, y - (lines.size - 1) * lh / 2 + i * lh, text) }
    }

    private fun anchor(pos: OverlayPos, w: Float, h: Float): Pair<Float, Float> {
        val m = min(width, height) * 0.06f
        return when (pos) {
            OverlayPos.lowerThird -> m to height * 0.66f - h
            OverlayPos.centre -> width / 2f - w / 2 to height / 2f - h / 2
            OverlayPos.top -> width / 2f - w / 2 to m
            OverlayPos.topLeft -> m to m
            OverlayPos.topRight -> width - w - m to m
            OverlayPos.bottomRight -> width - w - m to height * 0.7f - h
        }
    }

    @Suppress("unused") private fun wobble(t: Double) = sin(t)
}
