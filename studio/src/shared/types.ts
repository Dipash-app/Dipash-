// Shared data model for Pip Studio. Used by the server, the web studio and the Remotion compositions.

export type HeadShape = 'round' | 'oval' | 'square' | 'bean';
export type Ears = 'round' | 'cat' | 'bear' | 'pointy' | 'none';
export type Hair = 'curl' | 'spikes' | 'tuft' | 'bun' | 'bob' | 'bald';
export type Outfit = 'turtleneck' | 'labcoat' | 'tshirt' | 'dress' | 'hoodie' | 'robot';
export type Glasses = 'none' | 'round' | 'square';
export type Extra = 'none' | 'mustache' | 'antenna' | 'bowtie' | 'beard';

export interface CharacterLook {
  headShape: HeadShape;
  ears: Ears;
  hair: Hair;
  outfit: Outfit;
  glasses: Glasses;
  extra: Extra;
  /** The one accent colour (Pip: red-orange). */
  accent: string;
  /** Overall height multiplier, 0.75–1.25. */
  height: number;
  /** Head size multiplier, 0.8–1.25. */
  headSize: number;
}

export interface Character {
  id: string;
  name: string;
  personality: string;
  role: string;
  look: CharacterLook;
  captionColor: string;
  /** Built-in characters can't be deleted. */
  builtIn?: boolean;
}

export type Expression =
  | 'neutral' | 'happy' | 'sad' | 'surprised' | 'worried'
  | 'thinking' | 'angry' | 'tired' | 'laughing' | 'curious';

export type Action =
  | 'idle' | 'wave' | 'point' | 'think' | 'explain' | 'shrug'
  | 'scratchHead' | 'jump' | 'laugh' | 'surprised' | 'walk' | 'lookUp' | 'celebrate' | 'sad';

/** Rhubarb mouth shapes. X = rest. */
export type Viseme = 'A' | 'B' | 'C' | 'D' | 'E' | 'F' | 'G' | 'H' | 'X';

export interface MouthCue { start: number; end: number; value: Viseme }

export interface Word {
  text: string;      // exactly as written in the script (punctuation kept)
  start: number;     // seconds
  end: number;       // seconds
  speaker: string;   // character id, or 'narrator'
  line: number;      // index of the script line it came from
}

export type Background =
  | 'plain' | 'bedroom' | 'street' | 'classroom' | 'park' | 'desk' | 'kitchen' | 'space' | 'stage';

export type Prop =
  | 'none' | 'lightbulb' | 'question' | 'spiral' | 'clock' | 'mug' | 'book' | 'heart'
  | 'star' | 'coin' | 'exclaim' | 'globe' | 'rain' | 'zzz';

export type Camera = 'wide' | 'medium' | 'close' | 'pushIn' | 'pullOut' | 'panLeft' | 'panRight';

export interface CastMember {
  characterId: string;
  action: Action;
  expression: Expression;
  /** Horizontal position 0..1 of the stage width. */
  x: number;
  /** Scale multiplier on top of the character's own height. */
  scale: number;
  /** Mirror horizontally (face left). */
  flip: boolean;
}

export interface Scene {
  id: string;
  start: number;
  end: number;
  text: string;
  emotion: Expression;
  background: Background;
  prop: Prop;
  camera: Camera;
  cast: CastMember[];
  /** Locked scenes are kept when the director re-plans. */
  locked?: boolean;
}

export type CaptionStyleKind = 'sentence' | 'word' | 'karaoke' | 'pop' | 'off';
export type CaptionFont = 'Sora' | 'Inter' | 'Patrick Hand';

export interface CaptionStyle {
  kind: CaptionStyleKind;
  font: CaptionFont;
  size: number;          // px at 1080p height
  position: 'bottom' | 'middle' | 'top';
  color: string;
  highlight: string;
  box: boolean;          // dark box behind text
  speakerColors: boolean;
}

export type Aspect = '16:9' | '9:16';

export interface Project {
  id: string;
  title: string;
  script: string;
  language: 'en' | 'hi';
  aspect: Aspect;
  /** Who reads lines without a "NAME:" prefix: a character id, or 'narrator' (off-screen). */
  narrator: string;
  cast: string[];               // character ids used in this project
  audioFile?: string;           // original upload, inside the project folder
  audioWav?: string;            // 16 kHz mono wav, for analysis
  audioIsPlaceholder?: boolean; // made with the offline robot voice
  duration?: number;            // seconds
  words: Word[];
  mouthCues: MouthCue[];
  scenes: Scene[];
  captions: CaptionStyle;
  thumbnail: { text: string; expression: Expression; renders: string[] };
  publish: {
    title: string; description: string; tags: string[];
    privacy: 'private' | 'unlisted' | 'public'; publishAt?: string; madeForKids: boolean;
    youtubeId?: string; uploadedAt?: string;
  };
  renders: { file: string; at: string; aspect: Aspect }[];
  createdAt: string;
  updatedAt: string;
}

/** What the Remotion compositions receive. Everything needed to draw a frame, nothing else. */
export interface EpisodeProps {
  fps: number;
  width: number;
  height: number;
  durationInFrames: number;
  audioSrc: string | null;
  words: Word[];
  mouthCues: MouthCue[];
  scenes: Scene[];
  characters: Record<string, Character>;
  captions: CaptionStyle;
  [key: string]: unknown;
}

export interface ThumbnailProps {
  width: number;
  height: number;
  text: string;
  character: Character;
  expression: Expression;
  background: Background;
  prop: Prop;
  layout: 'left' | 'right' | 'center';
  [key: string]: unknown;
}

export const DEFAULT_CAPTIONS: CaptionStyle = {
  kind: 'word', font: 'Sora', size: 64, position: 'bottom',
  color: '#FFFFFF', highlight: '#FFD166', box: true, speakerColors: true,
};
