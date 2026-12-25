/* EPUB engine: opens, changes and writes books. No UI in here.
   The whole book is one Map of path -> Uint8Array | string, so undo is a copy of the Map.
   Files nobody touched are written back byte for byte. */
const NS = {
  x: 'http://www.w3.org/1999/xhtml', opf: 'http://www.idpf.org/2007/opf', dc: 'http://purl.org/dc/elements/1.1/',
  ops: 'http://www.idpf.org/2007/ops', ncx: 'http://www.daisy.org/z3986/2005/ncx/', xl: 'http://www.w3.org/1999/xlink'
};
const XHTML = 'application/xhtml+xml';
const TYPES = {
  xhtml: XHTML, html: XHTML, htm: XHTML, css: 'text/css', jpg: 'image/jpeg', jpeg: 'image/jpeg', png: 'image/png',
  gif: 'image/gif', webp: 'image/webp', svg: 'image/svg+xml', ttf: 'font/ttf', otf: 'font/otf', woff: 'font/woff',
  woff2: 'font/woff2', mp3: 'audio/mpeg', m4a: 'audio/mp4', mp4: 'video/mp4', js: 'text/javascript',
  ncx: 'application/x-dtbncx+xml', opf: 'application/oebps-package+xml', xml: 'application/xml', smil: 'application/smil+xml'
};
const BLOCK = /^(address|article|aside|blockquote|body|dd|div|dl|dt|figcaption|figure|footer|h[1-6]|header|hr|li|main|nav|ol|p|pre|section|table|tbody|td|tfoot|th|thead|tr|ul)$/;
const MEDIA = 'img,svg,image,video,audio,object,hr,table,math,iframe,canvas';

const dirOf = p => p.slice(0, p.lastIndexOf('/') + 1);
const nameOf = p => p.slice(p.lastIndexOf('/') + 1);
const extOf = p => (/\.([^./]+)$/.exec(p)?.[1] || '').toLowerCase();
const typeOf = p => TYPES[extOf(p)] || 'application/octet-stream';
const kids = (el, name) => [...el.children].filter(c => c.localName === name);
const all = (doc, name) => [...doc.getElementsByTagNameNS('*', name)];
const epubType = el => el.getAttributeNS(NS.ops, 'type') || el.getAttribute('epub:type') || '';
const reEsc = s => s.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
const decodeUri = s => { try { return decodeURIComponent(s); } catch { return s; } };

function resolveRef(base, ref) {
  ref = (ref || '').trim();
  if (!ref || /^([a-z][a-z0-9+.-]*:|\/\/)/i.test(ref)) return null;
  const h = ref.indexOf('#');
  const frag = h < 0 ? '' : decodeUri(ref.slice(h + 1));
  const file = decodeUri((h < 0 ? ref : ref.slice(0, h)).split('?')[0]);
  if (!file) return { path: base, frag };
  const out = [];
  for (const s of (file[0] === '/' ? file : dirOf(base) + file).split('/')) {
    if (s === '..') out.pop(); else if (s && s !== '.') out.push(s);
  }
  return { path: out.join('/'), frag };
}
function makeRef(from, to, frag) {
  const hash = frag ? '#' + encodeURI(frag) : '';
  if (from === to && frag) return hash;
  const a = dirOf(from).split('/').slice(0, -1), b = to.split('/');
  while (a.length && b.length > 1 && a[0] === b[0]) { a.shift(); b.shift(); }
  return '../'.repeat(a.length) + b.map(encodeURIComponent).join('/') + hash;
}

