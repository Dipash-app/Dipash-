import type {Action, Background, Camera, CastMember, Character, Expression, Prop, Scene, Word} from './types';
import type {Direction} from './script';

/* The built-in director: reads the timed script and decides, scene by scene, who is on screen, what they do,
 * their expression, the background, a prop and the camera. It runs instantly and offline. When a Claude API
 * key is configured the server can ask Claude instead, and falls back to this if that fails. */

const has = (text: string, list: string[]) => list.some((k) => new RegExp(`(^|[^\\p{L}])${k}`, 'iu').test(text));

const EMOTIONS: [Expression, string[]][] = [
  ['laughing', ['haha', 'laugh', 'funny', 'joke', 'lol', 'hilarious', 'giggl', 'हँस', 'मज़ा']],
  ['surprised', ['wow', 'whoa', 'amazing', 'incredible', 'what\\?', 'really\\?', 'suddenly', 'shock', 'unbelievable', 'surpris', 'अरे', 'वाह']],
  ['sad', ['sad', 'sorry', 'cry', 'tears', 'lonely', 'lost', 'miss ', 'unfortunately', 'died', 'दुख', 'उदास']],
  ['worried', ['worr', 'anxious', 'afraid', 'scared', 'fear', 'nervous', 'awake', 'overthink', 'panic', 'चिंता', 'डर']],
  ['angry', ['angry', 'mad at', 'furious', 'annoy', 'hate', 'unfair', 'गुस्सा']],
  ['tired', ['tired', 'sleepy', 'exhausted', 'yawn', 'late night', 'थक']],
  ['thinking', ['think', 'wonder', 'why', 'how come', 'maybe', 'perhaps', 'idea', 'imagine', 'सोच', 'क्यों']],
  ['happy', ['happy', 'great', 'love', 'yay', 'awesome', 'glad', 'smile', 'fun', 'beautiful', 'thank', 'खुश', 'अच्छा']],
];

const BACKGROUNDS: [Background, string[]][] = [
  ['bedroom', ['bed', 'sleep', 'night', 'dream', 'pillow', 'awake', 'bedroom', 'रात', 'नींद']],
  ['street', ['street', 'walk', 'road', 'city', 'outside at night', 'lamp', 'town', 'सड़क']],
  ['classroom', ['school', 'class', 'teacher', 'professor', 'lesson', 'learn', 'exam', 'board', 'स्कूल']],
  ['park', ['sky', 'sun', 'park', 'tree', 'outside', 'garden', 'cloud', 'grass', 'आसमान', 'पार्क']],
  ['desk', ['desk', 'work', 'office', 'coffee', 'laptop', 'computer', 'study', 'morning', 'काम']],
  ['kitchen', ['kitchen', 'cook', 'food', 'eat', 'breakfast', 'lunch', 'dinner', 'खाना']],
  ['space', ['space', 'planet', 'star', 'moon', 'rocket', 'galaxy', 'universe', 'अंतरिक्ष']],
  ['stage', ['welcome', 'subscribe', 'episode', 'today we', 'hello everyone', 'namaste', 'see you next']],
];

const PROPS: [Prop, string[]][] = [
  ['lightbulb', ['idea', 'realis', 'realiz', 'understand', 'figured', 'answer', 'solution', 'aha']],
  ['spiral', ['worr', 'overthink', 'anxious', 'confus', 'dizzy', 'spiral']],
  ['clock', ['time', 'clock', 'late', 'hour', 'minute', 'deadline', 'alarm']],
  ['mug', ['coffee', 'tea', 'mug', 'चाय']],
  ['book', ['book', 'read', 'study', 'page', 'story']],
  ['heart', ['love', 'heart', 'care', 'friend']],
  ['coin', ['money', 'rupee', 'dollar', 'price', 'cost', 'rich', 'paisa']],
  ['globe', ['world', 'earth', 'country', 'planet', 'globe']],
  ['star', ['star', 'best', 'win', 'amazing', 'success']],
  ['rain', ['rain', 'storm', 'weather', 'बारिश']],
  ['zzz', ['sleep', 'nap', 'snore', 'zzz']],
  ['exclaim', ['wow', 'suddenly', 'alert', 'warning', 'careful']],
];

