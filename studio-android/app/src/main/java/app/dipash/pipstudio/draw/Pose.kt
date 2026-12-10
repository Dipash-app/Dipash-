package app.dipash.pipstudio.draw

import app.dipash.pipstudio.model.Action
import app.dipash.pipstudio.model.Expression
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

// A port of studio/src/remotion/puppet/pose.ts.

enum class Hand { open, point, fist }

/** Arm angles in degrees. raise: 0 = hanging down, 90 = straight out sideways, 180 = straight up.
 *  bend: elbow bend, positive folds the forearm up/in towards the head. */
data class Pose(
    val lArmRaise: Float = 12f, val lArmBend: Float = 8f,
    val rArmRaise: Float = 12f, val rArmBend: Float = 8f,
    val headTilt: Float = 0f,
    val lookX: Float = 0f, val lookY: Float = 0f,
    val bodyY: Float = 0f, val bodyX: Float = 0f, val bodyTilt: Float = 0f,
    val lLeg: Float = 0f, val rLeg: Float = 0f,
    val squash: Float = 1f,
    val rHand: Hand = Hand.open, val lHand: Hand = Hand.open,
    /** Sitting on a chair (legs forward, body lowered). */
    val seated: Boolean = false,
    /** A table in front, covering the legs. */
    val atTable: Boolean = false,
    /** Sitting up in bed, blanket over the legs. */
    val inBed: Boolean = false,
    val eyesClosed: Boolean = false,
)

val REST = Pose()

private const val TAU = PI * 2
private fun s(t: Double, hz: Double, phase: Double = 0.0) = sin(t * TAU * hz + phase).toFloat()
private fun clamp01(x: Double) = max(0.0, min(1.0, x))
fun ease(x: Double): Double { val c = clamp01(x); return c * c * (3 - 2 * c) }
private fun ramp(t: Double, t0: Double, dur: Double) = ease((t - t0) / dur).toFloat()

fun mixPose(a: Pose, b: Pose, k: Float): Pose {
    fun m(x: Float, y: Float) = x + (y - x) * k
    return Pose(
        m(a.lArmRaise, b.lArmRaise), m(a.lArmBend, b.lArmBend), m(a.rArmRaise, b.rArmRaise), m(a.rArmBend, b.rArmBend),
        m(a.headTilt, b.headTilt), m(a.lookX, b.lookX), m(a.lookY, b.lookY),
        m(a.bodyY, b.bodyY), m(a.bodyX, b.bodyX), m(a.bodyTilt, b.bodyTilt),
        m(a.lLeg, b.lLeg), m(a.rLeg, b.rLeg), m(a.squash, b.squash),
        if (k < 0.5f) a.rHand else b.rHand, if (k < 0.5f) a.lHand else b.lHand,
        b.seated, b.atTable, b.inBed, b.eyesClosed,
    )
}

/** Breathing and a tiny sway on every pose, so characters never freeze. */
private fun alive(p: Pose, t: Double, seed: Double) = p.copy(
    bodyY = p.bodyY + s(t, 0.35, seed) * 2.2f,
    headTilt = p.headTilt + s(t, 0.21, seed + 1) * 1.6f,
    lArmRaise = p.lArmRaise + s(t, 0.35, seed + 2) * 1.5f,
    rArmRaise = p.rArmRaise + s(t, 0.35, seed + 3) * 1.5f,
)

