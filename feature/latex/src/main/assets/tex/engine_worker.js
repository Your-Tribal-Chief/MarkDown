/* MarkForge TeX engine worker.
 *
 * pdfTeX runs here, in a Web Worker, instead of on the page's main thread:
 *  - a compile can run as long as it needs (large books, TikZ-heavy decks) without freezing the
 *    WebView renderer that the app's other WebViews share;
 *  - Stop works at once: the page terminates this worker, even in the middle of a pass or in a
 *    document that loops forever, and starts a fresh one;
 *  - if a huge document exhausts WebAssembly memory, only this worker dies, not the renderer.
 *
 * The worker is started from a blob: URL, so every request it makes (scripts, the .wasm, TeX Live
 * data packages, PGF) is forwarded to the page, whose requests Android's WebViewAssetLoader serves
 * from the APK. Nothing reaches the network.
 *
 * Messages in:  {type:'init', base}  {type:'compile', jobId, files, main, maxPasses}  {type:'fetched', ...}
 * Messages out: {type:'ready'} {type:'failed', message} {type:'print', text} {type:'fetch', id, url}
 *               {type:'result', jobId, res, pdf}
 */
'use strict';

var BASE = '';
var nextFetch = 0;
var fetches = {};
var tex = null;
var started = null; // resolves when the engine is ready (or failed to start)
var extrasSet = Promise.resolve(); // resolves when the latest downloaded packages are handed over

function say(text) { postMessage({ type: 'print', text: String(text).slice(0, 400) }); }

// fetch() through the page. Relative URLs resolve against the engine's asset folder.
self.fetch = function (input) {
  var url = new URL(typeof input === 'string' ? input : input.url, BASE).href;
  return new Promise(function (resolve, reject) {
    var id = ++nextFetch;
    fetches[id] = { resolve: resolve, reject: function (e) { say('fetch failed: ' + url + ': ' + (e && e.message || e)); reject(e); } };
    postMessage({ type: 'fetch', id: id, url: url });
  });
};

// TeX Live data packages (tens of MB each) as plain ArrayBuffers, fetched once per worker: an
// engine reload (more packages, more memory) reuses them instead of fetching, decompressing and
// holding a second copy. The package loaders (trim_bundle.py) call this.
var buffers = {};
// One package at a time: six large packages decompressed and held at once can exhaust a phone's
// memory or stall the WebView; one after the other takes about as long on a phone's few cores.
var queue = Promise.resolve();
var PACKAGE_TIMEOUT_MS = 180000;
function fetchBufferOnce(url) {
  return new Promise(function (resolve, reject) {
    var id = ++nextFetch;
    var timer = setTimeout(function () {
      if (!fetches[id]) return;
      delete fetches[id];
      reject(new Error('timed out reading ' + url));
    }, PACKAGE_TIMEOUT_MS);
    fetches[id] = {
      raw: true,
      resolve: function (b) { clearTimeout(timer); resolve(b); },
      reject: function (e) { clearTimeout(timer); reject(e); },
    };
    postMessage({ type: 'fetch', id: id, url: url });
  });
}
function fetchBuffer(url) {
  var name = url.split('/').pop();
  var started = Date.now();
  say('loading ' + name);
  return fetchBufferOnce(url).catch(function (e) {
    say('retrying ' + name + ' after: ' + (e && e.message || e));
    return fetchBufferOnce(url);
  }).then(function (b) {
    say('loaded ' + name + ' (' + Math.round(b.byteLength / 1e6) + ' MB, ' + (Date.now() - started) + ' ms)');
    return b;
  }, function (e) {
    say('fetch failed: ' + url + ': ' + (e && e.message || e));
    throw e;
  });
}
self.mfFetchBuffer = function (input) {
  var url = new URL(input, BASE).href;
  if (!buffers[url]) {
    var p = queue.then(function () { return fetchBuffer(url); });
    queue = p.catch(function () {});
    buffers[url] = p;
    p.catch(function () { delete buffers[url]; });
  }
  return buffers[url];
};

// Scripts (BusyTeX, its data package loaders, the driver) are fetched as text and run with
// importScripts() from a blob: URL, which is what a <script> tag would do on the page.
function loadScript(src) {
  return self.fetch(src).then(function (r) {
    if (!r.ok) throw new Error('Could not load ' + src + ' (' + r.status + ')');
    return r.text();
  }).then(function (text) {
    var url = URL.createObjectURL(new Blob([text + '\n//# sourceURL=' + src], { type: 'text/javascript' }));
    try { importScripts(url); } finally { URL.revokeObjectURL(url); }
  });
}

async function init(base) {
  BASE = base;
  try {
    await loadScript('busytex_pipeline.js');
    await loadScript('markforge_tex.js');
    var engine = new self.MarkForgeTex(BASE, say, loadScript);
    await engine.ready;
    tex = engine;
    postMessage({ type: 'ready' });
  } catch (e) {
    postMessage({ type: 'failed', message: String(e && e.message || e) });
  }
}

async function compile(m) {
  try {
    // A compile can arrive while a restarted engine is still loading: wait for it.
    await started;
    await extrasSet;
    if (!tex) throw new Error('The TeX engine failed to start.');
    var res = await tex.compile(m.files, m.main, { maxPasses: m.maxPasses, preamble: m.preamble || '', stopOnMissing: !!m.stopOnMissing });
    var pdf = res.pdf || null;
    postMessage({
      type: 'result', jobId: m.jobId, pdf: pdf,
      res: {
        exitCode: res.exitCode, passes: res.passes, bibtex: res.bibtex, log: res.log, fullLog: res.fullLog,
        millis: res.millis, pdfBytes: pdf ? pdf.length : 0, limitsTier: res.limitsTier || 0,
        stoppedOnMissing: !!res.stoppedOnMissing
      }
    }, pdf ? [pdf.buffer] : []);
  } catch (e) {
    var msg = String(e && e.message || e);
    if (e instanceof RangeError || /memory/i.test(msg)) msg = 'The TeX engine ran out of memory: ' + msg;
    postMessage({
      type: 'result', jobId: m.jobId, pdf: null,
      // fatal: the engine's state can't be trusted after this; the page starts a fresh worker.
      res: { exitCode: -1, error: msg, log: '', fullLog: String(e && e.stack || e), passes: 0, pdfBytes: 0, fatal: true }
    });
  }
}

self.onmessage = function (e) {
  var m = e.data;
  if (m.type === 'fetched') {
    var f = fetches[m.id];
    delete fetches[m.id];
    if (!f) return;
    if (m.error) f.reject(new Error(m.error));
    else if (f.raw) {
      if (m.status !== 200) f.reject(new Error(m.status + ' : ' + m.url));
      else f.resolve(m.body);
    } else f.resolve(new Response(m.body, { status: m.status, headers: { 'Content-Type': m.contentType || 'application/octet-stream' } }));
  } else if (m.type === 'init') {
    started = init(m.base);
  } else if (m.type === 'extras') {
    var bytes = new Uint8Array(m.buffer);
    var files = m.index.map(function (e) { return { path: e[0], contents: bytes.subarray(m.base + e[1], m.base + e[1] + e[2]) }; });
    extrasSet = (started || Promise.resolve()).then(function () { if (tex) tex.setExtras(files, m.version); });
  } else if (m.type === 'compile') {
    compile(m);
  }
};
