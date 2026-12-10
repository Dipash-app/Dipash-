import fs from 'node:fs';
import path from 'node:path';
import crypto from 'node:crypto';
import {BUILT_IN_CHARACTERS} from '../shared/characters';
import {DEFAULT_CAPTIONS, type Character, type Project} from '../shared/types';

/* Everything is kept in plain files under DATA_DIR (default studio/data):
 *   projects/<id>/project.json + audio + renders
 *   characters.json   the owner's character library (built-ins are always added)
 *   settings.json     API keys and YouTube tokens (file mode 600, never sent to the browser) */

export const ROOT = path.resolve(path.dirname(new URL(import.meta.url).pathname), '../..');
export const DATA = path.resolve(process.env.DATA_DIR ?? path.join(ROOT, 'data'));
const PROJECTS = path.join(DATA, 'projects');
fs.mkdirSync(PROJECTS, {recursive: true});

export const projectDir = (id: string) => {
  if (!/^[a-z0-9-]+$/.test(id)) throw new Error('bad project id');
  return path.join(PROJECTS, id);
};

function writeJson(file: string, data: unknown, mode?: number) {
  const tmp = file + '.tmp';
  fs.writeFileSync(tmp, JSON.stringify(data, null, 2), mode ? {mode} : undefined);
  fs.renameSync(tmp, file);
}

export function listProjects(): Project[] {
  return fs.readdirSync(PROJECTS)
    .filter((d) => fs.existsSync(path.join(PROJECTS, d, 'project.json')))
    .map((d) => getProject(d))
    .sort((a, b) => b.updatedAt.localeCompare(a.updatedAt));
}

export function getProject(id: string): Project {
  return JSON.parse(fs.readFileSync(path.join(projectDir(id), 'project.json'), 'utf8'));
}

export function saveProject(p: Project): Project {
  p.updatedAt = new Date().toISOString();
  fs.mkdirSync(projectDir(p.id), {recursive: true});
  writeJson(path.join(projectDir(p.id), 'project.json'), p);
  return p;
}

export function createProject(title: string): Project {
  const now = new Date().toISOString();
  const id = `${now.slice(0, 10)}-${crypto.randomBytes(3).toString('hex')}`;
  return saveProject({
    id, title: title || 'Untitled video', script: '', language: 'en', aspect: '16:9', narrator: 'pip',
    cast: ['pip', 'max'], words: [], mouthCues: [], scenes: [], captions: {...DEFAULT_CAPTIONS},
    thumbnail: {text: title || 'New video', expression: 'surprised', renders: []},
    publish: {title: title || '', description: '', tags: [], privacy: 'private', madeForKids: false},
    renders: [], createdAt: now, updatedAt: now,
  });
}

export function deleteProject(id: string) {
  fs.rmSync(projectDir(id), {recursive: true, force: true});
}

/* ------------------------------ characters -------------------------------- */

const CHAR_FILE = path.join(DATA, 'characters.json');

export function listCharacters(): Character[] {
  const own: Character[] = fs.existsSync(CHAR_FILE) ? JSON.parse(fs.readFileSync(CHAR_FILE, 'utf8')) : [];
  const byId = new Map<string, Character>();
  for (const c of BUILT_IN_CHARACTERS) byId.set(c.id, c);
  for (const c of own) byId.set(c.id, {...c, builtIn: BUILT_IN_CHARACTERS.some((b) => b.id === c.id)});
  return [...byId.values()];
}

export function saveCharacter(c: Character): Character {
  const own: Character[] = fs.existsSync(CHAR_FILE) ? JSON.parse(fs.readFileSync(CHAR_FILE, 'utf8')) : [];
  const i = own.findIndex((x) => x.id === c.id);
  const clean = {...c};
  delete clean.builtIn;
  if (i >= 0) own[i] = clean; else own.push(clean);
  writeJson(CHAR_FILE, own);
  return listCharacters().find((x) => x.id === c.id)!;
}

export function deleteCharacter(id: string) {
  // For a built-in this resets it to its original look; built-ins themselves always stay in the library.
  const own: Character[] = fs.existsSync(CHAR_FILE) ? JSON.parse(fs.readFileSync(CHAR_FILE, 'utf8')) : [];
  writeJson(CHAR_FILE, own.filter((c) => c.id !== id));
}

/* ------------------------------- settings --------------------------------- */

export interface Settings {
  anthropicApiKey?: string;
  youtube?: {
    clientId?: string;
    clientSecret?: string;
    tokens?: Record<string, unknown>;
    channel?: {id: string; title: string; thumbnail?: string};
  };
}

const SETTINGS_FILE = path.join(DATA, 'settings.json');

export function getSettings(): Settings {
  return fs.existsSync(SETTINGS_FILE) ? JSON.parse(fs.readFileSync(SETTINGS_FILE, 'utf8')) : {};
}

export function saveSettings(s: Settings) {
  writeJson(SETTINGS_FILE, s, 0o600);
  fs.chmodSync(SETTINGS_FILE, 0o600);
}

/** What the browser may see: whether things are set, never the secrets themselves. */
export function publicSettings() {
  const s = getSettings();
  return {
    claude: Boolean(process.env.ANTHROPIC_API_KEY || s.anthropicApiKey),
    claudeFromEnv: Boolean(process.env.ANTHROPIC_API_KEY),
    youtube: {
      configured: Boolean(s.youtube?.clientId && s.youtube?.clientSecret),
      connected: Boolean(s.youtube?.tokens),
      channel: s.youtube?.channel ?? null,
    },
  };
}