const ACTION_WORDS: [Action, string[]][] = [
  ['wave', ['wave', 'waves', 'hello', 'hi ', 'bye', 'goodbye', 'welcome', 'namaste']],
  ['point', ['point', 'look at', 'this is', 'over there', 'see this', 'here is', 'check']],
  ['scratchHead', ['scratch', 'confus', "don't get", 'puzzl', 'huh']],
  ['shrug', ['shrug', "don't know", 'no idea', 'whatever', 'who knows', 'pata nahi']],
  ['jump', ['jump', 'yay', 'excited', 'hooray']],
  ['celebrate', ['celebrat', 'we won', 'i won', 'we did it', 'success', 'cheer']],
  ['laugh', ['laugh', 'haha', 'giggl']],
  ['think', ['think', 'wonder', 'hmm', 'ponder', 'consider']],
  ['walk', ['walk', 'walks', 'enter', 'arrive', 'comes in', 'goes to']],
  ['lookUp', ['look up', 'looks up', 'sky', 'above', 'stars']],
  ['surprised', ['wow', 'whoa', 'gasp', 'shock', 'what!']],
  ['sad', ['cry', 'sigh', 'sad']],
];

function detect<T>(text: string, table: [T, string[]][]): T | null {
  for (const [k, words] of table) if (has(text, words)) return k;
  return null;
}

function emotionOf(text: string): Expression {
  const e = detect(text, EMOTIONS);
  if (e) return e;
  if (/\?\s*$/.test(text)) return 'curious';
  if (/!/.test(text)) return 'happy';
  return 'neutral';
}

function actionFor(text: string, emotion: Expression, speaking: boolean, i: number): Action {
  const a = detect(text, ACTION_WORDS);
  if (a) return a;
  if (!speaking) {
    if (emotion === 'surprised') return 'surprised';
    if (emotion === 'laughing') return 'laugh';
    if (emotion === 'sad') return 'sad';
    return emotion === 'thinking' || emotion === 'curious' ? 'think' : 'idle';
  }
  switch (emotion) {
    case 'surprised': return 'surprised';
    case 'laughing': return 'laugh';
    case 'sad': return 'sad';
    case 'thinking': return i % 2 ? 'scratchHead' : 'think';
    case 'curious': return 'think';
    case 'happy': return i % 3 === 0 ? 'celebrate' : 'explain';
    case 'worried': return 'shrug';
    default: return i % 2 ? 'explain' : 'idle';
  }
}

interface Sentence { words: Word[]; text: string; speaker: string; paragraph: number; start: number; end: number; firstIndex: number }

