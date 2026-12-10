import fs from 'node:fs';
/** Chrome for Remotion: CHROME_PATH, or the headless shell installed in this container, else Remotion's own download. */
export function chromePath() {
  if (process.env.CHROME_PATH) return process.env.CHROME_PATH;
  const p = '/opt/pw-browsers/chromium_headless_shell-1243/chrome-headless-shell-linux64/chrome-headless-shell';
  return fs.existsSync(p) ? p : null;
}
