import React, {useState} from 'react';
import {api} from '../api';
import type {AppState} from '../App';
import {Field} from '../ui';

export const Settings: React.FC<{app: AppState; query: string}> = ({app, query}) => {
  const s = app.settings;
  const [key, setKey] = useState('');
  const [cid, setCid] = useState('');
  const [secret, setSecret] = useState('');
  const [msg, setMsg] = useState(() => new URLSearchParams(query).get('youtube') === 'connected' ? 'YouTube connected.'
    : new URLSearchParams(query).get('youtube') === 'cancelled' ? 'YouTube sign-in was cancelled.' : '');
  const callback = `${window.location.origin}/api/youtube/callback`;

  const save = async (body: Record<string, string>, done: string) => {
    try { await api.saveSettings(body); await app.reload(); setMsg(done); } catch (e) { setMsg((e as Error).message); }
  };

  return (
    <div className="stack" style={{gap: 18}}>
      <h1>Settings</h1>
      {msg && <div className="note">{msg}</div>}

      <section className="card stack">
        <div className="row"><h2 style={{flex: 1}}>YouTube channel</h2>
          {s.youtube.connected ? <span className="badge ok">Connected</span> : <span className="badge">Not connected</span>}</div>
        {s.youtube.connected && s.youtube.channel && (
          <div className="row">
            {s.youtube.channel.thumbnail && <img src={s.youtube.channel.thumbnail} alt="" width={40} height={40} style={{borderRadius: '50%'}} />}
            <strong style={{flex: 1}}>{s.youtube.channel.title}</strong>
            <button className="btn ghost sm" onClick={async () => { await api.disconnectYouTube(); await app.reload(); setMsg('Disconnected.'); }}>Disconnect</button>
          </div>
        )}
        {!s.youtube.connected && (
          <>
            <details open={!s.youtube.configured}>
              <summary style={{cursor: 'pointer', fontWeight: 600}}>One-time setup (about 10 minutes)</summary>
              <ol className="small" style={{lineHeight: 1.7}}>
                <li>Open <a href="https://console.cloud.google.com/" target="_blank" rel="noreferrer">Google Cloud Console</a> and create a project (any name).</li>
                <li>APIs &amp; Services → Library → enable <strong>YouTube Data API v3</strong>.</li>
                <li>OAuth consent screen → External → add yourself as a <strong>test user</strong>.</li>
                <li>Credentials → Create credentials → OAuth client ID → <strong>Web application</strong>.</li>
                <li>Authorised redirect URI: <code style={{userSelect: 'all'}}>{callback}</code></li>
                <li>Paste the client ID and secret below, save, then press Connect.</li>
              </ol>
              <div className="note warn small">Google's rule: until your Google project passes Google's audit, videos uploaded through it stay
                private. You can still upload, then make the video public in YouTube Studio.</div>
            </details>
            <div className="grid">
              <Field label={`OAuth client ID ${s.youtube.configured ? '(saved)' : ''}`}><input type="text" value={cid} onChange={(e) => setCid(e.target.value)} placeholder="…apps.googleusercontent.com" /></Field>
              <Field label={`OAuth client secret ${s.youtube.configured ? '(saved)' : ''}`}><input type="password" value={secret} onChange={(e) => setSecret(e.target.value)} autoComplete="off" /></Field>
            </div>
            <div className="row">
              <button className="btn" disabled={!cid || !secret} onClick={() => save({youtubeClientId: cid, youtubeClientSecret: secret}, 'Saved. Now press Connect.')}>Save</button>
              <a className={`btn primary ${s.youtube.configured ? '' : 'disabled'}`} href={s.youtube.configured ? '/api/youtube/connect' : undefined}
                aria-disabled={!s.youtube.configured} style={s.youtube.configured ? undefined : {opacity: 0.45, pointerEvents: 'none'}}>Connect YouTube</a>
            </div>
          </>
        )}
      </section>

      <section className="card stack">
        <div className="row"><h2 style={{flex: 1}}>AI director (Claude)</h2>
          {s.claude ? <span className="badge ok">On</span> : <span className="badge">Off: built-in director</span>}</div>
        <p className="muted small" style={{margin: 0}}>Optional. With a Claude API key, Claude reads your script and plans each scene (who's on screen,
          actions, places, props, camera). Without one, the free built-in director does it. Costs a few cents per video, billed to your Anthropic account.</p>
        {s.claudeFromEnv ? <div className="note small">The key is set on the server (ANTHROPIC_API_KEY).</div> : (
          <div className="row">
            <input type="password" placeholder={s.claude ? 'Key saved. Paste a new one to replace it.' : 'sk-ant-…'} value={key}
              onChange={(e) => setKey(e.target.value)} autoComplete="off" style={{flex: 1, minWidth: 220}} />
            <button className="btn" disabled={!key} onClick={() => { save({anthropicApiKey: key}, 'Claude key saved.'); setKey(''); }}>Save key</button>
            {s.claude && <button className="btn ghost" onClick={() => save({anthropicApiKey: ''}, 'Claude key removed.')}>Remove</button>}
          </div>
        )}
        <p className="muted small" style={{margin: 0}}>Keys are stored only on your studio server and are never shown again or sent to the browser.</p>
      </section>
    </div>
  );
};
