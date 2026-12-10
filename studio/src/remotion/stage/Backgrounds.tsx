import React, {useMemo} from 'react';
import type {Background} from '../../shared/types';

/* Pencil backgrounds: thin light-grey lines on white paper, with a slight hand wobble. Drawn in a 1920x1080
 * space; for 9:16 the same drawing is cropped from the centre. Deterministic (seeded) so every frame matches. */

const PENCIL = '#A3A3A3';
const PENCIL_LIGHT = '#C9C9C9';

function rng(seed: number) {
  let s = seed >>> 0;
  return () => { s = (s * 1664525 + 1013904223) >>> 0; return s / 4294967296; };
}

/** A wobbly pencil line from (x1,y1) to (x2,y2), sometimes drawn twice like a real sketch. */
function pline(r: () => number, x1: number, y1: number, x2: number, y2: number): string {
  const segs = Math.max(2, Math.round(Math.hypot(x2 - x1, y2 - y1) / 160));
  const j = () => (r() - 0.5) * 3.2;
  let d = `M ${x1 + j()} ${y1 + j()}`;
  for (let i = 1; i <= segs; i++) {
    const t = i / segs;
    d += ` L ${x1 + (x2 - x1) * t + j()} ${y1 + (y2 - y1) * t + j()}`;
  }
  return d;
}

function prect(r: () => number, x: number, y: number, w: number, h: number): string {
  return [pline(r, x, y, x + w, y), pline(r, x + w, y, x + w, y + h), pline(r, x + w, y + h, x, y + h), pline(r, x, y + h, x, y)].join(' ');
}

function pcircle(r: () => number, cx: number, cy: number, rad: number): string {
  const n = 18;
  let d = '';
  for (let i = 0; i <= n; i++) {
    const a = (i / n) * Math.PI * 2;
    const rr = rad + (r() - 0.5) * 2.4;
    d += `${i ? 'L' : 'M'} ${cx + Math.cos(a) * rr} ${cy + Math.sin(a) * rr} `;
  }
  return d;
}

export const FLOOR_Y = 900; // in the 1920x1080 drawing space

