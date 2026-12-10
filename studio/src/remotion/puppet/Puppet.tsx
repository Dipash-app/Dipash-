import React from 'react';
import type {CharacterLook, Expression, Viseme} from '../../shared/types';
import {FACES, type Pose} from './pose';

/** Ink settings: black line art on white, one accent colour. */
const INK = '#141414';
const PAPER = '#FFFFFF';
const W = 5;            // main line width
const DARK = '#1E1E1E'; // inside of open mouths

export const PUPPET_VIEWBOX = {w: 400, h: 660};

interface Props {
  look: CharacterLook;
  pose: Pose;
  expression: Expression;
  viseme: Viseme;        // 'X' when not speaking
  blinkK: number;        // 1 open, 0 closed
  style?: React.CSSProperties;
}

const stroke = {stroke: INK, strokeWidth: W, strokeLinecap: 'round' as const, strokeLinejoin: 'round' as const};

/** A whole character as an SVG. Feet stand on the bottom edge, centred. */
export const Puppet: React.FC<Props> = ({look, pose, expression, viseme, blinkK, style}) => {
  const hs = look.headSize * 1.14;
  const legLen = 104 * look.height;
  const hipY = 620 - legLen - 18;
  const torsoTop = hipY - 175;
  const shoulderY = torsoTop + 30;
  const headCy = torsoTop - 108 * hs + 12;

  return (
    <svg viewBox={`0 0 ${PUPPET_VIEWBOX.w} ${PUPPET_VIEWBOX.h}`} style={{overflow: 'visible', ...style}}>
      <g transform={`translate(${pose.bodyX} ${pose.bodyY})`}>
        {/* squash & tilt around the feet */}
        <g transform={`translate(200 620) rotate(${pose.bodyTilt}) scale(${2 - pose.squash} ${pose.squash}) translate(-200 -620)`}>
          <Legs look={look} hipY={hipY} pose={pose} />
          <Torso look={look} top={torsoTop} hipY={hipY} />
          <Arm side="L" look={look} pose={pose} shoulderY={shoulderY} />
          <Arm side="R" look={look} pose={pose} shoulderY={shoulderY} />
          <g transform={`rotate(${pose.headTilt} 200 ${torsoTop + 10})`}>
            <Head look={look} cy={headCy} pose={pose} expression={expression} viseme={viseme} blinkK={blinkK} />
          </g>
          <Collar look={look} top={torsoTop} />
        </g>
      </g>
    </svg>
  );
};

/* ---------------------------------- legs ---------------------------------- */

const Legs: React.FC<{look: CharacterLook; hipY: number; pose: Pose}> = ({look, hipY, pose}) => {
  const leg = (x: number, swing: number, key: string) => {
    const len = 620 - 16 - hipY;
    const robot = look.outfit === 'robot';
    return (
      <g key={key} transform={`rotate(${swing} ${x} ${hipY})`}>
        {robot ? (
          <rect x={x - 9} y={hipY} width={18} height={len} rx={6} fill={PAPER} {...stroke} />
        ) : (
          <line x1={x} y1={hipY} x2={x} y2={hipY + len} {...stroke} />
        )}
        {/* white sneaker */}
        <path d={`M ${x - 18} ${hipY + len + 14} Q ${x - 20} ${hipY + len - 2} ${x - 4} ${hipY + len - 2}
                 L ${x + 6} ${hipY + len - 2} Q ${x + 26} ${hipY + len} ${x + 27} ${hipY + len + 12}
                 Q ${x + 27} ${hipY + len + 17} ${x + 20} ${hipY + len + 17} L ${x - 13} ${hipY + len + 17}
                 Q ${x - 18} ${hipY + len + 17} ${x - 18} ${hipY + len + 14} Z`}
          fill={PAPER} {...stroke} strokeWidth={4} />
        <line x1={x - 17} y1={hipY + len + 11} x2={x + 26} y2={hipY + len + 11} {...stroke} strokeWidth={2.5} />
      </g>
    );
  };
  const spread = look.outfit === 'dress' ? 22 : 26;
  return <g>{leg(200 - spread, pose.lLeg, 'l')}{leg(200 + spread, pose.rLeg, 'r')}</g>;
};

