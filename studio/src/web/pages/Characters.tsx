import React, {useState} from 'react';
import {Player} from '@remotion/player';
import type {Character, CharacterLook, Ears, Expression, Extra, Glasses, Hair, HeadShape, Outfit} from '../../shared/types';
import {PIP_ACCENT} from '../../shared/characters';
import {Puppet} from '../../remotion/puppet/Puppet';
import {REST} from '../../remotion/puppet/pose';
import {CharacterSheet} from '../../remotion/compositions/CharacterSheet';
import {api} from '../api';
import type {AppState} from '../App';
import {Chips, Field} from '../ui';

export const CharacterMini: React.FC<{character: Character; size?: number; expression?: Expression}> = ({character, size = 100, expression = 'happy'}) => (
  <div style={{width: size * 0.62, height: size, background: '#fff', borderRadius: 12, padding: 4}}>
    <Puppet look={character.look} pose={REST} expression={expression} viseme="X" blinkK={1} style={{width: '100%', height: '100%'}} />
  </div>
);

const HEADS: HeadShape[] = ['round', 'oval', 'square', 'bean'];
const EARS: Ears[] = ['round', 'cat', 'bear', 'pointy', 'none'];
const HAIR: Hair[] = ['curl', 'spikes', 'tuft', 'bun', 'bob', 'bald'];
const OUTFITS: Outfit[] = ['turtleneck', 'labcoat', 'tshirt', 'dress', 'hoodie', 'robot'];
const GLASSES: Glasses[] = ['none', 'round', 'square'];
const EXTRAS: Extra[] = ['none', 'mustache', 'beard', 'bowtie', 'antenna'];

const blank = (): Character => ({
  id: '', name: '', personality: '', role: '', captionColor: '#FFD166',
  look: {headShape: 'round', ears: 'round', hair: 'spikes', outfit: 'hoodie', glasses: 'none', extra: 'none',
    accent: PIP_ACCENT, height: 1, headSize: 1},
});

export const Characters: React.FC<{app: AppState}> = ({app}) => {
  const [edit, setEdit] = useState<Character | null>(null);
  const [mode, setMode] = useState<'expressions' | 'actions' | 'mouths'>('expressions');
  const [msg, setMsg] = useState('');

  const save = async () => {
    if (!edit) return;
    try {
      const c = await api.saveCharacter(edit);
      await app.reload();
      setEdit(c);
      setMsg(`Saved ${c.name}.`);
    } catch (e) { setMsg((e as Error).message); }
  };
  const remove = async () => {
    if (!edit?.id) return;
    if (!confirm(edit.builtIn ? `Reset ${edit.name} to the original look?` : `Delete ${edit.name}?`)) return;
    await api.deleteCharacter(edit.id);
    await app.reload();
    setEdit(null);
  };
  const look = <K extends keyof CharacterLook>(k: K, v: CharacterLook[K]) => edit && setEdit({...edit, look: {...edit.look, [k]: v}});

  if (!edit) {
    return (
      <div className="stack">
        <div className="row"><h1 style={{flex: 1}}>Character Studio</h1><button className="btn primary" onClick={() => setEdit(blank())}>New character</button></div>
        <p className="muted" style={{margin: 0}}>Every character is a puppet drawn in the same ink style as Pip, so they stay exactly on-model in every episode.</p>
        <div className="grid">
          {app.characters.map((c) => (
            <div key={c.id} className="card char-card" onClick={() => setEdit(c)}>
              <CharacterMini character={c} />
              <div>
                <h3>{c.name} {c.builtIn && <span className="badge">built-in</span>}</h3>
                <div className="muted small">{c.role}</div>
                <div className="small" style={{marginTop: 4}}>{c.personality}</div>
              </div>
            </div>
          ))}
        </div>
      </div>
    );
  }

  return (
    <div className="stack">
      <div className="row">
        <button className="btn ghost sm" onClick={() => { setEdit(null); setMsg(''); }}>← All characters</button>
        <h1 style={{flex: 1}}>{edit.name || 'New character'}</h1>
      </div>
      <div className="two">
        <div className="stack">
          <div className="player">
            <Player component={CharacterSheet} inputProps={{character: edit, mode}} durationInFrames={300} fps={30}
              compositionWidth={1920} compositionHeight={1080} style={{width: '100%'}} loop autoPlay={mode === 'actions'}
              controls={mode === 'actions'} />
          </div>
          <Chips options={['expressions', 'actions', 'mouths'] as const} value={mode} onChange={setMode}
            labels={{expressions: 'Expressions', actions: 'Actions', mouths: 'Mouth shapes'}} />
        </div>
        <div className="card stack">
          <div className="row" style={{alignItems: 'flex-start'}}>
            <div style={{flex: 1}} className="stack">
              <Field label="Name"><input type="text" value={edit.name} onChange={(e) => setEdit({...edit, name: e.target.value})} /></Field>
              <Field label="Role"><input type="text" value={edit.role} placeholder="e.g. Comic relief" onChange={(e) => setEdit({...edit, role: e.target.value})} /></Field>
            </div>
          </div>
          <Field label="Personality" hint="The AI director uses this to choose how they act.">
            <input type="text" value={edit.personality} onChange={(e) => setEdit({...edit, personality: e.target.value})} />
          </Field>
          <Field label="Head"><Chips options={HEADS} value={edit.look.headShape} onChange={(v) => look('headShape', v)} /></Field>
          <Field label="Ears"><Chips options={EARS} value={edit.look.ears} onChange={(v) => look('ears', v)} /></Field>
          <Field label="Hair"><Chips options={HAIR} value={edit.look.hair} onChange={(v) => look('hair', v)} /></Field>
          <Field label="Outfit"><Chips options={OUTFITS} value={edit.look.outfit} onChange={(v) => look('outfit', v)} /></Field>
          <Field label="Glasses"><Chips options={GLASSES} value={edit.look.glasses} onChange={(v) => look('glasses', v)} /></Field>
          <Field label="Extra"><Chips options={EXTRAS} value={edit.look.extra} onChange={(v) => look('extra', v)} /></Field>
          <div className="row">
            <Field label="Accent colour"><input type="color" value={edit.look.accent} onChange={(e) => look('accent', e.target.value)} /></Field>
            <Field label="Caption colour"><input type="color" value={edit.captionColor} onChange={(e) => setEdit({...edit, captionColor: e.target.value})} /></Field>
          </div>
          <Field label={`Height ${edit.look.height.toFixed(2)}×`}>
            <input type="range" min={0.75} max={1.25} step={0.01} value={edit.look.height} onChange={(e) => look('height', Number(e.target.value))} />
          </Field>
          <Field label={`Head size ${edit.look.headSize.toFixed(2)}×`}>
            <input type="range" min={0.8} max={1.25} step={0.01} value={edit.look.headSize} onChange={(e) => look('headSize', Number(e.target.value))} />
          </Field>
          <div className="row">
            <button className="btn primary" onClick={save}>Save character</button>
            {edit.id && <button className="btn ghost" onClick={remove}>{edit.builtIn ? 'Reset to original' : 'Delete'}</button>}
          </div>
          {msg && <div className="note">{msg}</div>}
        </div>
      </div>
    </div>
  );
};
