/* Glue between the Android TexEngine (window.MarkForgeEngine) and MarkForgeTex. */
(function () {
  'use strict';
  var host = window.MarkForgeEngine;
  var tex = null;

  function say(m) { try { host.onPrint(String(m).slice(0, 400)); } catch (e) { /* ignore */ } }

  try {
    tex = new MarkForgeTex('/assets/tex/', say);
    tex.ready.then(function () { host.onReady(); }, function (e) { host.onFailed(String(e && e.message || e)); });
  } catch (e) {
    host.onFailed(String(e && e.message || e));
  }

  function url(path) { return '/project/' + path.split('/').map(encodeURIComponent).join('/'); }

  async function readFile(f) {
    if (f.dir) return { path: f.path, contents: null };
    var r = await fetch(url(f.path));
    if (!r.ok) throw new Error('Could not read ' + f.path + ' (' + r.status + ')');
    return { path: f.path, contents: f.text ? await r.text() : new Uint8Array(await r.arrayBuffer()) };
  }

  window.mfCompile = async function (jobId, manifestJson) {
    try {
      var m = JSON.parse(manifestJson);
      var files = await Promise.all(m.files.map(readFile));
      var res = await tex.compile(files, m.main, { maxPasses: m.maxPasses || 4 });
      if (res.pdf) {
        var CHUNK = 384 * 1024;
        var n = Math.ceil(res.pdf.length / CHUNK);
        for (var i = 0; i < n; i++) {
          var part = res.pdf.subarray(i * CHUNK, Math.min(res.pdf.length, (i + 1) * CHUNK));
          var s = '';
          for (var j = 0; j < part.length; j += 8192) s += String.fromCharCode.apply(null, part.subarray(j, j + 8192));
          host.onPdfChunk(jobId, i, n, btoa(s));
        }
      }
      host.onResult(jobId, JSON.stringify({
        exitCode: res.exitCode, passes: res.passes, bibtex: res.bibtex, log: res.log, fullLog: res.fullLog,
        millis: res.millis, pdfBytes: res.pdf ? res.pdf.length : 0
      }));
    } catch (e) {
      host.onResult(jobId, JSON.stringify({ exitCode: -1, error: String(e && e.message || e), log: '', fullLog: String(e && e.stack || e), passes: 0, pdfBytes: 0 }));
    }
  };
})();
