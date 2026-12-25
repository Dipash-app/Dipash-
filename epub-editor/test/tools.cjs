/* Whole-book tools, contents editing, fixed layout and safety. node test/tools.cjs OUT_DIR */
const { chromium } = require('playwright'), http = require('http'), fs = require('fs'), path = require('path');
const root = path.join(__dirname, '..'), out = process.argv[2] || 'out'; fs.mkdirSync(out, { recursive: true });
const srv = http.createServer((q, r) => { const f = path.join(root, q.url === '/' ? 'index.html' : q.url); if (!fs.existsSync(f)) { r.writeHead(404); return r.end(); } r.writeHead(200, { 'content-type': { '.html': 'text/html', '.js': 'text/javascript', '.css': 'text/css' }[path.extname(f)] || 'application/octet-stream' }); r.end(fs.readFileSync(f)); }).listen(0);
let bad = 0; const ok = (c, m, x = '') => { console.log((c ? 'ok   ' : 'FAIL ') + m, c ? '' : x); if (!c) bad++; };
(async () => {
  const br = await chromium.launch(), p = await (await br.newContext({ acceptDownloads: true })).newPage(); p.setDefaultTimeout(6000);
  const errs = []; p.on('pageerror', e => errs.push(e.message));
  await p.goto(`http://localhost:${srv.address().port}/`); await p.waitForSelector('#desk iframe'); await p.waitForTimeout(500);
  const rows = () => p.$$eval('#panel .list b', l => l.map(x => x.textContent)), tab = t => p.click(`[data-tab=${t}]`), toast = () => p.textContent('#toast span');
  /* engine, straight on the sample */
  const e = await p.evaluate(async () => {
    const R = {}, T = 'OEBPS/text/', keep = async (n, b) => { const u = await b.save(); R[n] = [...new Uint8Array(await u.arrayBuffer())]; };
    let b = await makeSample(); const c1 = T + 'chapter-1.xhtml', c2 = T + 'chapter-2.xhtml';
    b.duplicate(c1); b.move([c2], -1); b.reorder([...b.ix.spine].reverse()); b.moveTo([c2], b.ix.spine[0]);
    R.first = b.ix.spine[0]; b.reorder([...b.ix.spine].reverse()); b.tocFromHeadings(2); await keep('shuffled', b);
    b = await makeSample(); const x = b.only([c1]); R.only = [x.ix.spine.length, [...x.files.keys()].some(f => /advert/.test(f)), x.ix.cover, b.ix.spine.length]; await keep('extract', x);
    b = await makeSample(); b.put(c1, b.text(c1).replace('</body>', '<h2 id="k">Next</h2><p>See <a href="#k">here</a>, <a href="chapter-2.xhtml">two</a></p><svg xmlns="http://www.w3.org/2000/svg" width="9" height="9"><rect width="9" height="9"/></svg><script>top.PWNED=1</script><img src="nope.png" onerror="top.PWNED=2" alt=""/></body>'));
    b.put(c2, b.text(c2).replace('</body>', '<p><a href="chapter-1.xhtml#k">back</a></p></body>')); b.syncProps(c1, b.chapter(c1).doc);
    R.check = b.check().map(r => r.text); R.n = b.splitAtHeadings(c1, 'h2'); R.link = /href="([^"]*#k)"/.exec(b.text(c2))[1]; R.props = [b.ix.byPath.get(c1).props, b.ix.byPath.get(T + 'chapter-1-part2.xhtml').props];
    b.repair(); R.after = b.check().filter(r => r.level !== 'note').map(r => r.text);
    b.merge([c1, T + 'chapter-1-part2.xhtml', c2]); R.merged = /href="(#k)"/.test(b.text(c1)); await keep('merged', b);
    b = await makeSample(); const v = 'width=600, height=800'; for (const f of b.ix.spine) b.put(f, b.text(f).replace('<title>', `<meta name="viewport" content="${v}"/><title>`));
    b.put(b.opf, b.text(b.opf).replace('</metadata>', '<meta property="rendition:layout">pre-paginated</meta></metadata>')); await keep('fixed', b);
    b = await makeSample(); b.put(c1, b.text(c1).replace('</body>', '<script>top.PWNED=1</script><img src="x" onerror="top.PWNED=2" alt=""/><svg xmlns="http://www.w3.org/2000/svg" onload="top.PWNED=3"/></body>')); await keep('evil', b);
    b = await makeSample(); b.files.set('META-INF/encryption.xml', '<encryption xmlns="urn:oasis:names:tc:opendocument:xmlns:container" xmlns:e="http://www.w3.org/2001/04/xmlenc#"><e:EncryptedData><e:EncryptionMethod Algorithm="http://www.w3.org/2001/04/xmlenc#aes128-cbc"/><e:CipherData><e:CipherReference URI="OEBPS/text/chapter-1.xhtml"/></e:CipherData></e:EncryptedData></encryption>'); await keep('drm', b);
    return R;
  });
  for (const n of ['shuffled', 'extract', 'merged', 'fixed', 'evil', 'drm']) fs.writeFileSync(path.join(out, n + '.epub'), Buffer.from(e[n]));
  ok(/chapter-2/.test(e.first), 'reorder and move', e.first); ok(e.only[0] === 1 && !e.only[1] && e.only[2] && e.only[3] === 6, 'save ticked pages as a new book', e.only);
  ok(e.check.some(t => /missing file/.test(t)), 'check finds a missing file', e.check); ok(e.n === 1 && e.link === 'chapter-1-part2.xhtml#k', 'links follow a split', [e.n, e.link]);
  ok(!/svg/.test(e.props[0]) && /svg/.test(e.props[1]), 'manifest properties follow the content', e.props); ok(!e.after.length, 'repair clears the errors', e.after); ok(e.merged, 'links follow a join');
  /* contents editing */
  await tab('toc'); const act = async (i, a) => { await p.click(`#panel li:nth-child(${i}) [data-a=tocedit]`); await p.selectOption('#f-do', a); await p.click('dialog button[value=ok]'); await p.waitForTimeout(250); };
  await act(4, 'in'); ok(await p.$eval('#panel li:nth-child(4)', x => x.style.marginInlineStart) === '16px', 'contents entry nests'); await act(4, 'out'); await act(2, 'del'); await act(2, 'down');
  ok((await rows()).join('|') === 'Cover|2. The logbooks|1. Low water|Join our newsletter', 'contents entries move and go', await rows());
  /* tools */
  await tab('tools'); await p.click('[data-a=c-blank]'); await p.waitForTimeout(300); ok(/1 blank page removed/.test(await toast()), 'blank pages', await toast());
  for (const a of ['c-empty', 'c-links', 'c-inline', 'c-fonts', 'c-unused']) { await p.click(`[data-a=${a}]`); await p.waitForTimeout(200); console.log('     ' + a + ':', await toast()); }
  await p.click('[data-a=c-pics]'); await p.click('dialog button[value=ok]'); await p.waitForTimeout(300); console.log('     c-pics:', await toast());
  const png = path.join(out, 'big.png'); fs.writeFileSync(png, await p.screenshot()); await tab('details');
  let [fc] = await Promise.all([p.waitForEvent('filechooser'), p.click('[data-a=cover]')]); await fc.setFiles(png); await p.waitForTimeout(500);
  await tab('tools'); await p.click('[data-a=c-shrink]'); await p.selectOption('#f-m', '800'); await p.click('dialog button[value=ok]'); await p.waitForTimeout(700); ok(/saved on 1 picture/.test(await toast()), 'pictures shrink', await toast());
  /* code view refuses broken code */
  await p.click('[data-mode=code]'); await p.waitForSelector('#code'); const good = await p.inputValue('#code'); await p.fill('#code', good + '<oops'); await p.click('#applyCode'); ok(/damaged/.test(await toast()), 'broken code is refused'); await p.fill('#code', good.replace('</body>', '<p>CODED</p></body>')); await p.click('#applyCode'); await p.click('[data-mode=edit]'); await p.waitForTimeout(500);
  const fr = () => p.frames().find(f => f.parentFrame()); ok((await fr().evaluate(() => document.body.innerText)).includes('CODED'), 'code edits show in the page');
  await p.keyboard.press('Control+z'); await p.waitForTimeout(400); ok(!(await fr().evaluate(() => document.body.innerText)).includes('CODED'), 'undo of a code edit');
  const [d] = await Promise.all([p.waitForEvent('download'), p.click('#save')]); await d.saveAs(path.join(out, 'tools.epub'));
  /* other books */
  const open = async f => { [fc] = await Promise.all([p.waitForEvent('filechooser'), p.click('#open')]); await fc.setFiles(path.join(out, f)); await p.waitForTimeout(300); if (await p.$('dialog[open]')) await p.click('dialog button[value=ok]'); await p.waitForTimeout(800); };
  await open('evil.epub'); ok(await p.evaluate(() => window.PWNED === undefined), 'scripts inside a book never run'); 
  await open('fixed.epub'); await p.click('[data-mode=pages]'); await p.waitForTimeout(600); await p.screenshot({ path: path.join(out, 'fixed.png') }); await p.click('#cutOne'); await p.waitForTimeout(400); ok((await rows()).length === 5, 'fixed-layout page removed');
  await open('drm.epub'); ok(/copy-protected/.test(await toast()), 'protected book is refused clearly', await toast());
  ok(!errs.length, 'no page errors', errs);
  await br.close(); srv.close(); process.exit(bad ? 1 : 0);
})().catch(e => { console.error(e); process.exit(1); });
