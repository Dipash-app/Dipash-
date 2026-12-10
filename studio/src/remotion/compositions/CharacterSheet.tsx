import React from 'react';
import {AbsoluteFill, useCurrentFrame, useVideoConfig} from 'remotion';
import type {Action, Character, Expression, Viseme} from '../../shared/types';
import {Puppet} from '../puppet/Puppet';
import {actionPose, blink, REST} from '../puppet/pose';

export interface SheetProps {
  character: Character;
  mode: 'expressions' | 'actions' | 'mouths';
  [key: string]: unknown;
}

const EXPRESSIONS: Expression[] = ['neutral', 'happy', 'laughing', 'curious', 'thinking', 'surprised', 'worried', 'sad', 'tired', 'angry'];
const ACTIONS: Action[] = ['idle', 'wave', 'point', 'think', 'explain', 'shrug', 'scratchHead', 'jump', 'laugh', 'surprised', 'walk', 'lookUp', 'celebrate', 'sad'];
const MOUTHS: Viseme[] = ['X', 'A', 'B', 'C', 'D', 'E', 'F', 'G', 'H'];

/** A model sheet: every expression, action or mouth shape of one character, labelled. */
export const CharacterSheet: React.FC<SheetProps> = ({character, mode}) => {
  const frame = useCurrentFrame();
  const {fps} = useVideoConfig();
  const t = frame / fps + 0.6;
  const items: string[] = mode === 'expressions' ? EXPRESSIONS : mode === 'actions' ? ACTIONS : MOUTHS;
  const cols = mode === 'mouths' ? 5 : mode === 'actions' ? 7 : 5;
  return (
    <AbsoluteFill style={{background: '#fff', padding: 24, display: 'flex', flexWrap: 'wrap', alignContent: 'flex-start'}}>
      {items.map((it, i) => (
        <div key={it} style={{width: `${100 / cols}%`, height: mode === 'mouths' ? '50%' : '50%', display: 'flex', flexDirection: 'column', alignItems: 'center'}}>
          <Puppet
            look={character.look}
            pose={mode === 'actions' ? actionPose(it as Action, t, false, i) : REST}
            expression={mode === 'expressions' ? (it as Expression) : 'neutral'}
            viseme={mode === 'mouths' ? (it as Viseme) : 'X'}
            blinkK={mode === 'actions' ? blink(t, i) : 1}
            style={{width: '100%', height: '82%'}}
          />
          <div style={{fontFamily: 'sans-serif', fontSize: 22, color: '#555'}}>{it}</div>
        </div>
      ))}
    </AbsoluteFill>
  );
};
