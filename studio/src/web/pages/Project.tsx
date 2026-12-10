import React, {useCallback, useEffect, useMemo, useRef, useState} from 'react';
import {Player, Thumbnail, type PlayerRef} from '@remotion/player';
import type {
  Action, Aspect, Background, Camera, CaptionFont, CaptionStyleKind, CastMember, Expression, Project, Prop, Scene, Word,
} from '../../shared/types';
import {buildEpisodeProps, FPS, VIDEO_SIZE} from '../../shared/episode';
import {captionLines} from '../../shared/script';
import {Episode} from '../../remotion/compositions/Episode';
import {StoryboardFrame} from '../../remotion/compositions/Storyboard';
import {api, type Job} from '../api';
import type {AppState} from '../App';
import {Chips, Field, fmt, JobBar, Select, useJob} from '../ui';

const STEPS = ['Script & audio', 'Captions', 'Scenes', 'Preview & render', 'Thumbnail', 'Publish'] as const;
type Step = (typeof STEPS)[number];

const ACTIONS: Action[] = ['idle', 'explain', 'wave', 'point', 'think', 'scratchHead', 'shrug', 'jump', 'celebrate', 'laugh', 'surprised', 'walk', 'lookUp', 'sad'];
const EXPRESSIONS: Expression[] = ['neutral', 'happy', 'laughing', 'curious', 'thinking', 'surprised', 'worried', 'sad', 'tired', 'angry'];
const BACKGROUNDS: Background[] = ['plain', 'stage', 'bedroom', 'street', 'classroom', 'park', 'desk', 'kitchen', 'space'];
const PROPS: Prop[] = ['none', 'lightbulb', 'question', 'exclaim', 'spiral', 'clock', 'mug', 'book', 'heart', 'star', 'coin', 'globe', 'rain', 'zzz'];
const CAMERAS: Camera[] = ['wide', 'medium', 'close', 'pushIn', 'pullOut', 'panLeft', 'panRight'];

export const ProjectPage: React.FC<{id: string; app: AppState}> = ({id, app}) => {
  const [project, setProject] = useState<Project | null>(null);
  const [error, setError] = useState('');
  const [step, setStep] = useState<Step>('Script & audio');
  const [saved, setSaved] = useState(true);
  const timer = useRef<number | undefined>(undefined);
  const pending = useRef<Partial<Project>>({});

  const load = useCallback(async () => {
    try { setProject((await api.project(id)).project); } catch (e) { setError((e as Error).message); }
  }, [id]);
  useEffect(() => { load(); }, [load]);

  /** Change locally right away, save to the server shortly after typing stops. */
  const update = useCallback((patch: Partial<Project>) => {
    setProject((p) => (p ? {...p, ...patch} : p));
    pending.current = {...pending.current, ...patch};
    setSaved(false);
    window.clearTimeout(timer.current);
    timer.current = window.setTimeout(async () => {
      const body = pending.current;
      pending.current = {};
      try { await api.saveProject(id, body); setSaved(true); } catch (e) { setError((e as Error).message); }
    }, 700);
  }, [id]);

  const flush = useCallback(async () => {
    window.clearTimeout(timer.current);
    if (Object.keys(pending.current).length) {
      const body = pending.current;
      pending.current = {};
      await api.saveProject(id, body);
      setSaved(true);
    }
  }, [id]);

  if (error) return <div className="note err">{error}</div>;
  if (!project) return <div className="empty">Loading…</div>;

  const done: Record<Step, boolean> = {
    'Script & audio': Boolean(project.script.trim() && project.audioFile),
    Captions: project.words.length > 0,
    Scenes: project.scenes.length > 0,
    'Preview & render': project.renders.length > 0,
    Thumbnail: project.thumbnail.renders.length > 0,
    Publish: Boolean(project.publish.youtubeId),
  };
  const props = {project, update, flush, reload: load, app, go: setStep};

  return (
    <div className="stack" style={{gap: 12}}>
      <div className="row">
        <input type="text" value={project.title} onChange={(e) => update({title: e.target.value})}
          style={{fontFamily: 'Sora', fontSize: 20, fontWeight: 700, background: 'transparent', border: 0, padding: '4px 0', flex: 1, minWidth: 200}} />
        <span className="small muted">{saved ? 'Saved' : 'Saving…'}</span>
      </div>
      <div className="tabs">
        {STEPS.map((s, i) => (
          <button key={s} className={`${s === step ? 'on' : ''} ${done[s] ? 'done' : ''}`} onClick={() => { flush(); setStep(s); }}>
            <span className="n">{done[s] ? '✓' : i + 1}</span>{s}
          </button>
        ))}
      </div>
      {step === 'Script & audio' && <ScriptStep {...props} />}
      {step === 'Captions' && <CaptionsStep {...props} />}
      {step === 'Scenes' && <ScenesStep {...props} />}
      {step === 'Preview & render' && <RenderStep {...props} />}
      {step === 'Thumbnail' && <ThumbnailStep {...props} />}
      {step === 'Publish' && <PublishStep {...props} />}
    </div>
  );
};

