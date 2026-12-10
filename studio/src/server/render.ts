import fs from 'node:fs';
import path from 'node:path';
import {bundle} from '@remotion/bundler';
import {renderMedia, renderStill, selectComposition} from '@remotion/renderer';
import type {Aspect, Background, Project, ThumbnailProps} from '../shared/types';
import {castOf, episodeProps} from './pipeline';
import {projectDir, ROOT, saveProject, getProject} from './storage';
import {chromePath} from '../../tools/chrome.mjs';

/* Rendering runs here on the server (never on the phone): Remotion draws each frame in headless Chrome and
 * encodes with FFmpeg. */

let serveUrl: Promise<string> | null = null;
function getBundle(): Promise<string> {
  if (!serveUrl) {
    serveUrl = bundle({entryPoint: path.join(ROOT, 'src/remotion/Root.tsx')}).catch((e) => { serveUrl = null; throw e; });
  }
  return serveUrl;
}

const browserOpts = () => {
  const p = chromePath();
  return {...(p ? {browserExecutable: p} : {}), chromiumOptions: {gl: 'swangle' as const}};
};

export async function renderVideo(projectId: string, baseUrl: string, aspect: Aspect,
  progress: (p: number, m: string) => void): Promise<string> {
  const p = getProject(projectId);
  if (!p.scenes.length) throw new Error('Plan the scenes first.');
  progress(0.02, 'Preparing the renderer…');
  const url = await getBundle();
  const inputProps = episodeProps(p, baseUrl, aspect);
  const composition = await selectComposition({serveUrl: url, id: 'Episode', inputProps, ...browserOpts()});
  const dir = path.join(projectDir(p.id), 'renders');
  fs.mkdirSync(dir, {recursive: true});
  const file = `video-${new Date().toISOString().replace(/[:.]/g, '-').slice(0, 19)}-${aspect.replace(':', 'x')}.mp4`;
  const started = Date.now();
  await renderMedia({
    composition, serveUrl: url, codec: 'h264', outputLocation: path.join(dir, file), inputProps,
    crf: 20, audioBitrate: '192k', ...browserOpts(),
    onProgress: ({progress: f, renderedFrames}) => {
      const secs = (Date.now() - started) / 1000;
      const eta = f > 0.02 ? Math.round(secs / f - secs) : null;
      progress(0.05 + f * 0.95, `Rendering frame ${renderedFrames} of ${composition.durationInFrames}${eta !== null ? ` · about ${eta}s left` : ''}`);
    },
  });
  const fresh = getProject(projectId);
  fresh.renders.unshift({file: `renders/${file}`, at: new Date().toISOString(), aspect});
  saveProject(fresh);
  return file;
}

export async function renderThumbnails(projectId: string, progress: (p: number, m: string) => void): Promise<string[]> {
  const p = getProject(projectId);
  const url = await getBundle();
  const host = castOf(p)[0];
  const first = p.scenes[0];
  const background: Background = (p.scenes.find((s) => s.background !== 'stage')?.background) ?? first?.background ?? 'plain';
  const prop = p.scenes.find((s) => s.prop !== 'none')?.prop ?? 'none';
  const layouts: ThumbnailProps['layout'][] = ['left', 'right', 'center'];
  const dir = path.join(projectDir(p.id), 'thumbs');
  fs.mkdirSync(dir, {recursive: true});
  const out: string[] = [];
  for (const [i, layout] of layouts.entries()) {
    progress(0.1 + i * 0.3, `Drawing thumbnail ${i + 1} of ${layouts.length}…`);
    const inputProps: ThumbnailProps = {width: 1280, height: 720, text: p.thumbnail.text || p.title, character: host,
      expression: p.thumbnail.expression, background, prop: i === 2 ? 'none' : prop, layout};
    const composition = await selectComposition({serveUrl: url, id: 'Thumbnail', inputProps, ...browserOpts()});
    const name = `thumb-${layout}-${Date.now()}.jpg`;
    await renderStill({composition, serveUrl: url, output: path.join(dir, name), inputProps, imageFormat: 'jpeg',
      jpegQuality: 90, ...browserOpts()});
    out.push(`thumbs/${name}`);
  }
  // remove older thumbnails
  for (const old of p.thumbnail.renders) fs.rmSync(path.join(projectDir(p.id), old), {force: true});
  const fresh = getProject(projectId);
  fresh.thumbnail.renders = out;
  saveProject(fresh);
  return out;
}

export function warmBundle() { getBundle().catch((e) => console.error('bundle failed', e)); }
