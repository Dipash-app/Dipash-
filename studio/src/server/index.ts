import crypto from 'node:crypto';
import fs from 'node:fs';
import path from 'node:path';
import express, {type NextFunction, type Request, type Response} from 'express';
import multer from 'multer';
import {toSrt, toVtt} from '../shared/script';
import {newCharacterId} from '../shared/characters';
import type {Aspect, Character, Project} from '../shared/types';
import {getJob, jobsFor, startJob} from './jobs';
import {analyze, importAudio, paragraphsFor, placeholderVoice, planScenes} from './pipeline';
import {renderThumbnails, renderVideo, warmBundle} from './render';
import {
  createProject, DATA, deleteCharacter, deleteProject, getProject, getSettings, listCharacters, listProjects,
  projectDir, publicSettings, ROOT, saveCharacter, saveProject, saveSettings,
} from './storage';
import * as youtube from './youtube';

const PORT = Number(process.env.PORT ?? 8787);
const app = express();
app.set('trust proxy', true);
app.use(express.json({limit: '20mb'}));

/* Optional password (set STUDIO_PASSWORD when the server is reachable from the internet). The renderer's own
 * requests from this machine are let through so it can read the narration audio. */
const PASSWORD = process.env.STUDIO_PASSWORD;
app.use((req: Request, res: Response, next: NextFunction) => {
  if (!PASSWORD) return next();
  const ip = req.socket.remoteAddress ?? '';
  if ((ip === '127.0.0.1' || ip === '::1' || ip === '::ffff:127.0.0.1') && req.path.startsWith('/media/')) return next();
  const [, b64] = (req.headers.authorization ?? '').split(' ');
  const pass = b64 ? Buffer.from(b64, 'base64').toString().split(':').slice(1).join(':') : '';
  const ok = pass.length === PASSWORD.length && crypto.timingSafeEqual(Buffer.from(pass), Buffer.from(PASSWORD));
  if (ok) return next();
  res.set('WWW-Authenticate', 'Basic realm="Pip Studio"').status(401).send('Password required');
});

const upload = multer({dest: path.join(DATA, 'uploads'), limits: {fileSize: 500 * 1024 * 1024}});
const wrap = (fn: (req: Request, res: Response) => Promise<unknown> | unknown) =>
  (req: Request, res: Response) => Promise.resolve(fn(req, res)).catch((e: Error) => {
    console.error(e);
    res.status(400).json({error: e.message});
  });
const localBase = `http://127.0.0.1:${PORT}`;
const redirectUri = (req: Request) => `${process.env.PUBLIC_URL ?? `${req.protocol}://${req.get('host')}`}/api/youtube/callback`;

/* --------------------------------- state ---------------------------------- */

app.get('/api/state', wrap((_req, res) => res.json({settings: publicSettings(), characters: listCharacters()})));

app.put('/api/settings', wrap((req, res) => {
  const s = getSettings();
  const b = req.body as {anthropicApiKey?: string; youtubeClientId?: string; youtubeClientSecret?: string};
  if (b.anthropicApiKey !== undefined) s.anthropicApiKey = b.anthropicApiKey.trim() || undefined;
  if (b.youtubeClientId !== undefined || b.youtubeClientSecret !== undefined) {
    s.youtube = {...s.youtube};
    if (b.youtubeClientId !== undefined) s.youtube.clientId = b.youtubeClientId.trim() || undefined;
    if (b.youtubeClientSecret !== undefined) s.youtube.clientSecret = b.youtubeClientSecret.trim() || undefined;
  }
  saveSettings(s);
  res.json(publicSettings());
}));

/* ------------------------------- characters ------------------------------- */

app.put('/api/characters', wrap((req, res) => {
  const c = req.body as Character;
  if (!c.name?.trim()) throw new Error('Give the character a name.');
  if (!c.id) c.id = newCharacterId(c.name);
  res.json(saveCharacter(c));
}));
app.delete('/api/characters/:id', wrap((req, res) => { deleteCharacter(req.params.id); res.json(listCharacters()); }));

/* -------------------------------- projects -------------------------------- */

app.get('/api/projects', wrap((_req, res) => res.json(listProjects())));
app.post('/api/projects', wrap((req, res) => res.json(createProject(String(req.body?.title ?? '')))));
app.get('/api/projects/:id', wrap((req, res) => res.json({project: getProject(req.params.id), jobs: jobsFor(req.params.id)})));
app.delete('/api/projects/:id', wrap((req, res) => { deleteProject(req.params.id); res.json({ok: true}); }));

const EDITABLE: (keyof Project)[] = ['title', 'script', 'language', 'aspect', 'narrator', 'cast', 'scenes', 'captions', 'words', 'thumbnail', 'publish'];
app.put('/api/projects/:id', wrap((req, res) => {
  const p = getProject(req.params.id);
  const b = req.body as Partial<Project>;
  for (const k of EDITABLE) if (b[k] !== undefined) (p as unknown as Record<string, unknown>)[k] = b[k];
  // the script changed: old timings no longer match
  if (b.script !== undefined && b.words === undefined) {
    const prevText = getProject(req.params.id).script;
    if (prevText !== b.script) { p.words = []; p.mouthCues = []; }
  }
  res.json(saveProject(p));
}));

