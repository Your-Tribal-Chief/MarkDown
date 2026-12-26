/* Glue between the Android TexEngine (window.MarkForgeEngine) and the TeX engine worker.
 *
 * The page itself only reads project files, forwards the worker's requests (the WebView serves
 * them from the APK and the project folder) and hands results to Android. pdfTeX runs in
 * engine_worker.js, so a compile has no time limit and can be stopped at any moment.
 *
 * Android calls: mfCompile(jobId, manifestJson), mfCancel()
 * Host callbacks: onReady(), onFailed(msg), onRestarting(), onPrint(msg),
 *                 onPdfChunk(jobId, index, total, base64), onResult(jobId, json)
 */
(function () {
  'use strict';
  var host = window.MarkForgeEngine;
  var BASE = new URL('./', location.href).href;
  var workerSource = null;
  var worker = null;
  var current = null; // {jobId} of the compile in progress
  var extrasSent = ''; // version of the downloaded packages the current worker has

  function say(m) { try { host.onPrint(String(m).slice(0, 400)); } catch (e) { /* ignore */ } }

  function url(path) { return '/project/' + path.split('/').map(encodeURIComponent).join('/'); }

  // Bytes, not text: a file in an old 8-bit encoding must reach TeX unchanged.
  async function readFile(f) {
    if (f.dir) return { path: f.path, contents: null };
    var r = await fetch(url(f.path));
    if (!r.ok) throw new Error('Could not read ' + f.path + ' (' + r.status + ')');
    return { path: f.path, contents: new Uint8Array(await r.arrayBuffer()) };
  }

  function finish(jobId, res, pdf) {
    if (pdf && pdf.length) {
      var CHUNK = 384 * 1024;
      var n = Math.ceil(pdf.length / CHUNK);
      for (var i = 0; i < n; i++) {
        var part = pdf.subarray(i * CHUNK, Math.min(pdf.length, (i + 1) * CHUNK));
        var s = '';
        for (var j = 0; j < part.length; j += 8192) s += String.fromCharCode.apply(null, part.subarray(j, j + 8192));
        host.onPdfChunk(jobId, i, n, btoa(s));
      }
    }
    host.onResult(jobId, JSON.stringify(res));
  }

  function fail(jobId, message, extra) {
    finish(jobId, Object.assign({ exitCode: -1, error: message, log: '', fullLog: message, passes: 0, pdfBytes: 0 }, extra || {}), null);
  }

  function start() {
    var w = new Worker(URL.createObjectURL(new Blob([workerSource], { type: 'text/javascript' })));
    worker = w;
    extrasSent = '';
    w.onmessage = function (e) {
      if (w !== worker) return; // a stopped worker's late messages
      var m = e.data;
      if (m.type === 'fetch') {
        fetch(m.url).then(function (r) {
          return r.arrayBuffer().then(function (body) {
            w.postMessage({ type: 'fetched', id: m.id, url: m.url, status: r.status, contentType: r.headers.get('Content-Type') || '', body: body }, [body]);
          });
        }).catch(function (err) {
          w.postMessage({ type: 'fetched', id: m.id, error: String(err && err.message || err) });
        });
      } else if (m.type === 'print') {
        say(m.text);
      } else if (m.type === 'ready') {
        host.onReady();
      } else if (m.type === 'failed') {
        host.onFailed(m.message);
      } else if (m.type === 'result') {
        var job = current;
        current = null;
        if (job && job.jobId === m.jobId) finish(m.jobId, m.res, m.pdf);
        if (m.res && m.res.fatal) restart();
      }
    };
    w.onerror = function (e) {
      if (w !== worker) return;
      var msg = String(e && e.message || 'the engine stopped');
      e.preventDefault && e.preventDefault();
      if (current) {
        var job = current;
        current = null;
        fail(job.jobId, 'The TeX engine stopped: ' + msg + '. It is restarting; compile again.');
      } else {
        host.onFailed(msg);
      }
      restart();
    };
    w.postMessage({ type: 'init', base: BASE });
  }

  function restart() {
    if (!workerSource) return;
    if (worker) worker.terminate();
    worker = null;
    try { host.onRestarting(); } catch (e) { /* ignore */ }
    start();
  }

  window.mfCompile = async function (jobId, manifestJson) {
    if (current) {
      fail(jobId, 'Another compile is still running.');
      return;
    }
    current = { jobId: jobId };
    try {
      var m = JSON.parse(manifestJson);
      var files = await Promise.all(m.files.map(readFile));
      if (!current || current.jobId !== jobId) return; // stopped while reading
      // Packages downloaded on the phone: sent to the worker once per set (they can be large).
      var ex = m.extras || { version: '', files: [] };
      if (ex.version !== extrasSent) {
        // One request for all of them: [u32 index length][index JSON [[path, offset, size]…]][bytes]
        var r = await fetch('/extra/.bundle');
        if (!r.ok) throw new Error('Could not read the downloaded packages (' + r.status + ')');
        var buf = await r.arrayBuffer();
        var n = new DataView(buf).getUint32(0, false);
        var index = JSON.parse(new TextDecoder().decode(new Uint8Array(buf, 4, n)));
        if (!current || current.jobId !== jobId) return;
        worker.postMessage({ type: 'extras', version: ex.version, index: index, base: 4 + n, buffer: buf }, [buf]);
        extrasSent = ex.version;
      }
      var transfer = files.filter(function (f) { return f.contents instanceof Uint8Array; }).map(function (f) { return f.contents.buffer; });
      worker.postMessage({ type: 'compile', jobId: jobId, files: files, main: m.main, maxPasses: m.maxPasses, preamble: m.preamble || '', stopOnMissing: !!m.stopOnMissing }, transfer);
    } catch (e) {
      if (current && current.jobId === jobId) current = null;
      fail(jobId, String(e && e.message || e));
    }
  };

  /** Stops the compile in progress (if any) at once and starts a fresh engine. */
  window.mfCancel = function () {
    var job = current;
    current = null;
    if (job) fail(job.jobId, 'Compilation stopped.', { stopped: true });
    restart();
  };

  fetch(BASE + 'engine_worker.js').then(function (r) {
    if (!r.ok) throw new Error('engine_worker.js: ' + r.status);
    return r.text();
  }).then(function (text) {
    workerSource = text;
    start();
  }).catch(function (e) {
    host.onFailed(String(e && e.message || e));
  });
})();
