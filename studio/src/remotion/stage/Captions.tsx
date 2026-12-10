import React, {useMemo} from 'react';
import type {CaptionStyle, Character, Word} from '../../shared/types';
import {captionLines} from '../../shared/script';

interface Props {
  t: number;
  words: Word[];
  style: CaptionStyle;
  characters: Record<string, Character>;
  width: number;
  height: number;
}

/** Captions synced to the word timings. Styles: sentence, word highlight, karaoke fill, pop (1–3 words). */
export const Captions: React.FC<Props> = ({t, words, style, characters, width, height}) => {
  const portrait = height > width;
  const lines = useMemo(() => captionLines(words, portrait ? 24 : 38, portrait ? 4 : 7), [words, portrait]);
  if (style.kind === 'off' || !words.length) return null;
  const k = Math.min(width, height) / 1080;
  const fontSize = style.size * k;
  const line = lines.find((l) => t >= l.start - 0.05 && t <= l.end + 0.15);
  if (!line) return null;

  const speakerColor = style.speakerColors ? characters[line.speaker]?.captionColor : undefined;
  const hi = speakerColor ?? style.highlight;
  const pos: React.CSSProperties = style.position === 'top' ? {top: height * 0.07}
    : style.position === 'middle' ? {top: height * (portrait ? 0.5 : 0.42)} : {bottom: height * (portrait ? 0.2 : 0.07)};
  const family = style.font === 'Patrick Hand' ? '"Patrick Hand", "Noto Sans Devanagari", cursive' : `${style.font}, "Noto Sans Devanagari", sans-serif`;
  const outline = style.box ? 'none' : `0 0 ${4 * k}px #000, 0 ${3 * k}px 0 #000, ${3 * k}px 0 0 #000, -${3 * k}px 0 0 #000, 0 -${3 * k}px 0 #000`;
  const wrap: React.CSSProperties = {
    position: 'absolute', left: width * 0.06, right: width * 0.06, display: 'flex', justifyContent: 'center', ...pos,
  };
  const box: React.CSSProperties = {
    fontFamily: family, fontWeight: style.font === 'Patrick Hand' ? 400 : 700, fontSize, lineHeight: 1.25, wordSpacing: '0.1em',
    color: style.color, textAlign: 'center', textShadow: outline,
    background: style.box ? 'rgba(12,14,30,0.78)' : 'transparent', borderRadius: 18 * k,
    padding: style.box ? `${0.22 * fontSize}px ${0.5 * fontSize}px` : 0, maxWidth: '100%',
  };

  if (style.kind === 'sentence') {
    return <div style={wrap}><div style={box}>{line.text}</div></div>;
  }

  if (style.kind === 'pop') {
    // current word plus its neighbours in groups of up to 3
    const i = line.words.findIndex((w) => t < w.end + 0.05);
    const cur = i < 0 ? line.words.length - 1 : i;
    const g0 = Math.floor(cur / 3) * 3;
    const group = line.words.slice(g0, g0 + 3);
    const w = line.words[cur];
    const age = Math.max(0, t - w.start);
    const pop = 1 + 0.18 * Math.exp(-age * 14);
    return (
      <div style={{...wrap, top: style.position === 'bottom' ? undefined : wrap.top}}>
        <div style={{...box, fontSize: fontSize * 1.45, background: 'transparent', padding: 0,
          textShadow: `0 0 ${6 * k}px #000, 0 ${5 * k}px 0 #000, ${4 * k}px 0 0 #000, -${4 * k}px 0 0 #000, 0 -${4 * k}px 0 #000`}}>
          {group.map((gw, j) => (
            <span key={j} style={{display: 'inline-block', margin: `0 ${0.12 * fontSize}px`,
              color: gw === w ? hi : style.color, transform: gw === w ? `scale(${pop})` : undefined}}>
              {gw.text.toUpperCase()}
            </span>
          ))}
        </div>
      </div>
    );
  }

  return (
    <div style={wrap}>
      <div style={box}>
        {line.words.map((w, j) => {
          const active = t >= w.start - 0.03 && t < w.end + 0.03;
          const done = t >= w.end;
          let color = style.color;
          let extra: React.CSSProperties = {};
          if (style.kind === 'word' && active) {
            color = hi;
            extra = {transform: 'scale(1.08)', display: 'inline-block', margin: '0 0.1em'};
          }
          if (style.kind === 'karaoke') {
            if (done) color = hi;
            else if (active) {
              const p = Math.min(1, Math.max(0, (t - w.start) / Math.max(0.05, w.end - w.start)));
              return (
                <React.Fragment key={j}><span style={{
                  backgroundImage: `linear-gradient(90deg, ${hi} ${p * 100}%, ${style.color} ${p * 100}%)`,
                  WebkitBackgroundClip: 'text', backgroundClip: 'text', color: 'transparent', textShadow: 'none',
                }}>{w.text}</span>{j < line.words.length - 1 ? ' ' : ''}</React.Fragment>
              );
            }
          }
          return <React.Fragment key={j}><span style={{color, ...extra}}>{w.text}</span>{j < line.words.length - 1 ? ' ' : ''}</React.Fragment>;
        })}
      </div>
    </div>
  );
};
