import type {Character, MouthCue, Word} from './types';

/** A script word before timing is known. */
export interface ScriptWord { text: string; speaker: string; line: number; paragraph: number }
/** Stage directions written in (round) or [square] brackets: never spoken, never captioned. */
export interface Direction { atWord: number; text: string }

export interface ParsedScript { words: ScriptWord[]; directions: Direction[] }

/** Find the character a "NAME:" prefix refers to: full name, id, or any single word of the name. */
export function matchSpeaker(label: string, characters: Character[]): string | null {
  const l = label.trim().toLowerCase();
  if (!l) return null;
  if (l === 'narrator' || l === 'narration' || l === 'vo') return 'narrator';
  for (const c of characters) if (c.name.toLowerCase() === l || c.id === l) return c.id;
  for (const c of characters) if (c.name.toLowerCase().split(/\s+/).includes(l)) return c.id;
  return null;
}

/**
 * Parse a script.
 *   Pip: Hello there!            -> spoken by Pip
 *   Professor Max: Good question -> spoken by Max
 *   Plain lines                  -> spoken by the narrator setting (a character id, or 'narrator')
 *   (Pip waves) / [night street] -> directions for the director, not spoken
 */
export function parseScript(script: string, characters: Character[], narrator: string): ParsedScript {
  const words: ScriptWord[] = [];
  const directions: Direction[] = [];
  let paragraph = 0;
  let lastSpeaker = narrator;
  const lines = script.replace(/\r\n?/g, '\n').split('\n');
  lines.forEach((raw, lineNo) => {
    let line = raw.trim();
    if (!line) { paragraph++; return; }
    let speaker = narrator;
    // directions written before the name, e.g. "(Pip waves) Max: Bye", still belong to this line
    let lead = '';
    const lm = line.match(/^((?:\s*(?:\([^)]*\)|\[[^\]]*\]))+)\s*(.*)$/);
    if (lm && lm[2]) { lead = lm[1] + ' '; line = lm[2]; }
    const m = line.match(/^([A-Za-zऀ-ॿ][\wऀ-ॿ .'-]{0,30}):\s*(.*)$/);
    if (m) {
      const who = matchSpeaker(m[1], characters);
      if (who) { speaker = who; line = m[2]; }
    } else if (/^[-–—]\s*/.test(line)) {
      speaker = lastSpeaker; // continuation dash
      line = line.replace(/^[-–—]\s*/, '');
    }
    lastSpeaker = speaker;
    line = lead + line;
    // pull out directions
    const re = /\(([^)]*)\)|\[([^\]]*)\]/g;
    let rest = '';
    let idx = 0;
    let mm: RegExpExecArray | null;
    while ((mm = re.exec(line))) {
      rest += line.slice(idx, mm.index) + ' \u0000' + (mm[1] ?? mm[2]).replace(/\s+/g, '\u0001') + ' ';
      idx = mm.index + mm[0].length;
    }
    rest += line.slice(idx);
    for (const tok of rest.split(/\s+/)) {
      if (!tok) continue;
      if (tok.startsWith('\u0000')) {
        directions.push({atWord: words.length, text: tok.slice(1).replace(/\u0001/g, ' ').trim()});
        continue;
      }
      if (!/[\p{L}\p{N}]/u.test(tok)) { // lone punctuation like "—" sticks to the previous word
        if (words.length) words[words.length - 1].text += ' ' + tok;
        continue;
      }
      words.push({text: tok, speaker, line: lineNo, paragraph});
    }
  });
  return {words, directions};
}

/** Text for Rhubarb's dialog hint and for the preview robot voice: spoken words only. */
export function spokenText(parsed: ParsedScript): string {
  return parsed.words.map((w) => w.text).join(' ');
}

/* ------------------------------- captions --------------------------------- */

export interface CaptionLine { words: Word[]; start: number; end: number; text: string; speaker: string }

const endsSentence = (t: string) => /[.!?।…]["'”’)]*$/.test(t);
const endsClause = (t: string) => /[,;:—–]["'”’)]*$/.test(t);

/** Group words into caption lines: break at sentence ends, speaker changes, long pauses, or when too long. */
export function captionLines(words: Word[], maxChars = 38, maxWords = 7): CaptionLine[] {
  const lines: CaptionLine[] = [];
  let cur: Word[] = [];
  const flush = () => {
    if (!cur.length) return;
    lines.push({words: cur, start: cur[0].start, end: cur[cur.length - 1].end,
      text: cur.map((w) => w.text).join(' '), speaker: cur[0].speaker});
    cur = [];
  };
  words.forEach((w, i) => {
    const prev = words[i - 1];
    if (cur.length && prev) {
      const len = cur.map((x) => x.text).join(' ').length + 1 + w.text.length;
      if (w.speaker !== prev.speaker || w.start - prev.end > 0.6 || len > maxChars || cur.length >= maxWords ||
        endsSentence(prev.text) || (endsClause(prev.text) && cur.length >= 3)) flush();
    }
    cur.push(w);
  });
  flush();
  // keep each line on screen until the next starts (if the gap is short) so captions don't flicker
  for (let i = 0; i < lines.length - 1; i++) {
    const gap = lines[i + 1].start - lines[i].end;
    if (gap > 0 && gap < 0.5) lines[i].end = lines[i + 1].start;
  }
  return lines;
}

const pad = (n: number, w = 2) => String(n).padStart(w, '0');
function stamp(t: number, sep: string): string {
  const ms = Math.max(0, Math.round(t * 1000));
  const h = Math.floor(ms / 3600000), m = Math.floor((ms % 3600000) / 60000), s = Math.floor((ms % 60000) / 1000);
  return `${pad(h)}:${pad(m)}:${pad(s)}${sep}${pad(ms % 1000, 3)}`;
}

export function toSrt(words: Word[]): string {
  return captionLines(words).map((l, i) =>
    `${i + 1}\n${stamp(l.start, ',')} --> ${stamp(l.end, ',')}\n${l.text}\n`).join('\n');
}

export function toVtt(words: Word[]): string {
  return 'WEBVTT\n\n' + captionLines(words).map((l) =>
    `${stamp(l.start, '.')} --> ${stamp(l.end, '.')}\n${l.text}\n`).join('\n');
}

/** Mouth shape at time t for one character: only when that character is the one speaking. */
export function visemeAt(t: number, characterId: string, words: Word[], cues: MouthCue[]): MouthCue['value'] {
  const w = wordAt(t, words, 0.12);
  if (!w || w.speaker !== characterId) return 'X';
  const c = cueAt(t, cues);
  return c ? c.value : 'X';
}

/** Binary search helpers (arrays are sorted by start). */
export function wordAt(t: number, words: Word[], slack = 0): Word | null {
  let lo = 0, hi = words.length - 1;
  while (lo <= hi) {
    const mid = (lo + hi) >> 1;
    const w = words[mid];
    if (t < w.start - slack) hi = mid - 1;
    else if (t > w.end + slack) lo = mid + 1;
    else return w;
  }
  return null;
}

export function cueAt(t: number, cues: MouthCue[]): MouthCue | null {
  let lo = 0, hi = cues.length - 1;
  while (lo <= hi) {
    const mid = (lo + hi) >> 1;
    const c = cues[mid];
    if (t < c.start) hi = mid - 1;
    else if (t >= c.end) lo = mid + 1;
    else return c;
  }
  return null;
}

/** Is this character speaking around time t? */
export function isSpeaking(t: number, characterId: string, words: Word[]): boolean {
  const w = wordAt(t, words, 0.25);
  return !!w && w.speaker === characterId;
}
