import React from 'react';
import type {Prop} from '../../shared/types';

/* Props pop in to support the narration. Black ink, with the scene's one accent colour. Drawn in a 200x200 box. */

const INK = '#141414';
const s = {stroke: INK, strokeWidth: 6, strokeLinecap: 'round' as const, strokeLinejoin: 'round' as const, fill: 'none'};

export const PropArt: React.FC<{kind: Prop; accent: string; t: number}> = ({kind, accent, t}) => {
  const wob = Math.sin(t * 2.4) * 4;
  switch (kind) {
    case 'lightbulb':
      return (<g>
        <path d="M 100 30 C 55 30 40 70 52 100 C 60 120 75 128 76 150 L 124 150 C 125 128 140 120 148 100 C 160 70 145 30 100 30 Z" {...s} fill="#fff" />
        <path d="M 80 162 L 120 162 M 84 176 L 116 176" {...s} />
        <path d="M 88 120 L 100 90 L 112 120" {...s} stroke={accent} />
        {[0, 1, 2, 3, 4].map((i) => { const a = -Math.PI * (0.1 + i * 0.2); return <line key={i} x1={100 + Math.cos(a) * 82} y1={85 + Math.sin(a) * 82} x2={100 + Math.cos(a) * (96 + wob)} y2={85 + Math.sin(a) * (96 + wob)} {...s} strokeWidth={5} />; })}
      </g>);
    case 'question':
      return <path d="M 70 70 C 70 30 135 25 135 68 C 135 98 100 100 100 130 M 100 162 L 100 166" {...s} stroke={accent} strokeWidth={14} />;
    case 'exclaim':
      return <path d="M 100 30 L 100 125 M 100 160 L 100 164" {...s} stroke={accent} strokeWidth={16} />;
    case 'spiral': {
      let d = 'M 100 100';
      for (let i = 0; i < 60; i++) { const a = i * 0.42 + t * 3; const r = i * 1.4; d += ` L ${100 + Math.cos(a) * r} ${100 + Math.sin(a) * r}`; }
      return <path d={d} {...s} stroke={accent} strokeWidth={5} />;
    }
    case 'clock':
      return (<g>
        <circle cx={100} cy={105} r={70} {...s} fill="#fff" />
        <path d="M 52 40 L 70 52 M 148 40 L 130 52" {...s} />
        <line x1={100} y1={105} x2={100} y2={62} {...s} />
        <line x1={100} y1={105} x2={100 + Math.cos(t * 2) * 48} y2={105 + Math.sin(t * 2) * 48} {...s} stroke={accent} />
      </g>);
    case 'mug':
      return (<g>
        <path d="M 55 70 L 60 165 Q 100 178 140 165 L 145 70 Z" {...s} fill="#fff" />
        <path d="M 145 90 Q 180 95 172 125 Q 165 145 142 142" {...s} />
        <path d={`M 80 ${55 + wob} q 10 -15 0 -30 M 105 ${50 - wob} q 10 -15 0 -30 M 130 ${55 + wob} q 10 -15 0 -30`} {...s} strokeWidth={4} stroke={accent} />
      </g>);
    case 'book':
      return (<g>
        <path d="M 100 60 Q 60 40 25 55 L 25 160 Q 60 145 100 165 Q 140 145 175 160 L 175 55 Q 140 40 100 60 Z" {...s} fill="#fff" />
        <line x1={100} y1={60} x2={100} y2={165} {...s} />
        <path d="M 45 85 L 80 90 M 45 110 L 80 114 M 120 90 L 155 85 M 120 114 L 155 110" {...s} strokeWidth={3.5} stroke={accent} />
      </g>);
    case 'heart':
      return <path transform={`translate(100 100) scale(${1 + Math.sin(t * 6) * 0.06}) translate(-100 -100)`} d="M 100 165 C 20 110 30 45 75 45 C 92 45 100 60 100 70 C 100 60 108 45 125 45 C 170 45 180 110 100 165 Z" {...s} fill={accent} />;
    case 'star':
      return <path transform={`rotate(${wob * 2} 100 100)`} d="M 100 25 L 120 78 L 176 80 L 132 114 L 148 170 L 100 138 L 52 170 L 68 114 L 24 80 L 80 78 Z" {...s} fill={accent} />;
    case 'coin':
      return (<g>
        <ellipse cx={100} cy={100} rx={70 * Math.abs(Math.cos(t * 2)) + 8} ry={70} {...s} fill={accent} />
        <ellipse cx={100} cy={100} rx={(70 * Math.abs(Math.cos(t * 2)) + 8) * 0.7} ry={50} {...s} strokeWidth={4} />
      </g>);
    case 'globe':
      return (<g>
        <circle cx={100} cy={100} r={72} {...s} fill="#fff" />
        <ellipse cx={100} cy={100} rx={30} ry={72} {...s} strokeWidth={4} />
        <path d="M 30 80 L 170 80 M 30 120 L 170 120" {...s} strokeWidth={4} />
        <path d="M 70 60 q 20 -10 30 10 q -10 20 -30 10 Z" {...s} strokeWidth={4} fill={accent} />
      </g>);
    case 'rain':
      return (<g>
        <path d="M 40 90 q 0 -40 40 -40 q 15 -30 50 -15 q 35 0 35 35 q 20 10 5 25 l -125 0 q -15 -5 -5 -5" {...s} fill="#fff" />
        {[50, 80, 110, 140].map((x, i) => <line key={x} x1={x} y1={115 + ((t * 120 + i * 17) % 50)} x2={x - 8} y2={135 + ((t * 120 + i * 17) % 50)} {...s} strokeWidth={5} stroke={accent} />)}
      </g>);
    case 'zzz':
      return (<g fontFamily="Patrick Hand, sans-serif" fontWeight={700} fill={accent}>
        <text x={40} y={150 + wob} fontSize={60}>z</text>
        <text x={85} y={110 - wob} fontSize={80}>z</text>
        <text x={135} y={60 + wob} fontSize={100}>z</text>
      </g>);
    default:
      return null;
  }
};

/** Props that belong above a character's head (thoughts and reactions) rather than in the empty space. */
export const HEAD_PROPS: Prop[] = ['lightbulb', 'question', 'exclaim', 'spiral', 'zzz', 'heart'];