/* ---------------------------------- torso --------------------------------- */

const Torso: React.FC<{look: CharacterLook; top: number; hipY: number}> = ({look, top, hipY}) => {
  const bottom = hipY + 12;
  const a = look.accent;
  switch (look.outfit) {
    case 'dress':
      return (
        <g>
          <path d={`M 160 ${top + 6} Q 128 ${top + 14} 130 ${top + 50} L 104 ${bottom + 14}
                   Q 200 ${bottom + 34} 296 ${bottom + 14} L 270 ${top + 50} Q 272 ${top + 14} 240 ${top + 6} Z`}
            fill={PAPER} {...stroke} />
          <path d={`M 120 ${bottom - 18} Q 200 ${bottom + 2} 280 ${bottom - 18}`} fill="none" {...stroke} strokeWidth={2.5} />
          {/* accent bow */}
          <path d={`M 200 ${top + 32} l -16 -9 l 0 18 Z M 200 ${top + 32} l 16 -9 l 0 18 Z`} fill={a} {...stroke} strokeWidth={3} />
        </g>
      );
    case 'robot':
      return (
        <g>
          <rect x={122} y={top + 2} width={156} height={bottom - top - 4} rx={22} fill={PAPER} {...stroke} />
          <rect x={160} y={top + 40} width={80} height={56} rx={10} fill="none" {...stroke} strokeWidth={3.5} />
          <circle cx={182} cy={top + 68} r={7} fill={a} {...stroke} strokeWidth={3} />
          <line x1={202} y1={top + 60} x2={226} y2={top + 60} {...stroke} strokeWidth={3} />
          <line x1={202} y1={top + 76} x2={220} y2={top + 76} {...stroke} strokeWidth={3} />
        </g>
      );
    case 'labcoat':
      return (
        <g>
          <path d={`M 150 ${top + 4} Q 118 ${top + 12} 116 ${top + 44} L 108 ${bottom + 18}
                   L 292 ${bottom + 18} L 284 ${top + 44} Q 282 ${top + 12} 250 ${top + 4} Z`}
            fill={PAPER} {...stroke} />
          <path d={`M 172 ${top + 6} L 196 ${top + 92} L 200 ${bottom + 18} M 228 ${top + 6} L 204 ${top + 92}`}
            fill="none" {...stroke} strokeWidth={3.5} />
          <path d={`M 200 ${top + 22} l -7 10 l 7 40 l 7 -40 Z`} fill={a} {...stroke} strokeWidth={3} />
          <rect x={232} y={top + 92} width={30} height={22} rx={3} fill="none" {...stroke} strokeWidth={3} />
          <line x1={242} y1={top + 86} x2={242} y2={top + 100} stroke={a} strokeWidth={4} strokeLinecap="round" />
        </g>
      );
    case 'hoodie':
      return (
        <g>
          <path d={`M 150 ${top + 4} Q 116 ${top + 12} 114 ${top + 44} L 112 ${bottom - 6}
                   Q 112 ${bottom + 6} 126 ${bottom + 6} L 274 ${bottom + 6} Q 288 ${bottom + 6} 288 ${bottom - 6}
                   L 286 ${top + 44} Q 284 ${top + 12} 250 ${top + 4} Z`} fill={PAPER} {...stroke} />
          <path d={`M 150 ${bottom - 52} L 250 ${bottom - 52} L 240 ${bottom - 14} L 160 ${bottom - 14} Z`}
            fill="none" {...stroke} strokeWidth={3} />
          <line x1={186} y1={top + 14} x2={184} y2={top + 56} stroke={a} strokeWidth={4} strokeLinecap="round" />
          <line x1={214} y1={top + 14} x2={216} y2={top + 56} stroke={a} strokeWidth={4} strokeLinecap="round" />
        </g>
      );
    case 'tshirt':
      return (
        <g>
          <path d={`M 156 ${top + 4} Q 124 ${top + 12} 122 ${top + 44} L 120 ${bottom}
                   L 280 ${bottom} L 278 ${top + 44} Q 276 ${top + 12} 244 ${top + 4} Z`} fill={PAPER} {...stroke} />
          <line x1={122} y1={top + 92} x2={278} y2={top + 92} stroke={a} strokeWidth={7} />
        </g>
      );
    default: // oversized turtleneck
      return (
        <g>
          <path d={`M 152 ${top + 4} Q 116 ${top + 10} 114 ${top + 44} L 108 ${bottom - 10}
                   Q 108 ${bottom + 4} 124 ${bottom + 4} L 276 ${bottom + 4} Q 292 ${bottom + 4} 292 ${bottom - 10}
                   L 286 ${top + 44} Q 284 ${top + 10} 248 ${top + 4} Z`} fill={PAPER} {...stroke} />
          {/* ribbed hem */}
          <path d={`M 110 ${bottom - 16} Q 200 ${bottom - 10} 290 ${bottom - 16}`} fill="none" {...stroke} strokeWidth={2.5} />
          {[140, 170, 200, 230, 260].map((x) => (
            <line key={x} x1={x} y1={bottom - 12} x2={x} y2={bottom + 1} {...stroke} strokeWidth={2} />
          ))}
        </g>
      );
  }
};

