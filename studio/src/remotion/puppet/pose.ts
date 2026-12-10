import type {Action, Expression} from '../../shared/types';

/** Arm angles in degrees. raise: 0 = hanging down, 90 = straight out sideways, 180 = straight up.
 *  bend: elbow bend, positive folds the forearm up/in towards the head. Same meaning for both arms. */
export interface Pose {
  lArm: [number, number]; // viewer's left
  rArm: [number, number]; // viewer's right
  headTilt: number;       // degrees
  lookX: number;          // -1..1 pupils
  lookY: number;          // -1..1
  bodyY: number;          // px, negative = up (jump)
  bodyX: number;          // px, sideways shift
  bodyTilt: number;       // degrees
  lLeg: number;           // degrees of swing
  rLeg: number;
  squash: number;         // 1 = normal; <1 squashed, >1 stretched
  rHand: 'open' | 'point' | 'fist';
  lHand: 'open' | 'point' | 'fist';
}

export const REST: Pose = {
  lArm: [12, 8], rArm: [12, 8], headTilt: 0, lookX: 0, lookY: 0, bodyY: 0, bodyX: 0, bodyTilt: 0,
  lLeg: 0, rLeg: 0, squash: 1, rHand: 'open', lHand: 'open',
};

const TAU = Math.PI * 2;
const s = (t: number, hz: number, phase = 0) => Math.sin(t * TAU * hz + phase);
const clamp01 = (x: number) => Math.max(0, Math.min(1, x));
const ease = (x: number) => { const c = clamp01(x); return c * c * (3 - 2 * c); };
/** Ramp from 0 to 1 over `dur` seconds starting at t0. */
const ramp = (t: number, t0: number, dur: number) => ease((t - t0) / dur);

export function mixPose(a: Pose, b: Pose, k: number): Pose {
  const m = (x: number, y: number) => x + (y - x) * k;
  return {
    lArm: [m(a.lArm[0], b.lArm[0]), m(a.lArm[1], b.lArm[1])],
    rArm: [m(a.rArm[0], b.rArm[0]), m(a.rArm[1], b.rArm[1])],
    headTilt: m(a.headTilt, b.headTilt), lookX: m(a.lookX, b.lookX), lookY: m(a.lookY, b.lookY),
    bodyY: m(a.bodyY, b.bodyY), bodyX: m(a.bodyX, b.bodyX), bodyTilt: m(a.bodyTilt, b.bodyTilt),
    lLeg: m(a.lLeg, b.lLeg), rLeg: m(a.rLeg, b.rLeg), squash: m(a.squash, b.squash),
    rHand: k < 0.5 ? a.rHand : b.rHand, lHand: k < 0.5 ? a.lHand : b.lHand,
  };
}

/** Breathing and a tiny sway, layered on every pose so characters never freeze. */
function alive(p: Pose, t: number, seed: number): Pose {
  return {
    ...p,
    bodyY: p.bodyY + s(t, 0.35, seed) * 2.2,
    headTilt: p.headTilt + s(t, 0.21, seed + 1) * 1.6,
    lArm: [p.lArm[0] + s(t, 0.35, seed + 2) * 1.5, p.lArm[1]],
    rArm: [p.rArm[0] + s(t, 0.35, seed + 3) * 1.5, p.rArm[1]],
  };
}

/** The target pose of an action at time t (seconds since the scene started). */
export function actionPose(action: Action, t: number, speaking: boolean, seed = 0): Pose {
  const enter = ramp(t, 0, 0.35); // ease into the action from rest
  let p: Pose = REST;
  switch (action) {
    case 'idle':
      p = speaking ? talkGesture(t, seed) : {...REST};
      break;
    case 'explain':
      p = talkGesture(t, seed, 1.6);
      break;
    case 'wave': {
      const w = s(t, 2.2);
      p = {...REST, rArm: [112 + w * 8, 58 + w * 22], headTilt: -4, rHand: 'open', bodyTilt: -2};
      break;
    }
    case 'point':
      p = {...REST, rArm: [100, -6], rHand: 'point', lookX: 0.8, headTilt: -5, bodyTilt: -3,
        lArm: [14, 20]};
      break;
    case 'think':
      p = {...REST, rArm: [-12, 200], rHand: 'fist', lArm: [-14, -78], lookX: -0.6, lookY: -0.8,
        headTilt: 7 + s(t, 0.3) * 2};
      break;
    case 'scratchHead': {
      const sc = s(t, 4);
      p = {...REST, rArm: [140, 62 + sc * 8], lArm: [12, 8], headTilt: 9, lookY: -0.4, lookX: 0.4};
      break;
    }
    case 'shrug': {
      const k = 0.5 + 0.5 * s(t, 0.6, -Math.PI / 2);
      p = {...REST, lArm: [55 + 10 * k, 75], rArm: [55 + 10 * k, 75], headTilt: 8 * k,
        bodyY: -6 * k, lookY: -0.3};
      break;
    }
    case 'jump': {
      const cycle = (t % 1.1) / 1.1;
      const air = cycle < 0.55 ? Math.sin((cycle / 0.55) * Math.PI) : 0;
      const crouch = cycle >= 0.55 && cycle < 0.75 ? Math.sin(((cycle - 0.55) / 0.2) * Math.PI) : 0;
      p = {...REST, bodyY: -air * 90 + crouch * 10, squash: 1 + air * 0.06 - crouch * 0.08,
        lArm: [60 + air * 90, 30], rArm: [60 + air * 90, 30], lLeg: -air * 12, rLeg: air * 12,
        lookY: -0.4};
      break;
    }
    case 'celebrate': {
      const b = Math.abs(s(t, 1.6));
      p = {...REST, lArm: [122, 34 + b * 10], rArm: [122, 34 + b * 10], bodyY: -b * 26, squash: 1 + b * 0.03,
        lHand: 'fist', rHand: 'fist'};
      break;
    }
    case 'laugh': {
      const b = Math.abs(s(t, 3.2));
      p = {...REST, lArm: [-6, -82], rArm: [-6, -82], bodyY: -b * 8, headTilt: -6 + b * 4, squash: 1 - b * 0.03,
        bodyTilt: s(t, 0.8) * 3};
      break;
    }
    case 'surprised':
      p = {...REST, lArm: [118, 34], rArm: [118, 34], bodyY: -10 * ramp(t, 0, 0.15), lookY: -0.2,
        squash: 1.04};
      break;
    case 'walk': {
      const w = s(t, 1.7);
      p = {...REST, lLeg: w * 22, rLeg: -w * 22, lArm: [14 - w * 18, 10], rArm: [14 + w * 18, 10],
        bodyY: -Math.abs(w) * 6, bodyX: 0};
      break;
    }
    case 'lookUp':
      p = {...REST, lookY: -1, lookX: 0.2, headTilt: -10, rArm: [95, 55], rHand: 'point'};
      break;
    case 'sad':
      p = {...REST, lArm: [4, 2], rArm: [4, 2], headTilt: 10, bodyY: 6, lookY: 0.8, squash: 0.97};
      break;
  }
  return alive(mixPose(REST, p, enter), t, seed);
}

