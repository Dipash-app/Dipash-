import Anthropic from '@anthropic-ai/sdk';
import {zodOutputFormat} from '@anthropic-ai/sdk/helpers/zod';
import {z} from 'zod';
import {mergeLocked, type DirectorInput} from '../shared/director';
import type {Scene} from '../shared/types';
import {getSettings} from './storage';

/* Optional: Claude as the director. Used only when an API key is set (ANTHROPIC_API_KEY on the server, or saved in
 * Settings). If the call fails or is declined, the caller falls back to the built-in director, so a video can
 * always be made. */

const MODEL = 'claude-opus-5-5';

const ACTIONS = ['idle', 'wave', 'point', 'think', 'explain', 'shrug', 'scratchHead', 'jump', 'laugh', 'surprised', 'walk', 'lookUp', 'celebrate', 'sad'] as const;
const EXPRESSIONS = ['neutral', 'happy', 'sad', 'surprised', 'worried', 'thinking', 'angry', 'tired', 'laughing', 'curious'] as const;
const BACKGROUNDS = ['plain', 'bedroom', 'street', 'classroom', 'park', 'desk', 'kitchen', 'space', 'stage'] as const;
const PROPS = ['none', 'lightbulb', 'question', 'spiral', 'clock', 'mug', 'book', 'heart', 'star', 'coin', 'exclaim', 'globe', 'rain', 'zzz'] as const;
const CAMERAS = ['wide', 'medium', 'close', 'pushIn', 'pullOut', 'panLeft', 'panRight'] as const;

const Plan = z.object({
  scenes: z.array(z.object({
    first_sentence: z.number().int().describe('Index of the first sentence in this scene'),
    emotion: z.enum(EXPRESSIONS),
    background: z.enum(BACKGROUNDS),
    prop: z.enum(PROPS),
    camera: z.enum(CAMERAS),
    cast: z.array(z.object({
      character_id: z.string(),
      action: z.enum(ACTIONS),
      expression: z.enum(EXPRESSIONS),
    })),
  })),
});

export function claudeKey(): string | undefined {
  return process.env.ANTHROPIC_API_KEY || getSettings().anthropicApiKey || undefined;
}

export async function claudeDirector(input: DirectorInput): Promise<Scene[] | null> {
  const apiKey = claudeKey();
  if (!apiKey || !input.words.length) return null;

  // sentences with timings
  const sents: {i: number; start: number; end: number; speaker: string; text: string}[] = [];
  let cur: typeof input.words = [];
  const wordSent: number[] = [];
  input.words.forEach((w, k) => {
    cur.push(w);
    wordSent[k] = sents.length;
    const next = input.words[k + 1];
    if (!next || /[.!?।…]["'”’)]*$/.test(w.text) || next.speaker !== w.speaker) {
      sents.push({i: sents.length, start: cur[0].start, end: w.end, speaker: w.speaker, text: cur.map((x) => x.text).join(' ')});
      cur = [];
    }
  });
  const directions = input.directions.map((d) =>
    `at sentence ${wordSent[Math.min(d.atWord, wordSent.length - 1)]}: ${d.text}`);

  const cast = input.characters.map((c) => `- ${c.id}: ${c.name}, ${c.role}. ${c.personality}`).join('\n');
  const prompt = `You are directing a short animated YouTube video with recurring 2D characters drawn as black ink line art.
Split the narration into scenes and decide, for each scene, who is on screen and what they do.

Cast (use these ids only):
${cast}
Lines spoken by "narrator" are read off-screen; the host (${input.characters[0]?.id}) should usually be on screen acting them out.

Guidelines:
- A scene is usually 3–8 seconds; change scene when the place, the speaker or the idea changes.
- 1–3 characters per scene. Characters who speak in a scene should be in it. Characters mentioned by name may appear.
- Pick actions that match what is said (wave for greetings, point when showing, think for questions, celebrate for wins).
  Vary actions between scenes so it never looks repetitive.
- Use props sparingly, when they add meaning. Keep the same background while the story stays in one place.
- Follow any stage directions.

Sentences (index, seconds, speaker, text):
${sents.map((s) => `${s.i} [${s.start.toFixed(1)}–${s.end.toFixed(1)}] ${s.speaker}: ${s.text}`).join('\n')}
${directions.length ? `\nStage directions:\n${directions.join('\n')}` : ''}

Return scenes in order. The first scene must start at sentence 0.`;

  const client = new Anthropic({apiKey, timeout: 5 * 60_000});
  const response = await client.messages.parse({
    model: MODEL,
    max_tokens: 16000,
    output_config: {effort: 'medium', format: zodOutputFormat(Plan)},
    messages: [{role: 'user', content: prompt}],
  });
  if (response.stop_reason === 'refusal') throw new Error('Claude declined this script');
  const plan = response.parsed_output;
  if (!plan || !plan.scenes.length) throw new Error('no plan returned');

  const ids = new Set(input.characters.map((c) => c.id));
  const starts = [...new Set(plan.scenes.map((s) => Math.max(0, Math.min(sents.length - 1, s.first_sentence))))];
  const ordered = plan.scenes
    .map((s) => ({...s, first_sentence: Math.max(0, Math.min(sents.length - 1, s.first_sentence))}))
    .filter((s, i, arr) => arr.findIndex((x) => x.first_sentence === s.first_sentence) === i)
    .sort((a, b) => a.first_sentence - b.first_sentence);
  if (!starts.includes(0) && ordered.length) ordered[0].first_sentence = 0;

  const scenes: Scene[] = ordered.map((s, i) => {
    const next = ordered[i + 1];
    const lastSentence = next ? next.first_sentence - 1 : sents.length - 1;
    const text = sents.slice(s.first_sentence, lastSentence + 1).map((x) => x.text).join(' ');
    const members = s.cast.filter((m) => ids.has(m.character_id)).slice(0, 3);
    if (!members.length) members.push({character_id: input.characters[0].id, action: 'explain', expression: s.emotion});
    const xs = members.length === 1 ? [0.36] : members.length === 2 ? [0.3, 0.7] : [0.2, 0.5, 0.8];
    return {
      id: `s${i + 1}`,
      start: i === 0 ? 0 : sents[s.first_sentence].start - 0.08,
      end: 0, text, emotion: s.emotion, background: s.background, prop: s.prop, camera: s.camera,
      cast: members.map((m, k) => ({characterId: m.character_id, action: m.action, expression: m.expression,
        x: xs[k], scale: 1, flip: k > 0 && k === members.length - 1})),
    };
  });
  scenes.forEach((s, i) => { s.end = i < scenes.length - 1 ? scenes[i + 1].start : Math.max(input.duration, s.start + 1); });
  return input.keep?.length ? mergeLocked(scenes, input.keep) : scenes;
}
