// Real-compile smoke test for MarkForge's on-device LaTeX engine.
// Usage: node smoke.mjs <dir with BusyTeX assets> <dir with markforge_tex.js + pgf bundle>
// Serves exactly the files that ship in the APK and compiles test documents in headless Chrome.
import http from 'node:http';
import zlib from 'node:zlib';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { chromium } from 'playwright-core';

const here = path.dirname(fileURLToPath(import.meta.url));
const engineDirs = process.argv.slice(2);
const templatesDir = path.join(here, '..', '..', 'feature', 'latex', 'src', 'main', 'assets', 'templates');
const types = { '.js': 'text/javascript', '.wasm': 'application/wasm', '.html': 'text/html', '.json': 'application/json' };
const fixturesDir = path.join(here, 'fixtures');

function walk(dir, base = dir) {
  if (!dir || !fs.existsSync(dir)) return [];
  return fs.readdirSync(dir, { withFileTypes: true }).flatMap(e => {
    const p = path.join(dir, e.name);
    return e.isDirectory() ? walk(p, base) : [path.relative(base, p).split(path.sep).join('/')];
  }).sort();
}

function extraBundle(dir) {
  const list = walk(dir);
  let offset = 0;
  const index = list.map(p => { const size = fs.statSync(path.join(dir, p)).size; const e = [p, offset, size]; offset += size; return e; });
  const json = Buffer.from(JSON.stringify(index), 'utf8');
  const head = Buffer.alloc(4); head.writeUInt32BE(json.length, 0);
  return Buffer.concat([head, json, ...list.map(p => fs.readFileSync(path.join(dir, p)))]);
}

/** File name -> how many more requests for it hang half way. */
const stall = new Map();

const server = http.createServer((req, res) => {
  const url = decodeURIComponent(req.url.split('?')[0]);
  if (url === '/extra/.bundle') { res.writeHead(200); res.end(extraBundle(path.join(fixturesDir, 'extra'))); return; }
  let file = null;
  if (url === '/smoke.html') file = path.join(here, 'smoke.html');
  else if (url.startsWith('/fixtures/')) file = path.join(here, url);
  else if (url.startsWith('/templates/')) file = path.join(templatesDir, url.slice('/templates/'.length));
  else if (url.startsWith('/engine/') || url.startsWith('/assets/tex/')) {
    // /assets/tex/ is where the app's WebView serves the engine from (engine.html and the worker).
    const name = url.slice(url.startsWith('/engine/') ? '/engine/'.length : '/assets/tex/'.length);
    file = engineDirs.map(d => path.join(d, name)).find(f => fs.existsSync(f) || fs.existsSync(f + '.br'));
  } else if (url.startsWith('/project/')) file = path.join(fixturesDir, url.slice('/project/'.length));
  else if (url.startsWith('/extra/')) file = path.join(fixturesDir, 'extra', url.slice('/extra/'.length));
  // The engine and TeX Live packages ship Brotli-compressed (<name>.br); the app decompresses
  // them while serving them (TexEngine.AssetHandler), and so does this server.
  const stalls = file ? stall.get(path.basename(file)) || 0 : 0;
  if (stalls > 0) {
    // A response that stops half way without an error, as seen on a phone.
    stall.set(path.basename(file), stalls - 1);
    const data = fs.existsSync(file) ? fs.readFileSync(file) : zlib.brotliDecompressSync(fs.readFileSync(file + '.br'));
    res.writeHead(200, { 'Content-Type': types[path.extname(file)] || 'application/octet-stream' });
    res.write(data.subarray(0, data.length >> 1));
    return;
  }
  if (file && !fs.existsSync(file) && fs.existsSync(file + '.br')) {
    res.writeHead(200, { 'Content-Type': types[path.extname(file)] || 'application/octet-stream' });
    fs.createReadStream(file + '.br').pipe(zlib.createBrotliDecompress()).pipe(res);
    return;
  }
  if (!file || !fs.existsSync(file) || file.includes('..')) { res.writeHead(404); res.end(); return; }
  res.writeHead(200, { 'Content-Type': types[path.extname(file)] || 'application/octet-stream' });
  fs.createReadStream(file).pipe(res);
});
await new Promise(r => server.listen(0, '127.0.0.1', r));
const base = `http://127.0.0.1:${server.address().port}`;

