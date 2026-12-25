/* Drives the editor in Chromium and saves books to OUT for EPUBCheck.
   node test/run.cjs OUT_DIR */
const { chromium } = require('playwright'), http = require('http'), fs = require('fs'), path = require('path');
const root = path.join(__dirname, '..'), out = process.argv[2] || 'out'; fs.mkdirSync(out, { recursive: true });
const JSZip = require('../vendor/jszip.min.js');
const mime = { '.html': 'text/html', '.js': 'text/javascript', '.css': 'text/css' };
const srv = http.createServer((q, r) => { const f = path.join(root, q.url === '/' ? 'index.html' : q.url); if (!fs.existsSync(f)) { r.writeHead(404); return r.end(); } r.writeHead(200, { 'content-type': mime[path.extname(f)] || 'application/octet-stream' }); r.end(fs.readFileSync(f)); }).listen(0);
let bad = 0; const ok = (c, m, x = '') => { console.log((c ? 'ok   ' : 'FAIL ') + m, c ? '' : x); if (!c) bad++; };

async function oldBook() {
  const z = new JSZip(), X = b => `<?xml version="1.0" encoding="utf-8"?>\n<!DOCTYPE html PUBLIC "-//W3C//DTD XHTML 1.1//EN" "http://www.w3.org/TR/xhtml11/DTD/xhtml11.dtd">\n<html xmlns="http://www.w3.org/1999/xhtml"><head><title>t</title><link rel="stylesheet" type="text/css" href="../s.css"/></head><body>${b}</body></html>`;
  z.file('mimetype', 'application/epub+zip', { compression: 'STORE' });
  z.file('META-INF/container.xml', '<?xml version="1.0"?><container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container"><rootfiles><rootfile full-path="OPS/c.opf" media-type="application/oebps-package+xml"/></rootfiles></container>');
  const ch = ['a one', 'b', 'c', 'notes'];
  z.file('OPS/c.opf', `<?xml version="1.0"?><package xmlns="http://www.idpf.org/2007/opf" version="2.0" unique-identifier="u"><metadata xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:opf="http://www.idpf.org/2007/opf"><dc:title>Old &amp; book</dc:title><dc:language>hi</dc:language><dc:identifier id="u">urn:x:1</dc:identifier><dc:creator opf:role="aut">A</dc:creator></metadata><manifest><item id="ncx" href="t.ncx" media-type="application/x-dtbncx+xml"/><item id="s" href="s.css" media-type="text/css"/><item id="p" href="p.png" media-type="image/png"/>${ch.map((c, i) => `<item id="i${i}" href="x/${encodeURIComponent(c)}.xhtml" media-type="application/xhtml+xml"/>`).join('')}</manifest><spine toc="ncx">${ch.map((c, i) => `<itemref idref="i${i}"/>`).join('')}</spine><guide><reference type="text" title="b" href="x/b.xhtml"/></guide></package>`);
  z.file('OPS/t.ncx', `<?xml version="1.0"?><ncx xmlns="http://www.daisy.org/z3986/2005/ncx/" version="2005-1"><head><meta name="dtb:uid" content="urn:x:1"/><meta name="dtb:depth" content="2"/></head><docTitle><text>Old</text></docTitle><navMap><navPoint id="a" playOrder="1"><navLabel><text>One</text></navLabel><content src="x/a%20one.xhtml"/><navPoint id="b" playOrder="2"><navLabel><text>Two</text></navLabel><content src="x/b.xhtml"/><navPoint id="c" playOrder="3"><navLabel><text>Sub two</text></navLabel><content src="x/c.xhtml#mid"/></navPoint></navPoint></navPoint></navMap></ncx>`);
  z.file('OPS/s.css', 'p{margin:0}');
  z.file('OPS/p.png', Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==', 'base64'));
  z.file('OPS/x/a one.xhtml', X('<h1>One</h1><p>Caf&eacute;&nbsp;au lait <b>hel</b>lo world<a href="notes.xhtml#n1">1</a> <a href="b.xhtml">see two</a></p><p><img src="../p.png" alt="x"/></p>'));
  z.file('OPS/x/b.xhtml', X('<h1>Two</h1><p id="n1">नमस्ते दुनिया hello</p>'));
  z.file('OPS/x/c.xhtml', X('<h1>Three</h1><p>first part</p><h2 id="mid">Mid</h2><p>second <a href="#top">up</a><a href="#mid">mid</a></p><p id="top">end</p>'));
  z.file('OPS/x/notes.xhtml', X('<p id="n1">Note one<br><a href="a%20one.xhtml">back</a><p>unclosed'));
  return z.generateAsync({ type: 'nodebuffer' });
}
(async () => {
  const br = await chromium.launch(), ctx = await br.newContext({ viewport: { width: 1280, height: 800 }, acceptDownloads: true }), p = await ctx.newPage(); p.setDefaultTimeout(6000);
  const errs = []; p.on('pageerror', e => errs.push(e.message)); p.on('console', m => m.type() === 'error' && !/fonts\.g|ERR_|script-src/.test(m.text()) && errs.push(m.text()));
  await p.goto(`http://localhost:${srv.address().port}/`);
  await p.waitForSelector('#desk iframe'); await p.waitForTimeout(600);
  const fr = () => p.frames().find(f => f !== p.mainFrame() && f.parentFrame());
  const text = () => fr().evaluate(() => document.body.innerText);
  const save = async n => { const [d] = await Promise.all([p.waitForEvent('download'), p.click('#save')]); await d.saveAs(path.join(out, n)); return JSZip.loadAsync(fs.readFileSync(path.join(out, n))); };
  const rows = () => p.$$eval('#panel .list b', l => l.map(x => x.textContent));
  const tabTo = t => p.click(`[data-tab=${t}]`);
  await p.screenshot({ path: path.join(out, 'edit.png') });

  /* typing */
  await fr().click('p >> nth=1'); await p.keyboard.press('End'); await p.keyboard.type(' ZEBRA'); await p.waitForTimeout(900);
  ok(!(await p.$eval('#undo', b => b.disabled)), 'typing makes an undo step');
  let z = await save('typed.epub'); let t = await z.file('OEBPS/text/chapter-1.xhtml').async('string');
  ok(t.includes('ZEBRA'), 'typed text is saved'); ok(!/data-ed|contenteditable|blob:/.test(t), 'no editing marks in the file', t.slice(0, 400));
  ok(/^<\?xml[^>]*>\s*<!DOCTYPE html>\s*<html[^>]*xmlns:epub/.test(t) && t.includes('href="../style.css"'), 'chapter head kept', t.slice(0, 400));
  const w = Object.keys(z.files)[0]; ok(w === 'mimetype', 'mimetype is first', w);
  await p.click('#undo'); await p.waitForTimeout(500); ok(!(await text()).includes('ZEBRA'), 'undo takes typing back');

  /* remove visible pages */
  await p.click('[data-mode=pages]'); await p.waitForSelector('#strip label'); await p.waitForTimeout(500);
  await p.screenshot({ path: path.join(out, 'pages.png') });
  const words = s => s.replace(/\s+/g, ' ').trim().split(' ');
  const n = await p.$$eval('#strip label', l => l.length); ok(n >= 3, 'chapter shows several pages: ' + n);
  const before = words(await text());
  const onPage = i => fr().evaluate(i => { const P = 378, w = document.createTreeWalker(document.body, 4), r = document.createRange(); let s = ''; for (let n; n = w.nextNode();) for (let k = 0; k < n.data.length; k++) { r.setStart(n, k); r.setEnd(n, k + 1); const b = r.getClientRects()[0]; if (b && Math.floor(b.left / P) === i) s += n.data[k]; } return s; }, i);
  const mid = (await onPage(1)).replace(/\s+/g, ''), all = before.join('');
  await p.check('[data-pg="1"]'); await p.screenshot({ path: path.join(out, 'pages-ticked.png') }); await p.click('#cut'); await p.waitForTimeout(700);
  const after = words(await text()).join(''); ok(mid.length > 200 && all.replace(mid, '') === after, 'removing page 2 removes exactly its text', [mid.length, all.length, after.length]);
  await p.click('#undo'); await p.waitForTimeout(700); ok(words(await text()).join('') === all, 'undo restores the page');
  await p.click('[data-mode=edit]'); await p.waitForTimeout(400);

  /* remove chapters */
  await tabTo('pages'); for (const i of [1, 3, 5]) await p.check(`#panel li:nth-child(${i + 1}) input`);
  await p.screenshot({ path: path.join(out, 'ticked.png') });
  await p.click('#selbar [data-a=rm]'); await p.waitForTimeout(400); ok((await rows()).length === 3, 'three chapters removed');
  await tabTo('toc'); ok((await rows()).join() === 'Cover,1. Low water,2. The logbooks', 'contents list follows', await rows());
  z = await save('removed.epub'); ok(!z.file('OEBPS/text/advert.xhtml'), 'removed file is gone from the EPUB');

  /* editing buttons */
  await tabTo('pages'); await p.click('#panel li:nth-child(3) .t'); await p.waitForTimeout(500);
  await fr().click('p >> nth=1', { clickCount: 3 }); await p.click('[data-c=bold]'); await p.selectOption('#aln', 'justifyCenter'); await p.waitForTimeout(100); await p.selectOption('#blk', 'h2');
  const pic = path.join(out, 'pic.png'); fs.writeFileSync(pic, await p.screenshot({ clip: { x: 0, y: 0, width: 300, height: 200 } }));
  await fr().click('p >> nth=1'); let [fc] = await Promise.all([p.waitForEvent('filechooser'), p.click('[data-a=img]')]); await fc.setFiles(pic); await p.waitForTimeout(1200);
  await fr().click('p >> nth=3'); await p.keyboard.press('Home'); await p.click('[data-a=split]'); await p.waitForTimeout(800);
  await tabTo('pages'); ok((await rows()).length === 4, 'split adds a page', await rows());
  await tabTo('details'); await p.fill('#m-title', 'Renamed & new'); await p.fill('#m-creator', 'One; Two'); await p.fill('#m-series', 'S'); await p.click('[data-a=meta]'); await p.waitForTimeout(200);
  [fc] = await Promise.all([p.waitForEvent('filechooser'), p.click('[data-a=cover]')]); await fc.setFiles(pic); await p.waitForTimeout(700);
  await tabTo('tools'); await p.selectOption('#s-font', 'Georgia, serif'); await p.selectOption('#s-para', 'space'); await p.click('[data-a=style]'); await p.waitForTimeout(400); await p.screenshot({ path: path.join(out, 'tools.png') });
  z = await save('edited.epub'); const opf = await z.file('OEBPS/book.opf').async('string');
  ok(/Renamed &amp; new/.test(opf) && />Two</.test(opf) && /cover[^"]*\.png/.test(opf), 'details and cover saved', opf);
  const chap = await z.file('OEBPS/text/chapter-2.xhtml').async('string'); ok(/<img src="\.\.\/images\/pic[^"]*\.png"/.test(chap), 'picture added with a relative link', chap);

  /* draft survives a reload */
  await p.waitForTimeout(1800); await p.reload(); await p.waitForTimeout(1200); ok((await p.textContent('#bookTitle')) === 'Renamed & new', 'draft comes back after a reload');

  /* an old, untidy EPUB 2 */
  fs.writeFileSync(path.join(out, 'old-in.epub'), await oldBook());
  const openIt = async f => { const [c] = await Promise.all([p.waitForEvent('filechooser'), p.click('#open')]); await c.setFiles(f); await p.waitForTimeout(300); if (await p.$('dialog[open]')) await p.click('dialog .go'); await p.waitForTimeout(900); };
  await openIt(path.join(out, 'old-in.epub')); ok((await rows()).length === 4, 'EPUB 2 opens', await rows());
  await tabTo('find'); await p.fill('#q', 'hello'); await p.fill('#rep', 'goodbye'); await p.click('[data-a=find]'); await p.waitForTimeout(300);
  ok((await p.$$('#panel li')).length === 2, 'finds a word split over tags'); await p.click('#panel li .t'); await p.waitForTimeout(700);
  ok((await fr().evaluate(() => getSelection().toString())) === 'hello', 'match is selected in the page'); await p.screenshot({ path: path.join(out, 'find.png') });
  await p.click('[data-a=repall]'); await p.waitForTimeout(500);
  await tabTo('pages'); await p.check('#panel li:nth-child(2) input'); await p.check('#panel li:nth-child(3) input'); await p.click('[data-a=join]'); await p.waitForTimeout(600);
  await tabTo('toc'); ok((await rows()).join() === 'One,Two,Sub two', 'join keeps the contents entries', await rows());
  await tabTo('tools'); await p.click('[data-a=splith]'); await p.waitForTimeout(500); await p.click('[data-a=repair]'); await p.waitForTimeout(300);
  await p.click('[data-a=check]'); await p.waitForTimeout(300); console.log('     check:', await p.$$eval('#panel .list li', l => l.map(x => x.textContent)));
  z = await save('old.epub'); t = await z.file('OPS/x/a one.xhtml').async('string'); ok(t.includes('<b>goodbye</b> world') && t.includes('Café'), 'replace works over tags, entities kept', t);
  ok(/xhtml11\.dtd/.test(t), 'XHTML 1.1 doctype kept');
  [fc] = await Promise.all([p.waitForEvent('filechooser'), p.click('[data-a=append]')]); await fc.setFiles(path.join(out, 'old-in.epub')); await p.waitForTimeout(700); await save('appended.epub');
  await tabTo('pages'); await p.click('[data-a=all]'); await p.uncheck('#panel li:nth-child(1) input'); await p.click('#selbar [data-a=rm]'); await p.waitForTimeout(500); ok((await rows()).length === 1, 'can go down to one page');
  await p.check('#panel li input'); await p.click('#selbar [data-a=rm]'); await p.waitForTimeout(200); ok(/at least one/.test(await p.textContent('#toast')), 'refuses to remove the last page');
  await save('one.epub'); fs.writeFileSync(path.join(out, 'junk.epub'), 'nope'); await openIt(path.join(out, 'junk.epub')); ok(/readable EPUB/.test(await p.textContent('#toast')), 'bad file gives a clear message');

  /* phone */
  const m = await (await br.newContext({ viewport: { width: 380, height: 780 }, hasTouch: true, isMobile: true, colorScheme: 'dark' })).newPage(); await m.goto(`http://localhost:${srv.address().port}/`); await m.waitForTimeout(900);
  await m.screenshot({ path: path.join(out, 'phone-list.png') }); await m.click('#panel li:nth-child(3) .t'); await m.waitForTimeout(700); await m.screenshot({ path: path.join(out, 'phone-edit.png') });
  await m.click('[data-mode=pages]'); await m.waitForTimeout(900); await m.screenshot({ path: path.join(out, 'phone-pages.png') });
  ok(await m.evaluate(() => document.documentElement.scrollWidth <= innerWidth), 'no sideways scroll on a phone');
  ok(!errs.length, 'no page errors', errs);
  await br.close(); srv.close(); process.exit(bad ? 1 : 0);
})().catch(e => { console.error(e); process.exit(1); });