const entityBox = document.createElement('textarea');
const plainEntities = t => t.replace(/&([a-z][a-z0-9]*);/gi, (m, n) => {
  if (/^(amp|lt|gt|quot|apos)$/.test(n)) return m;
  entityBox.innerHTML = m;
  return entityBox.value === m ? '&amp;' + n + ';' : entityBox.value;
});
function parseXml(text, what = 'file') {
  const doc = new DOMParser().parseFromString(plainEntities(text).replace(/^\s+(?=<)/, ''), 'application/xml');
  const err = doc.getElementsByTagName('parsererror')[0];
  if (err) throw new Error(`The ${what} is damaged: ${err.textContent.trim().split('\n').slice(0, 2).join(' ').slice(0, 200)}`);
  return doc;
}
/* Chapters should be XHTML. When one isn't well formed, read it the way a browser would. */
function parseChapter(text) {
  let doc = null;
  try { doc = parseXml(text, 'chapter'); } catch { /* repaired below */ }
  if (doc && doc.documentElement.namespaceURI === NS.x && all(doc, 'body')[0]) return { doc, repaired: false };
  const html = new DOMParser().parseFromString(text.replace(/^\s*<\?xml[^>]*\?>/, ''), 'text/html');
  html.documentElement.removeAttribute('xmlns');
  for (const el of html.querySelectorAll('*')) for (const a of [...el.attributes]) {
    if (!/^[A-Za-z_][\w.:-]*$/.test(a.name) || (a.name.includes(':') && !/^(xml|xlink|epub|xmlns):/.test(a.name))) el.removeAttribute(a.name);
  }
  html.documentElement.setAttributeNS('http://www.w3.org/2000/xmlns/', 'xmlns:epub', NS.ops);
  return { doc: parseXml(new XMLSerializer().serializeToString(html.documentElement), 'chapter'), repaired: true };
}
const bodyOf = doc => all(doc, 'body')[0];
const hasContent = el => !!el.textContent.trim() || !!el.querySelector(MEDIA) || /^(img|svg|image|hr|video|audio|br)$/.test(el.localName);
/* Remove an element that a deletion left empty, and any parent that empties with it. */
function sweepUp(node, body) {
  let el = node?.nodeType === 1 ? node : node?.parentElement;
  while (el && el !== body && body.contains(el) && !hasContent(el)) { const up = el.parentElement; el.remove(); el = up; }
}
function mapCss(css, fn) {
  return css.replace(/url\(\s*(?:"([^"]*)"|'([^']*)'|([^)"']*))\s*\)|(@import\s+)(?:"([^"]*)"|'([^']*)')/gi, (m, a, b, c, imp, d, e) => {
    const r = fn((a ?? b ?? c ?? d ?? e).trim());
    return r === undefined ? m : imp ? `${imp}"${r}"` : `url("${r}")`;
  });
}

/* Text matches inside one chapter. Words split over bold or italic tags still match. */
function findIn(root, re) {
  const doc = root.ownerDocument, runs = [], w = doc.createTreeWalker(root, 5);
  let run = null, lastBlock = null;
  for (let n = w.nextNode(); n; n = w.nextNode()) {
    if (n.nodeType === 1) { if (BLOCK.test(n.localName) || n.localName === 'br' || n.localName === 'img') run = null; continue; }
    let b = n.parentElement;
    if (/^(style|script|title)$/.test(b.localName)) continue;
    while (b !== root && !BLOCK.test(b.localName)) b = b.parentElement;
    if (!run || b !== lastBlock) runs.push(run = { text: '', nodes: [] });
    lastBlock = b;
    run.nodes.push({ n, at: run.text.length });
    run.text += n.data;
  }
  const hits = [];
  for (const r of runs) for (const m of r.text.matchAll(re)) {
    if (!m[0]) continue;
    const spot = (pos, end) => {
      const i = r.nodes.findLastIndex(x => end ? x.at < pos : x.at <= pos && x.at + x.n.data.length > pos);
      return { i, node: r.nodes[i].n, offset: pos - r.nodes[i].at };
    };
    hits.push({ run: r, m, start: spot(m.index), end: spot(m.index + m[0].length, true) });
  }
  return hits;
}
const expand = (tpl, m) => tpl.replace(/\$(\$|&|\d{1,2})/g, (s, k) => k === '$' ? '$' : k === '&' ? m[0] : m[+k] ?? '');

class Book {
  constructor(files, opf) { this.files = files; this.opf = opf; this._ix = null; this._info = new Map(); }

  static async open(buf) {
    let zip;
    try { zip = await JSZip.loadAsync(buf); } catch { throw new Error('This isn’t a readable EPUB file. It may be damaged or only partly downloaded.'); }
    const files = new Map();
    for (const f of Object.values(zip.files)) if (!f.dir && f.name !== 'mimetype') files.set(f.name, await f.async('uint8array'));
    const book = new Book(files, '');
    if (!files.has('META-INF/container.xml')) throw new Error('This file has no EPUB container, so it isn’t an EPUB book.');
    const enc = files.has('META-INF/encryption.xml') ? parseXml(book.text('META-INF/encryption.xml'), 'encryption list') : null;
    const drm = files.has('META-INF/rights.xml') || (enc && all(enc, 'EncryptionMethod').some(e =>
      !/(embedding|RC)$/.test(e.getAttribute('Algorithm') || '') && e.parentElement.localName === 'EncryptedData'));
    if (drm) throw new Error('This book is copy-protected (DRM), so its pages can’t be read or changed here.');
    const root = all(parseXml(book.text('META-INF/container.xml'), 'container'), 'rootfile')[0];
    book.opf = decodeUri(root?.getAttribute('full-path') || '');
    if (!files.has(book.opf)) throw new Error('The book’s package file is missing.');
    if (!book.ix.spine.length) throw new Error('This book has no pages in its reading order.');
    return book;
  }

  text(path) {
    const d = this.files.get(path);
    if (d === undefined) throw new Error('Missing file: ' + path);
    if (typeof d === 'string') return d;
    let enc = 'utf-8';
    if (d[0] === 0xFE && d[1] === 0xFF) enc = 'utf-16be';
    else if (d[0] === 0xFF && d[1] === 0xFE) enc = 'utf-16le';
    else enc = /^\s*<\?xml[^>]*encoding=["']([\w-]+)["']/.exec(new TextDecoder('latin1').decode(d.subarray(0, 200)))?.[1] || enc;
    try { return new TextDecoder(enc).decode(d); } catch { return new TextDecoder().decode(d); }
  }
  size(path) { const d = this.files.get(path); return typeof d === 'string' ? new Blob([d]).size : d?.length || 0; }
  put(path, data) {
    if (typeof data === 'string') data = data.replace(/^(\s*<\?xml[^>]*encoding=["'])[\w-]+/, '$1utf-8');
    this.files.set(path, data); this._ix = null;
  }
  snapshot() { return new Map(this.files); }
  restore(files) { this.files = new Map(files); this._ix = null; }

  /* ---- package ---- */
  get ix() { return this._ix || (this._ix = this.readPackage()); }
  readPackage() {
    const doc = parseXml(this.text(this.opf), 'package file'), pkg = doc.documentElement;
    const items = all(doc, 'item').map(el => ({
      id: el.getAttribute('id'), path: resolveRef(this.opf, el.getAttribute('href'))?.path || '',
      type: el.getAttribute('media-type') || '', props: el.getAttribute('properties') || ''
    }));
    const byId = new Map(items.map(i => [i.id, i])), byPath = new Map(items.map(i => [i.path, i]));
    const spineEl = all(doc, 'spine')[0];
    const spine = (spineEl ? kids(spineEl, 'itemref') : []).map(el => byId.get(el.getAttribute('idref'))?.path)
      .filter(p => p && this.files.has(p));
    const nav = items.find(i => /\bnav\b/.test(i.props) && this.files.has(i.path))?.path || '';
    const ncxItem = byId.get(spineEl?.getAttribute('toc')) || items.find(i => i.type === TYPES.ncx);
    const ncx = ncxItem && this.files.has(ncxItem.path) ? ncxItem.path : '';
    const coverMeta = all(doc, 'meta').find(m => m.getAttribute('name') === 'cover')?.getAttribute('content');
    const cover = (items.find(i => /\bcover-image\b/.test(i.props)) || byId.get(coverMeta) || byPath.get(resolveRef(this.opf, coverMeta)?.path));
    const layout = all(doc, 'meta').some(m => m.getAttribute('property') === 'rendition:layout' && m.textContent.trim() === 'pre-paginated');
    const ix = { items, byId, byPath, spine: [...new Set(spine)], nav, ncx, version: pkg.getAttribute('version') || '2.0', fixed: layout,
      cover: cover && /^image\//.test(cover.type) && this.files.has(cover.path) ? cover.path : '' };
    ix.toc = this.readToc(ix);
    return ix;
  }
  editOpf(fn) {
    const text = this.text(this.opf), doc = parseXml(text, 'package file');
    fn(doc);
    this.put(this.opf, serialize(doc, text));
  }
  isChapter(path) { const t = this.ix.byPath.get(path)?.type || typeOf(path); return /html/.test(t); }
  uniquePath(want) {
    const taken = new Set([...this.files.keys()].map(p => p.toLowerCase()));
    const ext = extOf(want), base = ext ? want.slice(0, -ext.length - 1) : want;
    let p = want;
    for (let n = 2; taken.has(p.toLowerCase()); n++) p = `${base}-${n}${ext ? '.' + ext : ''}`;
    return p;
  }
  /* Add a file and its manifest entry. `after` puts it in the reading order. */
  addFile(want, data, { type = typeOf(want), props = '', after, end } = {}) {
    const path = this.uniquePath(want);
    this.put(path, data);
    this.editOpf(doc => {
      const ids = new Set([...doc.querySelectorAll('[id]')].map(e => e.id));
      let id = nameOf(path).replace(/[^\w.-]/g, '_').replace(/^[^A-Za-z_]/, 'f$&');
      while (ids.has(id)) id += '_';
      const item = doc.createElementNS(NS.opf, 'item');
      item.setAttribute('id', id); item.setAttribute('href', makeRef(this.opf, path)); item.setAttribute('media-type', type);
      if (props) item.setAttribute('properties', props);
      all(doc, 'manifest')[0].append(item, '\n');
      if (after || end) {
        const ref = doc.createElementNS(NS.opf, 'itemref'); ref.setAttribute('idref', id);
        const spine = all(doc, 'spine')[0], at = after && this.itemrefs(doc, spine).find(r => r.path === after)?.el;
        at ? at.after(ref) : spine.append(ref);
      }
    });
    return path;
  }
  itemrefs(doc, spine = all(doc, 'spine')[0]) {
    const href = new Map(all(doc, 'item').map(i => [i.getAttribute('id'), resolveRef(this.opf, i.getAttribute('href'))?.path]));
    return kids(spine, 'itemref').map(el => ({ el, path: href.get(el.getAttribute('idref')) }));
  }
  /* A chapter that uses scripts, SVG or MathML has to say so in the manifest. */
  syncProps(path, doc) {
    if (this.ix.version < '3') return;
    const item = this.ix.byPath.get(path); if (!item) return;
    const want = new Set(item.props.split(/\s+/).filter(p => p && !/^(svg|mathml|scripted)$/.test(p)));
    if (all(doc, 'svg').length) want.add('svg');
    if (all(doc, 'math').length) want.add('mathml');
    if (all(doc, 'script').some(s => !/json|xml/.test(s.getAttribute('type') || '')) || all(doc, 'form').length) want.add('scripted');
    const now = [...want].join(' ');
    if (now.split(' ').sort().join() === item.props.split(/\s+/).filter(Boolean).sort().join()) return;
    this.editOpf(d => {
      const el = all(d, 'item').find(i => i.getAttribute('id') === item.id);
      now ? el.setAttribute('properties', now) : el.removeAttribute('properties');
    });
  }

  /* ---- chapters ---- */
  chapter(path) { return parseChapter(this.text(path)); }
  putChapter(path, doc) { this.put(path, serialize(doc, this.text(path))); this.syncProps(path, doc); }
  info(path) {
    const d = this.files.get(path), hit = this._info.get(path);
    if (hit && hit.d === d) return hit;
    let r = { d, heading: '', words: 0, images: 0, blank: true, bad: false };
    try {
      const { doc, repaired } = this.chapter(path), body = bodyOf(doc), t = body.textContent.trim();
      const h = body.querySelector('h1,h2,h3,h4');
      r = { d, bad: repaired, heading: (h?.textContent || '').replace(/\s+/g, ' ').trim().slice(0, 90), start: t.replace(/\s+/g, ' ').slice(0, 60),
        words: t ? t.split(/\s+/).length : 0, images: body.querySelectorAll('img,svg').length, blank: !t && !body.querySelector(MEDIA) };
    } catch { r.bad = true; r.blank = false; }
    this._info.set(path, r);
    return r;
  }
  titles() {
    const m = new Map();
    const walk = l => l.forEach(e => { if (e.path && !m.has(e.path)) m.set(e.path, e.label); walk(e.children); });
    walk(this.ix.toc);
    return m;
  }
  title(path, titles = this.titles()) {
    const i = this.info(path);
    return titles.get(path) || i.heading || (path === this.ix.nav ? 'Table of contents' : i.blank ? 'Blank page' : i.start || (i.images ? 'Picture page' : nameOf(path)));
  }

  /* Run fn over every link in a chapter, SVG or stylesheet.
     fn returns undefined (keep), null (drop) or {path, frag} (point somewhere else). */
  mapRefs(path, fn, outPath = path) {
    const type = this.ix.byPath.get(path)?.type || typeOf(path);
    const css = t => mapCss(t, u => { const r = resolveRef(path, u); const n = r && fn(r); return n === undefined || n === null ? n === null ? '' : undefined : makeRef(outPath, n.path, n.frag); });
    if (/css/.test(type)) { const a = this.text(path), b = css(a); if (a !== b) this.put(outPath, b); return; }
    if (!/html|svg/.test(type)) return;
    const doc = /html/.test(type) ? this.chapter(path).doc : parseXml(this.text(path), 'drawing');
    if (this.mapDoc(doc, path, fn, outPath)) this.put(outPath, serialize(doc, this.text(path)));
  }
  mapDoc(doc, path, fn, outPath = path) {
    let changed = false;
    const one = v => { const r = resolveRef(path, v); return r ? fn(r) : undefined; };
    for (const el of all(doc, '*')) {
      for (const a of [...el.attributes]) {
        if (/^(src|href|poster|data)$/.test(a.localName) && !a.name.startsWith('data-')) {
          const n = one(a.value);
          if (n === undefined) continue;
          changed = true;
          if (n) a.value = makeRef(outPath, n.path, n.frag);
          else if (el.localName === 'a') el.removeAttributeNode(a);
          else { el.remove(); break; }
        } else if (a.name === 'srcset') {
          const v = a.value.split(',').map(s => { const [u, ...d] = s.trim().split(/\s+/); const n = one(u); return n === null ? '' : [n ? makeRef(outPath, n.path) : u, ...d].join(' '); }).filter(Boolean).join(', ');
          if (v !== a.value) { changed = true; v ? a.value = v : el.removeAttributeNode(a); }
        } else if (a.name === 'style' && /url\(/i.test(a.value)) {
          const v = mapCss(a.value, u => { const n = one(u); return n ? makeRef(outPath, n.path) : n === null ? '' : undefined; });
          if (v !== a.value) { changed = true; a.value = v; }
        }
      }
      if (el.localName === 'style') {
        const v = mapCss(el.textContent, u => { const n = one(u); return n ? makeRef(outPath, n.path) : n === null ? '' : undefined; });
        if (v !== el.textContent) { changed = true; el.textContent = v; }
      }
    }
    return changed;
  }
  /* Same, for every file that mentions one of these paths. */
  mapAll(paths, fn, skip = []) {
    const names = paths.flatMap(p => [nameOf(p), encodeURI(nameOf(p)), encodeURIComponent(nameOf(p))]);
    for (const i of [...this.ix.items]) {
      if (skip.includes(i.path) || !this.files.has(i.path) || !/html|svg|css/.test(i.type)) continue;
      const t = this.text(i.path);
      if (paths.includes(i.path) || names.some(n => t.includes(n))) this.mapRefs(i.path, fn);
    }
  }
  dropFile(path) {
    const item = this.ix.byPath.get(path);
    this.files.delete(path); this._ix = null;
    this.editOpf(doc => {
      const itemEls = all(doc, 'item').filter(i => resolveRef(this.opf, i.getAttribute('href'))?.path === path);
      for (const el of itemEls) {
        const id = el.getAttribute('id');
        for (const r of all(doc, 'itemref')) if (r.getAttribute('idref') === id) r.remove();
        for (const r of all(doc, 'item')) for (const a of ['fallback', 'media-overlay']) if (r.getAttribute(a) === id) r.removeAttribute(a);
        for (const m of all(doc, 'meta')) if ((m.getAttribute('name') === 'cover' && m.getAttribute('content') === id) || m.getAttribute('refines') === '#' + id) m.remove();
        const spine = all(doc, 'spine')[0];
        if (spine.getAttribute('toc') === id) spine.removeAttribute('toc');
        const smil = el.getAttribute('media-overlay');
        el.remove();
        if (smil && !all(doc, 'item').some(i => i.getAttribute('media-overlay') === smil)) {
          const s = all(doc, 'item').find(i => i.getAttribute('id') === smil);
          if (s) { this.files.delete(resolveRef(this.opf, s.getAttribute('href')).path); s.remove(); }
        }
      }
      for (const r of all(doc, 'reference')) if (resolveRef(this.opf, r.getAttribute('href'))?.path === path) r.remove();
      const g = all(doc, 'guide')[0]; if (g && !g.children.length) g.remove();
    });
    const enc = 'META-INF/encryption.xml';
    if (this.files.has(enc)) {
      const t = this.text(enc), d = parseXml(t);
      let hit = false;
      for (const e of all(d, 'EncryptedData')) if (decodeUri(all(e, 'CipherReference')[0]?.getAttribute('URI') || '') === path) { e.remove(); hit = true; }
      if (hit) all(d, 'EncryptedData').length ? this.put(enc, serialize(d, t)) : this.files.delete(enc);
    }
    return item;
  }
  removeChapters(paths) {
    const { spine, nav } = this.ix;
    if (spine.every(p => paths.includes(p))) throw new Error('A book needs at least one page. Leave one unticked.');
    const gone = paths.filter(p => p !== nav);
    /* The contents page also drives the reader's menu, so it only leaves the reading order. */
    if (paths.includes(nav)) this.editOpf(d => this.itemrefs(d).filter(r => r.path === nav).forEach(r => r.el.remove()));
    if (!gone.length) return;
    const toc = this.ix.toc;
    gone.forEach(p => this.dropFile(p));
    this.mapAll(gone, r => gone.includes(r.path) ? null : undefined);
    this.writeToc(pruneToc(toc, e => gone.includes(e.path)));
  }
  removeResource(path) {
    if (this.ix.spine.includes(path)) return this.removeChapters([path]);
    this.dropFile(path);
    this.mapAll([path], r => r.path === path ? null : undefined);
  }
  reorder(order) {
    this.editOpf(doc => {
      const spine = all(doc, 'spine')[0], refs = this.itemrefs(doc, spine);
      const at = p => { const i = order.indexOf(p); return i < 0 ? 1e9 : i; };
      refs.sort((a, b) => at(a.path) - at(b.path));
      spine.textContent = '\n';
      refs.forEach(r => spine.append(r.el, '\n'));
    });
  }
  move(paths, step) {
    const o = [...this.ix.spine], sel = o.map(p => paths.includes(p));
    const idx = [...o.keys()]; if (step > 0) idx.reverse();
    for (const i of idx) {
      const j = i + step;
      if (sel[i] && j >= 0 && j < o.length && !sel[j]) { [o[i], o[j]] = [o[j], o[i]]; [sel[i], sel[j]] = [sel[j], sel[i]]; }
    }
    this.reorder(o);
  }
  moveTo(paths, before) {
    const rest = this.ix.spine.filter(p => !paths.includes(p));
    const at = before ? rest.indexOf(before) : rest.length;
    if (at < 0) return;
    rest.splice(at, 0, ...this.ix.spine.filter(p => paths.includes(p)));
    this.reorder(rest);
  }
  duplicate(path) {
    const props = this.ix.byPath.get(path).props.replace(/\bnav\b/, '').trim();
    const ext = extOf(path);
    return this.addFile(`${path.slice(0, -ext.length - 1)}-copy.${ext}`, this.files.get(path), { type: XHTML, props, after: path });
  }
  newChapter(title, after, bodyHtml = '<p>\u00a0</p>') {
    const near = after || this.ix.spine[0], esc = title.replace(/&/g, '&amp;').replace(/</g, '&lt;');
    const path = this.uniquePath(dirOf(near) + 'page-new.xhtml');
    const links = all(this.chapter(near).doc, 'link').filter(l => /stylesheet/.test(l.getAttribute('rel') || ''))
      .map(l => `<link rel="stylesheet" type="text/css" href="${(l.getAttribute('href') || '').replace(/&/g, '&amp;').replace(/"/g, '&quot;')}"/>`).join('');
    const lang = this.meta().language || 'en';
    this.addFile(path, `<?xml version="1.0" encoding="utf-8"?>\n<!DOCTYPE html>\n<html xmlns="${NS.x}" xmlns:epub="${NS.ops}" xml:lang="${lang}" lang="${lang}"><head><title>${esc}</title>${links}</head><body>\n<h2>${esc}</h2>\n${bodyHtml}\n</body></html>`, { type: XHTML, after: near });
    this.tocInsertAfter(near, { label: title, path, frag: '', children: [] });
    return path;
  }
  /* `doc` is the chapter with a <split-mark/> where the second half begins. */
  split(path, doc) {
    const second = doc.cloneNode(true), cut = d => {
      const body = bodyOf(d), mark = all(d, 'split-mark')[0], r = d.createRange();
      return { body, mark, r };
    };
    const a = cut(doc); a.r.setStartBefore(a.mark); a.r.setEnd(a.body, a.body.childNodes.length); const aIn = a.mark.parentElement; a.r.deleteContents(); sweepUp(aIn, a.body);
    const b = cut(second), wraps = []; for (let e = b.mark.parentElement; e && e !== b.body; e = e.parentElement) wraps.push(e);
    b.r.setStart(b.body, 0); b.r.setEndAfter(b.mark); const bIn = b.mark.parentElement; b.r.deleteContents();
    wraps.forEach(e => e.removeAttribute('id')); sweepUp(bIn, b.body);
    if (!hasContent(a.body) || !hasContent(b.body)) throw new Error('There’s nothing on one side of that point, so there’s nothing to split.');
    const moved = new Set([...b.body.querySelectorAll('[id]')].map(e => e.getAttribute('id')));
    const ext = extOf(path), text = this.text(path), toc = this.ix.toc;
    this.putChapter(path, doc);
    const np = this.addFile(`${path.slice(0, -ext.length - 1)}-part2.${ext}`, serialize(second, text), { type: XHTML, after: path });
    /* Links inside the new half still name the old file, or no file at all. */
    this.mapDoc(second, path, r => r.path !== path ? undefined : { path: moved.has(r.frag) ? np : path, frag: r.frag }, np);
    this.put(np, serialize(second, text)); this.syncProps(np, second);
    this.mapAll([path], r => r.path === path && moved.has(r.frag) ? { path: np, frag: r.frag } : undefined, [np]);
    let listed = false;
    this.writeToc(mapToc(toc, e => { if (e.path === path && moved.has(e.frag)) { listed = true; return { ...e, path: np }; } return e; }));
    const h = this.info(np).heading;
    if (!listed && h) this.tocInsertAfter(path, { label: h, path: np, frag: '', children: [] });
    return np;
  }
  splitAtHeadings(path, sel) {
    let n = 0;
    for (;;) {
      const { doc } = this.chapter(path), body = bodyOf(doc), r = doc.createRange();
      const h = [...body.querySelectorAll(sel)].reverse().find(x => {
        r.setStart(body, 0); r.setEndBefore(x);
        const f = r.cloneContents(); return f.textContent.trim() || f.querySelector(MEDIA);
      });
      if (!h) return n;
      h.before(doc.createElementNS(NS.x, 'split-mark'));
      this.split(path, doc); n++;
    }
  }
  merge(paths) {
    const list = this.ix.spine.filter(p => paths.includes(p) && p !== this.ix.nav), [first, ...rest] = list;
    if (list.length < 2) throw new Error('Tick two or more pages to join them.');
    let toc = this.ix.toc;
    const { doc } = this.chapter(first), body = bodyOf(doc), head = all(doc, 'head')[0];
    const ids = new Set([...doc.querySelectorAll('[id]')].map(e => e.getAttribute('id'))), where = new Map();
    const fresh = id => { let k = id, n = 2; while (ids.has(k)) k = `${id}-${n++}`; ids.add(k); return k; };
    const sheets = new Set(all(doc, 'link').map(l => resolveRef(first, l.getAttribute('href'))?.path));
    const docs = rest.map(p => {
      const d = this.chapter(p).doc, map = new Map([['', fresh('part-' + nameOf(p).replace(/\W+/g, '-'))]]);
      for (const el of bodyOf(d).querySelectorAll('[id]')) { const id = el.getAttribute('id'), k = fresh(id); map.set(id, k); el.setAttribute('id', k); }
      const bid = bodyOf(d).getAttribute('id'); if (bid) map.set(bid, map.get(''));
      where.set(p, map);
      return { p, d };
    });
    const go = r => where.has(r.path) ? { path: first, frag: where.get(r.path).get(r.frag) || where.get(r.path).get('') } : undefined;
    for (const { p, d } of docs) {
      this.mapDoc(d, p, r => go(r) || r, first);
      for (const l of [...all(d, 'link'), ...all(all(d, 'head')[0] || d, 'style')]) {
        const s = l.localName === 'link' ? resolveRef(first, l.getAttribute('href'))?.path : l.textContent;
        if (!sheets.has(s)) { sheets.add(s); head.append(doc.importNode(l, true), '\n'); }
      }
      const div = doc.createElementNS(NS.x, 'div'), b = bodyOf(d);
      div.setAttribute('id', where.get(p).get(''));
      for (const a of ['class', 'style']) if (b.getAttribute(a)) div.setAttribute(a, b.getAttribute(a));
      div.append(...[...b.childNodes].map(n => doc.importNode(n, true)));
      body.append(div, '\n');
    }
    this.mapDoc(doc, first, go);
    toc = mapToc(toc, e => { const n = e.path && go(e); return n ? { ...e, ...n } : e; });
    this.putChapter(first, doc);
    this.mapAll(rest, go, [first, ...rest]);
    rest.forEach(p => this.dropFile(p));
    this.writeToc(toc);
    return first;
  }
  /* After content was cut from a chapter: anything that pointed at a removed spot lets go of it. */
  dropIds(path, gone) {
    if (!gone.size) return 0;
    let n = 0;
    const toc = pruneToc(this.ix.toc, e => e.path === path && gone.has(e.frag) && ++n);
    this.mapAll([path], r => r.path === path && gone.has(r.frag) ? null : undefined);
    if (n) this.writeToc(toc);
    return n;
  }

  /* ---- contents list ---- */
  readToc(ix) {
    if (ix.nav) try {
      const doc = parseChapter(this.text(ix.nav)).doc, navs = all(doc, 'nav');
      const el = navs.find(n => /\btoc\b/.test(epubType(n))) || navs[0], ol = el && all(el, 'ol')[0];
      const read = ol => kids(ol, 'li').map(li => {
        const a = kids(li, 'a')[0] || kids(li, 'span')[0] || all(li, 'a')[0], sub = kids(li, 'ol')[0], r = a && resolveRef(ix.nav, a.getAttribute('href'));
        return { label: (a?.textContent || '').replace(/\s+/g, ' ').trim(), path: r?.path || '', frag: r?.frag || '', children: sub ? read(sub) : [] };
      });
      if (ol) return read(ol);
    } catch { /* fall through to the older list */ }
    if (ix.ncx) try {
      const read = el => kids(el, 'navPoint').map(n => {
        const r = resolveRef(ix.ncx, kids(n, 'content')[0]?.getAttribute('src'));
        return { label: (kids(n, 'navLabel')[0]?.textContent || '').replace(/\s+/g, ' ').trim(), path: r?.path || '', frag: r?.frag || '', children: read(n) };
      });
      const map = all(parseXml(this.text(ix.ncx)), 'navMap')[0];
      if (map) return read(map);
    } catch { /* no usable list */ }
    return [];
  }
  writeToc(toc) {
    const { nav, ncx, version, spine } = this.ix;
    if (!toc.length) toc = [{ label: this.meta().title || 'Start', path: spine[0], frag: '', children: [] }];
    if (!nav && !ncx) {
      if (version >= '3') {
        this.addFile(dirOf(this.opf) + 'nav.xhtml', `<?xml version="1.0" encoding="utf-8"?>\n<!DOCTYPE html>\n<html xmlns="${NS.x}" xmlns:epub="${NS.ops}"><head><title>Contents</title></head><body><nav epub:type="toc"><h1>Contents</h1><ol><li><a href="#">x</a></li></ol></nav></body></html>`, { type: XHTML, props: 'nav' });
      } else {
        const p = this.addFile(dirOf(this.opf) + 'toc.ncx', `<?xml version="1.0" encoding="utf-8"?>\n<ncx xmlns="${NS.ncx}" version="2005-1"><head><meta name="dtb:uid" content=""/></head><docTitle><text/></docTitle><navMap/></ncx>`);
        this.editOpf(d => all(d, 'spine')[0].setAttribute('toc', all(d, 'item').find(i => resolveRef(this.opf, i.getAttribute('href'))?.path === p).getAttribute('id')));
        const t = this.text(p), d = parseXml(t), m = this.meta();
        all(d, 'meta')[0].setAttribute('content', m.identifier || ''); all(d, 'text')[0].textContent = m.title || ''; this.put(p, serialize(d, t));
      }
      return this.writeToc(toc);
    }
    if (nav) {
      const text = this.text(nav), { doc } = parseChapter(text), navs = all(doc, 'nav');
      const el = navs.find(n => /\btoc\b/.test(epubType(n))) || navs[0];
      const mk = (n, t) => { const e = doc.createElementNS(NS.x, n); if (t !== undefined) e.textContent = t; return e; };
      const build = list => {
        const ol = mk('ol');
        for (const e of list) {
          const li = mk('li'), a = mk(e.path ? 'a' : 'span', e.label || 'Untitled');
          if (e.path) a.setAttribute('href', makeRef(nav, e.path, e.frag)); else if (!e.children.length) continue;
          li.append(a); if (e.children.length) li.append('\n', build(e.children)); ol.append('\n', li);
        }
        ol.append('\n'); return ol;
      };
      if (el) { const old = all(el, 'ol')[0], ol = build(toc); if (old) { for (const a of [...old.attributes]) if (a.name !== 'xmlns') ol.setAttribute(a.name, a.value); old.replaceWith(ol); } else el.append(ol); }
      for (const n of navs) if (n !== el) {
        for (const a of all(n, 'a')) if (!a.hasAttribute('href')) a.closest('li')?.remove();
        if (!all(n, 'li').length) n.remove();
      }
      this.put(nav, serialize(doc, text));
    }
    if (ncx) {
      const text = this.text(ncx), doc = parseXml(text), map = all(doc, 'navMap')[0], order = new Map();
      const mk = n => doc.createElementNS(NS.ncx, n); let id = 0, depth = 1;
      const target = e => e.path ? e : e.children.map(target).find(Boolean);
      const build = (list, into, d) => list.forEach(e => {
        const t = target(e); if (!t) return;
        const src = makeRef(ncx, t.path, t.frag), p = mk('navPoint'), l = mk('navLabel'), tx = mk('text'), c = mk('content');
        if (!order.has(src)) order.set(src, order.size + 1);
        depth = Math.max(depth, d);
        p.setAttribute('id', 'np-' + ++id); p.setAttribute('playOrder', order.get(src)); tx.textContent = e.label || 'Untitled'; c.setAttribute('src', src);
        l.append(tx); p.append(l, c); build(e.children, p, d + 1); into.append('\n', p);
      });
      map.textContent = ''; build(toc, map, 1); map.append('\n');
      for (const p of all(doc, 'pageTarget')) { p.removeAttribute('playOrder'); if (!this.files.has(resolveRef(ncx, all(p, 'content')[0]?.getAttribute('src'))?.path)) p.remove(); }
      for (const p of all(doc, 'pageList')) if (!all(p, 'pageTarget').length) p.remove();
      const dm = all(doc, 'meta').find(m => m.getAttribute('name') === 'dtb:depth'); if (dm) dm.setAttribute('content', depth);
      this.put(ncx, serialize(doc, text));
    }
  }
  tocInsertAfter(path, entry) {
    let done = false;
    const walk = l => l.flatMap(e => { const c = { ...e, children: walk(e.children) }; if (!done && e.path === path) { done = true; return [c, entry]; } return [c]; });
    /* When the page before isn't listed, go after the nearest earlier page that is. */
    const { spine, toc } = this.ix;
    let out = walk(toc);
    for (let i = spine.indexOf(path) - 1; !done && i >= 0; i--) { path = spine[i]; out = walk(toc); }
    this.writeToc(done ? out : [...toc, entry]);
  }
  tocFromHeadings(levels) {
    const sel = Array.from({ length: levels }, (_, i) => 'h' + (i + 1)).join(), root = [], stack = [{ lvl: 0, children: root }];
    for (const path of this.ix.spine) {
      if (path === this.ix.nav) continue;
      const { doc } = this.chapter(path), body = bodyOf(doc); let changed = false;
      [...body.querySelectorAll(sel)].forEach((h, i) => {
        const label = h.textContent.replace(/\s+/g, ' ').trim(); if (!label) return;
        let frag = '';
        if (i) { frag = h.getAttribute('id'); if (!frag) { let n = i; do frag = 'h-' + n++; while (doc.querySelector(`[id="${frag}"]`)); h.setAttribute('id', frag); changed = true; } }
        const lvl = +h.localName[1], e = { label, path, frag, children: [], lvl };
        while (stack.at(-1).lvl >= lvl) stack.pop();
        stack.at(-1).children.push(e); stack.push(e);
      });
      if (changed) this.putChapter(path, doc);
    }
    if (!root.length) throw new Error('No headings were found in this book.');
    this.writeToc(root);
  }

  /* ---- details ---- */
  meta() {
    const doc = parseXml(this.text(this.opf), 'package file'), dc = n => [...doc.getElementsByTagNameNS(NS.dc, n)].map(e => e.textContent.trim()).filter(Boolean);
    const uid = doc.documentElement.getAttribute('unique-identifier');
    const m = n => all(doc, 'meta').find(e => e.getAttribute('name') === n)?.getAttribute('content') || '';
    return { title: dc('title')[0] || '', creator: dc('creator').join('; '), language: dc('language')[0] || '', publisher: dc('publisher')[0] || '',
      date: dc('date')[0] || '', subject: dc('subject').join('; '), description: dc('description')[0] || '', rights: dc('rights')[0] || '',
      series: m('calibre:series'), seriesNo: m('calibre:series_index'),
      identifier: [...doc.getElementsByTagNameNS(NS.dc, 'identifier')].find(e => e.getAttribute('id') === uid)?.textContent.trim() || dc('identifier')[0] || '' };
  }
  setMeta(v) {
    const old = this.meta();
    this.editOpf(doc => {
      const box = all(doc, 'metadata')[0];
      const drop = el => { const id = el.getAttribute('id'); if (id) all(doc, 'meta').filter(m => m.getAttribute('refines') === '#' + id).forEach(m => m.remove()); el.remove(); };
      for (const [k, val] of Object.entries(v)) {
        if (val === old[k] || k === 'identifier') continue;
        if (k === 'series' || k === 'seriesNo') {
          const n = k === 'series' ? 'calibre:series' : 'calibre:series_index', el = all(doc, 'meta').find(e => e.getAttribute('name') === n);
          if (!val) el?.remove();
          else { const m = el || box.appendChild(doc.createElementNS(NS.opf, 'meta')); m.setAttribute('name', n); m.setAttribute('content', val); }
          continue;
        }
        const els = [...doc.getElementsByTagNameNS(NS.dc, k)], many = k === 'creator' || k === 'subject';
        const vals = (many ? val.split(';') : [val]).map(s => s.trim()).filter(Boolean);
        if (many) { for (const e of els) if (!vals.includes(e.textContent.trim())) drop(e); }
        const left = [...doc.getElementsByTagNameNS(NS.dc, k)];
        if (many) vals.forEach(x => { const e = left.find(e => e.textContent.trim() === x) || doc.createElementNS(NS.dc, 'dc:' + k); e.textContent = x; box.append(e, '\n'); });
        else if (!vals.length) left.slice(0, 1).forEach(drop);
        else if (left[0]) left[0].textContent = vals[0];
        else { const e = doc.createElementNS(NS.dc, 'dc:' + k); e.textContent = vals[0]; box.append(e, '\n'); }
      }
    });
    if (v.title && v.title !== old.title && this.ix.ncx) {
      const t = this.text(this.ix.ncx), d = parseXml(t), el = all(d, 'docTitle')[0];
      if (el) { (all(el, 'text')[0] || el).textContent = v.title; this.put(this.ix.ncx, serialize(d, t)); }
    }
  }
  imageDir() { const i = this.ix.items.find(i => /^image\//.test(i.type)); return i ? dirOf(i.path) : dirOf(this.opf) + 'images/'; }
  /* Swap a picture everywhere it is used, even when the format changes. */
  replaceImage(path, data, ext) {
    if (typeOf(path) === TYPES[ext]) { this.put(path, data); return path; }
    const np = this.uniquePath(path.replace(/\.[^./]*$/, '') + '.' + ext);
    this.put(np, data);
    this.mapAll([path], r => r.path === path ? { path: np, frag: '' } : undefined);
    this.editOpf(doc => { const el = all(doc, 'item').find(i => resolveRef(this.opf, i.getAttribute('href'))?.path === path); el.setAttribute('href', makeRef(this.opf, np)); el.setAttribute('media-type', TYPES[ext]); });
    this.files.delete(path); this._ix = null;
    return np;
  }
  setCover(data, ext) {
    if (this.ix.cover) return this.replaceImage(this.ix.cover, data, ext);
    const path = this.addFile(this.imageDir() + 'cover.' + ext, data, { props: this.ix.version >= '3' ? 'cover-image' : '' });
    this.editOpf(doc => {
      all(doc, 'meta').filter(m => m.getAttribute('name') === 'cover').forEach(m => m.remove());
      const m = doc.createElementNS(NS.opf, 'meta'); m.setAttribute('name', 'cover');
      m.setAttribute('content', all(doc, 'item').find(i => resolveRef(this.opf, i.getAttribute('href'))?.path === path).getAttribute('id'));
      all(doc, 'metadata')[0].append(m, '\n');
    });
    const near = this.ix.spine[0], page = this.addFile(dirOf(near) + 'cover.xhtml', '', { type: XHTML, after: near });
    this.put(page, `<?xml version="1.0" encoding="utf-8"?>\n<!DOCTYPE html>\n<html xmlns="${NS.x}"><head><title>Cover</title></head><body style="margin:0;text-align:center"><p style="margin:0;text-indent:0"><img src="${makeRef(page, path)}" alt="Cover" style="max-width:100%;height:auto"/></p></body></html>`);
    this.moveTo([page], this.ix.spine[0]);
    return path;
  }

  /* ---- find and replace ---- */
  find(re, paths = this.ix.spine) {
    const out = [];
    for (const path of paths) findIn(bodyOf(this.chapter(path).doc), re).forEach((h, n) => {
      const t = h.run.text, i = h.m.index, e = i + h.m[0].length;
      out.push({ path, n, before: t.slice(Math.max(0, i - 40), i), hit: h.m[0], after: t.slice(e, e + 50) });
    });
    return out;
  }
  replace(re, to, { paths = this.ix.spine, only = null, literal = true } = {}) {
    let count = 0;
    for (const path of paths) {
      const { doc } = this.chapter(path), hits = findIn(bodyOf(doc), re).map((h, n) => ({ h, n })).filter(x => only === null || x.n === only).reverse();
      for (const { h } of hits) {
        const s = h.start, e = h.end, val = literal ? to : expand(to, h.m);
        if (s.node === e.node) s.node.replaceData(s.offset, e.offset - s.offset, val);
        else {
          e.node.deleteData(0, e.offset);
          for (let i = s.i + 1; i < e.i; i++) h.run.nodes[i].n.data = '';
          s.node.replaceData(s.offset, s.node.data.length - s.offset, val);
        }
      }
      if (hits.length) { this.putChapter(path, doc); count += hits.length; }
    }
    return count;
  }

  /* ---- whole-book tools ---- */
  eachChapter(fn, paths = this.ix.spine) {
    let n = 0;
    for (const p of paths) { if (p === this.ix.nav) continue; const { doc } = this.chapter(p), k = fn(bodyOf(doc), doc, p); if (k) { this.putChapter(p, doc); n += +k; } }
    return n;
  }
  usedFiles() {
    const used = new Set(), todo = [...this.ix.spine, this.ix.nav, this.ix.ncx, this.ix.cover].filter(Boolean);
    this.ix.items.filter(i => /smil|pls/.test(i.type)).forEach(i => todo.push(i.path));
    while (todo.length) {
      const p = todo.pop(); if (used.has(p) || !this.files.has(p)) continue;
      used.add(p);
      const see = r => { todo.push(r.path); };
      const type = this.ix.byPath.get(p)?.type || typeOf(p);
      try {
        if (/css/.test(type)) mapCss(this.text(p), u => { const r = resolveRef(p, u); if (r) see(r); });
        else if (/html/.test(type)) this.mapDoc(this.chapter(p).doc, p, see);
        else if (/svg|smil/.test(type)) this.mapDoc(parseXml(this.text(p)), p, see);
      } catch { /* unreadable: treat as having no links */ }
    }
    return used;
  }
  unused() {
    const used = this.usedFiles();
    /* Script-driven books can load files no link mentions. */
    if (this.ix.items.some(i => /javascript/.test(i.type) && used.has(i.path))) return [];
    return [...this.files.keys()].filter(p => !used.has(p) && p !== this.opf && !p.startsWith('META-INF/'));
  }
  append(other) {
    const o = other.ix, prefix = this.uniquePath(dirOf(this.opf) + 'book2/x').replace(/x$/, '');
    let base = prefix, n = 2; while ([...this.files.keys()].some(p => p.startsWith(base))) base = dirOf(this.opf) + `book${++n}/`;
    const skip = new Set([other.opf, o.ncx, o.spine.includes(o.nav) ? '' : o.nav]);
    const spine = o.spine.filter(p => p !== o.nav);
    if (o.nav) skip.add(o.nav);
    for (const i of o.items) if (!spine.includes(i.path) && !skip.has(i.path) && other.files.has(i.path))
      this.addFile(base + i.path, other.files.get(i.path), { type: i.type });
    for (const p of spine) this.addFile(base + p, other.files.get(p), { type: XHTML, props: o.byPath.get(p).props, end: true });
    if (o.nav) this.mapAll([base + o.nav], r => r.path === base + o.nav ? null : undefined);
    const sub = mapToc(pruneToc(o.toc, e => e.path === o.nav), e => e.path ? { ...e, path: base + e.path } : e);
    this.writeToc([...this.ix.toc, { label: other.meta().title || 'Second book', path: base + spine[0], frag: '', children: sub }]);
    return spine.length;
  }
  only(paths) {
    const b = new Book(new Map(this.files), this.opf);
    b.removeChapters(b.ix.spine.filter(p => !paths.includes(p)));
    b.unused().forEach(p => b.ix.byPath.has(p) ? b.dropFile(p) : b.files.delete(p));
    return b;
  }
  stylePath() { return dirOf(this.opf) + 'epub-editor-style.css'; }
  readStyle() { try { return JSON.parse(/^\/\*(\{.*?\})\*\//.exec(this.text(this.stylePath()))[1]); } catch { return {}; } }
  setStyle(s) {
    const p = this.stylePath(), I = ' !important;', body = [], para = [];
    if (s.fontFile) s.font = `"${s.fontName}"`;
    if (s.font) body.push(`font-family:${s.font}${I}`);
    if (s.line) { body.push(`line-height:${s.line}${I}`); para.push(`line-height:${s.line}${I}`); }
    if (s.margin) body.push(`margin-left:${s.margin}${I}margin-right:${s.margin}${I}`);
    if (s.align) para.push(`text-align:${s.align}${I}`);
    if (s.font) para.push(`font-family:inherit${I}`);
    if (s.para === 'indent') para.push(`text-indent:1.4em${I}margin-top:0${I}margin-bottom:0${I}`);
    if (s.para === 'space') para.push(`text-indent:0${I}margin-top:0${I}margin-bottom:.9em${I}`);
    const face = s.fontFile ? `@font-face{font-family:"${s.fontName}";src:url("${makeRef(p, s.fontFile)}")}\n` : '';
    const css = `/*${JSON.stringify(s).replace(/\*\//g, '')}*/\n${face}body{${body.join('')}}\np{${para.join('')}}\n` + (s.size ? `html{font-size:${s.size}${I}}\n` : '');
    this.files.has(p) ? this.put(p, css) : this.addFile(p, css);
    this.eachChapter((b, doc, path) => {
      const head = all(doc, 'head')[0];
      if (!head || all(head, 'link').some(l => resolveRef(path, l.getAttribute('href'))?.path === p)) return 0;
      const l = doc.createElementNS(NS.x, 'link'); l.setAttribute('rel', 'stylesheet'); l.setAttribute('type', 'text/css'); l.setAttribute('href', makeRef(path, p));
      head.append(l); return 1;
    });
  }
  check() {
    const out = [], add = (level, text, path) => out.push({ level, text, path }), ids = new Map(), m = this.meta(), { items, spine, toc, nav, ncx } = this.ix;
    if (!m.title) add('error', 'The book has no title.');
    if (!m.language) add('error', 'The book has no language set.');
    if (!m.identifier) add('error', 'The book has no identifier.');
    if (!this.ix.cover) add('note', 'The book has no cover picture.');
    if (!nav && !ncx) add('error', 'The book has no contents list.');
    for (const i of items) if (!this.files.has(i.path)) add('error', `Listed file is missing: ${i.path}`);
    const chapters = [...new Set([...spine, nav].filter(Boolean))], docs = new Map();
    for (const p of chapters) {
      const { doc, repaired } = this.chapter(p); docs.set(p, doc);
      if (repaired) add('error', 'The code isn’t valid XHTML. Use “Repair page code”.', p);
      const seen = new Set();
      for (const e of doc.querySelectorAll('[id]')) { const id = e.getAttribute('id'); if (seen.has(id)) add('error', `Two items share the id “${id}”.`, p); seen.add(id); }
      ids.set(p, seen);
      if (this.info(p).blank) add('note', 'This page is blank.', p);
      const noAlt = all(doc, 'img').filter(i => !i.hasAttribute('alt')).length;
      if (noAlt) add('note', `${noAlt} picture${noAlt > 1 ? 's have' : ' has'} no description for screen readers.`, p);
    }
    for (const [p, doc] of docs) this.mapDoc(doc, p, r => {
      if (!this.files.has(r.path)) add('error', `Points to a missing file: ${r.path}`, p);
      else if (r.frag && ids.has(r.path) && !ids.get(r.path).has(r.frag)) add('warning', `A link goes to a spot that doesn’t exist: ${nameOf(r.path)}#${r.frag}`, p);
    });
    const walk = l => l.forEach(e => { if (e.path && !nav && !this.files.has(e.path)) add('error', `Contents entry “${e.label}” points to a missing page.`); walk(e.children); });
    walk(toc);
    const un = this.unused(); if (un.length) add('note', `${un.length} file${un.length > 1 ? 's aren’t' : ' isn’t'} used anywhere. “Remove unused files” clears them.`);
    return out;
  }
  repair() {
    let n = 0;
    for (const p of new Set([...this.ix.spine, this.ix.nav].filter(Boolean))) {
      const { doc, repaired } = this.chapter(p), seen = new Set(); let k = repaired;
      for (const e of doc.querySelectorAll('[id]')) { const id = e.getAttribute('id'); if (seen.has(id)) { e.removeAttribute('id'); k = true; } seen.add(id); }
      for (const i of all(doc, 'img')) if (!i.hasAttribute('alt')) { i.setAttribute('alt', ''); k = true; }
      if (this.mapDoc(doc, p, r => this.files.has(r.path) ? undefined : null)) k = true;
      if (k) { this.putChapter(p, doc); n++; }
    }
    const lost = this.ix.items.filter(i => !this.files.has(i.path)); lost.forEach(i => this.dropFile(i.path));
    const m = this.meta();
    if (!m.title || !m.language) this.setMeta({ title: m.title || 'Untitled', language: m.language || 'en' });
    if (!this.ix.nav && !this.ix.ncx) this.writeToc(this.ix.spine.map(p => ({ label: this.title(p), path: p, frag: '', children: [] })));
    return n + lost.length;
  }
  plainText() {
    return this.ix.spine.filter(p => p !== this.ix.nav).map(p => {
      const out = [];
      const walk = el => { for (const n of el.childNodes) {
        if (n.nodeType === 3) out.push(n.data.replace(/\s+/g, ' '));
        else if (n.nodeType === 1 && !/^(style|script)$/.test(n.localName)) { const b = BLOCK.test(n.localName); if (b) out.push('\n\n'); if (n.localName === 'br') out.push('\n'); walk(n); if (b) out.push('\n\n'); }
      } };
      walk(bodyOf(this.chapter(p).doc));
      return out.join('').replace(/ *\n */g, '\n').replace(/\n{3,}/g, '\n\n').trim();
    }).filter(Boolean).join('\n\n\n');
  }
  async save(onProgress) {
    if (this.ix.version >= '3') this.editOpf(doc => {
      const now = new Date().toISOString().replace(/\.\d+Z/, 'Z'), el = all(doc, 'meta').find(m => m.getAttribute('property') === 'dcterms:modified');
      const m = el || all(doc, 'metadata')[0].appendChild(doc.createElementNS(NS.opf, 'meta'));
      m.setAttribute('property', 'dcterms:modified'); m.textContent = now;
    });
    const zip = new JSZip();
    zip.file('mimetype', 'application/epub+zip', { compression: 'STORE' });
    for (const [p, d] of this.files) zip.file(p, d, { createFolders: false, compression: /\.(jpe?g|png|gif|webp|mp3|m4a|mp4|woff2?)$/i.test(p) ? 'STORE' : 'DEFLATE' });
    return zip.generateAsync({ type: 'blob', mimeType: 'application/epub+zip', compressionOptions: { level: 9 } }, s => onProgress?.(s.percent));
  }
}

function pruneToc(list, gone) { return list.flatMap(e => { const c = pruneToc(e.children, gone); return gone(e) ? c : [{ ...e, children: c }]; }); }
function mapToc(list, fn) { return list.map(e => ({ ...fn(e), children: mapToc(e.children, fn) })); }
function serialize(doc, original = '') {
  let pre = /^[\s\S]*?(?=<(?!\?|!)[A-Za-z])/.exec(original.replace(/^\uFEFF/, ''))?.[0] ?? '';
  pre = pre.replace(/(<\?xml[^>]*encoding=["'])[\w-]+/, '$1utf-8').trimStart();
  if (!pre.trim()) pre = '<?xml version="1.0" encoding="utf-8"?>\n';
  const el = doc.documentElement;
  if (el.localName === 'html' && !/<!DOCTYPE/i.test(pre)) pre = pre.trimEnd() + '\n<!DOCTYPE html>\n';
  return pre + new XMLSerializer().serializeToString(el) + '\n';
}