/** The collar goes on top of the head's chin. Pip's red-orange tab with one dot sits at the viewer's right. */
const Collar: React.FC<{look: CharacterLook; top: number}> = ({look, top}) => {
  const a = look.accent;
  if (look.outfit === 'turtleneck') {
    return (
      <g>
        <rect x={158} y={top - 18} width={84} height={30} rx={12} fill={PAPER} {...stroke} />
        {[172, 186, 200, 214, 228].map((x) => (
          <line key={x} x1={x} y1={top - 12} x2={x} y2={top + 6} {...stroke} strokeWidth={2} />
        ))}
        <rect x={229} y={top - 10} width={18} height={18} rx={3} fill={a} {...stroke} strokeWidth={3} />
        <circle cx={238} cy={top - 1} r={2.6} fill={PAPER} />
      </g>
    );
  }
  if (look.extra === 'bowtie') {
    return <path d={`M 200 ${top} l -20 -11 l 0 22 Z M 200 ${top} l 20 -11 l 0 22 Z`} fill={a} {...stroke} strokeWidth={3} />;
  }
  if (look.outfit === 'hoodie') {
    return <path d={`M 150 ${top + 4} Q 200 ${top + 34} 250 ${top + 4}`} fill="none" {...stroke} />;
  }
  if (look.outfit === 'robot') {
    return <rect x={178} y={top - 14} width={44} height={18} rx={4} fill={PAPER} {...stroke} strokeWidth={4} />;
  }
  return null;
};

/* ----------------------------------- arms --------------------------------- */

const Arm: React.FC<{side: 'L' | 'R'; look: CharacterLook; pose: Pose; shoulderY: number}> = (
  {side, look, pose, shoulderY},
) => {
  const [raise, bend] = side === 'L' ? pose.lArm : pose.rArm;
  const hand = side === 'L' ? pose.lHand : pose.rHand;
  const sign = side === 'L' ? 1 : -1;
  const sx = side === 'L' ? 130 : 270;
  const robot = look.outfit === 'robot';
  const short = look.outfit === 'tshirt' || look.outfit === 'dress';
  return (
    <g transform={`translate(${sx} ${shoulderY}) rotate(${sign * raise})`}>
      {/* puffed upper sleeve */}
      {robot ? (
        <rect x={-14} y={-6} width={28} height={88} rx={10} fill={PAPER} {...stroke} />
      ) : short ? (
        <>
          <line x1={0} y1={0} x2={0} y2={84} {...stroke} />
          <path d="M -24 -8 Q 0 -22 24 -8 L 20 34 Q 0 42 -20 34 Z" fill={PAPER} {...stroke} />
        </>
      ) : (
        <path d="M -4 -14 C -34 -10 -36 70 -6 88 C 6 94 30 80 28 50 C 26 14 22 -16 -4 -14 Z" fill={PAPER} {...stroke} />
      )}
      <g transform={`translate(0 82) rotate(${sign * bend})`}>
        {robot ? (
          <rect x={-12} y={-6} width={24} height={64} rx={8} fill={PAPER} {...stroke} />
        ) : short ? (
          <line x1={0} y1={0} x2={0} y2={60} {...stroke} />
        ) : (
          <>
            <path d="M -16 -8 L -15 54 Q 0 60 15 54 L 17 -8 Q 0 -14 -16 -8 Z" fill={PAPER} {...stroke} />
            <line x1={-14} y1={46} x2={15} y2={46} {...stroke} strokeWidth={2.5} />
          </>
        )}
        <Hand kind={hand} side={side} />
      </g>
    </g>
  );
};

