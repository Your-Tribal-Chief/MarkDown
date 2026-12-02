// Real-compile smoke test for MarkForge's on-device LaTeX engine.
// Usage: node smoke.mjs <dir with BusyTeX assets> <dir with markforge_tex.js + pgf bundle>
// Serves exactly the files that ship in the APK and compiles test documents in headless Chrome.
import http from 'node:http';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { chromium } from 'playwright-core';

const here = path.dirname(fileURLToPath(import.meta.url));
const engineDirs = process.argv.slice(2);
const templatesDir = path.join(here, '..', '..', 'feature', 'latex', 'src', 'main', 'assets', 'templates');
const types = { '.js': 'text/javascript', '.wasm': 'application/wasm', '.html': 'text/html', '.json': 'application/json' };

const server = http.createServer((req, res) => {
  const url = decodeURIComponent(req.url.split('?')[0]);
  let file = null;
  if (url === '/smoke.html') file = path.join(here, 'smoke.html');
  else if (url.startsWith('/fixtures/')) file = path.join(here, url);
  else if (url.startsWith('/templates/')) file = path.join(templatesDir, url.slice('/templates/'.length));
  else if (url.startsWith('/engine/')) {
    const name = url.slice('/engine/'.length);
    file = engineDirs.map(d => path.join(d, name)).find(f => fs.existsSync(f));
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
  { name: 'broken (must fail with line)', fx: [['broken.tex']], main: 'broken.tex',
    check: r => r.head === null && r.errors.some(e => e.includes('broken.tex:4:')) },
];
let failed = 0;
for (const c of cases) {
  const r = await page.evaluate(([fx, main, flat]) => window.runSmoke(fx, main, flat), [c.fx, c.main, !!c.flat]);
  const ok = c.check(r);
  if (!ok) failed++;
  console.log(`${ok ? 'PASS' : 'FAIL'} ${c.name} ${JSON.stringify(r)}`);
}
await browser.close();
server.close();
process.exit(failed ? 1 : 0);
