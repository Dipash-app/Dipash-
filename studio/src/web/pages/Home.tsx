import React, {useEffect, useState} from 'react';
import type {Project} from '../../shared/types';
import {api} from '../api';
import type {AppState} from '../App';
import {CharacterMini} from './Characters';

export const Home: React.FC<{app: AppState}> = ({app}) => {
  const [projects, setProjects] = useState<Project[] | null>(null);
  const [title, setTitle] = useState('');
  const [busy, setBusy] = useState(false);
  useEffect(() => { api.projects().then(setProjects).catch(() => setProjects([])); }, []);

  const create = async () => {
    setBusy(true);
    try {
      const p = await api.createProject(title.trim() || 'Untitled video');
      window.location.hash = `#/p/${p.id}`;
    } finally { setBusy(false); }
  };

  const status = (p: Project) => p.publish.youtubeId ? <span className="badge ok">On YouTube</span>
    : p.renders.length ? <span className="badge ok">Rendered</span>
      : p.scenes.length ? <span className="badge">Scenes ready</span>
        : p.audioFile ? <span className="badge">Audio added</span> : <span className="badge">Draft</span>;

  return (
    <div className="stack" style={{gap: 22}}>
      <section className="hero">
        <div style={{flex: '1 1 320px'}}>
          <h1>Your characters. Your stories.<br />Your channel.</h1>
          <p>Paste a script, add your voice, and Pip and friends act it out with captions synced to every word.
            Then make a thumbnail and send it to YouTube.</p>
          <div className="row">
            <input type="text" placeholder="Video title, e.g. Why is the sky blue?" value={title}
              onChange={(e) => setTitle(e.target.value)} onKeyDown={(e) => e.key === 'Enter' && create()}
              style={{maxWidth: 360}} />
            <button className="btn primary" onClick={create} disabled={busy}>Create a video</button>
          </div>
        </div>
        <div className="row" style={{gap: 8}}>
          {app.characters.slice(0, 4).map((c) => <CharacterMini key={c.id} character={c} size={92} />)}
        </div>
      </section>

      <div className="grid">
        <a className="card" href="#/characters" style={{textDecoration: 'none', color: 'inherit'}}>
          <h3>Character Studio</h3>
          <p className="muted small" style={{margin: '6px 0 0'}}>Make your cast: faces, ears, hair, outfits, accent colour. {app.characters.length} characters.</p>
        </a>
        <a className="card" href="#/settings" style={{textDecoration: 'none', color: 'inherit'}}>
          <h3>YouTube channel</h3>
          <p className="muted small" style={{margin: '6px 0 0'}}>
            {app.settings.youtube.connected ? `Connected: ${app.settings.youtube.channel?.title ?? 'your channel'}` : 'Not connected yet. Connect to upload and schedule.'}
          </p>
        </a>
        <a className="card" href="#/settings" style={{textDecoration: 'none', color: 'inherit'}}>
          <h3>AI director</h3>
          <p className="muted small" style={{margin: '6px 0 0'}}>
            {app.settings.claude ? 'Claude plans your scenes.' : 'Built-in director (free, offline). Add a Claude key for smarter scenes.'}
          </p>
        </a>
      </div>

      <section className="stack">
        <h2>Your videos</h2>
        {projects === null ? <div className="empty">Loading…</div> : projects.length === 0 ? (
          <div className="card empty">No videos yet. Give your first one a title above.</div>
        ) : (
          <div className="grid">
            {projects.map((p) => (
              <a key={p.id} className="card" href={`#/p/${p.id}`} style={{textDecoration: 'none', color: 'inherit'}}>
                <div className="row"><h3 style={{flex: 1}}>{p.title}</h3>{status(p)}</div>
                <p className="muted small" style={{margin: '6px 0 0'}}>
                  {p.duration ? `${Math.round(p.duration)} s · ` : ''}{p.scenes.length} scenes · updated {new Date(p.updatedAt).toLocaleDateString()}
                </p>
              </a>
            ))}
          </div>
        )}
      </section>
    </div>
  );
};