const Hand: React.FC<{kind: 'open' | 'point' | 'fist'; side: 'L' | 'R'}> = ({kind}) => {
  if (kind === 'point') {
    return (
      <g>
        <circle cx={0} cy={70} r={12} fill={PAPER} {...stroke} strokeWidth={4} />
        <line x1={0} y1={78} x2={0} y2={100} {...stroke} strokeWidth={6} />
      </g>
    );
  }
  if (kind === 'fist') return <circle cx={0} cy={70} r={12} fill={PAPER} {...stroke} strokeWidth={4} />;
  return (
    <g>
      <circle cx={0} cy={71} r={13} fill={PAPER} {...stroke} strokeWidth={4} />
      <line x1={-11} y1={66} x2={-17} y2={60} {...stroke} strokeWidth={4} />
    </g>
  );
};

/* ----------------------------------- head --------------------------------- */

const Head: React.FC<{look: CharacterLook; cy: number; pose: Pose; expression: Expression; viseme: Viseme; blinkK: number}> = (
  {look, cy, pose, expression, viseme, blinkK},
) => {
  const s = look.headSize * 1.14;
  return (
    <g transform={`translate(200 ${cy}) scale(${s}) translate(-200 -180)`}>
      <Ears kind={look.ears} />
      <HairBack kind={look.hair} />
      <HeadShape shape={look.headShape} />
      <HairFront kind={look.hair} />
      {look.extra === 'antenna' && (
        <g>
          <line x1={200} y1={86} x2={200} y2={46} {...stroke} />
          <circle cx={200} cy={40} r={10} fill={look.accent} {...stroke} strokeWidth={4} />
        </g>
      )}
      <Face expression={expression} pose={pose} viseme={viseme} blinkK={blinkK} look={look} />
    </g>
  );
};

const HeadShape: React.FC<{shape: CharacterLook['headShape']}> = ({shape}) => {
  switch (shape) {
    case 'oval': return <ellipse cx={200} cy={176} rx={90} ry={108} fill={PAPER} {...stroke} />;
    case 'square': return <rect x={104} y={86} width={192} height={186} rx={34} fill={PAPER} {...stroke} />;
    case 'bean':
      return <path d="M 200 78 C 270 76 302 130 298 186 C 294 250 250 282 196 280 C 140 278 100 240 102 180 C 104 120 140 80 200 78 Z" fill={PAPER} {...stroke} />;
    default: return <circle cx={200} cy={180} r={100} fill={PAPER} {...stroke} />;
  }
};

const Ears: React.FC<{kind: CharacterLook['ears']}> = ({kind}) => {
  switch (kind) {
    case 'round':
      return (
        <g>
          <circle cx={100} cy={188} r={24} fill={PAPER} {...stroke} />
          <path d="M 96 178 Q 88 190 98 200" fill="none" {...stroke} strokeWidth={3} />
          <circle cx={300} cy={188} r={24} fill={PAPER} {...stroke} />
          <path d="M 304 178 Q 312 190 302 200" fill="none" {...stroke} strokeWidth={3} />
        </g>
      );
    case 'cat':
      return (
        <g>
          <path d="M 120 128 L 118 54 L 176 92 Z" fill={PAPER} {...stroke} />
          <path d="M 280 128 L 282 54 L 224 92 Z" fill={PAPER} {...stroke} />
          <path d="M 130 106 L 129 76 L 154 92" fill="none" stroke={INK} strokeWidth={3} strokeLinejoin="round" />
          <path d="M 270 106 L 271 76 L 246 92" fill="none" stroke={INK} strokeWidth={3} strokeLinejoin="round" />
        </g>
      );
    case 'bear':
      return (
        <g>
          <circle cx={122} cy={100} r={30} fill={PAPER} {...stroke} />
          <circle cx={278} cy={100} r={30} fill={PAPER} {...stroke} />
        </g>
      );
    case 'pointy':
      return (
        <g>
          <path d="M 108 170 L 54 140 L 106 210 Z" fill={PAPER} {...stroke} />
          <path d="M 292 170 L 346 140 L 294 210 Z" fill={PAPER} {...stroke} />
        </g>
      );
    default: return null;
  }
};