const executablePath = process.env.CHROME_PATH || ['/usr/bin/google-chrome', '/usr/bin/chromium', '/usr/bin/chromium-browser'].find(p => fs.existsSync(p));
const browser = await chromium.launch({ executablePath });
const page = await browser.newPage();
page.on('console', m => { if (/\[tex\] (pass|retrying)/.test(m.text())) console.log('   ', m.text()); });
await page.goto(base + '/smoke.html');

const cases = [
  { name: 'article+bibtex+tikz+image', fx: [['main.tex'], ['refs.bib'], ['images/gradient.png', true]], main: 'main.tex',
    check: r => r.head === '%PDF-' && r.bibtex && r.passes >= 2 && !r.undefinedRefs },
  { name: 'beamer', fx: [['slides.tex']], main: 'slides.tex', check: r => r.head === '%PDF-' },
  { name: 'common packages (siunitx, tcolorbox, algorithms, cleveref, microtype, natbib…)', fx: [['packages.tex']], main: 'packages.tex',
    check: r => r.head === '%PDF-' && !r.undefinedRefs },
  ...fs.readdirSync(templatesDir).sort().map(t => ({
    name: `template ${t}`,
    fx: fs.readdirSync(path.join(templatesDir, t)).map(f => ['../templates/' + t + '/' + f]),
    main: 'main.tex',
    flat: true,
    check: r => r.head === '%PDF-' && r.errors.length === 0,
  })),
  // Like Overleaf: an error doesn't cost the PDF, and is reported with its line.
  { name: 'broken (PDF anyway, error with line)', fx: [['broken.tex']], main: 'broken.tex',
    check: r => r.head === '%PDF-' && r.errors.some(e => e.includes('broken.tex:4:')) },
  { name: 'hard (byte order mark, glossary, index, minted, Courier and other /texmf fonts, a missing image)', fx: [['hard.tex'], ['refs.bib']], main: 'hard.tex',
    check: r => r.head === '%PDF-' && r.bibtex && r.passes >= 2 && r.errors.length === 1 && r.errors[0].includes('nope.png') },
];
let failed = 0;
for (const c of cases) {
  const r = await page.evaluate(([fx, main, flat]) => window.runSmoke(fx, main, flat), [c.fx, c.main, !!c.flat]);
  const ok = c.check(r);
  if (!ok) failed++;
  console.log(`${ok ? 'PASS' : 'FAIL'} ${c.name} ${JSON.stringify(r)}`);
}

