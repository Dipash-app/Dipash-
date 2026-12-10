import React from 'react';
import {AbsoluteFill, spring} from 'remotion';
import type {Character, MouthCue, Scene, Word} from '../../shared/types';
import {isSpeaking, visemeAt} from '../../shared/script';
import {Puppet, PUPPET_VIEWBOX} from '../puppet/Puppet';
import {actionPose, actionTravel, blink, effectiveAction} from '../puppet/pose';
import {BackgroundArt} from './Backgrounds';
import {HEAD_PROPS, PropArt} from './Props';

interface Props {
  scene: Scene;
  t: number;          // absolute time in seconds
  fps: number;
  width: number;
  height: number;
  words: Word[];
  mouthCues: MouthCue[];
  characters: Record<string, Character>;
  /** Freeze motion (storyboard stills). */
  still?: boolean;
}

const ease = (x: number) => { const c = Math.max(0, Math.min(1, x)); return c * c * (3 - 2 * c); };

/** One scene at time t: background, cast, prop, camera. */
export const Stage: React.FC<Props> = ({scene, t, fps, width, height, words, mouthCues, characters, still}) => {
  const local = still ? 1.2 : Math.max(0, t - scene.start);
  const dur = Math.max(0.5, scene.end - scene.start);
  const p = still ? 0.5 : Math.min(1, local / dur);
  const portrait = height > width;
  const charH = height * (portrait ? 0.46 : 0.68);
  const floorY = height * (portrait ? 0.8 : 0.9);
  const main = scene.cast[0];
  const speakers = scene.cast.filter((m) => isSpeaking(t, m.characterId, words));
  const focus = speakers[0] ?? main;

  // camera
  let zoom = 1, ox = 0;
  const focusX = focus ? xFor(focus.x, width, portrait) : width / 2;
  switch (scene.camera) {
    case 'medium': zoom = 1.15; break;
    case 'close': zoom = 1.45; break;
    case 'pushIn': zoom = 1 + 0.16 * ease(p); break;
    case 'pullOut': zoom = 1.18 - 0.18 * ease(p); break;
    case 'panLeft': zoom = 1.12; ox = (0.5 - ease(p)) * width * 0.06; break;
    case 'panRight': zoom = 1.12; ox = (ease(p) - 0.5) * width * 0.06; break;
  }
  const cx = zoom > 1 ? focusX : width / 2;
  const cy = scene.camera === 'close' ? floorY - charH * 0.75 : floorY - charH * 0.45;
  const camera = `translate(${width / 2 + ox}px, ${height / 2}px) scale(${zoom}) translate(${-(zoom > 1 ? lerp(width / 2, cx, 0.7) : width / 2)}px, ${-(zoom > 1 ? lerp(height / 2, cy, 0.6) : height / 2)}px)`;

  const propIn = still ? 1 : spring({frame: Math.round(local * fps) - Math.round(0.4 * fps), fps, config: {damping: 11, stiffness: 120}});
  const headProp = HEAD_PROPS.includes(scene.prop);
  const propHost = headProp ? (scene.cast.find((m) => m.expression === 'thinking' || m.action === 'think') ?? main) : null;
  const propSize = height * (headProp ? 0.16 : 0.22);
  const propX = propHost ? xFor(propHost.x, width, portrait) + charH * 0.22 : width * (portrait ? 0.7 : 0.74);
  // keep head props inside the frame even when the camera is zoomed in
  const visibleTop = (zoom > 1 ? lerp(height / 2, cy, 0.6) : height / 2) - (height / 2) / zoom;
  const propY = propHost ? Math.max(floorY - charH * 1.12, visibleTop + propSize * 0.62) : height * (portrait ? 0.34 : 0.3);
  const accent = main ? characters[main.characterId]?.look.accent ?? '#E8532B' : '#E8532B';

  return (
    <AbsoluteFill style={{overflow: 'hidden', background: '#fff'}}>
      <AbsoluteFill style={{transform: camera, transformOrigin: '0 0'}}>
        <BackgroundArt kind={scene.background} width={width} height={height} />
        {scene.cast.map((m, i) => {
          const c = characters[m.characterId];
          if (!c) return null;
          const speaking = isSpeaking(t, m.characterId, words);
          const pose = actionPose(effectiveAction(m.action, local, speaking), still ? 0.9 : local, speaking && !still, i * 1.7 + c.id.length);
          const x = xFor(m.x, width, portrait) + actionTravel(m.action, local) * width * (m.flip ? -1 : 1);
          const h = charH * m.scale * c.look.height;
          const w = h * (PUPPET_VIEWBOX.w / PUPPET_VIEWBOX.h);
          return (
            <div key={i} style={{position: 'absolute', left: x - w / 2, top: floorY - h, width: w, height: h,
              transform: m.flip ? 'scaleX(-1)' : undefined}}>
              <Puppet look={c.look} pose={pose} expression={m.expression}
                viseme={still ? 'X' : visemeAt(t, m.characterId, words, mouthCues)}
                blinkK={still ? 1 : blink(t, i * 2.3 + 0.4)} style={{width: '100%', height: '100%'}} />
            </div>
          );
        })}
        {scene.prop !== 'none' && (
          <svg viewBox="0 0 200 200" style={{position: 'absolute', left: propX - propSize / 2, top: propY - propSize / 2,
            width: propSize, height: propSize, overflow: 'visible', transform: `scale(${propIn})`}}>
            <PropArt kind={scene.prop} accent={accent} t={local} />
          </svg>
        )}
      </AbsoluteFill>
    </AbsoluteFill>
  );
};

const lerp = (a: number, b: number, k: number) => a + (b - a) * k;
function xFor(x: number, width: number, portrait: boolean) {
  // portrait: squeeze the cast towards the centre
  return portrait ? width * (0.5 + (x - 0.5) * 0.75) : width * x;
}
