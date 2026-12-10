import React, {useCallback, useEffect, useState} from 'react';
import type {Character} from '../shared/types';
import {api, type PublicSettings} from './api';
import {Home} from './pages/Home';
import {ProjectPage} from './pages/Project';
import {Characters} from './pages/Characters';
import {Settings} from './pages/Settings';

function useHash() {
  const [hash, setHash] = useState(() => window.location.hash.slice(1) || '/');
  useEffect(() => {
    const on = () => setHash(window.location.hash.slice(1) || '/');
    window.addEventListener('hashchange', on);
    return () => window.removeEventListener('hashchange', on);
  }, []);
  return hash;
}

export interface AppState { settings: PublicSettings; characters: Character[]; reload: () => Promise<void> }

export const App: React.FC = () => {
  const hash = useHash();
  const [state, setState] = useState<{settings: PublicSettings; characters: Character[]} | null>(null);
  const [error, setError] = useState('');
  const reload = useCallback(async () => {
    try { setState(await api.state()); setError(''); } catch (e) { setError((e as Error).message); }
  }, []);
  useEffect(() => { reload(); }, [reload]);

  const path = hash.split('?')[0];
  const nav = (to: string, label: string) => (
    <a href={`#${to}`} className={(to === '/' ? path === '/' : path.startsWith(to)) ? 'on' : ''}>{label}</a>
  );
  let page: React.ReactNode = null;
  if (state) {
    const app: AppState = {...state, reload};
    if (path.startsWith('/p/')) page = <ProjectPage id={path.slice(3)} app={app} />;
    else if (path.startsWith('/characters')) page = <Characters app={app} />;
    else if (path.startsWith('/settings')) page = <Settings app={app} query={hash.split('?')[1] ?? ''} />;
    else page = <Home app={app} />;
  }
  return (
    <>
      <header className="top">
        <a className="brand" href="#/"><img src="/icon.svg" alt="" />Pip Studio</a>
        <nav>{nav('/', 'Videos')}{nav('/characters', 'Characters')}{nav('/settings', 'Settings')}</nav>
      </header>
      <main>
        {error && <div className="note err">Can't reach the studio server: {error}</div>}
        {!state && !error && <div className="empty">Loading…</div>}
        {page}
      </main>
    </>
  );
};
