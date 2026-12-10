// Dev helper: render a still of a composition. node tools/still.mjs <id> <out.png> '<json props>' [frame]
import {bundle} from '@remotion/bundler';
import {renderStill, selectComposition} from '@remotion/renderer';
import {chromePath} from './chrome.mjs';
const [id, out, props = '{}', frame = '0'] = process.argv.slice(2);
const serveUrl = await bundle({entryPoint: new URL('../src/remotion/Root.tsx', import.meta.url).pathname});
const inputProps = JSON.parse(props);
const opts = {browserExecutable: chromePath(), chromiumOptions: {gl: 'swangle'}};
const composition = await selectComposition({serveUrl, id, inputProps, ...opts});
await renderStill({composition, serveUrl, output: out, inputProps, frame: Number(frame), ...opts});
console.log('wrote', out);