app.post('/api/projects/:id/audio', upload.single('audio'), wrap(async (req, res) => {
  if (!req.file) throw new Error('No audio file received.');
  res.json(await importAudio(getProject(req.params.id), req.file.path, req.file.originalname));
}));

app.post('/api/projects/:id/robot-voice', wrap((req, res) => {
  res.json(startJob('voice', req.params.id, async (up) => {
    up(0.2, 'Making the placeholder robot voice…');
    await placeholderVoice(getProject(req.params.id));
    up(1, 'Placeholder voice ready.');
  }));
}));

app.post('/api/projects/:id/analyze', wrap((req, res) => {
  res.json(startJob('analyze', req.params.id, async (up) => { await analyze(getProject(req.params.id), up); }));
}));

app.post('/api/projects/:id/plan', wrap((req, res) => {
  const useClaude = req.body?.useClaude !== false;
  res.json(startJob('plan', req.params.id, async (up) => {
    const p = getProject(req.params.id);
    if (!p.words.length) throw new Error('Sync the captions first.');
    const {source} = await planScenes(p, paragraphsFor(p), up, useClaude);
    saveProject(p);
    up(1, `${p.scenes.length} scenes planned by the ${source}.`);
  }));
}));

app.post('/api/projects/:id/render', wrap((req, res) => {
  const aspect: Aspect = req.body?.aspect === '9:16' ? '9:16' : '16:9';
  res.json(startJob(`render-${aspect}`, req.params.id, (up) => renderVideo(req.params.id, localBase, aspect, up)));
}));

app.post('/api/projects/:id/thumbnails', wrap((req, res) => {
  res.json(startJob('thumbnails', req.params.id, (up) => renderThumbnails(req.params.id, up)));
}));

app.post('/api/projects/:id/upload', wrap((req, res) => {
  const body = req.body as youtube.UploadRequest;
  const uri = redirectUri(req);
  res.json(startJob('upload', req.params.id, (up) => youtube.upload(req.params.id, body, uri, up)));
}));

app.get('/api/jobs/:id', wrap((req, res) => {
  const j = getJob(req.params.id);
  if (!j) return res.status(404).json({error: 'No such job (the server may have restarted).'});
  res.json(j);
}));

app.get('/api/projects/:id/captions.:fmt', wrap((req, res) => {
  const p = getProject(req.params.id);
  const fmt = req.params.fmt === 'vtt' ? 'vtt' : 'srt';
  res.type(fmt === 'vtt' ? 'text/vtt' : 'application/x-subrip')
    .attachment(`${p.title.replace(/[^\w\- ]+/g, '').trim() || 'captions'}.${fmt}`)
    .send(fmt === 'vtt' ? toVtt(p.words) : toSrt(p.words));
}));

/* Media files of a project: audio, renders, thumbnails. */
app.get('/media/:id/*', (req, res) => {
  try {
    const dir = projectDir(req.params.id);
    const rel = (req.params as Record<string, string>)[0];
    const file = path.resolve(dir, rel);
    if (!file.startsWith(dir + path.sep) || rel.endsWith('.json') || !fs.existsSync(file)) return res.status(404).end();
    if (req.query.download) res.attachment(path.basename(file));
    res.sendFile(file);
  } catch { res.status(404).end(); }
});

/* --------------------------------- YouTube -------------------------------- */

const oauthStates = new Map<string, number>();
app.get('/api/youtube/connect', wrap((req, res) => {
  const state = crypto.randomBytes(16).toString('hex');
  oauthStates.set(state, Date.now());
  res.redirect(youtube.authUrl(redirectUri(req), state));
}));
app.get('/api/youtube/callback', wrap(async (req, res) => {
  const state = String(req.query.state ?? '');
  const t = oauthStates.get(state);
  oauthStates.delete(state);
  if (!t || Date.now() - t > 15 * 60_000) throw new Error('Sign-in expired. Try connecting again.');
  if (req.query.error) return res.redirect('/#/settings?youtube=cancelled');
  await youtube.finishAuth(redirectUri(req), String(req.query.code ?? ''));
  res.redirect('/#/settings?youtube=connected');
}));
app.post('/api/youtube/disconnect', wrap((_req, res) => { youtube.disconnect(); res.json(publicSettings()); }));

/* ------------------------------- web studio ------------------------------- */

const DIST = path.join(ROOT, 'dist');
if (fs.existsSync(DIST)) {
  app.use(express.static(DIST, {index: 'index.html', maxAge: '1h'}));
  app.get(/^\/(?!api|media).*/, (_req, res) => res.sendFile(path.join(DIST, 'index.html')));
}

app.listen(PORT, () => {
  console.log(`Pip Studio on http://localhost:${PORT}  (data: ${DATA})`);
  if (process.env.NODE_ENV === 'production') warmBundle();
});
