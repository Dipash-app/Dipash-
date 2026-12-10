import fs from 'node:fs';
import path from 'node:path';
import {google} from 'googleapis';
import {getProject, getSettings, projectDir, saveProject, saveSettings} from './storage';

/* YouTube Data API v3 through Google sign-in (OAuth). The owner creates an OAuth client in their own Google Cloud
 * project and pastes its id and secret into Settings; tokens stay on this server (settings.json, mode 600).
 *
 * Scopes: youtube.upload (upload videos and set thumbnails) and youtube.readonly (show which channel is connected).
 *
 * Google's rule: videos uploaded through an API project that hasn't passed Google's audit are locked to private.
 * The app says so on the Publish page instead of pretending otherwise. */

const SCOPES = ['https://www.googleapis.com/auth/youtube.upload', 'https://www.googleapis.com/auth/youtube.readonly'];

function client(redirectUri: string) {
  const s = getSettings();
  if (!s.youtube?.clientId || !s.youtube?.clientSecret) throw new Error('Add your Google OAuth client id and secret in Settings first.');
  const c = new google.auth.OAuth2(s.youtube.clientId, s.youtube.clientSecret, redirectUri);
  if (s.youtube.tokens) c.setCredentials(s.youtube.tokens);
  c.on('tokens', (t) => {
    const cur = getSettings();
    cur.youtube = {...cur.youtube, tokens: {...(cur.youtube?.tokens ?? {}), ...t}};
    saveSettings(cur);
  });
  return c;
}

export function authUrl(redirectUri: string, state: string): string {
  return client(redirectUri).generateAuthUrl({access_type: 'offline', prompt: 'consent', scope: SCOPES, state});
}

export async function finishAuth(redirectUri: string, code: string) {
  const c = client(redirectUri);
  const {tokens} = await c.getToken(code);
  c.setCredentials(tokens);
  const yt = google.youtube({version: 'v3', auth: c});
  const res = await yt.channels.list({part: ['snippet'], mine: true});
  const ch = res.data.items?.[0];
  const s = getSettings();
  s.youtube = {...s.youtube, tokens: tokens as Record<string, unknown>,
    channel: ch ? {id: ch.id!, title: ch.snippet?.title ?? 'Your channel', thumbnail: ch.snippet?.thumbnails?.default?.url ?? undefined} : undefined};
  saveSettings(s);
  return s.youtube.channel;
}

export function disconnect() {
  const s = getSettings();
  if (s.youtube) { delete s.youtube.tokens; delete s.youtube.channel; }
  saveSettings(s);
}

export interface UploadRequest {
  render: string;          // relative path of the MP4 inside the project
  thumbnail?: string;      // relative path of a JPG inside the project
}

export async function upload(projectId: string, req: UploadRequest, redirectUri: string,
  progress: (p: number, m: string) => void): Promise<{videoId: string; url: string; thumbnailSet: boolean; note?: string}> {
  const p = getProject(projectId);
  const s = getSettings();
  if (!s.youtube?.tokens) throw new Error('Connect your YouTube channel first.');
  const file = path.join(projectDir(p.id), req.render);
  if (!req.render.startsWith('renders/') || !fs.existsSync(file)) throw new Error('Render the video first.');
  const size = fs.statSync(file).size;
  const auth = client(redirectUri);
  const yt = google.youtube({version: 'v3', auth});

  const scheduled = Boolean(p.publish.publishAt);
  progress(0.01, 'Uploading to YouTube…');
  const res = await yt.videos.insert({
    part: ['snippet', 'status'],
    notifySubscribers: true,
    requestBody: {
      snippet: {title: p.publish.title.slice(0, 100), description: p.publish.description.slice(0, 5000),
        tags: p.publish.tags, categoryId: '1', defaultLanguage: p.language, defaultAudioLanguage: p.language},
      status: {
        // a scheduled video must be private until its publish time
        privacyStatus: scheduled ? 'private' : p.publish.privacy,
        publishAt: scheduled ? new Date(p.publish.publishAt!).toISOString() : undefined,
        selfDeclaredMadeForKids: p.publish.madeForKids,
      },
    },
    media: {body: fs.createReadStream(file)},
  }, {
    onUploadProgress: (e: {bytesRead: number}) => {
      progress(0.02 + 0.9 * Math.min(1, e.bytesRead / size), `Uploading… ${Math.round((e.bytesRead / size) * 100)}%`);
    },
  });
  const videoId = res.data.id!;
  const returnedPrivacy = res.data.status?.privacyStatus;

  let thumbnailSet = false;
  let note: string | undefined;
  if (req.thumbnail && req.thumbnail.startsWith('thumbs/')) {
    progress(0.95, 'Setting the thumbnail…');
    try {
      await yt.thumbnails.set({videoId, media: {mimeType: 'image/jpeg', body: fs.createReadStream(path.join(projectDir(p.id), req.thumbnail))}});
      thumbnailSet = true;
    } catch (e) {
      note = `Video uploaded, but YouTube refused the thumbnail (${(e as Error).message}). Custom thumbnails need a verified channel.`;
    }
  }
  if (!scheduled && p.publish.privacy !== 'private' && returnedPrivacy === 'private') {
    note = (note ? note + ' ' : '') + 'YouTube kept the video private. That happens when the Google API project hasn\'t passed Google\'s audit: switch it to public in YouTube Studio.';
  }
  const fresh = getProject(projectId);
  fresh.publish.youtubeId = videoId;
  fresh.publish.uploadedAt = new Date().toISOString();
  saveProject(fresh);
  progress(1, note ?? 'Uploaded.');
  return {videoId, url: `https://youtu.be/${videoId}`, thumbnailSet, note};
}
