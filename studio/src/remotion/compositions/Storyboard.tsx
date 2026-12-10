import React from 'react';
import type {Character, MouthCue, Scene, Word} from '../../shared/types';
import {Stage} from '../stage/Stage';

/** A still of one scene, used for the free storyboard. */
export const StoryboardFrame: React.FC<{scene: Scene; width: number; height: number; words: Word[]; mouthCues: MouthCue[];
  characters: Record<string, Character>}> = ({scene, width, height, words, mouthCues, characters}) => (
  <Stage scene={scene} t={scene.start} fps={30} width={width} height={height} words={words} mouthCues={mouthCues}
    characters={characters} still />
);