interface StepProps {
  project: Project;
  update: (patch: Partial<Project>) => void;
  flush: () => Promise<void>;
  reload: () => Promise<void>;
  app: AppState;
  go: (s: Step) => void;
}

const media = (p: Project, file: string) => `/media/${p.id}/${file}`;

/* ------------------------------ 1. script --------------------------------- */

const ScriptStep: React.FC<StepProps> = ({project, update, flush, reload, app, go}) => {
  const [uploading, setUploading] = useState(false);
  const [err, setErr] = useState('');
  const analyze = useJob(useCallback(async (j: Job) => { await reload(); if (j.status === 'done') go('Captions'); }, [reload, go]));
  const voice = useJob(useCallback(async () => { await reload(); }, [reload]));
  const busy = analyze.running || voice.running || uploading;

  const onFile = async (f: File | undefined) => {
    if (!f) return;
    setUploading(true); setErr('');
    try { await flush(); await api.uploadAudio(project.id, f); await reload(); } catch (e) { setErr((e as Error).message); } finally { setUploading(false); }
  };
  const toggleCast = (cid: string) => {
    const cast = project.cast.includes(cid) ? project.cast.filter((x) => x !== cid) : [...project.cast, cid];
    update({cast});
  };

  return (
    <div className="two">
      <div className="card stack">
        <Field label="Script" hint='Write "Pip:" or "Max:" before a line to choose who says it. Lines without a name are read by the narrator. Put directions in brackets: (Pip waves) or [park]. A blank line starts a new part.'>
          <textarea value={project.script} onChange={(e) => update({script: e.target.value})}
            placeholder={'Pip: Hello everyone! Today I have a big question.\nPip: Why is the sky blue?\n\n[classroom]\nMax: Ah, a wonderful question…'} />
        </Field>
        <div className="row">
          <Field label="Language"><Chips options={['en', 'hi'] as const} value={project.language} onChange={(v) => update({language: v})} labels={{en: 'English', hi: 'हिन्दी Hindi'}} /></Field>
          <Field label="Video shape"><Chips options={['16:9', '9:16'] as const} value={project.aspect} onChange={(v) => update({aspect: v})} labels={{'16:9': '16:9 video', '9:16': '9:16 Short'}} /></Field>
        </div>
      </div>
      <div className="stack">
        <div className="card stack">
          <h3>Cast</h3>
          <div className="chips">
            {app.characters.map((c) => (
              <button key={c.id} className={`chip ${project.cast.includes(c.id) ? 'on' : ''}`} onClick={() => toggleCast(c.id)}>{c.name}</button>
            ))}
          </div>
          <Field label="Lines without a name are read by">
            <Select options={['narrator', ...app.characters.map((c) => c.id)]} value={project.narrator}
              onChange={(v) => update({narrator: v})}
              labels={{narrator: 'An off-screen narrator (the host acts it out)', ...Object.fromEntries(app.characters.map((c) => [c.id, c.name]))}} />
          </Field>
        </div>
        <div className="card stack">
          <h3>Narration audio</h3>
          {project.audioFile && (
            <>
              <audio controls src={`${media(project, project.audioFile)}?v=${project.updatedAt}`} style={{width: '100%'}} />
              {project.audioIsPlaceholder && <div className="note warn small">This is the offline robot placeholder voice, for trying things out. Upload your real recording before publishing.</div>}
            </>
          )}
          <label className="btn" style={{justifyContent: 'center'}}>
            {uploading ? 'Uploading…' : project.audioFile ? 'Replace with my recording' : 'Upload my recording (MP3, WAV, M4A)'}
            <input type="file" accept="audio/*,.m4a,.mp3,.wav,.ogg,.aac" hidden onChange={(e) => onFile(e.target.files?.[0])} disabled={busy} />
          </label>
          <button className="btn ghost sm" disabled={busy || !project.script.trim()}
            onClick={async () => { await flush(); voice.run(() => api.job('robot-voice', project.id)); }}>
            No recording yet? Make a robot placeholder voice
          </button>
          <JobBar job={voice.job} />
          {err && <div className="note err">{err}</div>}
        </div>
        <div className="card stack">
          <button className="btn primary" disabled={busy || !project.audioFile || !project.script.trim()}
            onClick={async () => { await flush(); analyze.run(() => api.job('analyze', project.id)); }}>
            Sync captions and plan the scenes
          </button>
          <span className="small muted">Times every word of your script against your audio, works out the mouth shapes, then plans the scenes
            ({app.settings.claude ? 'Claude directs' : 'built-in director'}). Your own wording is never changed.</span>
          <JobBar job={analyze.job} />
        </div>
      </div>
    </div>
  );
};