/** The pose of an action at time t (seconds since the scene started). */
fun actionPose(action: Action, t: Double, speaking: Boolean, seed: Double = 0.0): Pose {
    val enter = ramp(t, 0.0, 0.35)
    val p: Pose = when (action) {
        Action.idle -> if (speaking) talkGesture(t, seed) else REST
        Action.explain -> talkGesture(t, seed, 1.6f)
        Action.wave -> { val w = s(t, 2.2); REST.copy(rArmRaise = 112 + w * 8, rArmBend = 58 + w * 22, headTilt = -4f, bodyTilt = -2f) }
        Action.point -> REST.copy(rArmRaise = 100f, rArmBend = -6f, rHand = Hand.point, lookX = 0.8f, headTilt = -5f, bodyTilt = -3f,
            lArmRaise = 14f, lArmBend = 20f)
        Action.think -> REST.copy(rArmRaise = -12f, rArmBend = 200f, rHand = Hand.fist, lArmRaise = -14f, lArmBend = -78f,
            lookX = -0.6f, lookY = -0.8f, headTilt = 7 + s(t, 0.3) * 2)
        Action.scratchHead -> { val sc = s(t, 4.0); REST.copy(rArmRaise = 140f, rArmBend = 62 + sc * 8, headTilt = 9f, lookY = -0.4f, lookX = 0.4f) }
        Action.shrug -> {
            val k = 0.5f + 0.5f * s(t, 0.6, -PI / 2)
            REST.copy(lArmRaise = 55 + 10 * k, lArmBend = 75f, rArmRaise = 55 + 10 * k, rArmBend = 75f, headTilt = 8 * k, bodyY = -6 * k, lookY = -0.3f)
        }
        Action.jump -> {
            val cycle = (t % 1.1) / 1.1
            val air = if (cycle < 0.55) sin((cycle / 0.55) * PI).toFloat() else 0f
            val crouch = if (cycle >= 0.55 && cycle < 0.75) sin(((cycle - 0.55) / 0.2) * PI).toFloat() else 0f
            REST.copy(bodyY = -air * 90 + crouch * 10, squash = 1 + air * 0.06f - crouch * 0.08f,
                lArmRaise = 60 + air * 90, lArmBend = 30f, rArmRaise = 60 + air * 90, rArmBend = 30f, lLeg = -air * 12, rLeg = air * 12, lookY = -0.4f)
        }
        Action.celebrate -> {
            val b = abs(s(t, 1.6))
            REST.copy(lArmRaise = 122f, lArmBend = 34 + b * 10, rArmRaise = 122f, rArmBend = 34 + b * 10, bodyY = -b * 26, squash = 1 + b * 0.03f,
                lHand = Hand.fist, rHand = Hand.fist)
        }
        Action.laugh -> {
            val b = abs(s(t, 3.2))
            REST.copy(lArmRaise = -6f, lArmBend = -82f, rArmRaise = -6f, rArmBend = -82f, bodyY = -b * 8, headTilt = -6 + b * 4,
                squash = 1 - b * 0.03f, bodyTilt = s(t, 0.8) * 3)
        }
        Action.surprised -> REST.copy(lArmRaise = 118f, lArmBend = 34f, rArmRaise = 118f, rArmBend = 34f, bodyY = -10 * ramp(t, 0.0, 0.15),
            lookY = -0.2f, squash = 1.04f)
        Action.walk -> {
            val w = s(t, 1.7)
            REST.copy(lLeg = w * 22, rLeg = -w * 22, lArmRaise = 14 - w * 18, lArmBend = 10f, rArmRaise = 14 + w * 18, rArmBend = 10f, bodyY = -abs(w) * 6)
        }
        Action.lookUp -> REST.copy(lookY = -1f, lookX = 0.2f, headTilt = -10f, rArmRaise = 95f, rArmBend = 55f, rHand = Hand.point)
        Action.sad -> REST.copy(lArmRaise = 4f, lArmBend = 2f, rArmRaise = 4f, rArmBend = 2f, headTilt = 10f, bodyY = 6f, lookY = 0.8f, squash = 0.97f)
        // with someone (drawn facing right, toward the target; the stage flips it when the target is on the left)
        Action.tickle -> {
            val w = s(t, 7.0); val w2 = s(t, 7.0, 1.6)
            REST.copy(rArmRaise = 92 + w * 6, rArmBend = -8 + w * 14, lArmRaise = -58 + w2 * 6, lArmBend = -30 + w2 * 12,
                bodyTilt = 6f, headTilt = -4f, lookX = 0.8f, lookY = 0.2f)
        }
        Action.hug -> REST.copy(rArmRaise = 82f, rArmBend = 46f, lArmRaise = -70f, lArmBend = -36f, bodyTilt = 5f, headTilt = 6f, lookX = 0.6f)
        Action.shoulder -> REST.copy(rArmRaise = 98f, rArmBend = 8f, lookX = 0.7f, headTilt = 3f)
        Action.whisper -> REST.copy(rArmRaise = 138f, rArmBend = 118f, bodyTilt = 9f, headTilt = 10f, lookX = 0.9f)
        Action.highFive -> REST.copy(rArmRaise = 150f + s(t, 1.0) * 4, rArmBend = -12f, lookX = 0.7f, lookY = -0.4f, bodyTilt = 3f)
        Action.give -> REST.copy(rArmRaise = 76f, rArmBend = -4f, rHand = Hand.fist, lookX = 0.8f, bodyTilt = 3f)
        Action.pointAt -> REST.copy(rArmRaise = 96f, rArmBend = -6f, rHand = Hand.point, lookX = 0.9f, headTilt = -3f)
        Action.talkTo -> talkGesture(t, seed, 1.3f).copy(lookX = 0.7f, headTilt = 2f)
        // reactions and places
        Action.wriggle -> {
            val w = s(t, 3.2)
            REST.copy(bodyTilt = w * 9, headTilt = -w * 8, lArmRaise = 36 + abs(w) * 26, lArmBend = 96f, rArmRaise = 36 + abs(s(t, 3.2, 1.0)) * 26,
                rArmBend = 96f, bodyY = -abs(w) * 8, squash = 1 - abs(w) * 0.03f, lLeg = w * 8, rLeg = -w * 8)
        }
        Action.sit -> (if (speaking) talkGesture(t, seed, 0.8f) else REST).copy(seated = true)
        Action.atTable -> (if (speaking) talkGesture(t, seed, 0.8f) else REST.copy(lArmRaise = 24f, lArmBend = 64f, rArmRaise = 24f, rArmBend = 64f))
            .copy(seated = true, atTable = true)
        Action.inBed -> (if (speaking) talkGesture(t, seed, 0.8f) else REST.copy(lArmRaise = 18f, lArmBend = 40f, rArmRaise = 18f, rArmBend = 40f))
            .copy(inBed = true)
        Action.sleep -> REST.copy(inBed = true, eyesClosed = true, headTilt = 12 + s(t, 0.25) * 2, lArmRaise = 14f, lArmBend = 30f, rArmRaise = 14f, rArmBend = 30f)
        Action.write -> REST.copy(seated = true, atTable = true, rArmRaise = 30 + s(t, 2.0) * 3, rArmBend = 74f, lArmRaise = 26f, lArmBend = 66f,
            rHand = Hand.fist, headTilt = 8f, lookY = 0.9f)
        Action.coverFace -> REST.copy(rArmRaise = -14f, rArmBend = 196f, lArmRaise = -14f, lArmBend = 196f, headTilt = 6 + s(t, 1.5) * 2, lookY = 0.6f)
        Action.phoneCall -> (if (speaking) talkGesture(t, seed, 0.8f) else REST).copy(rArmRaise = 142f, rArmBend = 150f, rHand = Hand.fist, headTilt = -6f)
        Action.mirror -> REST.copy(lookX = 0.9f, headTilt = 4f)
    }
    return alive(mixPose(REST, p, enter), t, seed)
}

