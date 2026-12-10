import {test} from 'node:test';
import assert from 'node:assert/strict';
import {BUILT_IN_CHARACTERS} from '../src/shared/characters';
import {captionLines, parseScript, toSrt, toVtt, visemeAt} from '../src/shared/script';
import {directScenes} from '../src/shared/director';
import type {Word} from '../src/shared/types';

const cast = BUILT_IN_CHARACTERS;

test('script: speakers, narrator, directions', () => {
  const p = parseScript('Pip: Hello there!\nProfessor Max: Good question.\nA plain line.\n\n(Pip waves) [park] Max: Bye', cast, 'narrator');
  assert.deepEqual(p.words.map((w) => w.speaker), ['pip', 'pip', 'max', 'max', 'narrator', 'narrator', 'narrator', 'max']);
  assert.equal(p.words[0].text, 'Hello');
  assert.equal(p.directions.length, 2);
  assert.equal(p.directions[0].text, 'Pip waves');
  assert.equal(p.words[7].paragraph, 1);
});

test('script: unknown NAME: prefix stays as spoken text', () => {
  const p = parseScript('Note: this is spoken', cast, 'pip');
  assert.equal(p.words[0].text, 'Note:');
  assert.equal(p.words[0].speaker, 'pip');
});

function timed(text: string, speaker = 'pip'): Word[] {
  return text.split(' ').map((t, i) => ({text: t, start: i * 0.4, end: i * 0.4 + 0.3, speaker, line: 0}));
}

test('captions break at sentence ends and stay in order', () => {
  const lines = captionLines(timed('One two three. Four five six seven eight nine ten eleven twelve.'));
  assert.equal(lines[0].text, 'One two three.');
  assert.ok(lines.every((l, i) => i === 0 || l.start >= lines[i - 1].start));
  assert.ok(lines.every((l) => l.words.length <= 7));
});

test('SRT and VTT formats', () => {
  const w = timed('Hello world.');
  assert.match(toSrt(w), /^1\n00:00:00,000 --> 00:00:00,700\nHello world\.\n/);
  assert.match(toVtt(w), /^WEBVTT\n\n00:00:00\.000 --> 00:00:00\.700\nHello world\./);
});

test('only the speaking character moves their mouth', () => {
  const words = timed('Hi there', 'max');
  const cues = [{start: 0, end: 1, value: 'D' as const}];
  assert.equal(visemeAt(0.1, 'max', words, cues), 'D');
  assert.equal(visemeAt(0.1, 'pip', words, cues), 'X');
});

test('director tiles the timeline, keeps speakers on stage, honours [place]', () => {
  const script = 'Pip: Hello everyone, welcome back!\n\n[classroom]\nPip: Professor Max, why is the sky blue?\nMax: Sunlight is made of many colours, and blue light bounces around the most.';
  const parsed = parseScript(script, cast, 'pip');
  const words: Word[] = parsed.words.map((w, i) => ({text: w.text, speaker: w.speaker, line: w.line, start: i * 0.45, end: i * 0.45 + 0.35}));
  const scenes = directScenes({words, paragraphs: parsed.words.map((w) => w.paragraph), directions: parsed.directions,
    characters: [cast[0], cast[1]], narrator: 'pip', duration: words[words.length - 1].end + 1});
  assert.equal(scenes[0].start, 0);
  for (let i = 1; i < scenes.length; i++) assert.equal(scenes[i].start, scenes[i - 1].end);
  assert.equal(scenes[0].cast[0].action, 'wave');
  const maxScene = scenes.find((s) => s.text.includes('Sunlight'))!;
  assert.equal(maxScene.background, 'classroom');
  assert.deepEqual(maxScene.cast.map((c) => c.characterId).sort(), ['max', 'pip']);
});

test('director keeps locked scenes', () => {
  const words = timed('Hello there friends. This is a test of locking.');
  const locked = {id: 'x', start: 0, end: 2, text: 'mine', emotion: 'happy' as const, background: 'space' as const,
    prop: 'star' as const, camera: 'wide' as const, cast: [], locked: true};
  const scenes = directScenes({words, paragraphs: words.map(() => 0), directions: [], characters: [cast[0]],
    narrator: 'pip', duration: 5, keep: [locked]});
  assert.equal(scenes[0].background, 'space');
  assert.ok(scenes.every((s, i) => i === 0 || s.start === scenes[i - 1].end));
});