/* ----------------------------- 2. captions -------------------------------- */

const KINDS: CaptionStyleKind[] = ['word', 'karaoke', 'sentence', 'pop', 'off'];
const FONTS: CaptionFont[] = ['Sora', 'Inter', 'Patrick Hand'];

function usePreview(project: Project, app: AppState, aspect: Aspect = project.aspect) {
  return useMemo(() => buildEpisodeProps(project, app.characters,
    project.audioFile ? `${media(project, project.audioFile)}?v=${encodeURIComponent(project.audioWav ?? '')}` : null, aspect),
  [project, app.characters, aspect]);
}

const Preview: React.FC<{project: Project; app: AppState; aspect?: Aspect; playerRef?: React.Ref<PlayerRef>}> = ({project, app, aspect, playerRef}) => {
  const props = usePreview(project, app, aspect);
  const portrait = props.height > props.width;
  return (
    <div className="player" style={portrait ? {maxWidth: 360, margin: '0 auto', width: '100%'} : undefined}>
      <Player ref={playerRef} component={Episode} inputProps={props} durationInFrames={props.durationInFrames} fps={props.fps}
        compositionWidth={props.width} compositionHeight={props.height} style={{width: '100%'}} controls
        acknowledgeRemotionLicense />
    </div>
  );
};

