import React from 'react';
import {AbsoluteFill, Audio, useCurrentFrame} from 'remotion';
import type {EpisodeProps} from '../../shared/types';
import {ensureFonts} from '../fonts';
import {Captions} from '../stage/Captions';
import {Stage} from '../stage/Stage';

/** The whole video: scenes cut on their boundaries, captions on top, the narration underneath. */
export const Episode: React.FC<EpisodeProps> = (props) => {
  ensureFonts();
  const frame = useCurrentFrame();
  const {fps, width, height, scenes, words, mouthCues, characters, captions, audioSrc} = props;
  const t = frame / fps;
  const scene = scenes.find((s) => t >= s.start && t < s.end) ?? scenes[scenes.length - 1];
  return (
    <AbsoluteFill style={{background: '#fff'}}>
      {scene && <Stage scene={scene} t={t} fps={fps} width={width} height={height} words={words}
        mouthCues={mouthCues} characters={characters} />}
      <Captions t={t} words={words} style={captions} characters={characters} width={width} height={height} />
      {audioSrc && <Audio src={audioSrc} />}
    </AbsoluteFill>
  );
};