const HairBack: React.FC<{kind: CharacterLook['hair']}> = ({kind}) => {
  if (kind === 'bob') {
    return <path d="M 92 200 C 80 90 150 66 200 66 C 252 66 322 90 308 200 L 292 236 L 108 236 Z" fill={PAPER} {...stroke} />;
  }
  if (kind === 'bun') return <circle cx={200} cy={66} r={30} fill={PAPER} {...stroke} />;
  return null;
};

const HairFront: React.FC<{kind: CharacterLook['hair']}> = ({kind}) => {
  switch (kind) {
    case 'curl': // Pip's single curled strand
      return <path d="M 198 82 C 192 54 214 34 232 44 C 246 52 238 72 224 70 C 214 68 214 56 222 54" fill="none" {...stroke} />;
    case 'spikes':
      return <path d="M 130 116 L 140 78 L 160 104 L 176 66 L 196 100 L 214 64 L 230 100 L 252 72 L 262 110" fill={PAPER} {...stroke} />;
    case 'tuft':
      return (
        <g fill="none" {...stroke}>
          <path d="M 108 150 C 100 130 116 118 126 128 C 120 112 136 104 142 116" />
          <path d="M 292 150 C 300 130 284 118 274 128 C 280 112 264 104 258 116" />
          <path d="M 190 82 C 194 70 206 70 210 82" />
        </g>
      );
    case 'bob':
      return <path d="M 118 150 C 140 110 176 100 200 112 C 226 100 262 110 282 150" fill="none" {...stroke} />;
    case 'bun':
      return <path d="M 150 96 Q 200 80 250 96" fill="none" {...stroke} strokeWidth={3} />;
    default: return null;
  }
};

/* ----------------------------------- face --------------------------------- */

const Face: React.FC<{expression: Expression; pose: Pose; viseme: Viseme; blinkK: number; look: CharacterLook}> = (
  {expression, pose, viseme, blinkK, look},
) => {
  const f = FACES[expression];
  const lx = pose.lookX * 6, ly = pose.lookY * 5;
  const open = f.eyeOpen * blinkK;
  const eye = (cx: number, key: string) => {
    const x = cx + lx, y = 182 + ly;
    if (f.happyEyes) return <path key={key} d={`M ${cx - 11} 186 Q ${cx} 170 ${cx + 11} 186`} fill="none" {...stroke} strokeWidth={4.5} />;
    if (open < 0.25) return <line key={key} x1={cx - 9} y1={184} x2={cx + 9} y2={184} {...stroke} strokeWidth={4} />;
    return (
      <g key={key}>
        <ellipse cx={x} cy={y} rx={7.5 * Math.min(1.15, f.eyeOpen)} ry={7.5 * open} fill={INK} />
        {f.lid > 0 && <line x1={cx - 11} y1={y - 7.5 * open + f.lid * 4} x2={cx + 11} y2={y - 7.5 * open + f.lid * 4} {...stroke} strokeWidth={3.5} />}
      </g>
    );
  };
  const brow = (cx: number, raise: number, tilt: number, mirror: 1 | -1, key: string) => (
    <path key={key} transform={`translate(${cx} ${150 - raise}) rotate(${tilt * mirror}) `}
      d="M -15 4 Q 0 -6 15 4" fill="none" {...stroke} strokeWidth={5.5} />
  );
  const glasses = look.glasses !== 'none' && (
    <g fill="none" {...stroke} strokeWidth={3.5}>
      {look.glasses === 'round'
        ? <><circle cx={165} cy={182} r={22} /><circle cx={235} cy={182} r={22} /></>
        : <><rect x={141} y={164} width={48} height={36} rx={6} /><rect x={211} y={164} width={48} height={36} rx={6} /></>}
      <path d="M 187 180 Q 200 172 213 180" />
    </g>
  );
  return (
    <g>
      {eye(165, 'el')}
      {eye(235, 'er')}
      {/* inner end up for positive tilt: left brow rotates clockwise-negative */}
      {brow(165, f.browL, f.browTiltL, -1, 'bl')}
      {brow(235, f.browR, f.browTiltR, 1, 'br')}
      {glasses}
      <g transform="translate(200 230)">
        {viseme !== 'X' ? <VisemeMouth v={viseme} /> : <ExprMouth m={f.mouth} />}
      </g>
      {look.extra === 'mustache' && (
        <path d="M 200 214 C 186 204 168 208 164 222 C 178 218 190 220 200 216 C 210 220 222 218 236 222 C 232 208 214 204 200 214 Z" fill={INK} />
      )}
      {look.extra === 'beard' && (
        <path d="M 130 220 Q 140 290 200 292 Q 260 290 270 220" fill="none" {...stroke} strokeWidth={4} />
      )}
    </g>
  );
};

