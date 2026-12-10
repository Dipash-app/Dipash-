package app.dipash.pipstudio.draw

import app.dipash.pipstudio.model.CharacterLook
import app.dipash.pipstudio.model.Ears
import app.dipash.pipstudio.model.Expression
import app.dipash.pipstudio.model.Extra
import app.dipash.pipstudio.model.Glasses
import app.dipash.pipstudio.model.Hair
import app.dipash.pipstudio.model.HeadShape
import app.dipash.pipstudio.model.Outfit
import app.dipash.pipstudio.model.Viseme
import kotlin.math.min

/** A port of studio/src/remotion/puppet/Puppet.tsx. Coordinates are a 400 × 660 box; feet stand at y = 620. */
object Puppet {
    const val BOX_W = 400f
    const val BOX_H = 660f
    const val FEET_Y = 620f

    /** Draws a whole character in its 400 × 660 box (the caller positions and scales the box). */
    fun draw(ink: Ink, look: CharacterLook, pose: Pose, expression: Expression, viseme: Viseme, blinkK: Float) {
        val hs = look.headSize * 1.14f
        val legLen = 104 * look.height
        val hipY = 620 - legLen - 18
        val torsoTop = hipY - 175
        val shoulderY = torsoTop + 30
        val headCy = torsoTop - 108 * hs + 12
        val accent = parseColor(look.accent, 0xFFE8532B.toInt())

        ink.group {
            ink.translate(pose.bodyX, pose.bodyY)
            ink.translate(200f, 620f)
            ink.rotate(pose.bodyTilt)
            ink.scale(2 - pose.squash, pose.squash)
            ink.translate(-200f, -620f)
            legs(ink, look, hipY, pose)
            torso(ink, look, torsoTop, hipY, accent)
            arm(ink, true, look, pose, shoulderY)
            arm(ink, false, look, pose, shoulderY)
            ink.group {
                ink.rotate(pose.headTilt, 200f, torsoTop + 10)
                head(ink, look, headCy, pose, expression, viseme, blinkK, accent)
            }
            collar(ink, look, torsoTop, accent)
        }
    }

    /* legs */

    private fun legs(ink: Ink, look: CharacterLook, hipY: Float, pose: Pose) {
        val spread = if (look.outfit == Outfit.dress) 22f else 26f
        leg(ink, look, 200 - spread, pose.lLeg, hipY)
        leg(ink, look, 200 + spread, pose.rLeg, hipY)
    }

    private fun leg(ink: Ink, look: CharacterLook, x: Float, swing: Float, hipY: Float) = ink.group {
        val len = 620 - 16 - hipY
        ink.rotate(swing, x, hipY)
        if (look.outfit == Outfit.robot) ink.rect(x - 9, hipY, 18f, len, 6f)
        else ink.line(x, hipY, x, hipY + len)
        val b = hipY + len
        ink.path("M ${x - 18} ${b + 14} Q ${x - 20} ${b - 2} ${x - 4} ${b - 2} L ${x + 6} ${b - 2} Q ${x + 26} $b ${x + 27} ${b + 12} " +
            "Q ${x + 27} ${b + 17} ${x + 20} ${b + 17} L ${x - 13} ${b + 17} Q ${x - 18} ${b + 17} ${x - 18} ${b + 14} Z", w = 4f)
        ink.line(x - 17, b + 11, x + 26, b + 11, 2.5f)
    }

    /* torso */