/** Natural hand movement while talking: alternating beats, never mechanical. */
private fun talkGesture(t: Double, seed: Double, energy: Float = 1f): Pose {
    val a = s(t, 0.55, seed); val b = s(t, 0.42, seed + 2.1); val c = max(0f, s(t, 1.3, seed))
    return REST.copy(
        rArmRaise = 30 + 22 * energy * (0.5f + 0.5f * a), rArmBend = 70 + 30 * b * energy,
        lArmRaise = 20 + 14 * energy * (0.5f + 0.5f * b), lArmBend = 40 + 25 * c * energy,
        headTilt = 3 * a, lookX = 0.15f * b,
    )
}

const val WALK_IN = 1.8

/** A walk is a walk-in: the character arrives at its mark. Returns an x offset in stage widths. */
fun actionTravel(action: Action, t: Double): Float = if (action == Action.walk) (-(1 - ease(t / WALK_IN)) * 0.16).toFloat() else 0f

/** After arriving, a walking character goes on talking or idling. */
fun effectiveAction(action: Action, t: Double, speaking: Boolean): Action =
    if (action == Action.walk && t > WALK_IN) (if (speaking) Action.explain else Action.idle) else action

enum class MouthShape { smile, frown, flat, o, grin, wavy, smirk }

data class Face(
    val browL: Float, val browR: Float,
    /** Degrees, positive = inner end up (worried). */
    val browTiltL: Float, val browTiltR: Float,
    val eyeOpen: Float, val lid: Float, val happyEyes: Boolean, val mouth: MouthShape,
)

val FACES: Map<Expression, Face> = mapOf(
    Expression.neutral to Face(0f, 0f, 0f, 0f, 1f, 0f, false, MouthShape.smile),
    Expression.happy to Face(4f, 4f, 0f, 0f, 1f, 0f, false, MouthShape.grin),
    Expression.laughing to Face(6f, 6f, 0f, 0f, 1f, 0f, true, MouthShape.grin),
    Expression.sad to Face(2f, 2f, 16f, 16f, 0.9f, 0.2f, false, MouthShape.frown),
    Expression.surprised to Face(12f, 12f, 0f, 0f, 1.25f, 0f, false, MouthShape.o),
    Expression.worried to Face(5f, 5f, 18f, 18f, 1.1f, 0f, false, MouthShape.wavy),
    Expression.thinking to Face(7f, -2f, 0f, -8f, 1f, 0f, false, MouthShape.smirk),
    Expression.angry to Face(-4f, -4f, -20f, -20f, 1f, 0f, false, MouthShape.frown),
    Expression.tired to Face(-1f, -1f, 4f, 4f, 0.85f, 0.7f, false, MouthShape.flat),
    Expression.curious to Face(9f, 2f, 0f, 0f, 1.1f, 0f, false, MouthShape.smile),
)

/** Deterministic blinking: every ~3–5 s, 0.12 s long. Returns an eye openness multiplier. */
fun blink(t: Double, seed: Double): Float {
    val period = 3.4 + (seed % 1.5)
    val local = (t + seed * 0.77) % period
    if (local < 0.12) return (abs(1 - local / 0.06) * 0.9 + 0.1 * (local / 0.12)).toFloat()
    return 1f
}