function sentences(words: Word[], paragraphOf: (i: number) => number): Sentence[] {
  const out: Sentence[] = [];
  let cur: Word[] = [];
  let first = 0;
  words.forEach((w, i) => {
    if (!cur.length) first = i;
    cur.push(w);
    const next = words[i + 1];
    const boundary = !next || /[.!?।…]["'”’)]*$/.test(w.text) || next.speaker !== w.speaker ||
      paragraphOf(i + 1) !== paragraphOf(i);
    if (boundary) {
      out.push({words: cur, text: cur.map((x) => x.text).join(' '), speaker: w.speaker, paragraph: paragraphOf(i),
        start: cur[0].start, end: w.end, firstIndex: first});
      cur = [];
    }
  });
  return out;
}

export interface DirectorInput {
  words: Word[];
  paragraphs: number[]; // paragraph index for every word
  directions: Direction[];
  characters: Character[]; // the project's cast, first = main host
  narrator: string;
  duration: number;
  keep?: Scene[]; // locked scenes to keep
}

export function directScenes(input: DirectorInput): Scene[] {
  const {words, characters, narrator, duration, directions} = input;
  const host = characters[0]?.id ?? 'pip';
  if (!words.length) {
    return [{id: 's1', start: 0, end: Math.max(1, duration), text: '', emotion: 'happy', background: 'stage',
      prop: 'none', camera: 'wide', cast: [member(host, 'wave', 'happy', 0.5)]}];
  }
  const sents = sentences(words, (i) => input.paragraphs[i] ?? 0);

  // group sentences into scenes
  const groups: Sentence[][] = [];
  let g: Sentence[] = [];
  for (const s of sents) {
    if (g.length) {
      const gStart = g[0].start;
      const prev = g[g.length - 1];
      const tooLong = s.end - gStart > 8.5;
      const newPara = s.paragraph !== prev.paragraph;
      const speakerChange = s.speaker !== prev.speaker && prev.end - gStart > 2.5;
      const placeChange = !!detect(s.text, BACKGROUNDS) && detect(s.text, BACKGROUNDS) !== detect(g.map((x) => x.text).join(' '), BACKGROUNDS);
      if (tooLong || newPara || speakerChange || (placeChange && prev.end - gStart > 2)) { groups.push(g); g = []; }
    }
    g.push(s);
  }
  if (g.length) groups.push(g);
  // merge very short scenes into the previous one
  for (let i = groups.length - 1; i > 0; i--) {
    const d = groups[i][groups[i].length - 1].end - groups[i][0].start;
    if (d < 1.8) { groups[i - 1].push(...groups[i]); groups.splice(i, 1); }
  }

  let background: Background = 'stage';
  let lastPara = -1;
  const BG_NAMES: Background[] = ['plain', 'bedroom', 'street', 'classroom', 'park', 'desk', 'kitchen', 'space', 'stage'];
  // everyone who speaks in a paragraph stays on stage for the whole conversation
  const paraSpeakers = new Map<number, string[]>();
  for (const s of sents) {
    const id = s.speaker === 'narrator' ? host : s.speaker;
    const list = paraSpeakers.get(s.paragraph) ?? [];
    if (!list.includes(id)) list.push(id);
    paraSpeakers.set(s.paragraph, list);
  }
  const scenes: Scene[] = [];
  groups.forEach((grp, i) => {
    const text = grp.map((s) => s.text).join(' ');
    const firstWord = grp[0].firstIndex;
    const lastWord = grp[grp.length - 1].firstIndex + grp[grp.length - 1].words.length;
    const dirs = directions.filter((d) => d.atWord >= firstWord && d.atWord < lastWord).map((d) => d.text).join('. ');
    const all = `${dirs} ${text}`;
    const emotion = emotionOf(text);
    // Place: a stage direction always wins ([classroom], or "(walks to the park)"); otherwise a new paragraph may
    // move to a new place if its words suggest one; inside a paragraph the place stays the same.
    const para = grp[0].paragraph;
    const named = BG_NAMES.find((b) => new RegExp(`\\b${b}\\b`, 'i').test(dirs));
    const fromDirs = named ?? detect(dirs, BACKGROUNDS);
    if (fromDirs) background = fromDirs;
    else if (para !== lastPara) background = detect(text, BACKGROUNDS) ?? (i === 0 ? 'stage' : background);
    lastPara = para;

    // who's on stage: speakers, characters named in the text or directions, and the host for narration
    const ids: string[] = [];
    const add = (id: string) => { if (id !== 'narrator' && !ids.includes(id) && characters.some((c) => c.id === id)) ids.push(id); };
    // stable order inside a paragraph so nobody swaps sides between shots
    for (const id of paraSpeakers.get(grp[0].paragraph) ?? []) add(id);
    grp.forEach((s) => add(s.speaker === 'narrator' ? host : s.speaker));
    for (const c of characters) {
      const names = [c.name, ...c.name.split(/\s+/).filter((n) => n.length > 2 && !/^(professor|doctor|dr|mr|mrs|ms|the)$/i.test(n))];
      if (names.some((n) => has(all, [n.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')]))) add(c.id);
    }
    if (!ids.length) add(host);
    const cast = ids.slice(0, 3);
    const xs = cast.length === 1 ? [0.36] : cast.length === 2 ? [0.3, 0.7] : [0.2, 0.5, 0.8];

    const members: CastMember[] = cast.map((id, k) => {
      const speaking = grp.some((s) => s.speaker === id || (s.speaker === 'narrator' && id === host && narrator === host));
      const own = grp.filter((s) => s.speaker === id).map((s) => s.text).join(' ') || text;
      const c = characters.find((x) => x.id === id)!;
      const dirForMe = directions.filter((d) => d.atWord >= firstWord && d.atWord < lastWord &&
        has(d.text, [c.name.split(/\s+/).pop()!, c.id])).map((d) => d.text).join(' ');
      const myEmotion = dirForMe ? emotionOf(dirForMe) !== 'neutral' ? emotionOf(dirForMe) : emotionOf(own) : emotionOf(own);
      if (!speaking && !dirForMe) {
        // listeners react to what they hear instead of copying the speaker's gestures
        const react: Expression = emotion === 'surprised' || emotion === 'happy' || emotion === 'laughing' ? 'happy'
          : emotion === 'curious' || emotion === 'thinking' ? 'curious' : emotion === 'sad' ? 'sad' : 'neutral';
        const act: Action = emotion === 'laughing' ? 'laugh' : emotion === 'curious' || emotion === 'thinking' ? 'think' : 'idle';
        return member(id, act, react, xs[k], k > 0 && k === cast.length - 1);
      }
      const action = dirForMe ? (detect(dirForMe, ACTION_WORDS) ?? actionFor(own, myEmotion, speaking, i + k))
        : actionFor(own, myEmotion, speaking, i + k);
      return member(id, action, myEmotion, xs[k], k > 0 && k === cast.length - 1);
    });

    const prop: Prop = detect(all, PROPS) ?? (/\?/.test(text) && emotion !== 'happy' ? 'question' : 'none');
    const camera: Camera = cast.length > 1 ? (i % 2 ? 'medium' : 'wide')
      : emotion === 'surprised' || emotion === 'laughing' ? 'close'
      : (['pushIn', 'medium', 'wide', 'panRight', 'pullOut'] as Camera[])[i % 5];

    scenes.push({
      id: `s${i + 1}`,
      start: i === 0 ? 0 : grp[0].start - 0.08,
      end: 0,
      text, emotion, background, prop, camera, cast: members,
    });
  });
  scenes.forEach((s, i) => { s.end = i < scenes.length - 1 ? scenes[i + 1].start : Math.max(duration, s.start + 1); });

  // keep locked scenes the owner edited: replace planned scenes that overlap them
  if (input.keep?.length) return mergeLocked(scenes, input.keep);
  return scenes;
}

function member(characterId: string, action: Action, expression: Expression, x: number, flip = false): CastMember {
  return {characterId, action, expression, x, scale: 1, flip};
}

export function mergeLocked(planned: Scene[], locked: Scene[]): Scene[] {
  const keep = locked.filter((s) => s.locked);
  const free = planned.filter((p) => !keep.some((k) => p.start < k.end && p.end > k.start));
  const all = [...free, ...keep].sort((a, b) => a.start - b.start);
  // re-tile so there are no gaps
  for (let i = 0; i < all.length - 1; i++) {
    if (!all[i].locked) all[i].end = all[i + 1].start;
    else if (!all[i + 1].locked) all[i + 1].start = all[i].end;
  }
  return all.map((s, i) => ({...s, id: `s${i + 1}`}));
}

/* ------------------------------ YouTube text ------------------------------ */

const STOP = new Set(('the a an and or but so to of in on at for with is are was were be been it its this that these those he she ' +
  'they we you i me my his her their our your him them what why how when where who which there here then than ' +
  'just very really about into from out up down over said says asked did does do not no yes can could would should ' +
  'will shall have has had also more most some any all one two like know want wanted get got make made let lets').split(' '));

function fmtTime(t: number): string {
  const s = Math.floor(t);
  const h = Math.floor(s / 3600), m = Math.floor((s % 3600) / 60), ss = s % 60;
  return h ? `${h}:${String(m).padStart(2, '0')}:${String(ss).padStart(2, '0')}` : `${m}:${String(ss).padStart(2, '0')}`;
}

export function suggestPublishText(title: string, words: Word[], scenes: Scene[], characters: Character[]) {
  const text = words.map((w) => w.text).join(' ');
  const counts = new Map<string, number>();
  for (const raw of text.toLowerCase().split(/\s+/)) {
    const w = raw.replace(/[^\p{L}\p{N}'-]/gu, '');
    if (w.length < 4 || STOP.has(w)) continue;
    counts.set(w, (counts.get(w) ?? 0) + 1);
  }
  const keywords = [...counts.entries()].sort((a, b) => b[1] - a[1]).slice(0, 8).map(([w]) => w);
  const firstSentences = text.split(/(?<=[.!?।])\s+/).slice(0, 2).join(' ');
  const names = characters.map((c) => c.name);

  // chapters: YouTube needs the first at 0:00, at least three, each at least 10 s long
  const chapters: {t: number; label: string}[] = [];
  let lastT = -999;
  for (const s of scenes) {
    if (s.start - lastT < 25) continue;
    const label = s.text.split(/(?<=[.!?।])\s+/)[0].replace(/^(\w+):\s*/, '').slice(0, 60);
    chapters.push({t: chapters.length ? s.start : 0, label: chapters.length ? label : 'Intro'});
    lastT = s.start;
  }
  const chapterText = chapters.length >= 3 && words.length && words[words.length - 1].end > 60
    ? '\n\nChapters\n' + chapters.map((c) => `${fmtTime(c.t)} ${c.label}`).join('\n') : '';

  const hashtags = keywords.slice(0, 3).map((k) => '#' + k.replace(/[^\p{L}\p{N}]/gu, ''));
  return {
    title: title.slice(0, 100),
    description: `${firstSentences}\n\nStarring ${names.join(', ')}.${chapterText}\n\n${hashtags.join(' ')}`.trim(),
    tags: [...new Set([...keywords, ...names.map((n) => n.toLowerCase()), 'animation', 'cartoon'])].slice(0, 15),
  };
}
