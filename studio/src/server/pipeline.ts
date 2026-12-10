import fs from 'node:fs';
import path from 'node:path';
import {execFile} from 'node:child_process';
import {promisify} from 'node:util';
import {directScenes, suggestPublishText} from '../shared/director';
import {parseScript, spokenText} from '../shared/script';
import type {Character, EpisodeProps, MouthCue, Project, Viseme, Word} from '../shared/types';
import {buildEpisodeProps} from '../shared/episode';
import {listCharacters, projectDir, ROOT, saveProject} from './storage';
import {claudeDirector} from './llm';

const run = promisify(execFile);
const PY = process.env.PYTHON ?? 'python3';
const RHUBARB = process.env.RHUBARB ?? path.join(ROOT, 'vendor/rhubarb/rhubarb');

export type Progress = (fraction: number, message: string) => void;

export function castOf(p: Project): Character[] {
  const all = listCharacters();
  const cast = p.cast.map((id) => all.find((c) => c.id === id)).filter(Boolean) as Character[];
  if (p.narrator !== 'narrator' && !cast.some((c) => c.id === p.narrator)) {
    const n = all.find((c) => c.id === p.narrator);
    if (n) cast.unshift(n);
  }
  return cast.length ? cast : all.slice(0, 1);
}

async function probeDuration(file: string): Promise<number> {
  const {stdout} = await run('ffprobe', ['-v', 'error', '-show_entries', 'format=duration', '-of', 'default=nk=1:nw=1', file]);
  return Number(stdout.trim()) || 0;
}

/** Keep the upload, and make a 16 kHz mono WAV for analysis plus an AAC copy browsers and the renderer can play. */
export async function importAudio(p: Project, uploaded: string, originalName: string): Promise<Project> {
  const dir = projectDir(p.id);
  const ext = (path.extname(originalName) || '.audio').toLowerCase().replace(/[^.a-z0-9]/g, '');
  const orig = `voice-original${ext}`;
  fs.renameSync(uploaded, path.join(dir, orig));
  await run('ffmpeg', ['-y', '-v', 'error', '-i', path.join(dir, orig), '-ac', '1', '-ar', '16000', path.join(dir, 'voice-16k.wav')]);
  await run('ffmpeg', ['-y', '-v', 'error', '-i', path.join(dir, orig), '-vn', '-c:a', 'aac', '-b:a', '192k', path.join(dir, 'voice.m4a')]);
  p.audioFile = 'voice.m4a';
  p.audioWav = 'voice-16k.wav';
  p.audioIsPlaceholder = false;
  p.duration = await probeDuration(path.join(dir, 'voice-16k.wav'));
  p.words = []; p.mouthCues = [];
  return saveProject(p);
}

/** Offline robot voice (eSpeak NG) so the whole flow can be tried before a real recording exists. */
export async function placeholderVoice(p: Project): Promise<Project> {
  const parsed = parseScript(p.script, castOf(p), p.narrator);
  const text = spokenText(parsed);
  if (!text.trim()) throw new Error('The script is empty.');
  const dir = projectDir(p.id);
  const raw = path.join(dir, 'voice-robot.wav');
  await run('espeak-ng', ['-v', p.language === 'hi' ? 'hi' : 'en-us+m3', '-s', '150', '-g', '6', '-w', raw, text], {maxBuffer: 1 << 26});
  await run('ffmpeg', ['-y', '-v', 'error', '-i', raw, '-ac', '1', '-ar', '16000', path.join(dir, 'voice-16k.wav')]);
  await run('ffmpeg', ['-y', '-v', 'error', '-i', raw, '-c:a', 'aac', '-b:a', '128k', path.join(dir, 'voice.m4a')]);
  fs.rmSync(raw, {force: true});
  p.audioFile = 'voice.m4a';
  p.audioWav = 'voice-16k.wav';
  p.audioIsPlaceholder = true;
  p.duration = await probeDuration(path.join(dir, 'voice-16k.wav'));
  p.words = []; p.mouthCues = [];
  return saveProject(p);
}

/** Word timings: the script's own words, timed against the recording. */
export async function alignWords(p: Project, progress: Progress): Promise<{words: Word[]; paragraphs: number[]}> {
  const parsed = parseScript(p.script, castOf(p), p.narrator);
  if (!parsed.words.length) return {words: [], paragraphs: []};
  if (!p.audioWav) throw new Error('Add the narration audio first.');
  progress(0.05, 'Timing every word against your audio…');
  const req = path.join(projectDir(p.id), 'align-request.json');
  fs.writeFileSync(req, JSON.stringify({audio: path.join(projectDir(p.id), p.audioWav),
    words: parsed.words.map((w) => w.text), lang: p.language}));
  const {stdout} = await run(PY, [path.join(ROOT, 'align/align.py'), req], {maxBuffer: 1 << 28, timeout: 20 * 60_000});
  fs.rmSync(req, {force: true});
  const res = JSON.parse(stdout) as {words: {start: number; end: number}[]};
  const words: Word[] = parsed.words.map((w, i) => ({text: w.text, speaker: w.speaker, line: w.line,
    start: res.words[i].start, end: res.words[i].end}));
  return {words, paragraphs: parsed.words.map((w) => w.paragraph)};
}