const CaptionsStep: React.FC<StepProps> = ({project, update, app}) => {
  const ref = useRef<PlayerRef>(null);
  const [sel, setSel] = useState<number | null>(null);
  const lines = useMemo(() => captionLines(project.words), [project.words]);
  const c = project.captions;
  const setC = (patch: Partial<typeof c>) => update({captions: {...c, ...patch}});

  if (!project.words.length) return <div className="card empty">Sync the captions first (step 1).</div>;

  const editLine = (i: number, text: string) => {
    const line = lines[i];
    const first = project.words.indexOf(line.words[0]);
    const tokens = text.trim().split(/\s+/).filter(Boolean);
    if (!tokens.length) return;
    let replacement: Word[];
    if (tokens.length === line.words.length) replacement = line.words.map((w, k) => ({...w, text: tokens[k]}));
    else {
      const step = (line.end - line.start) / tokens.length;
      replacement = tokens.map((t, k) => ({...line.words[0], text: t, start: line.start + k * step, end: line.start + (k + 1) * step}));
    }
    const words = [...project.words];
    words.splice(first, line.words.length, ...replacement);
    update({words});
  };
  const nudge = (i: number, which: 'start' | 'end', d: number) => {
    const line = lines[i];
    const words = [...project.words];
    if (which === 'start') {
      const k = words.indexOf(line.words[0]);
      words[k] = {...words[k], start: Math.max(0, Math.min(words[k].end - 0.05, words[k].start + d))};
    } else {
      const k = words.indexOf(line.words[line.words.length - 1]);
      words[k] = {...words[k], end: Math.max(words[k].start + 0.05, words[k].end + d)};
    }
    update({words});
  };

  return (
    <div className="two">
      <div className="stack">
        <Preview project={project} app={app} playerRef={ref} />
        <div className="card stack">
          <Field label="Caption style"><Chips options={KINDS} value={c.kind} onChange={(v) => setC({kind: v})}
            labels={{word: 'Word highlight', karaoke: 'Karaoke', sentence: 'Sentence', pop: 'Pop words', off: 'Off'}} /></Field>
          <Field label="Font"><Chips options={FONTS} value={c.font} onChange={(v) => setC({font: v})} /></Field>
          <Field label="Position"><Chips options={['bottom', 'middle', 'top'] as const} value={c.position} onChange={(v) => setC({position: v})} /></Field>
          <Field label={`Size ${c.size}`}><input type="range" min={36} max={110} value={c.size} onChange={(e) => setC({size: Number(e.target.value)})} /></Field>
          <div className="row">
            <Field label="Text"><input type="color" value={c.color} onChange={(e) => setC({color: e.target.value})} /></Field>
            <Field label="Highlight"><input type="color" value={c.highlight} onChange={(e) => setC({highlight: e.target.value})} /></Field>
            <label className="row small"><input type="checkbox" checked={c.box} onChange={(e) => setC({box: e.target.checked})} /> Dark box</label>
            <label className="row small"><input type="checkbox" checked={c.speakerColors} onChange={(e) => setC({speakerColors: e.target.checked})} /> Colour per character</label>
          </div>
        </div>
      </div>
      <div className="card stack">
        <div className="row"><h3 style={{flex: 1}}>Caption lines</h3>
          <a className="btn sm" href={`/api/projects/${project.id}/captions.srt`}>SRT</a>
          <a className="btn sm" href={`/api/projects/${project.id}/captions.vtt`}>VTT</a></div>
        <span className="small muted">Tap a line to hear it. Edit words, or nudge when a line starts and ends.</span>
        <div className="lines">
          {lines.map((l, i) => (
            <div key={`${i}-${l.start}`} className={`line ${sel === i ? 'on' : ''}`}
              onClick={() => { setSel(i); ref.current?.seekTo(Math.floor(l.start * FPS)); ref.current?.play(); }}>
              <div className="t">{fmt(l.start)}<br />{fmt(l.end)}</div>
              <div className="stack" style={{gap: 4}}>
                {sel === i ? (
                  <input type="text" defaultValue={l.text} onClick={(e) => e.stopPropagation()}
                    onBlur={(e) => e.target.value !== l.text && editLine(i, e.target.value)} />
                ) : <span>{l.text}</span>}
                {sel === i && (
                  <div className="row small" onClick={(e) => e.stopPropagation()}>
                    start <button className="btn sm" onClick={() => nudge(i, 'start', -0.1)}>−0.1</button><button className="btn sm" onClick={() => nudge(i, 'start', 0.1)}>+0.1</button>
                    end <button className="btn sm" onClick={() => nudge(i, 'end', -0.1)}>−0.1</button><button className="btn sm" onClick={() => nudge(i, 'end', 0.1)}>+0.1</button>
                  </div>
                )}
              </div>
            </div>
          ))}
        </div>
      </div>
    </div>
  );
};