/** Natural hand movement while talking: alternating beats, never mechanical. */
function talkGesture(t: number, seed: number, energy = 1): Pose {
  const a = s(t, 0.55, seed), b = s(t, 0.42, seed + 2.1), c = Math.max(0, s(t, 1.3, seed));
  return {
    ...REST,
    rArm: [30 + 22 * energy * (0.5 + 0.5 * a), 70 + 30 * b * energy],
    lArm: [20 + 14 * energy * (0.5 + 0.5 * b), 40 + 25 * c * energy],
    headTilt: 3 * a, lookX: 0.15 * b,
  };
}

export const WALK_IN = 1.8; // seconds a walk-in takes

/** A walk is a walk-in: the character arrives at its mark. Returns an x offset in stage widths. */
export function actionTravel(action: Action, t: number): number {
  return action === 'walk' ? -(1 - ease(t / WALK_IN)) * 0.16 : 0;
}

/** After arriving, a walking character goes on with talking or idling. */
export function effectiveAction(action: Action, t: number, speaking: boolean): Action {
  if (action === 'walk' && t > WALK_IN) return speaking ? 'explain' : 'idle';
  return action;
}

export interface Face {
  browL: number;  // brow raise in px (positive = up)
  browR: number;
  browTiltL: number; // degrees, positive = inner end up (worried)
  browTiltR: number;
  eyeOpen: number;   // 1 = dot, 0 = closed line
  lid: number;       // 0..1 heavy lid line (tired)
  happyEyes: boolean; // ^ ^ eyes
  mouth: 'smile' | 'frown' | 'flat' | 'o' | 'grin' | 'wavy' | 'smirk';
}

export const FACES: Record<Expression, Face> = {
  neutral:   {browL: 0, browR: 0, browTiltL: 0, browTiltR: 0, eyeOpen: 1, lid: 0, happyEyes: false, mouth: 'smile'},
  happy:     {browL: 4, browR: 4, browTiltL: 0, browTiltR: 0, eyeOpen: 1, lid: 0, happyEyes: false, mouth: 'grin'},
  laughing:  {browL: 6, browR: 6, browTiltL: 0, browTiltR: 0, eyeOpen: 1, lid: 0, happyEyes: true, mouth: 'grin'},
  sad:       {browL: 2, browR: 2, browTiltL: 16, browTiltR: 16, eyeOpen: 0.9, lid: 0.2, happyEyes: false, mouth: 'frown'},
  surprised: {browL: 12, browR: 12, browTiltL: 0, browTiltR: 0, eyeOpen: 1.25, lid: 0, happyEyes: false, mouth: 'o'},
  worried:   {browL: 5, browR: 5, browTiltL: 18, browTiltR: 18, eyeOpen: 1.1, lid: 0, happyEyes: false, mouth: 'wavy'},
  thinking:  {browL: 7, browR: -2, browTiltL: 0, browTiltR: -8, eyeOpen: 1, lid: 0, happyEyes: false, mouth: 'smirk'},
  angry:     {browL: -4, browR: -4, browTiltL: -20, browTiltR: -20, eyeOpen: 1, lid: 0, happyEyes: false, mouth: 'frown'},
  tired:     {browL: -1, browR: -1, browTiltL: 4, browTiltR: 4, eyeOpen: 0.85, lid: 0.7, happyEyes: false, mouth: 'flat'},
  curious:   {browL: 9, browR: 2, browTiltL: 0, browTiltR: 0, eyeOpen: 1.1, lid: 0, happyEyes: false, mouth: 'smile'},
};

/** Deterministic blinking: every ~3–5 s, 0.12 s long. Returns eye openness multiplier. */
export function blink(t: number, seed: number): number {
  const period = 3.4 + (seed % 1.5);
  const local = (t + seed * 0.77) % period;
  if (local < 0.12) return Math.abs(1 - local / 0.06) * 0.9 + 0.1 * (local / 0.12);
  return 1;
}