const ExprMouth: React.FC<{m: (typeof FACES)['neutral']['mouth']}> = ({m}) => {
  switch (m) {
    case 'grin': return <path d="M -22 -4 Q 0 28 22 -4 Z" fill={DARK} {...stroke} strokeWidth={4.5} />;
    case 'frown': return <path d="M -16 9 Q 0 -6 16 9" fill="none" {...stroke} />;
    case 'flat': return <line x1={-12} y1={2} x2={12} y2={2} {...stroke} />;
    case 'o': return <ellipse cx={0} cy={4} rx={9} ry={12} fill={DARK} {...stroke} strokeWidth={4.5} />;
    case 'wavy': return <path d="M -18 4 q 6 -7 12 0 t 12 0 t 12 0" fill="none" {...stroke} strokeWidth={4.5} />;
    case 'smirk': return <path d="M -14 4 Q 4 10 18 -4" fill="none" {...stroke} />;
    default: return <path d="M -16 -1 Q 0 13 16 -1" fill="none" {...stroke} />;
  }
};

/** Rhubarb mouth shapes, drawn in the same ink style. */
export const VisemeMouth: React.FC<{v: Viseme}> = ({v}) => {
  const sw = 4.5;
  switch (v) {
    case 'A': return <path d="M -15 2 Q 0 5 15 2" fill="none" {...stroke} />;
    case 'B': return (
      <g><ellipse cx={0} cy={3} rx={15} ry={6} fill={DARK} {...stroke} strokeWidth={sw} />
        <line x1={-10} y1={1} x2={10} y2={1} stroke={PAPER} strokeWidth={3} strokeLinecap="round" /></g>);
    case 'C': return <ellipse cx={0} cy={4} rx={16} ry={10} fill={DARK} {...stroke} strokeWidth={sw} />;
    case 'D': return (
      <g><path d="M -21 -3 Q 0 -8 21 -3 Q 18 26 0 27 Q -18 26 -21 -3 Z" fill={DARK} {...stroke} strokeWidth={sw} />
        <path d="M -10 20 Q 0 12 10 20" fill="none" stroke="#8A8A8A" strokeWidth={4} strokeLinecap="round" /></g>);
    case 'E': return <ellipse cx={0} cy={4} rx={11} ry={13} fill={DARK} {...stroke} strokeWidth={sw} />;
    case 'F': return <ellipse cx={0} cy={4} rx={7} ry={8} fill={DARK} {...stroke} strokeWidth={sw} />;
    case 'G': return (
      <g><path d="M -15 4 Q 0 0 15 4" fill="none" {...stroke} />
        <rect x={-8} y={-2} width={16} height={6} rx={1.5} fill={PAPER} {...stroke} strokeWidth={2.5} /></g>);
    case 'H': return (
      <g><ellipse cx={0} cy={4} rx={15} ry={11} fill={DARK} {...stroke} strokeWidth={sw} />
        <path d="M -7 1 Q 0 -5 7 1" fill="none" stroke="#8A8A8A" strokeWidth={4} strokeLinecap="round" /></g>);
    default: return <path d="M -15 2 Q 0 5 15 2" fill="none" {...stroke} />;
  }
};