    private fun torso(ink: Ink, look: CharacterLook, top: Float, hipY: Float, a: Int) {
        val bottom = hipY + 12
        when (look.outfit) {
            Outfit.dress -> {
                ink.path("M 160 ${top + 6} Q 128 ${top + 14} 130 ${top + 50} L 104 ${bottom + 14} Q 200 ${bottom + 34} 296 ${bottom + 14} " +
                    "L 270 ${top + 50} Q 272 ${top + 14} 240 ${top + 6} Z")
                ink.path("M 120 ${bottom - 18} Q 200 ${bottom + 2} 280 ${bottom - 18}", null, 2.5f)
                ink.path("M 200 ${top + 32} l -16 -9 l 0 18 Z M 200 ${top + 32} l 16 -9 l 0 18 Z", a, 3f)
            }
            Outfit.robot -> {
                ink.rect(122f, top + 2, 156f, bottom - top - 4, 22f)
                ink.rect(160f, top + 40, 80f, 56f, 10f, null, 3.5f)
                ink.circle(182f, top + 68, 7f, a, 3f)
                ink.line(202f, top + 60, 226f, top + 60, 3f)
                ink.line(202f, top + 76, 220f, top + 76, 3f)
            }
            Outfit.labcoat -> {
                ink.path("M 150 ${top + 4} Q 118 ${top + 12} 116 ${top + 44} L 108 ${bottom + 18} L 292 ${bottom + 18} L 284 ${top + 44} " +
                    "Q 282 ${top + 12} 250 ${top + 4} Z")
                ink.path("M 172 ${top + 6} L 196 ${top + 92} L 200 ${bottom + 18} M 228 ${top + 6} L 204 ${top + 92}", null, 3.5f)
                ink.path("M 200 ${top + 22} l -7 10 l 7 40 l 7 -40 Z", a, 3f)
                ink.rect(232f, top + 92, 30f, 22f, 3f, null, 3f)
                ink.line(242f, top + 86, 242f, top + 100, 4f, a)
            }
            Outfit.hoodie -> {
                ink.path("M 150 ${top + 4} Q 116 ${top + 12} 114 ${top + 44} L 112 ${bottom - 6} Q 112 ${bottom + 6} 126 ${bottom + 6} " +
                    "L 274 ${bottom + 6} Q 288 ${bottom + 6} 288 ${bottom - 6} L 286 ${top + 44} Q 284 ${top + 12} 250 ${top + 4} Z")
                ink.path("M 150 ${bottom - 52} L 250 ${bottom - 52} L 240 ${bottom - 14} L 160 ${bottom - 14} Z", null, 3f)
                ink.line(186f, top + 14, 184f, top + 56, 4f, a)
                ink.line(214f, top + 14, 216f, top + 56, 4f, a)
            }
            Outfit.tshirt -> {
                ink.path("M 156 ${top + 4} Q 124 ${top + 12} 122 ${top + 44} L 120 $bottom L 280 $bottom L 278 ${top + 44} Q 276 ${top + 12} 244 ${top + 4} Z")
                ink.line(122f, top + 92, 278f, top + 92, 7f, a)
            }
            Outfit.turtleneck -> {
                ink.path("M 152 ${top + 4} Q 116 ${top + 10} 114 ${top + 44} L 108 ${bottom - 10} Q 108 ${bottom + 4} 124 ${bottom + 4} " +
                    "L 276 ${bottom + 4} Q 292 ${bottom + 4} 292 ${bottom - 10} L 286 ${top + 44} Q 284 ${top + 10} 248 ${top + 4} Z")
                ink.path("M 110 ${bottom - 16} Q 200 ${bottom - 10} 290 ${bottom - 16}", null, 2.5f)
                for (x in listOf(140f, 170f, 200f, 230f, 260f)) ink.line(x, bottom - 12, x, bottom + 1, 2f)
            }
        }
    }

    /** The collar goes on top of the chin. Pip's red-orange tab with one dot sits at the viewer's right. */
    private fun collar(ink: Ink, look: CharacterLook, top: Float, a: Int) {
        when {
            look.outfit == Outfit.turtleneck -> {
                ink.rect(158f, top - 18, 84f, 30f, 12f)
                for (x in listOf(172f, 186f, 200f, 214f, 228f)) ink.line(x, top - 12, x, top + 6, 2f)
                ink.rect(229f, top - 10, 18f, 18f, 3f, a, 3f)
                ink.circle(238f, top - 1, 2.6f, PAPER, 0f, null)
            }
            look.extra == Extra.bowtie -> ink.path("M 200 $top l -20 -11 l 0 22 Z M 200 $top l 20 -11 l 0 22 Z", a, 3f)
            look.outfit == Outfit.hoodie -> ink.path("M 150 ${top + 4} Q 200 ${top + 34} 250 ${top + 4}", null)
            look.outfit == Outfit.robot -> ink.rect(178f, top - 14, 44f, 18f, 4f, PAPER, 4f)
            else -> {}
        }
    }

    /* arms */

    private const val SLEEVE = "M -4 -14 C -34 -10 -36 70 -6 88 C 6 94 30 80 28 50 C 26 14 22 -16 -4 -14 Z"
    private const val SHORT_SLEEVE = "M -24 -8 Q 0 -22 24 -8 L 20 34 Q 0 42 -20 34 Z"
    private const val FOREARM = "M -16 -8 L -15 54 Q 0 60 15 54 L 17 -8 Q 0 -14 -16 -8 Z"

