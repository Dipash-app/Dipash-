import type {Character} from './types';

export const PIP_ACCENT = '#E8532B';

/** Built-in cast. Pip is drawn from the storyboard description: round head, ears, one curled hair strand,
 *  short soft arched brows, dot eyes, oversized turtleneck with puffed sleeves, red-orange collar tab with one
 *  dot (viewer's right), thin straight legs, white sneakers. Black ink on white, one red-orange accent. */
export const BUILT_IN_CHARACTERS: Character[] = [
  {
    id: 'pip', name: 'Pip', personality: 'Curious, funny, a little anxious', role: 'Main host',
    captionColor: '#FFD166', builtIn: true,
    look: {headShape: 'round', ears: 'round', hair: 'curl', outfit: 'turtleneck', glasses: 'none', extra: 'none',
      accent: PIP_ACCENT, height: 1, headSize: 1},
  },
  {
    id: 'max', name: 'Professor Max', personality: 'Patient, clever, loves facts', role: 'Explains facts',
    captionColor: '#7FDBFF', builtIn: true,
    look: {headShape: 'oval', ears: 'round', hair: 'tuft', outfit: 'labcoat', glasses: 'round', extra: 'mustache',
      accent: '#3D7DD8', height: 1.15, headSize: 0.95},
  },
  {
    id: 'coco', name: 'Coco', personality: 'Cute, innocent, easily amazed', role: 'Comic relief',
    captionColor: '#FF9EC7', builtIn: true,
    look: {headShape: 'round', ears: 'cat', hair: 'bob', outfit: 'dress', glasses: 'none', extra: 'none',
      accent: '#E0457B', height: 0.82, headSize: 1.1},
  },
  {
    id: 'robo', name: 'Robo', personality: 'Precise, literal, secretly kind', role: 'Technology expert',
    captionColor: '#9BE564', builtIn: true,
    look: {headShape: 'square', ears: 'none', hair: 'bald', outfit: 'robot', glasses: 'none', extra: 'antenna',
      accent: '#2FA36B', height: 1.05, headSize: 1},
  },
];

export function newCharacterId(name: string): string {
  const base = name.toLowerCase().replace(/[^a-z0-9]+/g, '-').replace(/^-|-$/g, '') || 'character';
  return `${base}-${Math.random().toString(36).slice(2, 6)}`;
}
