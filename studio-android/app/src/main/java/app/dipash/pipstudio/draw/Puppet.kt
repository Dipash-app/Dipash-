package app.dipash.pipstudio.draw

import app.dipash.pipstudio.model.Brows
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

        // sitting or in bed: the body sinks, and the furniture is drawn around it
        val drop = if (pose.seated || pose.inBed) legLen * 0.55f else 0f
        val build = look.build.coerceIn(0.7f, 1.5f)
        ink.group {
            ink.translate(pose.bodyX, pose.bodyY)
            if (pose.inBed) Furniture.bedBack(ink, torsoTop + drop)
            if (pose.seated && !pose.atTable) Furniture.chairBack(ink, torsoTop + drop, hipY + drop)
            ink.translate(200f, 620f)
            ink.rotate(pose.bodyTilt)
            ink.scale(2 - pose.squash, pose.squash)
            ink.translate(-200f, -620f + drop)
            ink.group {
                ink.canvas.scale(build, 1f, 200f, 620f)
                if (!pose.inBed) legs(ink, look, hipY, pose, drop)
                torso(ink, look, torsoTop, hipY, accent)
            }
            if (pose.inBed) ink.group { ink.translate(0f, -drop); Furniture.blanket(ink, hipY + drop) }
            if (pose.atTable) ink.group { ink.translate(0f, -drop); Furniture.tableFront(ink, hipY + drop) }
            if (pose.seated && !pose.atTable) ink.group { ink.translate(0f, -drop); Furniture.chairSeat(ink, hipY + drop) }
            arm(ink, true, look, pose, shoulderY, build)
            arm(ink, false, look, pose, shoulderY, build)
            ink.group {
                ink.rotate(pose.headTilt, 200f, torsoTop + 10)
                head(ink, look, headCy, pose, expression, viseme, blinkK, accent)
            }
            collar(ink, look, torsoTop, accent)
        }
    }

    /* legs */

    private val TUBE = setOf(Outfit.sweater, Outfit.plain, Outfit.shirt, Outfit.apron, Outfit.pyjamas)
    private val PLAIN_BODY = setOf(Outfit.plain, Outfit.shirt, Outfit.apron, Outfit.pyjamas)

    private fun legs(ink: Ink, look: CharacterLook, hipY: Float, pose: Pose, drop: Float = 0f) {
        val spread = when (look.outfit) { Outfit.dress, Outfit.sweater, Outfit.plain -> 22f; else -> 26f }
        if (look.outfit in TUBE) {
            // seated: only the shins show, hanging from the seat
            val y = hipY + drop * 0.98f
            ink.group {
                ink.translate(0f, -drop)
                tubeLeg(ink, 200 - spread, if (drop > 0) 0f else pose.lLeg, y, -1)
                tubeLeg(ink, 200 + spread, if (drop > 0) 0f else pose.rLeg, y, 1)
            }
            return
        }
        leg(ink, look, 200 - spread, pose.lLeg, hipY)
        leg(ink, look, 200 + spread, pose.rLeg, hipY)
    }

    /** Sci-Loops legs: thin tubes and small pointed slippers, toes turned out. */
    private fun tubeLeg(ink: Ink, x: Float, swing: Float, hipY: Float, s: Int) = ink.group {
        val len = 620 - 16 - hipY
        ink.rotate(swing, x, hipY)
        ink.rect(x - 6.5f, hipY - 10, 13f, len + 12, 6.5f, PAPER, 3.4f)
        val b = hipY + len
        ink.path("M ${x - 9} ${b - 6} Q ${x - 13} ${b + 8} ${x - s * 8} ${b + 15} L ${x + s * 26} ${b + 16} " +
            "Q ${x + s * 30} ${b + 11} ${x + s * 16} ${b + 4} Q ${x + 10} ${b} ${x + 9} ${b - 6} Z", PAPER, 3.4f)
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
            Outfit.sweater -> {
                // oversized sweater: narrow at the collar, wide and soft at the hem
                ink.path("M 162 ${top + 2} C 122 ${top + 10} 108 ${top + 62} 104 ${bottom - 40} C 100 ${bottom - 4} 120 ${bottom + 8} 152 ${bottom + 6} " +
                    "L 248 ${bottom + 6} C 280 ${bottom + 8} 300 ${bottom - 4} 296 ${bottom - 40} C 292 ${top + 62} 278 ${top + 10} 238 ${top + 2} Z", w = 3.6f)
                ink.path("M 138 ${bottom - 12} Q 200 ${bottom - 2} 262 ${bottom - 12}", null, 2.2f)
                ink.path("M 182 ${top + 74} Q 196 ${top + 68} 210 ${top + 74}", null, 2.2f)
            }
            Outfit.plain, Outfit.shirt, Outfit.apron, Outfit.pyjamas -> {
                ink.path("M 166 ${top + 4} C 136 ${top + 12} 128 ${top + 60} 130 ${bottom - 12} Q 130 ${bottom + 4} 146 ${bottom + 4} " +
                    "L 254 ${bottom + 4} Q 270 ${bottom + 4} 270 ${bottom - 12} C 272 ${top + 60} 264 ${top + 12} 234 ${top + 4} Z", w = 3.6f)
                when (look.outfit) {
                    Outfit.plain -> ink.path("M 198 ${bottom - 34} q 2 4 4 0", null, 2.2f)
                    Outfit.shirt -> {
                        ink.path("M 172 ${top + 6} L 200 ${top + 32} L 228 ${top + 6}", null, 3f)
                        ink.path("M 200 ${top + 30} l -9 11 l 9 54 l 9 -54 Z", a, 2.6f)
                        ink.line(130f, bottom - 22, 270f, bottom - 22, 2f)
                    }
                    Outfit.apron -> {
                        ink.path("M 170 ${top + 6} L 166 ${top + 46} M 230 ${top + 6} L 234 ${top + 46}", null, 2.6f)
                        ink.path("M 158 ${top + 46} L 242 ${top + 46} L 250 ${bottom + 4} L 150 ${bottom + 4} Z", PAPER, 3f)
                        ink.rect(178f, top + 92, 44f, 30f, 4f, null, 2.6f, a)
                    }
                    Outfit.pyjamas -> {
                        for (x in listOf(152f, 174f, 226f, 248f)) ink.line(x, top + 20, x, bottom, 1.6f, GREY)
                        for (k in 0 until 3) ink.circle(200f, top + 40 + k * 34, 3.4f, a, 0f, null)
                    }
                    else -> {}
                }
            }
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
            look.outfit == Outfit.sweater -> {
                // big rolled collar the chin sinks into, and the red-orange tab hanging from its right side
                ink.path("M 134 ${top - 2} C 132 ${top - 34} 268 ${top - 34} 266 ${top - 2} C 268 ${top + 26} 250 ${top + 36} 200 ${top + 36} " +
                    "C 150 ${top + 36} 132 ${top + 26} 134 ${top - 2} Z", w = 3.6f)
                ink.path("M 142 ${top + 8} Q 200 ${top + 26} 258 ${top + 8}", null, 2.2f)
                for (x in listOf(160f, 178f, 222f, 240f)) ink.line(x, top + 14, x + (x - 200) * 0.06f, top + 28, 1.8f)
                ink.group {
                    ink.translate(244f, top + 14)
                    ink.rotate(-14f)
                    ink.rect(-8f, -2f, 16f, 46f, 3f, a, 3f)
                    ink.circle(0f, 34f, 2.8f, INK, 0f, null)
                }
            }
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
    private const val PUFF_SLEEVE = "M -8 -18 C -42 -12 -46 66 -18 94 C 0 106 28 94 32 58 C 36 20 20 -22 -8 -18 Z"
    private const val PUFF_FOREARM = "M -22 -16 C -32 14 -28 44 -15 52 Q 0 57 15 52 C 28 44 32 14 22 -16 Z"

    /** Small hand peeking out of a cuff: open with little fingers, a fist, or pointing. */
    private fun smallHand(ink: Ink, hand: Hand, y: Float) {
        when (hand) {
            Hand.fist -> ink.ellipse(0f, y + 10, 9f, 9f, PAPER, 3.2f)
            Hand.point -> { ink.ellipse(0f, y + 9, 8.5f, 8.5f, PAPER, 3.2f); ink.line(0f, y + 14, 0f, y + 30, 4f) }
            Hand.open -> {
                ink.path("M -9 ${y + 2} C -12 ${y + 12} -10 ${y + 20} -6 ${y + 26} M 9 ${y + 2} C 12 ${y + 12} 10 ${y + 20} 6 ${y + 24}", null, 3.2f)
                ink.path("M -4 ${y + 14} L -5 ${y + 26} M 0 ${y + 15} L 0 ${y + 27} M 4 ${y + 14} L 5 ${y + 25}", null, 2.2f)
            }
        }
    }

    private fun arm(ink: Ink, left: Boolean, look: CharacterLook, pose: Pose, shoulderY: Float, build: Float = 1f) = ink.group {
        val raise = if (left) pose.lArmRaise else pose.rArmRaise
        val bend = if (left) pose.lArmBend else pose.rArmBend
        val hand = if (left) pose.lHand else pose.rHand
        val sign = if (left) 1 else -1
        val robot = look.outfit == Outfit.robot
        val short = look.outfit == Outfit.tshirt || look.outfit == Outfit.dress
        val sweater = look.outfit == Outfit.sweater
        val plain = look.outfit in PLAIN_BODY
        val sx = build * when { plain -> 54f; sweater -> 86f; else -> 70f }
        ink.translate(if (left) 200 - sx else 200 + sx, shoulderY + if (plain) 8f else 0f)
        ink.rotate(sign * raise)
        if (sweater) {
            // balloon sleeve: the forearm goes underneath so no elbow joint shows
            ink.group {
                ink.translate(0f, 76f)
                ink.rotate(sign * bend)
                ink.path(PUFF_FOREARM, w = 3.6f)
                ink.path("M -13 49 Q 0 54 13 49", null, 2.4f)
                smallHand(ink, hand, 54f)
            }
            ink.path(PUFF_SLEEVE, w = 3.6f)
            return@group
        }
        when {
            robot -> ink.rect(-14f, -6f, 28f, 88f, 10f)
            plain -> ink.rect(-9f, -6f, 18f, 90f, 9f, PAPER, 3.4f)
            short -> { ink.line(0f, 0f, 0f, 84f); ink.path(SHORT_SLEEVE) }
            else -> ink.path(SLEEVE)
        }
        ink.translate(0f, 82f)
        ink.rotate(sign * bend)
        if (plain) {
            ink.rect(-8f, -6f, 16f, 62f, 8f, PAPER, 3.4f)
            smallHand(ink, hand, 54f)
            return@group
        }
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
        if (look.brows == Brows.soft && look.ears == Ears.round) softEars(ink) else ears(ink, look.ears)
        when (look.hair) {
            Hair.bob -> ink.path("M 92 200 C 80 90 150 66 200 66 C 252 66 322 90 308 200 L 292 236 L 108 236 Z")
            Hair.bun -> ink.circle(200f, 66f, 30f)
            Hair.long -> ink.path("M 96 196 C 84 96 150 70 200 70 C 252 70 318 96 304 196 L 312 300 Q 290 314 268 298 L 132 298 Q 110 314 88 300 Z")
            Hair.ponytail -> {
                ink.path("M 286 118 C 344 104 360 176 334 228 C 324 248 304 238 310 214 C 320 182 314 150 284 140 Z")
                ink.circle(294f, 126f, 9f, a, 3f)
            }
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
            Hair.short, Hair.side, Hair.ponytail -> {
                ink.path("M 104 170 C 98 96 156 70 200 72 C 248 70 304 98 296 170 C 282 128 248 110 200 110 C 156 110 118 128 104 170 Z")
                if (look.hair == Hair.side) ink.path("M 168 78 C 174 96 182 106 198 110", null, 3f)
                else ink.path("M 150 98 q 12 8 30 10 M 222 92 q 14 8 32 22", null, 2.4f)
            }
            Hair.curly -> ink.path(curlyHair, w = 3.6f)
            Hair.long -> ink.path("M 104 168 C 112 108 168 92 200 108 C 232 92 288 108 296 168 C 276 132 240 124 200 132 C 160 124 124 132 104 168 Z")
        }
        when (look.extra) {
            Extra.cap -> {
                ink.path("M 102 150 C 104 70 296 70 298 150 C 260 136 140 136 102 150 Z", a, 3.6f)
                ink.path("M 286 146 Q 344 146 362 166 Q 324 172 288 162 Z", a, 3.4f)
            }
            Extra.wrinkles -> ink.path("M 168 124 q 32 -7 64 0 M 176 136 q 24 -5 48 0 M 150 206 q 8 5 16 2 M 234 208 q 8 3 16 -2", null, 2f)
            else -> {}
        }
        if (look.extra == Extra.antenna) {
            ink.line(200f, 86f, 200f, 46f)
            ink.circle(200f, 40f, 10f, a, 4f)
        }
        face(ink, look, expression, pose, viseme, blinkK)
    }

    /** A cap of curls: little bumps along the top of the head. */
    private val curlyHair: String by lazy {
        val sb = StringBuilder()
        val n = 9
        for (i in 0..n) {
            val ang = Math.toRadians(195.0 + 150.0 * i / n)
            val x = 200 + 104 * kotlin.math.cos(ang); val y = 182 + 104 * kotlin.math.sin(ang)
            if (i == 0) sb.append("M ${x.toFloat()} ${y.toFloat()} ")
            else {
                val mid = Math.toRadians(195.0 + 150.0 * (i - 0.5) / n)
                val cx = 200 + 128 * kotlin.math.cos(mid); val cy = 182 + 128 * kotlin.math.sin(mid)
                sb.append("Q ${cx.toFloat()} ${cy.toFloat()} ${x.toFloat()} ${y.toFloat()} ")
            }
        }
        sb.append("C 270 128 130 128 ${(200 + 104 * kotlin.math.cos(Math.toRadians(195.0))).toFloat()} ${(182 + 104 * kotlin.math.sin(Math.toRadians(195.0))).toFloat()} Z")
        sb.toString()
    }

    private fun softEars(ink: Ink) {
        ink.circle(106f, 192f, 20f, PAPER, 3.6f)
        ink.path("M 104 184 Q 96 192 104 200 M 104 190 q 4 2 2 6", null, 2.4f)
        ink.circle(294f, 192f, 20f, PAPER, 3.6f)
        ink.path("M 296 184 Q 304 192 296 200 M 296 190 q -4 2 -2 6", null, 2.4f)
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
        val soft = look.brows == Brows.soft
        for (cx in listOf(if (soft) 168f else 165f, if (soft) 232f else 235f)) {
            val x = cx + lx; val y = 182 + ly
            when {
                pose.eyesClosed -> ink.path("M ${cx - 11} 188 Q $cx 196 ${cx + 11} 188", null, 3.6f)
                f.happyEyes -> ink.path("M ${cx - 11} 186 Q $cx 170 ${cx + 11} 186", null, 4.5f)
                open < 0.25f -> ink.line(cx - 9, 184f, cx + 9, 184f, 4f)
                soft -> {
                    ink.ellipse(x, y + 4, 6f * min(1.15f, f.eyeOpen), 9f * open, INK, 0f, null)
                    if (f.lid > 0) ink.line(cx - 10, y + 4 - 9f * open + f.lid * 4, cx + 10, y + 4 - 9f * open + f.lid * 4, 3f)
                }
                else -> {
                    ink.ellipse(x, y, 7.5f * min(1.15f, f.eyeOpen), 7.5f * open, INK, 0f, null)
                    if (f.lid > 0) ink.line(cx - 11, y - 7.5f * open + f.lid * 4, cx + 11, y - 7.5f * open + f.lid * 4, 3.5f)
                }
            }
        }
        if (soft) {
            softBrow(ink, 166f, f.browL, f.browTiltL, -1)
            softBrow(ink, 234f, f.browR, f.browTiltR, 1)
        } else {
            brow(ink, 165f, f.browL, f.browTiltL, -1)
            brow(ink, 235f, f.browR, f.browTiltR, 1)
        }
        if (look.nose) ink.path("M 205 200 Q 194 199 195 207 Q 197 213 206 211", null, 3.2f)
        if (look.glasses != Glasses.none) {
            if (look.glasses == Glasses.round) { ink.circle(165f, 182f, 22f, null, 3.5f); ink.circle(235f, 182f, 22f, null, 3.5f) }
            else { ink.rect(141f, 164f, 48f, 36f, 6f, null, 3.5f); ink.rect(211f, 164f, 48f, 36f, 6f, null, 3.5f) }
            ink.path("M 187 180 Q 200 172 213 180", null, 3.5f)
        }
        ink.group {
            ink.translate(200f, if (soft) 234f else 230f)
            if (soft) ink.scale(0.72f)
            if (viseme != Viseme.X) visemeMouth(ink, viseme) else exprMouth(ink, f.mouth)
        }
        if (look.extra == Extra.mustache) {
            ink.path("M 200 214 C 186 204 168 208 164 222 C 178 218 190 220 200 216 C 210 220 222 218 236 222 C 232 208 214 204 200 214 Z", INK, 0f, null)
        }
        if (look.extra == Extra.beard) ink.path("M 130 220 Q 140 290 200 292 Q 260 290 270 220", null, 4f)
    }

    /** Thick, rounded, outlined brows. */
    private fun softBrow(ink: Ink, cx: Float, raise: Float, tilt: Float, mirror: Int) = ink.group {
        ink.translate(cx, 146 - raise)
        ink.rotate(tilt * mirror)
        ink.path("M -25 8 C -19 -12 19 -12 25 8 C 26 12 22 13 18 10 C 9 2 -9 2 -18 10 C -22 13 -26 12 -25 8 Z", PAPER, 3.4f)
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