    private fun arm(ink: Ink, left: Boolean, look: CharacterLook, pose: Pose, shoulderY: Float) = ink.group {
        val raise = if (left) pose.lArmRaise else pose.rArmRaise
        val bend = if (left) pose.lArmBend else pose.rArmBend
        val hand = if (left) pose.lHand else pose.rHand
        val sign = if (left) 1 else -1
        val robot = look.outfit == Outfit.robot
        val short = look.outfit == Outfit.tshirt || look.outfit == Outfit.dress
        ink.translate(if (left) 130f else 270f, shoulderY)
        ink.rotate(sign * raise)
        when {
            robot -> ink.rect(-14f, -6f, 28f, 88f, 10f)
            short -> { ink.line(0f, 0f, 0f, 84f); ink.path(SHORT_SLEEVE) }
            else -> ink.path(SLEEVE)
        }
        ink.translate(0f, 82f)
        ink.rotate(sign * bend)
        when {
            robot -> ink.rect(-12f, -6f, 24f, 64f, 8f)
            short -> ink.line(0f, 0f, 0f, 60f)
            else -> { ink.path(FOREARM); ink.line(-14f, 46f, 15f, 46f, 2.5f) }
        }
        when (hand) {
            Hand.point -> { ink.circle(0f, 70f, 12f, PAPER, 4f); ink.line(0f, 78f, 0f, 100f, 6f) }
            Hand.fist -> ink.circle(0f, 70f, 12f, PAPER, 4f)
            Hand.open -> { ink.circle(0f, 71f, 13f, PAPER, 4f); ink.line(-11f, 66f, -17f, 60f, 4f) }
        }
    }

    /* head */

    private fun head(ink: Ink, look: CharacterLook, cy: Float, pose: Pose, expression: Expression, viseme: Viseme, blinkK: Float, a: Int) = ink.group {
        val s = look.headSize * 1.14f
        ink.translate(200f, cy); ink.scale(s); ink.translate(-200f, -180f)
        ears(ink, look.ears)
        when (look.hair) {
            Hair.bob -> ink.path("M 92 200 C 80 90 150 66 200 66 C 252 66 322 90 308 200 L 292 236 L 108 236 Z")
            Hair.bun -> ink.circle(200f, 66f, 30f)
            else -> {}
        }
        when (look.headShape) {
            HeadShape.oval -> ink.ellipse(200f, 176f, 90f, 108f)
            HeadShape.square -> ink.rect(104f, 86f, 192f, 186f, 34f)
            HeadShape.bean -> ink.path("M 200 78 C 270 76 302 130 298 186 C 294 250 250 282 196 280 C 140 278 100 240 102 180 C 104 120 140 80 200 78 Z")
            HeadShape.round -> ink.circle(200f, 180f, 100f)
        }
        when (look.hair) {
            Hair.curl -> ink.path("M 198 82 C 192 54 214 34 232 44 C 246 52 238 72 224 70 C 214 68 214 56 222 54", null)
            Hair.spikes -> ink.path("M 130 116 L 140 78 L 160 104 L 176 66 L 196 100 L 214 64 L 230 100 L 252 72 L 262 110")
            Hair.tuft -> {
                ink.path("M 108 150 C 100 130 116 118 126 128 C 120 112 136 104 142 116", null)
                ink.path("M 292 150 C 300 130 284 118 274 128 C 280 112 264 104 258 116", null)
                ink.path("M 190 82 C 194 70 206 70 210 82", null)
            }
            Hair.bob -> ink.path("M 118 150 C 140 110 176 100 200 112 C 226 100 262 110 282 150", null)
            Hair.bun -> ink.path("M 150 96 Q 200 80 250 96", null, 3f)
            Hair.bald -> {}
        }
        if (look.extra == Extra.antenna) {
            ink.line(200f, 86f, 200f, 46f)
            ink.circle(200f, 40f, 10f, a, 4f)
        }
        face(ink, look, expression, pose, viseme, blinkK)
    }

    private fun ears(ink: Ink, kind: Ears) {
        when (kind) {
            Ears.round -> {
                ink.circle(100f, 188f, 24f)
                ink.path("M 96 178 Q 88 190 98 200", null, 3f)
                ink.circle(300f, 188f, 24f)
                ink.path("M 304 178 Q 312 190 302 200", null, 3f)
            }
            Ears.cat -> {
                ink.path("M 120 128 L 118 54 L 176 92 Z")
                ink.path("M 280 128 L 282 54 L 224 92 Z")
                ink.path("M 130 106 L 129 76 L 154 92", null, 3f)
                ink.path("M 270 106 L 271 76 L 246 92", null, 3f)
            }
            Ears.bear -> { ink.circle(122f, 100f, 30f); ink.circle(278f, 100f, 30f) }
            Ears.pointy -> { ink.path("M 108 170 L 54 140 L 106 210 Z"); ink.path("M 292 170 L 346 140 L 294 210 Z") }
            Ears.none -> {}
        }
    }