/** Mouth shapes from the audio (Rhubarb). English uses its recogniser; other languages use phonetic mode. */
export async function lipSync(p: Project, progress: Progress): Promise<MouthCue[]> {
  if (!p.audioWav) return [];
  if (!fs.existsSync(RHUBARB)) {
    progress(0.6, 'Lip-sync tool not installed; mouths will use a simple talk cycle.');
    return [];
  }
  progress(0.45, 'Working out mouth shapes…');
  const dir = projectDir(p.id);
  const dialog = path.join(dir, 'dialog.txt');
  fs.writeFileSync(dialog, spokenText(parseScript(p.script, castOf(p), p.narrator)));
  const args = ['-f', 'json', '--extendedShapes', 'GHX', '-q', path.join(dir, p.audioWav)];
  if (p.language === 'en') args.unshift('-d', dialog); else args.unshift('-r', 'phonetic');
  const {stdout} = await run(RHUBARB, args, {maxBuffer: 1 << 28, timeout: 30 * 60_000});
  fs.rmSync(dialog, {force: true});
  const json = JSON.parse(stdout) as {mouthCues: {start: number; end: number; value: string}[]};
  return json.mouthCues.map((c) => ({start: c.start, end: c.end, value: c.value as Viseme}));
}

/** Fallback mouth movement when Rhubarb isn't available: open/close per syllable-ish beat inside each word. */
export function simpleMouth(words: Word[]): MouthCue[] {
  const shapes: Viseme[] = ['C', 'B', 'D', 'B', 'E', 'C', 'F', 'B'];
  const cues: MouthCue[] = [];
  let k = 0;
  for (const w of words) {
    const beats = Math.max(1, Math.round((w.end - w.start) / 0.11));
    const step = (w.end - w.start) / beats;
    for (let i = 0; i < beats; i++) cues.push({start: w.start + i * step, end: w.start + (i + 1) * step, value: shapes[k++ % shapes.length]});
  }
  return cues;
}

/** Plan the scenes: Claude when a key is set (falls back on any failure), otherwise the built-in director. */
export async function planScenes(p: Project, paragraphs: number[], progress: Progress, useClaude = true): Promise<{source: string}> {
  const cast = castOf(p);
  const parsed = parseScript(p.script, cast, p.narrator);
  const input = {words: p.words, paragraphs, directions: parsed.directions, characters: cast, narrator: p.narrator,
    duration: p.duration ?? 0, keep: p.scenes.filter((s) => s.locked)};
  let source = 'built-in director';
  let scenes = null;
  if (useClaude) {
    try {
      progress(0.75, 'Claude is directing the scenes…');
      scenes = await claudeDirector(input);
      if (scenes) source = 'Claude';
    } catch (e) {
      progress(0.8, `Claude couldn't plan this one (${(e as Error).message}); using the built-in director.`);
    }
  }
  p.scenes = scenes ?? directScenes(input);
  return {source};
}

/** Script + audio → words, mouth shapes, scenes, publish text. */
export async function analyze(p: Project, progress: Progress): Promise<Project> {
  const {words, paragraphs} = await alignWords(p, progress);
  p.words = words;
  if (!p.duration && words.length) p.duration = words[words.length - 1].end + 0.8;
  const cues = await lipSync(p, progress);
  p.mouthCues = cues.length ? cues : simpleMouth(words);
  const {source} = await planScenes(p, paragraphs, progress);
  const sug = suggestPublishText(p.title, p.words, p.scenes, castOf(p));
  if (!p.publish.title) p.publish.title = sug.title;
  if (!p.publish.description) p.publish.description = sug.description;
  if (!p.publish.tags.length) p.publish.tags = sug.tags;
  progress(1, `Done: ${words.length} words timed, ${p.scenes.length} scenes planned by the ${source}.`);
  return saveProject(p);
}

export function paragraphsFor(p: Project): number[] {
  return parseScript(p.script, castOf(p), p.narrator).words.map((w) => w.paragraph);
}

export function episodeProps(p: Project, audioBaseUrl: string | null, aspect = p.aspect): EpisodeProps {
  const audio = p.audioFile && audioBaseUrl ? `${audioBaseUrl}/media/${p.id}/${p.audioFile}` : null;
  return buildEpisodeProps(p, listCharacters(), audio, aspect);
}
