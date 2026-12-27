// Compiles one project through the app's own engine page (engine.html + bridge + worker) in
// headless Chrome, with an optional extra TEXMF tree of downloaded packages, like TexEngine does.
// Usage: node compile.mjs <BusyTeX assets dir> <driver assets dir> <project dir> <main.tex> [<extra texmf-dist dir> [<file listing the extra files to use>]]
// Prints one JSON line: {exitCode, passes, pdfBytes, fullLog, error}; writes <main>.pdf on success.
import http from 'node:http';
import zlib from 'node:zlib';
import fs from 'node:fs';
import path from 'node:path';
import { chromium } from 'playwright-core';

const [bundleDir, driverDir, projectDir, main, extraDir, extraList] = process.argv.slice(2);
const types = { '.js': 'text/javascript', '.wasm': 'application/wasm', '.html': 'text/html', '.json': 'application/json' };

function walk(dir, base = dir) {
  if (!dir || !fs.existsSync(dir)) return [];
  return fs.readdirSync(dir, { withFileTypes: true }).flatMap(e => {
    const p = path.join(dir, e.name);
    return e.isDirectory() ? walk(p, base) : [path.relative(base, p).split(path.sep).join('/')];
  }).sort();
}


function extraFiles(dir) {
  return extraList ? fs.readFileSync(extraList, 'utf8').split('\n').filter(Boolean) : walk(dir);
}

function extraBundle(dir) {
  const list = extraFiles(dir);
  let offset = 0;
  const index = list.map(p => { const size = fs.statSync(path.join(dir, p)).size; const e = [p, offset, size]; offset += size; return e; });
  const json = Buffer.from(JSON.stringify(index), 'utf8');
  const head = Buffer.alloc(4); head.writeUInt32BE(json.length, 0);
  return Buffer.concat([head, json, ...list.map(p => fs.readFileSync(path.join(dir, p)))]);
}

const server = http.createServer((req, res) => {
  const url = decodeURIComponent(req.url.split('?')[0]);
  if (url === '/extra/.bundle') { res.writeHead(200); res.end(extraBundle(extraDir)); return; }
  let file = null;
  if (url.startsWith('/assets/tex/')) {
    const name = url.slice('/assets/tex/'.length);
    file = [bundleDir, driverDir].map(d => path.join(d, name)).find(f => fs.existsSync(f) || fs.existsSync(f + '.br'));
  } else if (url.startsWith('/project/')) file = path.join(projectDir, url.slice('/project/'.length));
  else if (url.startsWith('/extra/') && extraDir) file = path.join(extraDir, url.slice('/extra/'.length));
  if (file && !fs.existsSync(file) && fs.existsSync(file + '.br')) {
    res.writeHead(200, { 'Content-Type': types[path.extname(file)] || 'application/octet-stream' });
    fs.createReadStream(file + '.br').pipe(zlib.createBrotliDecompress()).pipe(res);
    return;
  }
  if (!file || file.includes('..') || !fs.existsSync(file)) { res.writeHead(404); res.end(); return; }
  res.writeHead(200, { 'Content-Type': types[path.extname(file)] || 'application/octet-stream' });
  fs.createReadStream(file).pipe(res);
});
await new Promise(r => server.listen(0, '127.0.0.1', r));
const base = `http://127.0.0.1:${server.address().port}`;

const executablePath = process.env.CHROME_PATH || ['/usr/bin/google-chrome', '/usr/bin/chromium', '/usr/bin/chromium-browser'].find(p => fs.existsSync(p));
const browser = await chromium.launch({ executablePath });
const page = await browser.newPage();
page.on('console', m => { if (/\[host\]/.test(m.text())) process.stderr.write(m.text() + '\n'); });
await page.addInitScript(() => {
  const ev = window.__ev = { ready: 0, failed: [], chunks: [], result: null };
  window.MarkForgeEngine = {
    onReady() { ev.ready++; }, onFailed(m) { ev.failed.push(m); }, onRestarting() {}, onAlive() {},
    onPrint(m) { console.log('[host] ' + m); },
    onPdfChunk(id, i, n, b64) { ev.chunks[i] = b64; },
    onResult(id, json) { ev.result = JSON.parse(json); },
  };
});
await page.goto(base + '/assets/tex/engine.html');
const extras = extraFiles(extraDir);
const manifest = {
  main, maxPasses: 5, preamble: process.env.MF_PREAMBLE || '', stopOnMissing: process.env.MF_STOP_ON_MISSING === '1',
  // As CompileManifest.kt: everything but what TeX regenerates and this document's own PDF.
  files: walk(projectDir).filter(f => !/\.(aux|log|toc|out|blg|nav|snm|lof|lot|fls|fdb_latexmk|synctex|vrb|xdv)$/i.test(f) && f !== main.replace(/\.[^.]*$/, '.pdf') && !/(^|\/)\./.test(f))
    .map(f => ({ path: f, text: /\.(tex|bib|sty|cls|bst|def|cfg|clo|txt)$/.test(f), dir: false })),
  extras: { version: extras.length ? 'v' + extras.length + '-' + extras.join('').length : '', files: extras },
};
const out = await page.evaluate(async (m) => {
  const ev = window.__ev;
  for (let i = 0; i < 1500 && !ev.ready && !ev.failed.length; i++) await new Promise(r => setTimeout(r, 200));
  if (!ev.ready) return { exitCode: -1, error: 'engine not ready: ' + ev.failed.join('; ') };
  mfCompile(1, JSON.stringify(m));
  while (!ev.result) await new Promise(r => setTimeout(r, 200));
  return Object.assign({}, ev.result, { pdf: ev.chunks.join('') });
}, manifest);
if (out.pdf) fs.writeFileSync(path.join(projectDir, main.replace(/\.[^.]*$/, '.pdf')), Buffer.from(out.pdf, 'base64'));
delete out.pdf;
process.stdout.write(JSON.stringify(out) + '\n');
await browser.close();
server.close();
