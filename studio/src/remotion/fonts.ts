import '@fontsource/sora/700.css';
import '@fontsource/sora/800.css';
import '@fontsource/inter/700.css';
import '@fontsource/patrick-hand/400.css';
import '@fontsource/noto-sans-devanagari/600.css';
import '@fontsource/noto-sans-devanagari/800.css';
import {continueRender, delayRender} from 'remotion';

let started = false;
/** Make sure caption fonts are loaded before the first frame is captured. */
export function ensureFonts() {
  if (started || typeof document === 'undefined') return;
  started = true;
  const h = delayRender('fonts');
  Promise.all(['700 64px Sora', '800 64px Sora', '700 64px Inter', '400 64px "Patrick Hand"', '600 64px "Noto Sans Devanagari"', '800 64px "Noto Sans Devanagari"'].map((f) => document.fonts.load(f, f.includes('Devanagari') ? 'नमस्ते' : 'Hello')))
    .catch(() => undefined)
    .finally(() => continueRender(h));
}