function draw(kind: Background): {main: string; light: string; dark?: boolean} {
  const r = rng(kind.length * 977 + kind.charCodeAt(0));
  const main: string[] = [];
  const light: string[] = [];
  const floor = () => { main.push(pline(r, 0, FLOOR_Y, 1920, FLOOR_Y)); light.push(pline(r, 0, FLOOR_Y + 60, 1920, FLOOR_Y + 66)); };
  switch (kind) {
    case 'bedroom': {
      floor();
      main.push(prect(r, 1180, 170, 300, 260), pline(r, 1330, 170, 1330, 430), pline(r, 1180, 300, 1480, 300)); // window
      main.push(pcircle(r, 1400, 230, 34)); // moon
      main.push(prect(r, 1240, 660, 520, 140), prect(r, 1240, 600, 120, 60), pline(r, 1240, 800, 1240, 900), pline(r, 1760, 800, 1760, 900)); // bed
      main.push(prect(r, 1560, 520, 90, 140), pline(r, 1605, 520, 1605, 470), pline(r, 1570, 470, 1640, 470)); // lamp
      for (let i = 0; i < 9; i++) light.push(pline(r, 1250 + i * 56, 700, 1270 + i * 56, 790)); // blanket hatch
      break;
    }
    case 'street': {
      floor();
      for (let row = 0; row < 7; row++) for (let col = 0; col < 12; col++) {
        const x = col * 170 + (row % 2) * 85, y = 220 + row * 70;
        if (x > 1500 && row < 3) continue;
        light.push(prect(r, x, y, 150, 56));
      }
      main.push(pline(r, 0, 210, 1920, 210));
      main.push(pline(r, 1560, FLOOR_Y, 1560, 300), pline(r, 1560, 300, 1640, 300), prect(r, 1620, 300, 50, 70)); // lamp post
      for (let i = 0; i < 20; i++) light.push(pline(r, i * 100, FLOOR_Y + 20, i * 100 + 70, FLOOR_Y + 22)); // cobbles
      break;
    }
    case 'classroom': {
      floor();
      main.push(prect(r, 980, 160, 800, 440), prect(r, 1000, 180, 760, 400)); // board
      light.push(pline(r, 1060, 260, 1400, 255), pline(r, 1060, 330, 1560, 325), pline(r, 1060, 400, 1300, 398)); // chalk text
      main.push(prect(r, 1350, 700, 420, 40), pline(r, 1380, 740, 1380, 900), pline(r, 1740, 740, 1740, 900)); // desk
      main.push(pcircle(r, 300, 230, 70), pline(r, 300, 230, 300, 185), pline(r, 300, 230, 335, 250)); // clock
      break;
    }
    case 'park': {
      main.push(pline(r, 0, FLOOR_Y, 1920, FLOOR_Y - 20));
      main.push(pcircle(r, 1640, 200, 80));
      for (let i = 0; i < 12; i++) { const a = (i / 12) * Math.PI * 2; light.push(pline(r, 1640 + Math.cos(a) * 110, 200 + Math.sin(a) * 110, 1640 + Math.cos(a) * 150, 200 + Math.sin(a) * 150)); }
      main.push(pline(r, 1350, FLOOR_Y - 10, 1350, 560), pline(r, 1400, FLOOR_Y - 12, 1400, 560), pcircle(r, 1375, 470, 140)); // tree
      light.push(pcircle(r, 1300, 430, 50), pcircle(r, 1440, 500, 60));
      light.push(`M 900 180 q 40 -50 90 -10 q 50 -40 90 10 q 40 30 -10 50 l -150 0 q -50 -20 -20 -50`); // cloud
      for (let i = 0; i < 30; i++) { const x = r() * 1920; light.push(pline(r, x, FLOOR_Y + 30 + r() * 120, x + 8, FLOOR_Y + 14 + r() * 120)); }
      break;
    }
    case 'desk': {
      floor();
      main.push(prect(r, 1150, 640, 650, 36), pline(r, 1180, 676, 1180, 900), pline(r, 1770, 676, 1770, 900)); // desk
      main.push(prect(r, 1240, 470, 260, 170), pline(r, 1370, 640, 1370, 600)); // laptop/monitor
      main.push(prect(r, 1580, 560, 60, 80), pline(r, 1640, 580, 1665, 600), pline(r, 1665, 600, 1640, 620)); // mug
      main.push(prect(r, 280, 160, 300, 380), pline(r, 430, 160, 430, 540)); // window
      for (let i = 0; i < 6; i++) light.push(pline(r, 1180 + i * 20, 200 + i * 6, 1500, 200 + i * 6)); // shelf books
      light.push(prect(r, 1170, 180, 360, 110));
      break;
    }
    case 'kitchen': {
      floor();
      main.push(pline(r, 0, 620, 1920, 620), prect(r, 1000, 620, 900, 280));
      for (let i = 0; i < 5; i++) main.push(prect(r, 1020 + i * 176, 660, 160, 220));
      main.push(prect(r, 1100, 180, 300, 260), prect(r, 1460, 180, 300, 260)); // cabinets
      main.push(pcircle(r, 1250, 590, 30), pline(r, 1220, 560, 1280, 560)); // pot
      for (let y = 460; y < 620; y += 40) light.push(pline(r, 1000, y, 1900, y)); // tiles
      break;
    }
    case 'space': {
      for (let i = 0; i < 90; i++) {
        const x = r() * 1920, y = r() * 1080, s = 4 + r() * 8;
        (i % 3 ? light : main).push(pline(r, x - s, y, x + s, y), pline(r, x, y - s, x, y + s));
      }
      main.push(pcircle(r, 1550, 300, 150), pline(r, 1330, 340, 1770, 250), pline(r, 1340, 360, 1780, 270)); // ringed planet
      main.push(pline(r, 0, FLOOR_Y + 40, 1920, FLOOR_Y + 30));
      return {main: main.join(' '), light: light.join(' '), dark: false};
    }
    case 'stage': {
      floor();
      main.push(pline(r, 120, 80, 120, FLOOR_Y), pline(r, 1800, 80, 1800, FLOOR_Y), pline(r, 120, 80, 1800, 80)); // frame
      for (let i = 0; i < 6; i++) light.push(`M ${130 + i * 40} 90 Q ${160 + i * 40} 500 ${130 + i * 40} ${FLOOR_Y}`, `M ${1790 - i * 40} 90 Q ${1760 - i * 40} 500 ${1790 - i * 40} ${FLOOR_Y}`);
      light.push(pcircle(r, 1450, 330, 150), pcircle(r, 1450, 330, 110));
      break;
    }
    default: // plain wall with a skirting line
      main.push(pline(r, 0, FLOOR_Y, 1920, FLOOR_Y));
      light.push(pline(r, 0, FLOOR_Y - 40, 1920, FLOOR_Y - 40));
  }
  return {main: main.join(' '), light: light.join(' ')};
}

export const BackgroundArt: React.FC<{kind: Background; width: number; height: number}> = ({kind, width, height}) => {
  const art = useMemo(() => draw(kind), [kind]);
  // Fit the 1920x1080 drawing: cover, anchored to the floor.
  const scale = Math.max(width / 1920, height / 1080);
  const vbW = width / scale, vbH = height / scale;
  const vx = (1920 - vbW) / 2 + (width < height ? 300 : 0); // portrait: lean to the props side
  const vy = 1080 - vbH;
  return (
    <svg width={width} height={height} viewBox={`${vx} ${vy} ${vbW} ${vbH}`} style={{position: 'absolute', inset: 0}}>
      <rect x={-2000} y={-2000} width={6000} height={6000} fill="#FFFFFF" />
      <path d={art.light} fill="none" stroke={PENCIL_LIGHT} strokeWidth={2} strokeLinecap="round" strokeLinejoin="round" />
      <path d={art.main} fill="none" stroke={PENCIL} strokeWidth={2.6} strokeLinecap="round" strokeLinejoin="round" />
    </svg>
  );
};

export const BACKGROUND_LIST: Background[] = ['plain', 'stage', 'bedroom', 'street', 'classroom', 'park', 'desk', 'kitchen', 'space'];
