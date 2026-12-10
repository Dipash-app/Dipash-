import React from 'react';
import {AbsoluteFill} from 'remotion';
import type {ThumbnailProps} from '../../shared/types';
import {ensureFonts} from '../fonts';
import {Puppet, PUPPET_VIEWBOX} from '../puppet/Puppet';
import {REST, type Pose} from '../puppet/pose';
import {BackgroundArt} from '../stage/Backgrounds';
import {PropArt} from '../stage/Props';

const POSES: Record<string, Partial<Pose>> = {
  surprised: {lArm: [118, 34], rArm: [118, 34]},
  happy: {rArm: [112, 58], rHand: 'open'},
  laughing: {lArm: [-6, -82], rArm: [-6, -82]},
  thinking: {rArm: [-12, 200], lArm: [-14, -78], rHand: 'fist', lookY: -0.8, lookX: -0.5, headTilt: 7},
  curious: {rArm: [100, -6], rHand: 'point', lookX: 0.8},
  worried: {lArm: [60, 75], rArm: [60, 75], headTilt: 8},
};

/** YouTube thumbnail: the character big and on-model, bold readable text, one accent colour. */
export const Thumbnail: React.FC<ThumbnailProps> = ({width, height, text, character, expression, background, prop, layout}) => {
  ensureFonts();
  const accent = character.look.accent;
  const h = height * 1.35;
  const w = h * (PUPPET_VIEWBOX.w / PUPPET_VIEWBOX.h);
  const charX = layout === 'left' ? width * 0.25 : layout === 'right' ? width * 0.75 : width * 0.5;
  const pose: Pose = {...REST, ...(POSES[expression] ?? {})};
  const words = text.trim().split(/\s+/);
  const big = words.length <= 3 ? 1.25 : words.length <= 5 ? 1 : 0.8;
  const textBox: React.CSSProperties = layout === 'center'
    ? {left: width * 0.05, right: width * 0.05, top: height * 0.05, textAlign: 'center'}
    : layout === 'left' ? {left: width * 0.47, right: width * 0.04, top: height * 0.12, textAlign: 'left'}
      : {left: width * 0.04, right: width * 0.47, top: height * 0.12, textAlign: 'left'};
  const fs = height * 0.15 * big;
  return (
    <AbsoluteFill style={{background: '#fff', overflow: 'hidden'}}>
      <div style={{position: 'absolute', inset: 0, transform: 'scale(1.3)', transformOrigin: '50% 100%', opacity: 0.85}}>
        <BackgroundArt kind={background} width={width} height={height} />
      </div>
      {/* accent burst behind the character */}
      <svg width={width} height={height} style={{position: 'absolute', inset: 0}}>
        <circle cx={charX} cy={height * 0.55} r={height * 0.42} fill={accent} opacity={0.95} />
        <circle cx={charX} cy={height * 0.55} r={height * 0.42} fill="none" stroke="#141414" strokeWidth={6} />
      </svg>
      <div style={{position: 'absolute', left: charX - w / 2, top: height * (layout === 'center' ? 0.28 : 0.08), width: w, height: h}}>
        <Puppet look={character.look} pose={pose} expression={expression} viseme="X" blinkK={1} style={{width: '100%', height: '100%'}} />
      </div>
      {prop !== 'none' && (
        <svg viewBox="0 0 200 200" style={{position: 'absolute', width: height * 0.26, height: height * 0.26,
          left: charX + (layout === 'left' ? -height * 0.42 : height * 0.22), top: height * 0.04, overflow: 'visible'}}>
          <PropArt kind={prop} accent={accent} t={0.3} />
        </svg>
      )}
      <div style={{position: 'absolute', ...textBox, fontFamily: 'Sora, "Noto Sans Devanagari", sans-serif', fontWeight: 800, fontSize: fs,
        lineHeight: 1.02, color: '#fff', letterSpacing: -1, textTransform: 'uppercase',
        WebkitTextStroke: `${fs * 0.06}px #141414`, paintOrder: 'stroke fill',
        textShadow: `0 ${fs * 0.06}px 0 #141414`}}>
        {words.map((wd, i) => (
          <span key={i} style={{color: i === words.length - 1 && words.length > 1 ? '#FFD166' : '#fff'}}>{wd} </span>
        ))}
      </div>
    </AbsoluteFill>
  );
};
