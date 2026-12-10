import React from 'react';
import {Composition, registerRoot} from 'remotion';
import {BUILT_IN_CHARACTERS} from '../shared/characters';
import {DEFAULT_CAPTIONS, type EpisodeProps, type ThumbnailProps} from '../shared/types';
import {CharacterSheet, type SheetProps} from './compositions/CharacterSheet';
import {Episode} from './compositions/Episode';
import {Thumbnail} from './compositions/Thumbnail';

const pip = BUILT_IN_CHARACTERS[0];
const demoEpisode: EpisodeProps = {
  fps: 30, width: 1920, height: 1080, durationInFrames: 150, audioSrc: null, words: [], mouthCues: [],
  scenes: [{id: 's1', start: 0, end: 5, text: '', emotion: 'happy', background: 'stage', prop: 'lightbulb', camera: 'wide',
    cast: [{characterId: 'pip', action: 'wave', expression: 'happy', x: 0.36, scale: 1, flip: false}]}],
  characters: Object.fromEntries(BUILT_IN_CHARACTERS.map((c) => [c.id, c])), captions: DEFAULT_CAPTIONS,
};

const Root: React.FC = () => (
  <>
    <Composition id="Episode" component={Episode} defaultProps={demoEpisode} fps={30} width={1920} height={1080}
      durationInFrames={150}
      calculateMetadata={({props}) => ({durationInFrames: Math.max(1, props.durationInFrames), fps: props.fps,
        width: props.width, height: props.height})} />
    <Composition id="Thumbnail" component={Thumbnail} fps={30} width={1280} height={720} durationInFrames={1}
      defaultProps={{width: 1280, height: 720, text: 'Why is the sky blue?', character: pip, expression: 'surprised',
        background: 'park', prop: 'question', layout: 'left'} as ThumbnailProps}
      calculateMetadata={({props}) => ({width: props.width, height: props.height})} />
    <Composition id="CharacterSheet" component={CharacterSheet} durationInFrames={90} fps={30} width={1920} height={1080}
      defaultProps={{character: pip, mode: 'expressions'} as SheetProps} />
  </>
);
registerRoot(Root);