    private fun face(ink: Ink, look: CharacterLook, expression: Expression, pose: Pose, viseme: Viseme, blinkK: Float) {
        val f = FACES.getValue(expression)
        val lx = pose.lookX * 6; val ly = pose.lookY * 5
        val open = f.eyeOpen * blinkK
        for (cx in listOf(165f, 235f)) {
            val x = cx + lx; val y = 182 + ly
            when {
                f.happyEyes -> ink.path("M ${cx - 11} 186 Q $cx 170 ${cx + 11} 186", null, 4.5f)
                open < 0.25f -> ink.line(cx - 9, 184f, cx + 9, 184f, 4f)
                else -> {
                    ink.ellipse(x, y, 7.5f * min(1.15f, f.eyeOpen), 7.5f * open, INK, 0f, null)
                    if (f.lid > 0) ink.line(cx - 11, y - 7.5f * open + f.lid * 4, cx + 11, y - 7.5f * open + f.lid * 4, 3.5f)
                }
            }
        }
        brow(ink, 165f, f.browL, f.browTiltL, -1)
        brow(ink, 235f, f.browR, f.browTiltR, 1)
        if (look.glasses != Glasses.none) {
            if (look.glasses == Glasses.round) { ink.circle(165f, 182f, 22f, null, 3.5f); ink.circle(235f, 182f, 22f, null, 3.5f) }
            else { ink.rect(141f, 164f, 48f, 36f, 6f, null, 3.5f); ink.rect(211f, 164f, 48f, 36f, 6f, null, 3.5f) }
            ink.path("M 187 180 Q 200 172 213 180", null, 3.5f)
        }
        ink.group {
            ink.translate(200f, 230f)
            if (viseme != Viseme.X) visemeMouth(ink, viseme) else exprMouth(ink, f.mouth)
        }
        if (look.extra == Extra.mustache) {
            ink.path("M 200 214 C 186 204 168 208 164 222 C 178 218 190 220 200 216 C 210 220 222 218 236 222 C 232 208 214 204 200 214 Z", INK, 0f, null)
        }
        if (look.extra == Extra.beard) ink.path("M 130 220 Q 140 290 200 292 Q 260 290 270 220", null, 4f)
    }

    private fun brow(ink: Ink, cx: Float, raise: Float, tilt: Float, mirror: Int) = ink.group {
        ink.translate(cx, 150 - raise)
        ink.rotate(tilt * mirror)
        ink.path("M -15 4 Q 0 -6 15 4", null, 5.5f)
    }

    private fun exprMouth(ink: Ink, m: MouthShape) {
        when (m) {
            MouthShape.grin -> ink.path("M -22 -4 Q 0 28 22 -4 Z", DARK, 4.5f)
            MouthShape.frown -> ink.path("M -16 9 Q 0 -6 16 9", null)
            MouthShape.flat -> ink.line(-12f, 2f, 12f, 2f)
            MouthShape.o -> ink.ellipse(0f, 4f, 9f, 12f, DARK, 4.5f)
            MouthShape.wavy -> ink.path("M -18 4 q 6 -7 12 0 t 12 0 t 12 0", null, 4.5f)
            MouthShape.smirk -> ink.path("M -14 4 Q 4 10 18 -4", null)
            MouthShape.smile -> ink.path("M -16 -1 Q 0 13 16 -1", null)
        }
    }

    /** Mouth shapes in the same ink style. */
    fun visemeMouth(ink: Ink, v: Viseme) {
        val sw = 4.5f
        when (v) {
            Viseme.A, Viseme.X -> ink.path("M -15 2 Q 0 5 15 2", null)
            Viseme.B -> { ink.ellipse(0f, 3f, 15f, 6f, DARK, sw); ink.line(-10f, 1f, 10f, 1f, 3f, PAPER) }
            Viseme.C -> ink.ellipse(0f, 4f, 16f, 10f, DARK, sw)
            Viseme.D -> { ink.path("M -21 -3 Q 0 -8 21 -3 Q 18 26 0 27 Q -18 26 -21 -3 Z", DARK, sw); ink.path("M -10 20 Q 0 12 10 20", null, 4f, GREY) }
            Viseme.E -> ink.ellipse(0f, 4f, 11f, 13f, DARK, sw)
            Viseme.F -> ink.ellipse(0f, 4f, 7f, 8f, DARK, sw)
            Viseme.G -> { ink.path("M -15 4 Q 0 0 15 4", null); ink.rect(-8f, -2f, 16f, 6f, 1.5f, PAPER, 2.5f) }
            Viseme.H -> { ink.ellipse(0f, 4f, 15f, 11f, DARK, sw); ink.path("M -7 1 Q 0 -5 7 1", null, 4f, GREY) }
        }
    }
}