/* ------------------------------ 3. scenes --------------------------------- */

const ScenesStep: React.FC<StepProps> = ({project, update, flush, reload, app}) => {
  const plan = useJob(useCallback(async () => { await reload(); }, [reload]));
  const chars = useMemo(() => Object.fromEntries(app.characters.map((c) => [c.id, c])), [app.characters]);
  const {width, height} = VIDEO_SIZE[project.aspect];
  if (!project.words.length) return <div className="card empty">Sync the captions first (step 1).</div>;

  const setScene = (i: number, patch: Partial<Scene>) => {
    const scenes = project.scenes.map((s, k) => (k === i ? {...s, ...patch, locked: true} : s));
    update({scenes});
  };
  const setMember = (i: number, m: number, patch: Partial<CastMember>) => {
    const cast = project.scenes[i].cast.map((c, k) => (k === m ? {...c, ...patch} : c));
    setScene(i, {cast});
  };
  const relayout = (cast: CastMember[]) => {
    const xs = cast.length === 1 ? [0.36] : cast.length === 2 ? [0.3, 0.7] : [0.2, 0.5, 0.8];
    return cast.map((c, k) => ({...c, x: xs[k] ?? 0.5, flip: k > 0 && k === cast.length - 1}));
  };

  return (
    <div className="stack">
      <div className="card row">
        <div style={{flex: 1, minWidth: 240}} className="small muted">
          A free storyboard: one still per scene, before anything is rendered. Change anything; edited scenes are locked 🔒 and
          kept when you re-plan the rest.
        </div>
        <button className="btn" disabled={plan.running}
          onClick={async () => { await flush(); plan.run(() => api.job('plan', project.id, {useClaude: true})); }}>
          Re-plan unlocked scenes {app.settings.claude ? '(Claude)' : ''}
        </button>
      </div>
      <JobBar job={plan.job} />
      <div className="grid">
        {project.scenes.map((s, i) => (
          <div key={s.id} className="card scene">
            <div className="thumb">
              <Thumbnail component={StoryboardFrame} compositionWidth={width} compositionHeight={height} frameToDisplay={0}
                durationInFrames={1} fps={FPS} style={{width: '100%'}}
                inputProps={{scene: s, width, height, words: project.words, mouthCues: project.mouthCues, characters: chars}} />
            </div>
            <div className="body">
              <div className="row small"><strong>{fmt(s.start)}–{fmt(s.end)}</strong><span className="spacer" />
                <button className="btn sm ghost" title={s.locked ? 'Locked: kept when re-planning' : 'Not locked'}
                  onClick={() => update({scenes: project.scenes.map((x, k) => (k === i ? {...x, locked: !x.locked} : x))})}>{s.locked ? '🔒' : '🔓'}</button></div>
              <div className="small">{s.text}</div>
              <div className="row" style={{gap: 6}}>
                <Select options={BACKGROUNDS} value={s.background} onChange={(v) => setScene(i, {background: v})} />
                <Select options={PROPS} value={s.prop} onChange={(v) => setScene(i, {prop: v})} />
                <Select options={CAMERAS} value={s.camera} onChange={(v) => setScene(i, {camera: v})} />
              </div>
              {s.cast.map((m, k) => (
                <div key={k} className="castrow">
                  <span className="small"><strong>{chars[m.characterId]?.name ?? m.characterId}</strong></span>
                  <Select options={ACTIONS} value={m.action} onChange={(v) => setMember(i, k, {action: v})} />
                  <Select options={EXPRESSIONS} value={m.expression} onChange={(v) => setMember(i, k, {expression: v})} />
                  <button className="btn sm ghost" onClick={() => setScene(i, {cast: relayout(s.cast.filter((_, x) => x !== k))})}>✕</button>
                </div>
              ))}
              {s.cast.length < 3 && (
                <select value="" onChange={(e) => e.target.value && setScene(i, {cast: relayout([...s.cast,
                  {characterId: e.target.value, action: 'idle', expression: 'neutral', x: 0.5, scale: 1, flip: false}])})}>
                  <option value="">+ Add a character</option>
                  {app.characters.filter((c) => !s.cast.some((m) => m.characterId === c.id)).map((c) => <option key={c.id} value={c.id}>{c.name}</option>)}
                </select>
              )}
            </div>
          </div>
        ))}
      </div>
    </div>
  );
};

