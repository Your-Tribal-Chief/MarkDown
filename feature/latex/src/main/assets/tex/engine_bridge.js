/* Glue between the Android TexEngine (window.MarkForgeEngine) and the TeX engine worker.
 *
 * The page itself only reads project files, forwards the worker's requests (the WebView serves
 * them from the APK and the project folder) and hands results to Android. pdfTeX runs in
 * engine_worker.js, so a compile has no time limit and can be stopped at any moment.
 *
 * Android calls: mfCompile(jobId, manifestJson), mfCancel()
 * Host callbacks: onReady(), onFailed(msg), onRestarting(), onPrint(msg),
 *                 onAlive() every few seconds while the page works,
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

  // Reading an asset can stall for good: on a busy phone the WebView sometimes stops delivering a
  // large response half way, without an error, and the engine would stay at "Starting" forever. So
  // responses are read piece by piece, and one that brings nothing for STALL_MS is given up and
  // requested again.
  var STALL_MS = window.__mfStallMs || 15000;
  var TRIES = 6;

  async function readOnce(address) {
    var aborter = new AbortController(), timer = null, reader = null;
    var stalled = new Promise(function (resolve, reject) {
      timer = { set: function () {
        clearTimeout(timer.id);
        timer.id = setTimeout(function () { reject(new Error('stalled')); }, STALL_MS);
      } };
    });
    stalled.catch(function () {});
    timer.set();
    try {
      var r = await Promise.race([fetch(address, { signal: aborter.signal }), stalled]);
      var size = +r.headers.get('X-MF-Size') || 0;
      // With the size known the bytes go straight into place; pieces joined later need twice the memory.
      var whole = size ? new Uint8Array(size) : null, parts = [], at = 0;
      reader = r.body ? r.body.getReader() : null;
      while (reader) {
        timer.set();
        var step = await Promise.race([reader.read(), stalled]);
        if (step.done) break;
        if (whole && at + step.value.length <= size) whole.set(step.value, at);
        else {
          if (whole) { parts = [whole.slice(0, at)]; whole = null; }
          parts.push(step.value);
        }
        at += step.value.length;
      }
      if (size && at !== size) throw new Error('got ' + at + ' of ' + size + ' bytes');
      if (!whole) {
        whole = new Uint8Array(at);
        for (var i = 0, o = 0; i < parts.length; o += parts[i].length, i++) whole.set(parts[i], o);
      }
      return { ok: r.ok, status: r.status, type: r.headers.get('Content-Type') || '', body: whole.buffer };
    } catch (e) {
      try { aborter.abort(); } catch (x) { /* already over */ }
      throw e;
    } finally {
      clearTimeout(timer.id);
    }
  }

  async function read(address) {
    for (var n = 1; ; n++) {
      try {
        return await readOnce(address);
      } catch (e) {
        if (n >= TRIES) throw e;
        say('reading ' + address.split('/').pop() + ' again (' + (e && e.message || e) + ', try ' + (n + 1) + ')');
      }
    }
  }

  setInterval(function () { try { host.onAlive(); } catch (e) { /* older host */ } }, 3000);

  function url(path) { return '/project/' + path.split('/').map(encodeURIComponent).join('/'); }

  // Bytes, not text: a file in an old 8-bit encoding must reach TeX unchanged.
  async function readFile(f) {
    if (f.dir) return { path: f.path, contents: null };
    var r = await read(url(f.path));
    if (!r.ok) throw new Error('Could not read ' + f.path + ' (' + r.status + ')');
    return { path: f.path, contents: new Uint8Array(r.body) };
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
        read(m.url).then(function (r) {
          w.postMessage({ type: 'fetched', id: m.id, url: m.url, status: r.status, contentType: r.type, body: r.body }, [r.body]);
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
      // A few at a time: a project can hold hundreds of images.
      var files = new Array(m.files.length), next = 0;
      await Promise.all([0, 1, 2, 3, 4, 5].map(async function () {
        for (var i = next++; i < m.files.length; i = next++) files[i] = await readFile(m.files[i]);
      }));
      if (!current || current.jobId !== jobId) return; // stopped while reading
      // Packages downloaded on the phone: sent to the worker once per set (they can be large).
      var ex = m.extras || { version: '', files: [] };
      if (ex.version !== extrasSent) {
        // One request for all of them: [u32 index length][index JSON [[path, offset, size]…]][bytes]
        var r = await read('/extra/.bundle');
        if (!r.ok) throw new Error('Could not read the downloaded packages (' + r.status + ')');
        var buf = r.body;
        var n = new DataView(buf).getUint32(0, false);
        var index = JSON.parse(new TextDecoder().decode(new Uint8Array(buf, 4, n)));
        if (!current || current.jobId !== jobId) return;
        worker.postMessage({ type: 'extras', version: ex.version, index: index, base: 4 + n, buffer: buf }, [buf]);
        extrasSent = ex.version;
      }
      var transfer = files.filter(function (f) { return f.contents instanceof Uint8Array; }).map(function (f) { return f.contents.buffer; });
      worker.postMessage({ type: 'compile', jobId: jobId, files: files, main: m.main, maxPasses: m.maxPasses, preamble: m.preamble || '', stopOnMissing: !!m.stopOnMissing }, transfer);
    } catch (e) {
      if (!current || current.jobId !== jobId) return; // stopped meanwhile, already answered
      current = null;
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

  read(BASE + 'engine_worker.js').then(function (r) {
    if (!r.ok) throw new Error('engine_worker.js: ' + r.status);
    return new TextDecoder().decode(r.body);
  }).then(function (text) {
    workerSource = text;
    start();
  }).catch(function (e) {
    host.onFailed(String(e && e.message || e));
  });
})();