// The app's own path: engine.html + engine_bridge.js + engine_worker.js, with a stand-in for the
// Android host (window.MarkForgeEngine). Project files come from /project/ as in the WebView.
const app = await browser.newPage();
app.on('console', m => { if (/large document|retrying/.test(m.text())) console.log('   ', m.text()); });
await app.addInitScript(() => {
  const ev = window.__ev = { ready: 0, restarting: 0, failed: [], prints: [], chunks: {}, results: {} };
  window.MarkForgeEngine = {
    onReady() { ev.ready++; },
    onFailed(m) { ev.failed.push(m); },
    onRestarting() { ev.restarting++; }, onAlive() {},
    onPrint(m) { ev.prints.push(m); if (/large document|retrying/.test(m)) console.log('[host] ' + m); },
    onPdfChunk(id, i, n, b64) { (ev.chunks[id] = ev.chunks[id] || [])[i] = b64; },
    onResult(id, json) { ev.results[id] = JSON.parse(json); },
  };
  window.__waitReady = async (n, ms) => {
    const end = Date.now() + ms;
    while (ev.ready < n && Date.now() < end) await new Promise(r => setTimeout(r, 200));
    return ev.ready >= n;
  };
  window.__run = async (id, manifest, cancelAfterMs) => {
    mfCompile(id, JSON.stringify(manifest));
    if (cancelAfterMs) { await new Promise(r => setTimeout(r, cancelAfterMs)); mfCancel(); }
    while (!ev.results[id]) await new Promise(r => setTimeout(r, 200));
    const res = ev.results[id];
    const pdf = (ev.chunks[id] || []).map(b => atob(b)).join('');
    return { head: pdf.slice(0, 5) || null, size: pdf.length, pdfBytes: res.pdfBytes, exit: res.exitCode, passes: res.passes,
      tier: res.limitsTier || 0, stopped: !!res.stopped, error: res.error || null, millis: res.millis,
      errors: (res.log || '').split('\n').filter(l => /^!|\.tex:\d+:/.test(l)).slice(0, 3) };
  };
});
await app.goto(base + '/assets/tex/engine.html');
const appCases = [
  { name: 'app engine (worker): article+bibtex+tikz+image', id: 1,
    manifest: { main: 'main.tex', maxPasses: 4, files: [
      { path: 'main.tex', text: true }, { path: 'refs.bib', text: true }, { path: 'images', dir: true }, { path: 'images/gradient.png', text: false }] },
    check: r => r.head === '%PDF-' && r.size === r.pdfBytes && r.passes >= 2 },
  { name: 'app engine (worker): large document gets more TeX memory', id: 2,
    manifest: { main: 'large.tex', maxPasses: 4, files: [{ path: 'large.tex', text: true }] },
    check: r => r.head === '%PDF-' && r.tier >= 1 },
  { name: 'app engine (worker): Stop interrupts a compile that never ends', id: 3, cancelAfterMs: 8000,
    manifest: { main: 'forever.tex', maxPasses: 4, files: [{ path: 'forever.tex', text: true }] },
    check: r => r.stopped && r.head === null },
  { name: 'app engine (worker): a downloaded package (extra TEXMF tree) is found', id: 5, waitReady: 2,
    manifest: { main: 'uses-extra.tex', maxPasses: 4, files: [{ path: 'uses-extra.tex', text: true }],
      extras: { version: 'test-1', files: ['tex/latex/mfextra/mfextra.cls'] } },
    check: r => r.head === '%PDF-' },
  { name: 'app engine (worker): more downloaded packages are added to the same engine', id: 6, waitReady: 2,
    manifest: { main: 'uses-extra.tex', maxPasses: 4, files: [{ path: 'uses-extra.tex', text: true }],
      extras: { version: 'test-2', files: ['tex/latex/mfextra/mfextra.cls'] } },
    check: r => r.head === '%PDF-' },
  { name: 'app engine (worker): compiles again after Stop', id: 4, waitReady: 2,
    manifest: { main: 'main.tex', maxPasses: 4, files: [
      { path: 'main.tex', text: true }, { path: 'refs.bib', text: true }, { path: 'images', dir: true }, { path: 'images/gradient.png', text: false }] },
    check: r => r.head === '%PDF-' },
];
for (const c of appCases) {
  const ready = await app.evaluate(([n]) => window.__waitReady(n, 300000), [c.waitReady || 1]);
  const started = Date.now();
  const r = ready ? await app.evaluate(([id, m, ms]) => window.__run(id, m, ms), [c.id, c.manifest, c.cancelAfterMs || 0])
    : { error: 'engine never became ready', failed: await app.evaluate(() => window.__ev.failed) };
  r.wall = Date.now() - started;
  const ok = ready && c.check(r) && (!c.cancelAfterMs || r.wall < c.cancelAfterMs + 5000);
  if (!ok) failed++;
  console.log(`${ok ? 'PASS' : 'FAIL'} ${c.name} ${JSON.stringify(r)}`);
}
// Reads that stall while the engine starts are given up and repeated.
{
  const names = ['engine_worker.js', 'busytex.wasm', 'texlive-basic.data', 'pgf.bundle'];
  names.forEach(n => stall.set(n, 2));
  const page2 = await browser.newPage();
  await page2.addInitScript(() => {
    const ev = window.__ev = { ready: 0, failed: [], again: 0 };
    window.__mfStallMs = 1500;
    window.MarkForgeEngine = {
      onReady() { ev.ready++; }, onFailed(m) { ev.failed.push(m); }, onRestarting() {}, onAlive() {},
      onPrint(m) { if (/^reading .* again/.test(m)) ev.again++; }, onPdfChunk() {}, onResult() {},
    };
  });
  await page2.goto(base + '/assets/tex/engine.html');
  const r = await page2.evaluate(async () => {
    for (let i = 0; i < 600 && !window.__ev.ready && !window.__ev.failed.length; i++) await new Promise(r => setTimeout(r, 200));
    return window.__ev;
  });
  const ok = r.ready === 1 && r.again >= 2 * names.length;
  if (!ok) failed++;
  console.log(`${ok ? 'PASS' : 'FAIL'} app engine (worker): starts although reads stall ${JSON.stringify(r)}`);
}
await browser.close();
server.close();
process.exit(failed ? 1 : 0);
