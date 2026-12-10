import type {Aspect, Character, EpisodeProps, Project} from './types';

export const VIDEO_SIZE = {'16:9': {width: 1920, height: 1080}, '9:16': {width: 1080, height: 1920}} as const;
export const FPS = 30;

/** Everything the Episode composition needs, for the browser preview and the server render alike. */
export function buildEpisodeProps(p: Project, characters: Character[], audioSrc: string | null, aspect: Aspect = p.aspect): EpisodeProps {
  const {width, height} = VIDEO_SIZE[aspect];
  const duration = Math.max(p.duration ?? 0, p.scenes.length ? p.scenes[p.scenes.length - 1].end : 0, 1);
  return {
    fps: FPS, width, height, durationInFrames: Math.ceil(duration * FPS), audioSrc,
    words: p.words, mouthCues: p.mouthCues, scenes: p.scenes,
    characters: Object.fromEntries(characters.map((c) => [c.id, c])), captions: p.captions,
  };
}