/* -------------------------- 4. preview & render --------------------------- */

const RenderStep: React.FC<StepProps> = ({project, flush, reload, app}) => {
  const [aspect, setAspect] = useState<Aspect>(project.aspect);
  const render = useJob(useCallback(async () => { await reload(); }, [reload]));
  if (!project.scenes.length) return <div className="card empty">Plan the scenes first (step 1).</div>;
  return (
    <div className="two">
      <div className="stack">
        <Preview project={project} app={app} aspect={aspect} />
        <Chips options={['16:9', '9:16'] as const} value={aspect} onChange={setAspect} labels={{'16:9': '16:9 video', '9:16': '9:16 Short'}} />
      </div>
      <div className="card stack">
        <h3>Render the final video</h3>
        <span className="small muted">Made on the studio server in full HD (1920×1080, or 1080×1920 for Shorts) with your audio.
          It takes a few minutes; you can leave this page and come back.</span>
        <button className="btn primary" disabled={render.running}
          onClick={async () => { await flush(); render.run(() => api.job('render', project.id, {aspect})); }}>Render {aspect} MP4</button>
        <JobBar job={render.job} />
        {project.audioIsPlaceholder && <div className="note warn small">This uses the robot placeholder voice. Upload your recording in step 1 for the real video.</div>}
        <h3>Renders</h3>
        {project.renders.length === 0 ? <span className="muted small">None yet.</span> : project.renders.map((r) => (
          <div key={r.file} className="row small">
            <span style={{flex: 1}}>{new Date(r.at).toLocaleString()} · {r.aspect}</span>
            <a className="btn sm" href={media(project, r.file)} target="_blank" rel="noreferrer">Watch</a>
            <a className="btn sm" href={`${media(project, r.file)}?download=1`}>Download</a>
          </div>
        ))}
      </div>
    </div>
  );
};

/* ----------------------------- 5. thumbnail ------------------------------- */

const ThumbnailStep: React.FC<StepProps> = ({project, update, flush, reload}) => {
  const thumbs = useJob(useCallback(async () => { await reload(); }, [reload]));
  const [pick, setPick] = useState(0);
  return (
    <div className="two">
      <div className="card stack">
        <Field label="Thumbnail text" hint="Short and bold works best: 2–5 words.">
          <input type="text" value={project.thumbnail.text} onChange={(e) => update({thumbnail: {...project.thumbnail, text: e.target.value}})} />
        </Field>
        <Field label="Host's expression">
          <Chips options={['surprised', 'happy', 'laughing', 'curious', 'thinking', 'worried'] as Expression[]} value={project.thumbnail.expression}
            onChange={(v) => update({thumbnail: {...project.thumbnail, expression: v}})} />
        </Field>
        <button className="btn primary" disabled={thumbs.running || !project.scenes.length}
          onClick={async () => { await flush(); thumbs.run(() => api.job('thumbnails', project.id)); }}>
          {project.thumbnail.renders.length ? 'Make new thumbnails' : 'Make 3 thumbnails'}
        </button>
        <JobBar job={thumbs.job} />
        <span className="small muted">1280×720 JPG, YouTube's recommended size.</span>
      </div>
      <div className="stack">
        {project.thumbnail.renders.map((t, i) => (
          <a key={t} className={`thumbpick ${pick === i ? 'on' : ''}`} onClick={() => setPick(i)}>
            <img src={media(project, t)} alt={`Thumbnail ${i + 1}`} />
          </a>
        ))}
        {project.thumbnail.renders.length > 0 && <span className="small muted">The one you pick on the Publish step is uploaded.</span>}
      </div>
    </div>
  );
};

