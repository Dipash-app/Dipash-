package app.dipash.pipstudio.draw

import android.graphics.Canvas
import app.dipash.pipstudio.core.CaptionLine
import app.dipash.pipstudio.core.captionLines
import app.dipash.pipstudio.core.isSpeaking
import app.dipash.pipstudio.core.visemeAt
import app.dipash.pipstudio.model.Aspect
import app.dipash.pipstudio.model.Brand
import app.dipash.pipstudio.model.Camera
import app.dipash.pipstudio.model.CaptionStyle
import app.dipash.pipstudio.model.Character
import app.dipash.pipstudio.model.CastMember
import app.dipash.pipstudio.model.MouthCue
import app.dipash.pipstudio.model.Project
import app.dipash.pipstudio.model.Prop
import app.dipash.pipstudio.model.Scene
import app.dipash.pipstudio.model.Viseme
import app.dipash.pipstudio.model.Word
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt

const val FPS = 30

fun videoSize(aspect: Aspect, height: Int = 1080): Pair<Int, Int> =
    if (aspect == Aspect.wide) (height * 16 / 9 / 2 * 2) to height else height to (height * 16 / 9 / 2 * 2)

/** Everything needed to draw any frame of a video. */
class EpisodeData(
    val width: Int,
    val height: Int,
    val words: List<Word>,
    val cues: List<MouthCue>,
    val scenes: List<Scene>,
    val characters: Map<String, Character>,
    val captions: CaptionStyle,
    /** Length of the narrated part. */
    val contentDuration: Double,
    /** Scene pictures (null in tests and previews without a project). */
    val pictures: Pictures? = null,
    /** The channel's end card after the narration, or null for none. */
    val brand: Brand? = null,
) {
    val duration: Double = contentDuration + if (brand != null) END_CARD_SECONDS else 0.0
    val portrait = height > width
    val lines: List<CaptionLine> = captionLines(words, if (portrait) 24 else 38, if (portrait) 4 else 7)

    fun sceneAt(t: Double): Scene? = scenes.firstOrNull { t >= it.start && t < it.end } ?: scenes.lastOrNull()

    companion object {
        const val END_CARD_SECONDS = 3.5

        fun of(p: Project, characters: List<Character>, aspect: Aspect = p.aspect, height: Int = 1080,
               pictures: Pictures? = null, brand: Brand? = null): EpisodeData {
            val (w, h) = videoSize(aspect, height)
            val duration = max(max(p.duration, p.scenes.lastOrNull()?.end ?: 0.0), 1.0)
            return EpisodeData(w, h, p.words, p.mouthCues, p.scenes, (characters + p.extraCharacters).associateBy { it.id }, p.captions, duration,
                pictures, if (p.endCard) brand else null)
        }
    }
}

private fun lerp(a: Float, b: Float, k: Float) = a + (b - a) * k
private fun easeF(x: Float) = ease(x.toDouble()).toFloat()

/** Remotion's spring (damping 11, stiffness 120, mass 1) from 0 to 1, as a closed form. */
fun spring(t: Double): Float {
    if (t <= 0) return 0f
    val w0 = sqrt(120.0); val zeta = 11 / (2 * w0)
    val wd = w0 * sqrt(1 - zeta * zeta)
    return (1 - exp(-zeta * w0 * t) * (cos(wd * t) + zeta * w0 / wd * sin(wd * t))).toFloat()
}

