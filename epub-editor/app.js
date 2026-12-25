{
const $ = id => document.getElementById(id);
const esc = s => String(s ?? '').replace(/[&<>"']/g, c => `&#${c.charCodeAt(0)};`);
const plural = (n, w) => `${n.toLocaleString()} ${w}${n === 1 ? '' : 's'}`;
const kb = n => n > 1048576 ? (n / 1048576).toFixed(1) + ' MB' : Math.max(1, Math.round(n / 1024)) + ' KB';
const TABS = [['pages', 'Pages'], ['toc', 'Contents'], ['find', 'Find'], ['details', 'Details'], ['files', 'Files'], ['tools', 'Tools']];
const SIZES = { phone: [300, 520, 'Phone page'], reader: [400, 580, 'E-reader page'], tablet: [560, 760, 'Tablet page'] };

let book, tab = 'pages', cur = '', mode = 'edit', frame = null, dirty = false, timer = 0, undo = [], redo = [], size = 'phone';
let sel = new Set(), lastPick = '', fileName = 'book.epub', isSample = false, hits = [], findState = { q: '', r: '' }, report = null, picked = null, codeDirty = false, showing = 0, livePath = '';

/* ---------- messages ---------- */
let toastTimer;
function toast(text, action, fn) {
  const t = $('toast'); t.hidden = false; t.innerHTML = `<span>${esc(text)}</span>` + (action ? `<button>${esc(action)}</button>` : '');
  if (action) t.querySelector('button').onclick = () => { t.hidden = true; fn(); };
  clearTimeout(toastTimer); toastTimer = setTimeout(() => t.hidden = true, action ? 8000 : 5000);
}
const fail = e => { console.warn(e); toast(e?.message || 'Something went wrong. Nothing was changed.'); };
function ask({ title, text = '', fields = [], ok = 'OK', danger }) {
  const d = $('dlg'), f = d.querySelector('form');
  f.innerHTML = `<h2>${esc(title)}</h2>${text ? `<p>${esc(text)}</p>` : ''}` + fields.map(x =>
    x.options ? `<label>${esc(x.label)}<select id="f-${x.id}">${x.options.map(([v, l]) => `<option value="${esc(v)}"${v === x.value ? ' selected' : ''}>${esc(l)}</option>`).join('')}</select></label>`
    : x.type === 'checkbox' ? `<label class="tick"><input type="checkbox" id="f-${x.id}"${x.value ? ' checked' : ''}>${esc(x.label)}</label>`
    : `<label>${esc(x.label)}<input type="${x.type || 'text'}" id="f-${x.id}" value="${esc(x.value)}" autocomplete="off"></label>`).join('') +
    `<div class="row"><button type="button" class="b" id="f-no">Cancel</button><button value="ok" class="${danger ? 'red fill' : 'go'}">${esc(ok)}</button></div>`;
  $('f-no').onclick = () => d.close('');
  d.returnValue = '';
  d.showModal();
  return new Promise(res => d.onclose = () => res(d.returnValue === 'ok' ? Object.fromEntries(fields.map(x => { const e = $('f-' + x.id); return [x.id, x.type === 'checkbox' ? e.checked : e.value]; })) : null));
}
function pickFile(accept, multiple) {
  return new Promise(res => { const i = $('file'); i.value = ''; i.accept = accept; i.multiple = !!multiple; i.onchange = () => res(multiple ? [...i.files] : i.files[0]); i.oncancel = () => res(multiple ? [] : null); i.click(); });
}
const bytes = async f => new Uint8Array(await f.arrayBuffer());

/* ---------- history ---------- */
/* Every change goes through here, so one Undo always takes back one action. */
function change(label, fn) {
  try { flush(); } catch (e) { fail(e); return; }
  const before = book.snapshot();
  try {
    const r = fn();
    undo.push({ files: before, label }); if (undo.length > 100) undo.shift();
    redo = [];
    afterChange();
    return r === undefined ? true : r;
  } catch (e) { book.restore(before); fail(e); return false; }
}
function afterChange(soft) {
  isSample = false;
  report = null;
  sel = new Set([...sel].filter(p => book.ix.spine.includes(p)));
  if (!book.files.has(cur)) { cur = book.ix.spine[Math.min(lastIndex, book.ix.spine.length - 1)]; }
  lastIndex = Math.max(0, book.ix.spine.indexOf(cur));
  if (tab !== 'find' || !soft) drawPanel();
  drawHead();
  if (!soft && !stay) show(cur, true);
  store();
}
let lastIndex = 0, stay = false;
function step(from, to) {
  try { flush(); } catch (e) { return fail(e); }
  const s = from.pop(); if (!s) return;
  to.push({ files: book.snapshot(), label: s.label });
  book.restore(s.files); afterChange();
  toast((from === undo ? 'Undid: ' : 'Redid: ') + s.label);
}
/* Bring typing in the page or code box back into the book. */
function flush() {
  clearTimeout(timer);
  if (codeDirty) {
    const t = $('code').value;
    if (/html|xml|svg/.test(book.ix.byPath.get(livePath)?.type || typeOf(livePath))) parseXml(t, 'code');
    codeDirty = false; pushEdit('Code edit', () => { book.put(livePath, t); });
  }
  if (dirty) {
    dirty = false;
    pushEdit('Text edit', () => { book.putChapter(livePath, cleanCopy()); });
  }
}
function pushEdit(label, fn) {
  const before = book.snapshot();
  try { fn(); book.ix; } catch (e) { book.restore(before); throw e; }
  undo.push({ files: before, label }); if (undo.length > 100) undo.shift(); redo = [];
  afterChange(true);
}
const touch = () => { dirty = true; clearTimeout(timer); timer = setTimeout(() => { try { flush(); } catch (e) { fail(e); } }, 700); };

/* ---------- drafts kept in this browser ---------- */
const db = new Promise(res => { try { const r = indexedDB.open('epub-editor', 1); r.onupgradeneeded = () => r.result.createObjectStore('kv'); r.onsuccess = () => res(r.result); r.onerror = () => res(null); } catch { res(null); } });
let sid = Math.random().toString(36).slice(2), kept = new Map(), storeTimer;
function store() { clearTimeout(storeTimer); storeTimer = setTimeout(async () => {
  const d = await db; if (!d || isSample) return;
  try {
    const t = d.transaction('kv', 'readwrite'), s = t.objectStore('kv'), now = book.snapshot();
    if (!kept.size) s.clear();
    for (const [p, v] of now) if (kept.get(p) !== v) s.put(v, sid + '|' + p);
    for (const p of kept.keys()) if (!now.has(p)) s.delete(sid + '|' + p);
    s.put({ sid, paths: [...now.keys()], opf: book.opf, fileName }, 'current');
    t.oncomplete = () => { kept = now; $('status').textContent = 'Draft kept in this browser'; };
    t.onerror = t.onabort = () => { $('status').textContent = 'Draft not kept: this browser is out of space'; };
  } catch { /* private window: no drafts */ }
}, 1200); }
async function recall() {
  const d = await db; if (!d) return null;
  const get = k => new Promise(r => { const q = d.transaction('kv').objectStore('kv').get(k); q.onsuccess = () => r(q.result); q.onerror = () => r(); });
  const c = await get('current'); if (!c) return null;
  const files = new Map(await Promise.all(c.paths.map(async p => [p, await get(c.sid + '|' + p)])));
  if ([...files.values()].some(v => v === undefined)) return null;
  const b = new Book(files, c.opf); if (!b.ix.spine.length) return null;
  sid = c.sid; kept = new Map(files); fileName = c.fileName;
  return b;
}

/* ---------- opening and saving ---------- */
function useBook(b, name) {
  book = b; fileName = name; undo = []; redo = []; sel.clear(); hits = []; report = null; dirty = codeDirty = false; livePath = ''; lastIndex = 0;
  const s = b.ix.spine; tab = 'pages';
  cur = s.find(p => b.info(p).words > 150) || s[0]; lastIndex = s.indexOf(cur);
  document.body.dataset.view = 'list';
  drawPanel(); drawHead(); show(cur);
}
async function openFile(f) {
  if (!f) return;
  if (undo.length && !await ask({ title: 'Open another book?', text: 'Your changes to this book will be lost unless you save it first.', ok: 'Open' })) return;
  $('status').textContent = 'Opening…';
  try {
    const b = await Book.open(await f.arrayBuffer());
    sid = Math.random().toString(36).slice(2); kept = new Map(); isSample = false;
    useBook(b, f.name); store();
    $('status').textContent = '';
    const blanks = b.ix.spine.filter(p => b.info(p).blank).length;
    toast(`${plural(b.ix.spine.length, 'page')} opened` + (blanks ? `, ${blanks} blank` : ''), blanks ? 'Tick blank pages' : '', () => { pickBlank(); });
  } catch (e) { $('status').textContent = ''; fail(e); }
}
let saver = null;
if (window.claude?.use) window.claude.use('downloads').then(d => saver = d || false, () => saver = false);
async function deliver(name, blob) {
  if (window.claude?.use) {
    if (saver === null) saver = await Promise.race([window.claude.use('downloads'), new Promise(r => setTimeout(r, 8000, false))]).catch(() => false);
    if (!saver) throw new Error('Saving isn’t available in this view. Open the page on claude.ai in a browser.');
    try { await saver.save({ filename: name, data: blob }); return true; }
    catch (e) {
      if (e.code === 'declined') return false;
      throw new Error(e.code === 'host_unavailable' ? 'This app can’t save files. Open this page in your browser to save the book. Your draft stays where it was made.' : e.code === 'rate_limited' ? 'A save is already waiting. Try again in a moment.' : 'The file couldn’t be saved here. Try again, or open this page in a browser.');
    }
  }
  const a = document.createElement('a'); a.href = URL.createObjectURL(blob); a.download = name; document.body.append(a); a.click(); a.remove();
  setTimeout(() => URL.revokeObjectURL(a.href), 60000);
  return true;
}
const safeName = s => (s || 'book').replace(/[\\/:*?"<>|\n]+/g, ' ').trim().slice(0, 90) || 'book';
async function saveBook(b = book, name) {
  try {
    if (b === book) flush();
    $('save').disabled = true;
    const work = b === book ? new Book(b.snapshot(), b.opf) : b;
    const blob = await work.save(p => $('status').textContent = `Packing ${Math.round(p)}%`);
    $('status').textContent = '';
    if (await deliver(name || fileName.replace(/(-edited)?\.epub$/i, '') + '-edited.epub', blob)) toast(`Saved, ${kb(blob.size)}`);
  } catch (e) { fail(e); } finally { $('save').disabled = false; $('status').textContent = ''; }
}

/* ---------- the page view ---------- */
const urls = new WeakMap(), strUrls = new Map(), fontUrls = new WeakMap();
function blobUrl(path) {
  const d = book.files.get(path); if (d === undefined) return '';
  const type = typeOf(path), have = typeof d === 'string' ? strUrls.get(d) : urls.get(d);
  if (have) return have;
  const u = URL.createObjectURL(new Blob([d], { type }));
  typeof d === 'string' ? strUrls.set(d, u) : urls.set(d, u);
  return u;
}
async function dataUrl(path) {
  const d = book.files.get(path); if (!d || typeof d === 'string') return '';
  if (!fontUrls.has(d)) fontUrls.set(d, await new Promise(r => { const f = new FileReader(); f.onload = () => r(f.result); f.readAsDataURL(new Blob([d], { type: typeOf(path) })); }));
  return fontUrls.get(d);
}
async function cssFor(path, depth = 0) {
  if (!book.files.has(path) || depth > 4) return '';
  let t = book.text(path), pre = '';
  for (const m of t.matchAll(/@import\s+(?:url\()?["']?([^"')\s;]+)["']?\)?[^;]*;/gi)) { const r = resolveRef(path, m[1]); if (r) pre += await cssFor(r.path, depth + 1); }
  t = t.replace(/@import[^;]+;/gi, '').replace(/@charset[^;]+;/gi, '');
  const map = new Map();
  mapCss(t, u => { const r = resolveRef(path, u); if (r) map.set(u, r.path); });
  for (const [u, p] of map) map.set(u, /^font|octet/.test(typeOf(p)) ? await dataUrl(p) : blobUrl(p));
  return pre + mapCss(t, u => map.get(u) ?? undefined);
}
const HOLD = { src: 'data-ed-src', href: 'data-ed-href', poster: 'data-ed-poster', data: 'data-ed-data', srcset: 'data-ed-srcset' };
/* Scripts inside books never run here, and nothing is fetched from the internet. */
const SHELL = `<!DOCTYPE html><html><head><meta http-equiv="Content-Security-Policy" content="default-src 'none';style-src 'unsafe-inline';img-src blob: data:;font-src data: blob:;media-src blob: data:"></head><body></body></html>`;
async function mount(path, extraCss) {
  const { doc } = book.chapter(path), root = doc.documentElement;
  for (const el of all(doc, '*')) {
    if (/^(img|image|source|video|audio|iframe|object|embed|input|track)$/.test(el.localName)) for (const a of [...el.attributes]) {
      const hold = HOLD[a.localName]; if (!hold || a.name.startsWith('data-ed')) continue;
      el.setAttribute(hold, a.name + '|' + a.value);
      const r = a.localName === 'srcset' || /^(iframe|object|embed)$/.test(el.localName) ? null : resolveRef(path, a.value);
      r ? a.value = blobUrl(r.path) : el.removeAttributeNode(a);
    }
    if (el.localName === 'link' && /stylesheet/.test(el.getAttribute('rel') || '')) {
      const h = el.getAttribute('href'), r = resolveRef(path, h);
      el.setAttribute('data-ed-href', 'href|' + h); el.removeAttribute('href');
      if (r) { const s = doc.createElementNS(NS.x, 'style'); s.setAttribute('data-ed', '1'); s.textContent = await cssFor(r.path); el.after(s); }
    }
  }
  const s = doc.createElementNS(NS.x, 'style'); s.setAttribute('data-ed', '1'); s.textContent = extraCss;
  (all(doc, 'head')[0] || root).append(s);
  const f = document.createElement('iframe'); f.title = 'Page'; f.setAttribute('sandbox', 'allow-same-origin allow-scripts');
  return { f, root, ready: () => new Promise(res => { f.onload = () => { f.onload = null; const d = f.contentDocument; d.replaceChild(d.adoptNode(root), d.documentElement); res(d); }; f.srcdoc = SHELL; }) };
}
/* A copy of the live page with every editing aid taken out again. */
function cleanCopy(live = frame.contentDocument) {
  const root = live.documentElement.cloneNode(true), doc = document.implementation.createDocument(null, null); doc.append(root);
  for (const e of [...doc.querySelectorAll('[data-ed]')]) e.remove();
  for (const e of [root, ...root.querySelectorAll('*')]) {
    for (const h of Object.values(HOLD)) if (e.hasAttribute(h)) {
      const v = e.getAttribute(h), i = v.indexOf('|'), n = v.slice(0, i);
      n.includes(':') ? e.setAttributeNS(NS.xl, n, v.slice(i + 1)) : e.setAttribute(n, v.slice(i + 1)); e.removeAttribute(h);
    }
    for (const n of ['contenteditable', 'spellcheck', 'data-ed-pick']) e.removeAttribute(n);
    if (e.getAttribute('style') === '') e.removeAttribute('style');
    if (e.localName === 'font') { const s = doc.createElementNS(NS.x, 'span'); if (e.getAttribute('color')) s.setAttribute('style', 'color:' + e.getAttribute('color')); s.append(...e.childNodes); e.replaceWith(s); }
  }
  return doc;
}
const viewport = path => { const m = all(book.chapter(path).doc, 'meta').find(m => m.getAttribute('name') === 'viewport')?.getAttribute('content') || '', w = /width\s*=\s*(\d+)/.exec(m), h = /height\s*=\s*(\d+)/.exec(m); return w && h ? [+w[1], +h[1]] : null; };

async function show(path, keep) {
  try { flush(); } catch (e) { return fail(e); }
  const tick = ++showing, desk = $('desk');
  const y = keep && path === livePath ? frame?.contentWindow?.scrollY || 0 : 0, x = keep && path === livePath ? desk.scrollLeft : 0;
  cur = path; picked = null;
  const isPage = book.isChapter(path), m = isPage ? mode : 'code', type = typeOf(path);
  for (const b of document.querySelectorAll('.seg button')) { b.setAttribute('aria-pressed', b.dataset.mode === m); b.disabled = !isPage; }
  $('docTitle').textContent = isPage ? book.title(path) : nameOf(path);
  markCurrent();
  if (!isPage && !/^(text|application\/(xml|x-dtb|oebps|smil))|svg/.test(type)) {
    livePath = path; frame = null; $('tools').innerHTML = ''; desk.className = '';
    desk.innerHTML = /^image/.test(type) ? `<img class="pic" alt="${esc(nameOf(path))}" src="${blobUrl(path)}">` : `<p class="msg">${esc(nameOf(path))} is a ${esc(type)} file, ${kb(book.size(path))}. It can be replaced or removed from the Files list.</p>`;
    return;
  }
  if (m === 'code') {
    livePath = path; frame = null; desk.className = '';
    desk.innerHTML = '<textarea id="code" spellcheck="false" autocapitalize="off" aria-label="Source code"></textarea>';
    $('code').value = book.text(path);
    $('code').oninput = () => { codeDirty = true; $('applyCode').disabled = false; };
    $('tools').innerHTML = `<button id="applyCode" disabled>Apply code</button><span class="soft">${esc(path)}</span>`;
    $('applyCode').onclick = () => { try { flush(); $('applyCode').disabled = true; toast('Code applied'); } catch (e) { fail(e); } };
    return;
  }
  const vp = book.ix.fixed || viewport(path) ? viewport(path) : null;
  const [w, h] = SIZES[size], pad = 26, gap = 26, P = w + pad * 2 + gap;
  const css = m === 'edit' || vp ? `html{background:#fff}body{outline:none;${vp ? '' : 'padding:26px 5vw 60px!important;'}min-height:90vh}[data-ed-pick]{outline:3px solid #cf3218;outline-offset:2px}img{cursor:pointer}`
    : `html{margin:0!important;padding:0!important;width:${w + pad * 2}px!important;height:${h + pad * 2}px!important;overflow:visible!important;background:repeating-linear-gradient(90deg,#fff 0 ${w + pad * 2}px,transparent ${w + pad * 2}px ${P}px)!important}
       body{box-sizing:border-box!important;margin:0!important;padding:${pad}px!important;border:0!important;width:${w + pad * 2}px!important;max-width:none!important;min-width:0!important;height:${h + pad * 2}px!important;max-height:none!important;columns:${w}px auto!important;column-gap:${pad * 2 + gap}px!important;column-fill:auto!important;overflow:visible!important;writing-mode:horizontal-tb!important;position:static!important;background:none!important;direction:ltr!important;overflow-wrap:break-word}
       img,svg,video{max-width:100%!important;max-height:${h - 4}px!important;object-fit:contain}`;
  try {
    const { f, ready } = await mount(path, css);
    if (tick !== showing) return;
    desk.innerHTML = ''; desk.className = (m === 'pages' && !vp ? 'pages' : 'edit') + (vp ? ' fixed' : '');
    const strip = document.createElement('div'); strip.id = 'strip';
    if (m === 'pages' && !vp) { f.style.cssText = `width:${P}px;height:${h + pad * 2}px`; strip.append(f); desk.append(strip); } else desk.append(f);
    const d = await ready(); if (tick !== showing) return;
    frame = f; livePath = path;
    d.addEventListener('click', e => { if (e.target.closest?.('a')) e.preventDefault(); }, true);
    d.addEventListener('submit', e => e.preventDefault(), true);
    d.addEventListener('keydown', keys);
    if (vp) { const s = Math.min(1, (desk.clientWidth - 36) / vp[0]); f.style.cssText = `width:${vp[0]}px;height:${vp[1]}px;transform:scale(${s});margin:0 ${-vp[0] * (1 - s)}px ${-vp[1] * (1 - s)}px 0`; }
    if (m === 'edit') wireEditor(d, y);
    else if (vp) { $('tools').innerHTML = '<button class="red fill" id="cutOne">Remove this page</button><span class="soft">This book has a fixed layout, so each file is one page.</span>'; $('cutOne').onclick = () => removePages([path]); }
    else {
      const rtl = f.contentWindow.getComputedStyle(d.documentElement).direction === 'rtl' || /rtl/i.test(bodyOf(book.chapter(path).doc).getAttribute('dir') || '');
      if (rtl) for (const c of bodyOf(d).children) c.style.direction ||= 'rtl';
      await Promise.race([Promise.all([...d.images].map(i => i.decode?.().catch(() => 0)).concat(d.fonts?.ready)), new Promise(r => setTimeout(r, 2500))]);
      if (tick !== showing) return;
      drawStrip(d, f, strip, { w, h, pad, gap, P }); desk.scrollLeft = x;
    }
  } catch (e) { fail(e); }
}

/* ---------- pages inside a chapter ---------- */
/* Each piece of content with the first and last page it lands on. */
function layout(d, P) {
  const body = bodyOf(d), out = [], w = d.createTreeWalker(body, 5, n => n.nodeType === 1 && /^(img|svg|video|audio|hr|math|object|iframe|canvas)$/.test(n.localName) ? 1 : n.nodeType === 3 ? (n.data.trim() ? 1 : 3) : 3), r = d.createRange();
  for (let n = w.nextNode(); n; n = w.nextNode()) {
    if (n.nodeType === 1 && n.parentElement.closest('svg,math,object,video')) continue;
    if (n.nodeType === 3 && n.parentElement.closest('svg,math,style,script,object,video')) continue;
    let rects; if (n.nodeType === 3) { r.selectNodeContents(n); rects = [...r.getClientRects()]; } else rects = [...n.getClientRects()];
    rects = rects.filter(b => b.width || b.height); if (!rects.length) continue;
    const pg = rects.map(b => Math.floor((b.left + .5) / P));
    out.push({ n, a: Math.max(0, Math.min(...pg)), z: Math.max(0, ...pg) });
  }
  return out;
}
function startOf(k, leaves, d, P) {
  const r = d.createRange(), hit = leaves.find(l => l.z >= k);
  if (!hit) return null;
  if (hit.n.nodeType === 1 || hit.a >= k) return { node: hit.n, before: true };
  let lo = 0, hi = hit.n.data.length;
  while (lo < hi) { const mid = (lo + hi) >> 1; r.setStart(hit.n, mid); r.setEnd(hit.n, Math.min(hit.n.data.length, mid + 1)); const b = [...r.getClientRects()].at(-1); if (b && Math.floor((b.left + .5) / P) >= k) hi = mid; else lo = mid + 1; }
  return { node: hit.n, offset: lo };
}
function drawStrip(d, f, strip, g) {
  const leaves = layout(d, g.P), n = Math.max(1, ...leaves.map(l => l.z + 1)), chosen = new Set(); let last = -1;
  strip.style.cssText = `width:${n * g.P - g.gap}px;height:${g.h + g.pad * 2 + 44}px`; f.style.width = n * g.P + 'px';
  strip.insertAdjacentHTML('beforeend', Array.from({ length: n }, (_, i) => `<label style="left:${i * g.P}px;width:${g.w + g.pad * 2}px"><input type="checkbox" data-pg="${i}">Page ${i + 1} of ${n}<i style="height:${g.h + g.pad * 2}px"></i></label>`).join(''));
  const bar = $('tools');
  const draw = () => {
    bar.innerHTML = `<button id="cut" class="red fill"${chosen.size ? '' : ' disabled'}>${chosen.size ? 'Remove ' + plural(chosen.size, 'page') : 'Remove pages'}</button><select id="pgsize" aria-label="Page size">${Object.entries(SIZES).map(([k, v]) => `<option value="${k}"${k === size ? ' selected' : ''}>${v[2]}</option>`).join('')}</select><span class="soft">${chosen.size ? 'Only what you see on the ticked pages goes.' : 'Tick or tap a page to remove it. Page breaks change with the reader’s screen and text size.'}</span>`;
    $('pgsize').onchange = e => { size = e.target.value; show(cur); };
    $('cut').onclick = () => cutPages(d, [...chosen], n, g.P);
  };
  const set = (i, on) => { on ? chosen.add(i) : chosen.delete(i); strip.querySelector(`[data-pg="${i}"]`).checked = on; };
  strip.onclick = e => {
    const i = +e.target.dataset?.pg; if (!e.target.matches('input')) return;
    const on = e.target.checked; if (e.shiftKey && last >= 0) for (let k = Math.min(i, last); k <= Math.max(i, last); k++) set(k, on); else set(i, on);
    last = i; draw();
  };
  d.addEventListener('click', e => { const i = Math.floor(e.clientX / g.P); if (i >= 0 && i < n) { set(i, !chosen.has(i)); last = i; draw(); } });
  draw();
}
function cutPages(d, list, total, P) {
  const path = livePath;
  if (list.length === total) return removePages([path]);
  const body = bodyOf(d), idsOf = () => new Set([...body.querySelectorAll('[id]')].map(e => e.getAttribute('id'))), had = idsOf();
  list.sort((a, b) => a - b); const runs = [];
  for (const p of list) runs.at(-1)?.[1] === p - 1 ? runs.at(-1)[1] = p : runs.push([p, p]);
  /* Last run first, so earlier pages keep their places while we cut. */
  for (const [a, z] of runs.reverse()) {
    const leaves = layout(d, P), s = startOf(a, leaves, d, P), e = startOf(z + 1, leaves, d, P); if (!s) continue;
    const r = d.createRange();
    s.before ? r.setStartBefore(s.node) : r.setStart(s.node, s.offset);
    e ? e.before ? r.setEndBefore(e.node) : r.setEnd(e.node, e.offset) : r.setEnd(body, body.childNodes.length);
    const sc = r.startContainer, ec = r.endContainer;
    r.deleteContents(); sweepUp(ec, body); sweepUp(sc, body);
  }
  const copy = cleanCopy(d), now = idsOf(), gone = new Set([...had].filter(i => !now.has(i)));
  if (!hasContent(bodyOf(copy))) return removePages([path]);
  if (change(`Remove ${plural(list.length, 'page')}`, () => { book.putChapter(path, copy); book.dropIds(path, gone); })) toast(`${plural(list.length, 'page')} removed`, 'Undo', () => step(undo, redo));
}

/* ---------- editing text ---------- */
function wireEditor(d, y) {
  const body = bodyOf(d), win = frame.contentWindow, cmd = (c, v) => { body.focus(); d.execCommand(c, false, v); touch(); state(); };
  body.setAttribute('contenteditable', 'true'); body.setAttribute('spellcheck', 'true');
  try { d.execCommand('defaultParagraphSeparator', false, 'p'); } catch { /* older browsers */ }
  win.scrollTo(0, y);
  let range = null;
  const keepSel = () => { const s = win.getSelection(); if (s.rangeCount && body.contains(s.anchorNode)) range = s.getRangeAt(0).cloneRange(); };
  const backSel = () => { body.focus(); if (range) { const s = win.getSelection(); s.removeAllRanges(); s.addRange(range); } };
  const blockAt = () => { let e = win.getSelection().anchorNode; if (!e || !body.contains(e)) e = range?.startContainer; if (!e || !body.contains(e)) return null; e = e.nodeType === 1 ? e : e.parentElement; while (e !== body && !BLOCK.test(e.localName)) e = e.parentElement; return e === body ? null : e; };
  const pick = el => { picked?.removeAttribute('data-ed-pick'); picked = el; el?.setAttribute('data-ed-pick', '1'); bar(); };
  const T = [['bold', '<b>B</b>', 'Bold'], ['italic', '<i>I</i>', 'Italic'], ['underline', '<u>U</u>', 'Underline'], ['strikeThrough', '<s>S</s>', 'Strikethrough'], ['superscript', 'x²', 'Superscript'], ['subscript', 'x₂', 'Subscript']];
  const A = [['justifyLeft', 'Left'], ['justifyCenter', 'Centre'], ['justifyRight', 'Right'], ['justifyFull', 'Justify']];
  function bar() {
    const t = $('tools');
    if (picked) {
      t.innerHTML = '<b>Picture</b><button data-a="swap">Replace</button><button data-a="alt">Description</button><button data-a="width">Size</button><button data-a="del" class="red">Remove picture</button><button data-a="done">Done</button>';
    } else t.innerHTML = `<select id="blk" aria-label="Paragraph style"><option value="p">Text</option><option value="h1">Heading 1</option><option value="h2">Heading 2</option><option value="h3">Heading 3</option><option value="blockquote">Quote</option><option value="pre">Code</option></select>
      ${T.map(([c, l, n]) => `<button data-c="${c}" title="${n}" aria-label="${n}">${l}</button>`).join('')}<input type="color" id="ink" value="#cf3218" title="Text colour" aria-label="Text colour"><hr>
      <select id="aln" aria-label="Alignment"><option value="">Align</option>${A.map(([c, l]) => `<option value="${c}">${l}</option>`).join('')}</select>
      <button data-c="insertUnorderedList">Bullets</button><button data-c="insertOrderedList">Numbers</button><hr>
      <button data-a="link">Link</button><button data-a="img">Picture</button><button data-a="hr">Line</button><button data-a="clear">Clear style</button><hr>
      <button data-a="split" title="Start a new page file at the cursor">Split here</button><button data-a="block" class="red">Remove paragraph</button>`;
    t.onmousedown = e => { if (e.target.closest('button')) e.preventDefault(); };
    t.onclick = e => { const b = e.target.closest('button'); if (!b) return; if (b.dataset.c) { backSel(); cmd(b.dataset.c); } else act(b.dataset.a).catch(fail); };
    if (!picked) {
      $('blk').onchange = e => { backSel(); cmd('formatBlock', '<' + e.target.value + '>'); };
      $('aln').onchange = e => { const v = e.target.value; e.target.value = ''; if (v) { backSel(); cmd(v); } };
      $('ink').onchange = e => { backSel(); d.execCommand('styleWithCSS', false, true); cmd('foreColor', e.target.value); d.execCommand('styleWithCSS', false, false); };
      state();
    }
  }
  function state() {
    if (picked || !$('blk')) return;
    for (const b of $('tools').querySelectorAll('[data-c]')) { let on = false; try { on = d.queryCommandState(b.dataset.c); } catch { /* no selection */ } b.classList.toggle('on', on); }
    const n = blockAt()?.closest('h1,h2,h3,blockquote,pre')?.localName || 'p'; $('blk').value = n;
  }
  async function newImage(files) {
    const f = files || await pickFile('image/*'); if (!f) return null;
    const ext = await imageExt(f), data = await bytes(f); if (!ext) throw new Error('That picture type isn’t supported in books. Use JPEG, PNG, GIF, WebP or SVG.');
    return { ext, data, name: f.name || 'picture.' + ext };
  }
  async function act(a) {
    if (a === 'done') return pick(null);
    if (a === 'hr') { backSel(); return cmd('insertHorizontalRule'); }
    if (a === 'clear') { backSel(); d.execCommand('removeFormat'); const b = blockAt(); if (b) { b.removeAttribute('style'); b.removeAttribute('class'); } return cmd('unlink'); }
    if (a === 'block') { const b = blockAt(); if (!b) return toast('Tap in a paragraph first.'); b.remove(); range = null; return touch(); }
    if (a === 'del') { const p = picked, up = p.parentElement; pick(null); p.remove(); sweepUp(up, body); return touch(); }
    if (a === 'alt') { const v = await ask({ title: 'Describe the picture', text: 'Read aloud by screen readers.', fields: [{ id: 'v', label: 'Description', value: picked.getAttribute('alt') || '' }], ok: 'Set' }); if (v) { picked.setAttribute('alt', v.v); touch(); } return; }
    if (a === 'width') { const v = await ask({ title: 'Picture width', fields: [{ id: 'v', label: 'Width', value: picked.style.width || '', options: [['', 'Original'], ['25%', 'Quarter'], ['50%', 'Half'], ['75%', 'Three quarters'], ['100%', 'Full width']] }], ok: 'Set' }); if (v) { picked.style.width = v.v; picked.style.height = v.v ? 'auto' : ''; if (!picked.getAttribute('style')) picked.removeAttribute('style'); touch(); } return; }
    if (a === 'swap' || a === 'img') {
      const old = picked, i = await newImage(); if (!i) return;
      return place(i, old);
    }
    if (a === 'link') {
      keepSel(); const at = range?.startContainer, link = (at?.nodeType === 1 ? at : at?.parentElement)?.closest('a');
      const t = book.titles(), v = await ask({ title: link ? 'Change link' : 'Add link', fields: [{ id: 'u', label: 'Web address', value: link && /^[a-z]+:/i.test(link.getAttribute('href') || '') ? link.getAttribute('href') : '' }, { id: 'p', label: 'Or a page in this book', value: '', options: [['', 'None'], ...book.ix.spine.map(p => [p, book.title(p, t)])] }], ok: link ? 'Update (leave empty to remove)' : 'Add link' });
      if (!v) return; const u = v.p ? makeRef(livePath, v.p) : v.u.trim() && !/^([a-z]+:|#)/i.test(v.u.trim()) ? 'https://' + v.u.trim() : v.u.trim();
      if (/^(javascript|data):/i.test(u)) throw new Error('That kind of link isn’t allowed.');
      if (link) { u ? link.setAttribute('href', u) : link.replaceWith(...link.childNodes); return touch(); }
      if (!u) return; if (!range || range.collapsed) throw new Error('Select the words to link first.');
      backSel(); return cmd('createLink', u);
    }
    if (a === 'split') {
      keepSel(); if (!range) return toast('Put the cursor where the new page should start.');
      const m = d.createElementNS(NS.x, 'split-mark'), r = range.cloneRange(); r.collapse(true); r.insertNode(m);
      const copy = cleanCopy(d); m.remove(); body.normalize();
      const path = livePath, np = change('Split page', () => book.split(path, copy));
      if (np) { toast('Split into two pages', 'Undo', () => step(undo, redo)); show(np); }
    }
  }
  function place(i, old) {
    stay = true; /* the live page takes the picture itself, so don't redraw it */
    const path = change(old ? 'Replace picture' : 'Add picture', () => book.addFile(book.imageDir() + i.name.replace(/\.[^.]*$/, '').replace(/[^\w-]+/g, '-').slice(0, 40) + '.' + i.ext, i.data));
    stay = false;
    if (!path || !frame) return;
    const live = frame.contentDocument === d, el = old || d.createElementNS(NS.x, 'img');
    if (!live) return;
    const ref = makeRef(livePath, path), attr = el.localName === 'image' ? el.getAttributeNode('xlink:href') ? 'xlink:href' : 'href' : 'src';
    el.removeAttribute('data-ed-srcset'); el.removeAttribute('srcset');
    el.setAttribute(attr === 'src' ? HOLD.src : HOLD.href, attr + '|' + ref);
    attr === 'xlink:href' ? el.setAttributeNS(NS.xl, attr, blobUrl(path)) : el.setAttribute(attr, blobUrl(path));
    if (!old) { el.setAttribute('alt', ''); el.style.maxWidth = '100%'; const p = d.createElementNS(NS.x, 'p'), b = blockAt(); p.append(el); b ? b.after(p) : body.append(p); }
    touch();
  }
  d.addEventListener('selectionchange', () => { keepSel(); state(); });
  body.addEventListener('input', touch);
  body.addEventListener('beforeinput', e => { if (/^history/.test(e.inputType)) { e.preventDefault(); /Undo/.test(e.inputType) ? step(undo, redo) : step(redo, undo); } });
  body.addEventListener('click', e => { const i = e.target.closest?.('img,image'); if (i) pick(i); else if (picked) pick(null); });
  body.addEventListener('paste', e => {
    e.preventDefault(); const f = [...e.clipboardData.files].find(f => /^image/.test(f.type));
    if (f) { newImage(f).then(i => i && place(i)).catch(fail); return; }
    const ps = e.clipboardData.getData('text/plain').split(/\r?\n\s*\r?\n/).map(s => s.replace(/\s*\r?\n\s*/g, ' ')).filter(Boolean);
    ps.length > 1 ? d.execCommand('insertHTML', false, ps.map(p => `<p>${esc(p)}</p>`).join('')) : d.execCommand('insertText', false, ps[0] || '');
    touch();
  });
  body.addEventListener('drop', e => e.preventDefault());
  bar();
}
async function imageExt(f) {
  const b = new Uint8Array(await f.slice(0, 200).arrayBuffer()), s = new TextDecoder('latin1').decode(b);
  return b[0] === 0xFF && b[1] === 0xD8 ? 'jpg' : s.slice(1, 4) === 'PNG' ? 'png' : s.startsWith('GIF8') ? 'gif' : /^RIFF....WEBP/s.test(s) ? 'webp' : /<svg|<\?xml/.test(s) ? 'svg' : '';
}

/* ---------- side panels ---------- */
function drawHead() {
  const m = book.meta(); $('bookTitle').textContent = m.title || fileName;
  $('undo').disabled = !undo.length; $('redo').disabled = !redo.length;
  $('tabs').innerHTML = TABS.map(([k, l]) => `<button role="tab" data-tab="${k}" aria-selected="${k === tab}">${l}</button>`).join('');
}
function markCurrent() { for (const li of $('panel').querySelectorAll('li[data-p]')) li.classList.toggle('on', li.dataset.p === cur); }
function drawPanel() { const p = $('panel'), y = p.scrollTop, same = p.dataset.tab === tab; PANELS[tab](p); p.dataset.tab = tab; p.scrollTop = same ? y : 0; markCurrent(); drawSel(); }
function drawSel() {
  const b = $('selbar'); b.hidden = tab !== 'pages' || !sel.size; if (b.hidden) return;
  b.innerHTML = `<span>${plural(sel.size, 'page')} ticked</span><button data-a="rm" class="red fill">Remove</button><button class="b" data-a="up">Move up</button><button class="b" data-a="down">Move down</button>${sel.size > 1 ? '<button class="b" data-a="join">Join</button>' : ''}<button class="b" data-a="copy">Duplicate</button><button class="b" data-a="out">Save as new EPUB</button><button class="b" data-a="none">Clear</button>`;
}
function pickBlank() { tab = 'pages'; sel = new Set(book.ix.spine.filter(p => book.info(p).blank)); drawHead(); drawPanel(); if (!sel.size) toast('There are no blank pages.'); }
function removePages(paths) {
  const at = lastIndex;
  if (!change(`Remove ${plural(paths.length, 'page')}`, () => book.removeChapters(paths))) return;
  if (!book.ix.spine.includes(cur)) show(book.ix.spine[Math.min(at, book.ix.spine.length - 1)]);
  toast(`${plural(paths.length, 'page')} removed`, 'Undo', () => step(undo, redo));
}
const PANELS = {
  pages(p) {
    const t = book.titles(), s = book.ix.spine;
    p.innerHTML = `${isSample ? '<p class="soft">This is a sample book to try. Press Open to use your own.</p>' : ''}
      <div class="row"><button class="b" data-a="all">${sel.size === s.length ? 'Untick all' : 'Tick all'}</button><button class="b" data-a="blank">Tick blank</button><button class="b" data-a="add">Add page</button></div>
      <ul class="list">${s.map((x, i) => { const f = book.info(x); return `<li data-p="${esc(x)}" draggable="true" class="${sel.has(x) ? 'sel' : ''}"><input type="checkbox" aria-label="Tick page ${i + 1}"${sel.has(x) ? ' checked' : ''}><i class="n">${i + 1}</i><button class="t"><b>${esc(book.title(x, t))}</b><small>${f.blank ? 'Blank' : [f.words && plural(f.words, 'word'), f.images && plural(f.images, 'picture')].filter(Boolean).join(', ') || 'No text'}</small></button></li>`; }).join('')}</ul>`;
  },
  toc(p) {
    const rows = []; (function walk(l, d) { l.forEach((e, i) => { rows.push([e, d]); walk(e.children, d + 1); }); })(book.ix.toc, 0);
    tocRows = rows;
    p.innerHTML = `<p class="soft">This is the menu readers use to jump around the book.</p><div class="row"><button class="b" data-a="tocadd">Add entry</button><button class="b" data-a="tocgen">Build from headings</button></div>
      <ul class="list">${rows.map(([e, d], i) => `<li data-i="${i}" style="margin-inline-start:${Math.min(d, 5) * 16}px"><button class="t"><b>${esc(e.label || 'Untitled')}</b></button><button class="m" data-a="tocedit" aria-label="Edit entry">Edit</button></li>`).join('') || '<li>No entries yet.</li>'}</ul>`;
  },
  find(p) {
    const s = findState, t = book.titles();
    p.innerHTML = `<label>Find<input type="text" id="q" value="${esc(s.q)}" autocomplete="off"></label><label>Replace with<input type="text" id="rep" value="${esc(s.r)}" autocomplete="off"></label>
      <div class="row"><label class="tick"><input type="checkbox" id="fc"${s.c ? ' checked' : ''}>Match case</label><label class="tick"><input type="checkbox" id="fw"${s.w ? ' checked' : ''}>Whole words</label><label class="tick"><input type="checkbox" id="fx"${s.x ? ' checked' : ''}>Regex</label><label class="tick"><input type="checkbox" id="fo"${s.o ? ' checked' : ''}>This page only</label></div>
      <div class="row"><button class="go" data-a="find">Find</button><button class="b" data-a="repall">Replace all</button></div>
      ${s.done ? `<p class="soft">${hits.length ? plural(hits.length, 'match').replace(/matchs$/, 'matches') + (hits.length > 300 ? ', first 300 shown' : '') : 'No matches.'}</p>` : ''}
      <ul class="list">${hits.slice(0, 300).map((h, i) => `<li data-h="${i}"><button class="t">${esc(h.before)}<mark>${esc(h.hit)}</mark>${esc(h.after)}<br><small>${esc(book.files.has(h.path) ? book.title(h.path, t) : '')}</small></button><button class="m" data-a="rep1">Replace</button></li>`).join('')}</ul>`;
  },
  details(p) {
    const m = book.meta(), c = book.ix.cover, F = [['title', 'Title'], ['creator', 'Authors, separated by ;'], ['series', 'Series'], ['seriesNo', 'Number in series'], ['language', 'Language code, such as en or hi'], ['publisher', 'Publisher'], ['date', 'Date'], ['subject', 'Subjects, separated by ;'], ['rights', 'Copyright']];
    p.innerHTML = `<h2>Cover</h2><div class="row">${c ? `<img class="cover" alt="Current cover" src="${blobUrl(c)}">` : ''}<button class="b" data-a="cover">${c ? 'Replace cover' : 'Add cover'}</button></div><h2>Book details</h2>
      ${F.map(([k, l]) => `<label>${l}<input type="text" id="m-${k}" value="${esc(m[k])}" autocomplete="off"></label>`).join('')}<label>Description<textarea id="m-description">${esc(m.description)}</textarea></label>
      <button class="go" data-a="meta">Update details</button><p class="soft" style="margin-top:14px">EPUB ${esc(book.ix.version)}<br>Identifier: ${esc(m.identifier)}</p>`;
  },
  files(p) {
    const un = new Set(book.unused()), l = [...book.files.keys()].sort((a, b) => a.localeCompare(b));
    p.innerHTML = `<p class="soft">${plural(l.length, 'file')}, ${kb(l.reduce((n, x) => n + book.size(x), 0))} before packing. Open a stylesheet or package file to edit its code.</p><div class="row"><button class="b" data-a="addfile">Add files</button></div>
      <ul class="list">${l.map(x => `<li data-p="${esc(x)}"><button class="t"><b>${esc(nameOf(x))}</b><small>${kb(book.size(x))}${un.has(x) ? ', not used' : ''}</small></button>${/^META-INF/.test(x) || x === book.opf ? '' : '<button class="m" data-a="fmenu" aria-label="Replace, save or remove">More</button>'}</li>`).join('')}</ul>`;
  },
  tools(p) {
    const B = (a, l) => `<button class="b" data-a="${a}">${l}</button>`, s = book.readStyle(), opt = (id, l, v, o) => `<label>${l}<select id="s-${id}">${o.map(([a, b]) => `<option value="${esc(a)}"${a === (v || '') ? ' selected' : ''}>${b}</option>`).join('')}</select></label>`;
    p.innerHTML = `<h2>Clean up</h2><div class="row">${B('c-blank', 'Remove blank pages')}${B('c-empty', 'Remove empty paragraphs')}${B('c-links', 'Remove web links')}${B('c-inline', 'Remove inline styles')}${B('c-pics', 'Remove all pictures')}${B('c-fonts', 'Remove embedded fonts')}${B('c-unused', 'Remove unused files')}${B('c-shrink', 'Shrink pictures')}</div>
      <h2>Book text style</h2><p class="soft">Applies to every page, over the book’s own style.</p>
      ${opt('font', 'Font', s.fontFile ? '*' : s.font, [['', 'Book’s own'], ...(s.fontFile ? [['*', esc(s.fontName) + ' (embedded)']] : []), ['Georgia, serif', 'Serif'], ['Arial, Helvetica, sans-serif', 'Sans serif'], ['Courier, monospace', 'Typewriter']])}
      ${opt('size', 'Text size', s.size, [['', 'Book’s own'], ['85%', 'Smaller'], ['115%', 'Larger'], ['135%', 'Largest']])}${opt('line', 'Line spacing', s.line, [['', 'Book’s own'], ['1.3', 'Tight'], ['1.5', 'Normal'], ['1.8', 'Loose']])}
      ${opt('align', 'Alignment', s.align, [['', 'Book’s own'], ['left', 'Left'], ['justify', 'Justified']])}${opt('para', 'Paragraphs', s.para, [['', 'Book’s own'], ['indent', 'Indented, no gap'], ['space', 'Gap between, no indent']])}${opt('margin', 'Side margins', s.margin, [['', 'Book’s own'], ['0', 'None'], ['5%', 'Narrow'], ['10%', 'Wide']])}
      <div class="row"><button class="go" data-a="style">Apply style</button>${B('font', 'Embed a font file')}</div>
      <h2>Split and combine</h2><div class="row">${B('splith', 'Split this page at headings')}${B('append', 'Add another EPUB to the end')}${B('text', 'Save as plain text')}</div>
      <h2>Check the book</h2><div class="row"><button class="go" data-a="check">Check for problems</button>${B('repair', 'Repair page code')}</div>
      ${report ? report.length ? `<ul class="list">${report.map((r, i) => `<li data-r="${i}"><button class="t"><b class="${r.level === 'error' ? 'red' : ''}">${{ error: 'Error', warning: 'Warning', note: 'Note' }[r.level]}</b>${esc(r.text)}${r.path ? `<br><small>${esc(nameOf(r.path))}</small>` : ''}</button></li>`).join('')}</ul>` : '<p>No problems found.</p>' : ''}`;
  }
};
let tocRows = [];
const rx = () => { const s = findState; if (!s.q) throw new Error('Type something to find.'); let src = s.x ? s.q : reEsc(s.q); if (s.w) src = `(?<![\\p{L}\\p{N}_])(?:${src})(?![\\p{L}\\p{N}_])`; try { return new RegExp(src, 'gu' + (s.c ? '' : 'i')); } catch { throw new Error('That regex isn’t valid.'); } };
const readFind = () => findState = { q: $('q').value, r: $('rep').value, c: $('fc').checked, w: $('fw').checked, x: $('fx').checked, o: $('fo').checked, done: findState.done };
const scope = () => findState.o && book.isChapter(cur) ? [cur] : book.ix.spine;
function runFind() { flush(); readFind(); hits = book.find(rx(), scope()); findState.done = true; drawPanel(); }
function openDoc(path) { document.body.dataset.view = 'doc'; return show(path); }
async function gotoHit(h) {
  const re = rx(); if (mode !== 'edit') mode = 'edit';
  document.body.dataset.view = 'doc'; if (livePath !== h.path || !frame) await show(h.path);
  const f = findIn(bodyOf(frame.contentDocument), re)[h.n]; if (!f) return;
  const r = frame.contentDocument.createRange(); r.setStart(f.start.node, f.start.offset); r.setEnd(f.end.node, f.end.offset);
  const s = frame.contentWindow.getSelection(); bodyOf(frame.contentDocument).focus(); s.removeAllRanges(); s.addRange(r);
  frame.contentWindow.scrollBy(0, r.getBoundingClientRect().top - frame.clientHeight / 3);
}
const counted = (label, fn, none, done) => { let n = 0; const before = undo.length; if (change(label, () => { n = fn(); }) === false) return; if (!n) { if (undo.length > before) undo.pop(); drawHead(); toast(none); } else toast(done(n), 'Undo', () => step(undo, redo)); };
async function shrink() {
  const v = await ask({ title: 'Shrink pictures', text: 'Makes large pictures smaller so the book takes less space. The quality loss can’t be reversed after you save.', ok: 'Shrink', fields: [{ id: 'm', label: 'Longest side', value: '1400', options: [['800', '800 pixels'], ['1400', '1400 pixels'], ['2000', '2000 pixels']] }, { id: 'q', label: 'Quality', value: '.75', options: [['.6', 'Lower'], ['.75', 'Good'], ['.88', 'High']] }] });
  if (!v) return; flush();
  const out = new Map(), src = book; let saved = 0, n = 0; const list = book.ix.items.filter(i => /jpeg|png|webp/.test(i.type) && book.files.has(i.path));
  for (const i of list) {
    $('status').textContent = `Shrinking ${++n} of ${list.length}`;
    try {
      const d = book.files.get(i.path), im = await createImageBitmap(new Blob([d], { type: i.type })), k = Math.min(1, v.m / Math.max(im.width, im.height)), c = document.createElement('canvas');
      c.width = Math.max(1, Math.round(im.width * k)); c.height = Math.max(1, Math.round(im.height * k)); const x = c.getContext('2d'); x.imageSmoothingQuality = 'high'; x.drawImage(im, 0, 0, c.width, c.height); im.close();
      const b = await new Promise(r => c.toBlob(r, i.type, +v.q)); if (b && b.type === i.type && b.size < d.length * .95) { out.set(i.path, [d, await bytes(b)]); }
    } catch { /* unreadable picture: leave it */ }
  }
  $('status').textContent = ''; if (book !== src) return;
  counted('Shrink pictures', () => { for (const [p, [old, d]] of out) if (book.files.get(p) === old) { saved += old.length - d.length; book.put(p, d); } return saved; }, 'The pictures are already small.', s => `${kb(s)} saved on ${plural(out.size, 'picture')}`);
}
const ACT = {
  all() { sel = sel.size === book.ix.spine.length ? new Set() : new Set(book.ix.spine); drawPanel(); },
  none() { sel.clear(); drawPanel(); }, blank: pickBlank,
  rm() { removePages([...sel]); },
  up() { change('Move pages', () => book.move([...sel], -1)); }, down() { change('Move pages', () => book.move([...sel], 1)); },
  join() { const p = change('Join pages', () => book.merge([...sel])); if (p) { sel.clear(); drawPanel(); show(p); toast('Pages joined', 'Undo', () => step(undo, redo)); } },
  copy() { change('Duplicate', () => { [...sel].forEach(p => book.duplicate(p)); }); },
  out() { flush(); saveBook(book.only([...sel]), safeName(book.meta().title) + '-pages.epub'); },
  async add() { const v = await ask({ title: 'Add a page', text: 'It goes after the page that is open now.', fields: [{ id: 't', label: 'Heading', value: 'New chapter' }], ok: 'Add' }); if (!v) return; const p = change('Add page', () => book.newChapter(v.t || 'New page', book.ix.spine.includes(cur) ? cur : book.ix.spine.at(-1))); if (p) { mode = 'edit'; openDoc(p); } },
  async tocadd() { const e = await tocForm('Add entry', { label: '', path: cur, frag: '' }); if (e) change('Add contents entry', () => book.writeToc([...book.ix.toc, { ...e, children: [] }])); },
  async tocgen() { const v = await ask({ title: 'Build contents from headings', text: 'This replaces the list you have now.', fields: [{ id: 'n', label: 'Use headings', value: '2', options: [['1', 'Level 1 only'], ['2', 'Levels 1 and 2'], ['3', 'Levels 1 to 3'], ['4', 'Levels 1 to 4']] }], ok: 'Build' }); if (v) change('Build contents', () => { book.tocFromHeadings(+v.n); }); },
  find: runFind,
  repall() { runFind(); if (!hits.length) return; const n = change('Replace all', () => book.replace(rx(), findState.r, { paths: scope(), literal: !findState.x })); if (n) { hits = book.find(rx(), scope()); drawPanel(); toast(`${n} replaced`, 'Undo', () => step(undo, redo)); } },
  async cover() { const f = await pickFile('image/*'); if (!f) return; const e = await imageExt(f), b = await bytes(f); if (!e) throw new Error('Use a JPEG, PNG, GIF, WebP or SVG picture.'); if (change('Change cover', () => { book.setCover(b, e); })) toast('Cover changed', 'Undo', () => step(undo, redo)); },
  meta() { const v = {}; for (const i of $('panel').querySelectorAll('[id^=m-]')) v[i.id.slice(2)] = i.value.trim(); if (change('Change details', () => { book.setMeta(v); })) toast('Details updated'); },
  async addfile() { const l = await pickFile('', true), d = await Promise.all(l.map(bytes)); if (l.length) change('Add files', () => { l.forEach((f, i) => { const page = /\.x?html?$/i.test(f.name), dir = page ? dirOf(book.ix.spine[0]) : /^image/.test(typeOf(f.name)) ? book.imageDir() : dirOf(book.opf); const p = book.addFile(dir + f.name.replace(/[^\w.-]+/g, '-'), d[i], { end: page }); if (page) book.putChapter(p, book.chapter(p).doc); }); }); },
  'c-blank'() { counted('Remove blank pages', () => { const b = book.ix.spine.filter(p => book.info(p).blank); if (b.length) book.removeChapters(b); return b.length; }, 'There are no blank pages.', n => `${plural(n, 'blank page')} removed`); },
  'c-empty'() { counted('Remove empty paragraphs', () => book.eachChapter(b => { let n = 0; if (!hasContent(b)) return 0; for (const e of [...b.querySelectorAll('p,div,h1,h2,h3,h4,h5,h6,li')].reverse()) if (!hasContent(e) && !e.querySelector('[id]') && !e.hasAttribute('id')) { e.remove(); n++; } return n; }), 'There are no empty paragraphs.', n => `${plural(n, 'empty paragraph')} removed`); },
  'c-links'() { counted('Remove web links', () => book.eachChapter(b => { const l = [...b.querySelectorAll('a[href]')].filter(a => /^(https?|mailto):/i.test(a.getAttribute('href'))); l.forEach(a => a.replaceWith(...a.childNodes)); return l.length; }), 'There are no web links.', n => `${plural(n, 'link')} removed, words kept`); },
  'c-inline'() { counted('Remove inline styles', () => book.eachChapter(b => { const l = [...b.querySelectorAll('[style]')].filter(e => !e.closest('svg')); l.forEach(e => e.removeAttribute('style')); return l.length; }), 'There are no inline styles.', n => `${plural(n, 'inline style')} removed`); },
  async 'c-pics'() { if (!await ask({ title: 'Remove all pictures?', text: 'Every picture except the cover goes, and the pages keep their text. You can undo this.', ok: 'Remove pictures', danger: true })) return;
    counted('Remove all pictures', () => { const c = book.ix.cover, n = book.eachChapter((b, d, p) => { let k = 0; for (const e of [...b.querySelectorAll('img,svg')]) { if (!b.contains(e) || [e, ...e.querySelectorAll('image')].some(x => resolveRef(p, x.getAttribute('src') || x.getAttribute('xlink:href') || x.getAttribute('href'))?.path === c && c)) continue; const up = e.parentElement; e.remove(); sweepUp(up, b); k++; } return k; }); if (n) book.unused().filter(p => /^image/.test(typeOf(p)) && book.ix.byPath.has(p)).forEach(p => book.dropFile(p)); return n; }, 'There are no pictures besides the cover.', n => `${plural(n, 'picture')} removed`); },
  'c-fonts'() { counted('Remove embedded fonts', () => { const l = [...book.files.keys()].filter(p => /^font/.test(typeOf(p))); for (const i of book.ix.items) if (/css/.test(i.type) && book.files.has(i.path)) { const t = book.text(i.path), n = t.replace(/@font-face\s*\{[^}]*\}/gi, ''); if (n !== t) book.put(i.path, n); } l.forEach(p => book.ix.byPath.has(p) ? book.dropFile(p) : book.files.delete(p)); const s = book.readStyle(); if (s.fontFile) { delete s.fontFile; delete s.fontName; delete s.font; book.setStyle(s); } return l.length; }, 'There are no embedded fonts.', n => `${plural(n, 'font')} removed`); },
  'c-unused'() { counted('Remove unused files', () => { const l = book.unused(); l.forEach(p => book.ix.byPath.has(p) ? book.dropFile(p) : book.files.delete(p)); return l.length; }, 'Every file is in use.', n => `${plural(n, 'file')} removed`); },
  'c-shrink': shrink,
  style() { const o = book.readStyle(), s = {}; for (const e of $('panel').querySelectorAll('[id^=s-]')) if (e.value) s[e.id.slice(2)] = e.value; if (s.font === '*') { s.font = o.font; s.fontFile = o.fontFile; s.fontName = o.fontName; } if (change('Change book style', () => { book.setStyle(s); })) { show(cur, true); toast('Style applied', 'Undo', () => step(undo, redo)); } },
  async font() { const f = await pickFile('.ttf,.otf,.woff,.woff2'); if (!f) return; if (!/^font/.test(typeOf(f.name))) throw new Error('Use a TTF, OTF, WOFF or WOFF2 font.'); const d = await bytes(f), name = f.name.replace(/\.[^.]*$/, '').replace(/[^\w -]/g, ' ').trim() || 'Book font'; if (change('Embed font', () => { const p = book.addFile(dirOf(book.opf) + 'fonts/' + f.name.replace(/[^\w.-]+/g, '-'), d); book.setStyle({ ...book.readStyle(), fontFile: p, fontName: name }); })) { show(cur, true); toast('Font embedded and applied'); } },
  splith() { if (!book.ix.spine.includes(cur)) return toast('Open a page first.'); counted('Split at headings', () => book.splitAtHeadings(cur, 'h1,h2'), 'There’s no level 1 or 2 heading to split at on this page.', n => `Split into ${n + 1} pages`); },
  async append() { const f = await pickFile('.epub,application/epub+zip'); if (!f) return; const b = await Book.open(await f.arrayBuffer()); const n = change('Add another EPUB', () => book.append(b)); if (n) toast(`${plural(n, 'page')} added at the end`, 'Undo', () => step(undo, redo)); },
  async text() { flush(); if (await deliver(safeName(book.meta().title) + '.txt', new Blob([book.plainText()], { type: 'text/plain' }))) toast('Text saved'); },
  check() { flush(); report = book.check(); drawPanel(); $('panel').scrollTop = 1e6; },
  repair() { counted('Repair page code', () => book.repair(), 'Nothing needed repair.', n => `${plural(n, 'item')} repaired`); }
};
const tocForm = (title, e) => { const t = book.titles(); return ask({ title, fields: [{ id: 'label', label: 'Name', value: e.label }, { id: 'path', label: 'Goes to', value: e.path, options: [...(e.path && !book.ix.spine.includes(e.path) ? [[e.path, nameOf(e.path)]] : []), ...book.ix.spine.map((p, i) => [p, `${i + 1}. ${book.title(p, t)}`])] }], ok: 'Save' }); };
async function tocEdit(i) {
  const [e] = tocRows[i], v = await ask({ title: 'Edit entry', fields: [{ id: 'do', label: 'Action', value: 'set', options: [['set', 'Rename or change where it goes'], ['up', 'Move up'], ['down', 'Move down'], ['in', 'Make it a sub-entry of the one above'], ['out', 'Move out one level'], ['del', 'Remove from contents (page stays)']] }, { id: 'label', label: 'Name', value: e.label }, { id: 'path', label: 'Goes to', value: e.path, options: [...(book.ix.spine.includes(e.path) ? [] : [[e.path, nameOf(e.path) || 'Nothing (group heading)']]), ...book.ix.spine.map((p, i) => [p, `${i + 1}. ${book.title(p)}`])] }], ok: 'Apply' });
  if (!v) return;
  change('Edit contents', () => {
    const toc = structuredClone(book.ix.toc); let k = -1, at = null;
    (function walk(l, up, ul) { l.forEach((x, j) => { if (++k === i) at = { l, j, x, up, ul }; walk(x.children, x, l); }); })(toc, null, null);
    const { l, j, x, up, ul } = at;
    if (v.do === 'set') { x.label = v.label.trim() || 'Untitled'; if (v.path !== x.path) { x.path = v.path; x.frag = ''; } }
    if (v.do === 'up' && j) [l[j], l[j - 1]] = [l[j - 1], l[j]];
    if (v.do === 'down' && j < l.length - 1) [l[j], l[j + 1]] = [l[j + 1], l[j]];
    if (v.do === 'in' && j) { l.splice(j, 1); l[j - 1].children.push(x); }
    if (v.do === 'out' && up) { l.splice(j, 1); ul.splice(ul.indexOf(up) + 1, 0, x); }
    if (v.do === 'del') l.splice(j, 1, ...x.children);
    book.writeToc(toc);
  });
}
async function fileMenu(p) {
  const v = await ask({ title: nameOf(p), text: p, fields: [{ id: 'do', label: 'Action', value: 'save', options: [['save', 'Save a copy to this device'], ['swap', 'Replace with another file'], ['del', 'Remove from the book']] }], ok: 'Continue' });
  if (!v) return;
  if (v.do === 'save') return void await deliver(nameOf(p), new Blob([book.files.get(p)]));
  if (v.do === 'del') { if (p === book.ix.nav || p === book.ix.ncx) throw new Error('The book needs its contents file, so it can’t be removed.'); if (change('Remove file', () => book.ix.byPath.has(p) ? book.removeResource(p) : void book.files.delete(p))) toast(`${nameOf(p)} removed`, 'Undo', () => step(undo, redo)); return; }
  const f = await pickFile(''); if (!f) return; const b = await bytes(f), e = await imageExt(f);
  if (/^image/.test(typeOf(p))) { if (!e) throw new Error('Choose a picture to replace this picture.'); change('Replace file', () => { book.replaceImage(p, b, e); }); }
  else { if (extOf(f.name) !== extOf(p)) throw new Error(`Choose a .${extOf(p)} file.`); change('Replace file', () => { book.put(p, b); if (book.isChapter(p)) book.chapter(p); book.ix; }); }
}

/* ---------- wiring ---------- */
$('tabs').onclick = e => { const b = e.target.closest('button'); if (b) { try { flush(); } catch (x) { return fail(x); } tab = b.dataset.tab; drawHead(); drawPanel(); } };
const run = a => { try { Promise.resolve(ACT[a]?.()).catch(fail); } catch (e) { fail(e); } };
$('selbar').onclick = e => { const b = e.target.closest('button'); if (b) run(b.dataset.a); };
$('panel').onclick = e => {
  const li = e.target.closest('li'), b = e.target.closest('button');
  if (li && e.target.matches('input')) {
    const p = li.dataset.p, on = e.target.checked, s = book.ix.spine, set = x => on ? sel.add(x) : sel.delete(x);
    if (e.shiftKey && lastPick) { const [a, z] = [s.indexOf(lastPick), s.indexOf(p)].sort((a, b) => a - b); s.slice(Math.max(0, a), z + 1).forEach(set); drawPanel(); } else { set(p); li.classList.toggle('sel', on); drawSel(); }
    lastPick = p; return;
  }
  if (!b) return;
  const a = b.dataset.a;
  if (!li || !li.dataset || a && ACT[a]) return run(a);
  if (a === 'tocedit') return void tocEdit(+li.dataset.i).catch(fail);
  if (a === 'fmenu') return void fileMenu(li.dataset.p).catch(fail);
  if (a === 'rep1') { const h = hits[+li.dataset.h]; try { if (change('Replace', () => book.replace(rx(), findState.r = $('rep').value, { paths: [h.path], only: h.n, literal: !findState.x }))) { hits = book.find(rx(), scope()); drawPanel(); } } catch (x) { fail(x); } return; }
  if (li.dataset.p) return void openDoc(li.dataset.p);
  if (li.dataset.i) { const [t] = tocRows[+li.dataset.i]; if (t.path && book.files.has(t.path)) openDoc(t.path).then(() => t.frag && frame?.contentDocument.getElementById(t.frag)?.scrollIntoView()); return; }
  if (li.dataset.h) return void gotoHit(hits[+li.dataset.h]).catch(fail);
  if (li.dataset.r) { const r = report[+li.dataset.r]; if (r.path) openDoc(r.path); }
};
$('panel').onkeydown = e => { if (e.key === 'Enter' && /^(q|rep)$/.test(e.target.id)) { e.preventDefault(); run('find'); } };
let drag = '';
$('panel').ondragstart = e => { const li = e.target.closest?.('li[draggable]'); if (li) { drag = li.dataset.p; e.dataTransfer.effectAllowed = 'move'; e.dataTransfer.setData('text/plain', ''); } };
$('panel').ondragover = e => { if (!drag) return; e.preventDefault(); const li = e.target.closest('li'); $('panel').querySelectorAll('.over').forEach(x => x.classList.remove('over')); li?.classList.add('over'); };
$('panel').ondrop = e => { if (!drag) return; e.preventDefault(); const li = e.target.closest('li'), l = sel.has(drag) ? [...sel] : [drag], to = li?.dataset.p; drag = ''; if (l.includes(to)) return drawPanel(); change('Move pages', () => { book.moveTo(l, to); }); };
$('panel').ondragend = () => { drag = ''; $('panel').querySelectorAll('.over').forEach(x => x.classList.remove('over')); };
document.querySelector('.seg').onclick = e => { const b = e.target.closest('button'); if (!b) return; try { flush(); } catch (x) { return fail(x); } mode = b.dataset.mode; show(cur); };
$('back').onclick = () => { try { flush(); } catch (x) { return fail(x); } document.body.dataset.view = 'list'; drawPanel(); };
$('undo').onclick = () => step(undo, redo); $('redo').onclick = () => step(redo, undo);
$('open').onclick = async () => openFile(await pickFile('.epub,application/epub+zip'));
$('save').onclick = () => saveBook();
function keys(e) {
  if (!(e.ctrlKey || e.metaKey) || e.altKey) return; const k = e.key.toLowerCase();
  if (k === 's') { e.preventDefault(); saveBook(); }
  else if (/^(input|textarea)$/i.test(e.target.localName)) return;
  else if (k === 'z') { e.preventDefault(); e.shiftKey ? step(redo, undo) : step(undo, redo); }
  else if (k === 'y') { e.preventDefault(); step(redo, undo); }
  else if (k === 'f') { e.preventDefault(); tab = 'find'; document.body.dataset.view = 'list'; drawHead(); drawPanel(); $('q').focus(); }
}
addEventListener('keydown', keys);
addEventListener('dragover', e => { if (e.dataTransfer?.types.includes('Files')) { e.preventDefault(); $('drop').hidden = false; } });
addEventListener('dragleave', e => { if (!e.relatedTarget) $('drop').hidden = true; });
addEventListener('drop', e => { $('drop').hidden = true; const f = e.dataTransfer?.files[0]; if (f) { e.preventDefault(); openFile(f); } });
addEventListener('visibilitychange', () => { if (document.hidden) try { flush(); } catch { /* unfinished code stays in the box */ } });

(async () => {
  let b = null; try { b = await recall(); } catch { /* no draft */ }
  if (b) { useBook(b, fileName); toast('Your last draft is back.', 'Start with the sample', async () => { isSample = true; useBook(await makeSample(), 'sample.epub'); }); }
  else { isSample = true; useBook(await makeSample(), 'the-tide-keeper.epub'); }
})().catch(fail);
}