/* ------------------------------ 6. publish -------------------------------- */

const PublishStep: React.FC<StepProps> = ({project, update, flush, reload, app}) => {
  const [render, setRender] = useState(project.renders[0]?.file ?? '');
  const [thumb, setThumb] = useState(project.thumbnail.renders[0] ?? '');
  const up = useJob(useCallback(async () => { await reload(); }, [reload]));
  const pub = project.publish;
  const set = (patch: Partial<typeof pub>) => update({publish: {...pub, ...patch}});
  const yt = app.settings.youtube;
  const result = up.job?.status === 'done' ? up.job.result as {url: string; note?: string} : null;

  return (
    <div className="two">
      <div className="card stack">
        <Field label={`Title (${pub.title.length}/100)`}><input type="text" maxLength={100} value={pub.title} onChange={(e) => set({title: e.target.value})} /></Field>
        <Field label="Description"><textarea style={{minHeight: 180}} value={pub.description} onChange={(e) => set({description: e.target.value})} /></Field>
        <Field label="Tags (comma separated)">
          <input type="text" value={pub.tags.join(', ')} onChange={(e) => set({tags: e.target.value.split(',').map((t) => t.trim()).filter(Boolean)})} />
        </Field>
        <Field label="Visibility"><Chips options={['private', 'unlisted', 'public'] as const} value={pub.privacy} onChange={(v) => set({privacy: v})} /></Field>
        <Field label="Schedule (optional)" hint="Uploads as private and YouTube makes it public at this time.">
          <input type="datetime-local" value={pub.publishAt ?? ''} onChange={(e) => set({publishAt: e.target.value || undefined})} />
        </Field>
        <label className="row small"><input type="checkbox" checked={pub.madeForKids} onChange={(e) => set({madeForKids: e.target.checked})} />
          Made for kids (YouTube requires you to say)</label>
      </div>
      <div className="card stack">
        <h3>Upload to YouTube</h3>
        {!yt.connected ? (
          <div className="note warn">Connect your channel in <a href="#/settings">Settings</a> first.</div>
        ) : <div className="small">Channel: <strong>{yt.channel?.title}</strong></div>}
        <Field label="Video">
          <select value={render} onChange={(e) => setRender(e.target.value)}>
            {project.renders.length === 0 && <option value="">Render the video first</option>}
            {project.renders.map((r) => <option key={r.file} value={r.file}>{new Date(r.at).toLocaleString()} · {r.aspect}</option>)}
          </select>
        </Field>
        <div className="grid small" style={{gridTemplateColumns: 'repeat(3, 1fr)'}}>
          {project.thumbnail.renders.map((t) => (
            <a key={t} className={`thumbpick ${thumb === t ? 'on' : ''}`} onClick={() => setThumb(t)}><img src={media(project, t)} alt="" /></a>
          ))}
        </div>
        {project.audioIsPlaceholder && <div className="note warn small">This video uses the robot placeholder voice.</div>}
        <button className="btn coral" disabled={!yt.connected || !render || up.running}
          onClick={async () => { await flush(); up.run(() => api.job('upload', project.id, {render, thumbnail: thumb || undefined})); }}>
          Upload {pub.publishAt ? '& schedule' : `as ${pub.privacy}`}
        </button>
        <JobBar job={up.job} />
        {result && <div className="note">Uploaded: <a href={result.url} target="_blank" rel="noreferrer">{result.url}</a></div>}
        {project.publish.youtubeId && !result && (
          <div className="small">Last upload: <a href={`https://youtu.be/${project.publish.youtubeId}`} target="_blank" rel="noreferrer">youtu.be/{project.publish.youtubeId}</a></div>
        )}
        <div className="note small">YouTube asks creators to label realistic AI-made content. Cartoon animation like this normally
          doesn't need the label, but you can set it in YouTube Studio.</div>
      </div>
    </div>
  );
};