object Stage {
    private val bitmapPaint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG or android.graphics.Paint.ANTI_ALIAS_FLAG)

    private fun xFor(x: Float, width: Float, portrait: Boolean) = if (portrait) width * (0.5f + (x - 0.5f) * 1.1f) else width * x

    /** Free-standing props go in the widest empty stretch of the stage, away from the cast. */
    private fun freeSpotX(cast: List<CastMember>): Float {
        val xs = (listOf(0.06f) + cast.map { it.x }.sorted() + listOf(0.94f))
        var best = 0.74f; var gap = -1f
        for (i in 0 until xs.size - 1) {
            val g = xs[i + 1] - xs[i]
            if (g > gap) { gap = g; best = (xs[i] + xs[i + 1]) / 2 }
        }
        return best
    }

    /** One scene at absolute time t: background, cast, prop, camera. [still] freezes motion (storyboard). */
    fun draw(ink: Ink, d: EpisodeData, scene: Scene, t: Double, still: Boolean = false) {
        val width = d.width.toFloat(); val height = d.height.toFloat()
        val local = if (still) 1.2 else max(0.0, t - scene.start)
        val dur = max(0.5, scene.end - scene.start)
        val p = if (still) 0.5f else min(1.0, local / dur).toFloat()
        val portrait = d.portrait
        // in portrait, two or three characters share a narrow frame: draw them smaller so they don't overlap
        val charH = height * if (portrait) (if (scene.cast.size > 1) 0.36f else 0.46f) else 0.68f
        val floorY = height * if (portrait) 0.8f else 0.9f
        val main = scene.cast.firstOrNull()
        val focus = scene.cast.firstOrNull { isSpeaking(t, it.characterId, d.words) } ?: main

        var zoom = 1f; var ox = 0f
        val focusX = focus?.let { xFor(it.x, width, portrait) } ?: (width / 2)
        when (scene.camera) {
            Camera.medium -> zoom = 1.15f
            Camera.close -> zoom = 1.45f
            Camera.pushIn -> zoom = 1 + 0.16f * easeF(p)
            Camera.pullOut -> zoom = 1.18f - 0.18f * easeF(p)
            Camera.panLeft -> { zoom = 1.12f; ox = (0.5f - easeF(p)) * width * 0.06f }
            Camera.panRight -> { zoom = 1.12f; ox = (easeF(p) - 0.5f) * width * 0.06f }
            Camera.wide -> {}
        }
        if (portrait && scene.cast.size > 1) { zoom = min(zoom, 1.06f); ox *= 0.5f }
        val cx = if (zoom > 1) focusX else width / 2
        val cy = if (scene.camera == Camera.close) floorY - charH * 0.75f else floorY - charH * 0.45f
        val camX = if (zoom > 1) lerp(width / 2, cx, 0.7f) else width / 2
        val camY = if (zoom > 1) lerp(height / 2, cy, 0.6f) else height / 2

        val c: Canvas = ink.canvas
        val save = c.save()
        c.clipRect(0f, 0f, width, height)
        c.translate(width / 2 + ox, height / 2)
        c.scale(zoom, zoom)
        c.translate(-camX, -camY)

        // the owner's picture, covering the frame, or the drawn place
        val picture = scene.image?.let { d.pictures?.get(it, d.width, d.height) }
        if (picture != null) ink.group {
            val k = max(width / picture.width, height / picture.height)
            c.drawColor(PAPER)
            c.translate(width / 2 - picture.width * k / 2, height / 2 - picture.height * k / 2)
            c.scale(k, k)
            c.drawBitmap(picture, 0f, 0f, bitmapPaint)
        } else ink.group {
            val (s, vx, vy) = Backgrounds.cover(width, height)
            c.scale(s, s); c.translate(-vx, -vy)
            // paper beyond the art when zoomed out
            c.drawColor(PAPER)
            Backgrounds.drawArt(c, scene.background)
        }

        if (picture == null || scene.showCast) scene.cast.forEachIndexed { i, m ->
            val ch = d.characters[m.characterId] ?: return@forEachIndexed
            val speaking = isSpeaking(t, m.characterId, d.words)
            val pose = actionPose(effectiveAction(m.action, local, speaking), if (still) 0.9 else local, speaking && !still, i * 1.7 + ch.id.length)
            val x = xFor(m.x, width, portrait) + actionTravel(m.action, local) * width * (if (m.flip) -1 else 1)
            val h = charH * m.scale * ch.look.height
            val k = h / Puppet.BOX_H
            ink.group {
                c.translate(x, floorY)
                c.scale(if (m.flip) -k else k, k)
                c.translate(-Puppet.BOX_W / 2, -Puppet.BOX_H)
                Puppet.draw(ink, ch.look, pose, m.expression,
                    if (still) Viseme.X else visemeAt(t, m.characterId, d.words, d.cues),
                    if (still) 1f else blink(t, i * 2.3 + 0.4))
            }
            if (m.action == app.dipash.pipstudio.model.Action.mirror) ink.group {
                // a standing mirror beside them, with their reflection inside
                val k = h / Puppet.BOX_H
                val dir = if (m.flip) -1 else 1
                val mw = 250 * k; val mh = 560 * k
                val mx = x + dir * 330 * k - mw / 2
                val my = floorY - mh - 10 * k
                val save = c.save()
                c.clipRect(mx + 12 * k, my + 12 * k, mx + mw - 12 * k, my + mh - 12 * k)
                c.translate(mx + mw / 2, floorY - 30 * k)
                c.scale(if (m.flip) k * 0.86f else -k * 0.86f, k * 0.86f)
                c.translate(-Puppet.BOX_W / 2, -Puppet.BOX_H)
                Puppet.draw(ink, ch.look, pose, m.expression, Viseme.X, if (still) 1f else blink(t, i * 2.3 + 0.4))
                c.restoreToCount(save)
                Furniture.mirrorFrame(ink, mx, my, mw, mh, parseColor(ch.look.accent))
            }
        }

        if (scene.prop != Prop.none && (picture == null || scene.showCast)) {
            val propIn = if (still) 1f else spring(round(local * FPS) / FPS - round(0.4 * FPS) / FPS)
            val headProp = scene.prop in Props.HEAD_PROPS
            val host: CastMember? = if (headProp) scene.cast.firstOrNull { it.expression.name == "thinking" || it.action.name == "think" } ?: main else null
            val size = height * when { scene.prop == Prop.tangle -> 0.26f; headProp -> 0.16f; else -> 0.22f }
            val px = host?.let { xFor(it.x, width, portrait) + charH * 0.22f } ?: xFor(freeSpotX(scene.cast), width, portrait)
            val visibleTop = camY - (height / 2) / zoom
            val py = if (host != null) max(floorY - charH * 1.12f, visibleTop + size * 0.62f)
                else max(visibleTop + size * 0.62f, height * if (portrait) 0.4f else 0.3f)
            val accent = main?.let { d.characters[it.characterId]?.look?.accent }?.let { parseColor(it) } ?: 0xFFE8532B.toInt()
            ink.group {
                c.translate(px, py)
                c.scale(propIn * size / 200f, propIn * size / 200f)
                c.translate(-100f, -100f)
                Props.draw(ink, scene.prop, accent, local, Fonts.patrickHand)
            }
        }
        c.restoreToCount(save)
    }
}

object EpisodeFrame {
    /** The whole frame at time t: the scene, then captions on top. */
    fun draw(ink: Ink, d: EpisodeData, t: Double) {
        ink.canvas.drawColor(PAPER)
        val brand = d.brand
        if (brand != null && t >= d.contentDuration) {
            val host = d.characters["pip"] ?: d.characters.values.firstOrNull()
            EndCard.draw(ink, d.width.toFloat(), d.height.toFloat(), brand, host, t - d.contentDuration)
            return
        }
        d.sceneAt(t)?.let { Stage.draw(ink, d, it, t) }
        CaptionPainter.draw(ink.canvas, d, t)
    }
}
