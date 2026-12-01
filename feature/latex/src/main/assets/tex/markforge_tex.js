/* MarkForge on-device LaTeX driver.
 *
 * Runs the real TeX Live pdfTeX + bibtex8 (BusyTeX WebAssembly build) on the phone's CPU.
 * BusyTeX's own pipeline runs pdflatex only once when there's no bibliography, so cross
 * references and the table of contents would never resolve. This driver reuses BusyTeX's
 * module loader and package resolver but runs its own pass loop:
 *     pdflatex -> [bibtex8 -> pdflatex] -> pdflatex ... until TeX stops asking for a rerun.
 */
(function () {
  'use strict';

  var DATA_PACKAGES = [
    'texlive-basic',
    'ubuntu-texlive-latex-base',
    'ubuntu-texlive-latex-recommended',
    'ubuntu-texlive-fonts-recommended',
    'ubuntu-texlive-science',
    'ubuntu-texlive-latex-extra'
  ];
  var RERUN = /(Rerun to get|Label\(s\) may have changed|Please rerun LaTeX|Rerun LaTeX|has changed\. Rerun|No file [^\n]*\.(toc|aux|lof|lot|out|bbl)\b)/;
  var CITES = /\\(cite[a-zA-Z]*|nocite|bibliography|addbibresource)\s*[\[{]/;

  var PGF_ROOT = '/pgf';
  var NOT_FOUND = /File `([^']+)' not found/;

  function MarkForgeTex(base, print) {
    this.base = base || '';
    this.print = print || function () {};
    var pkgs = DATA_PACKAGES.map(function (p) { return this.base + p + '.js'; }, this);
    // PGF/TikZ (and so Beamer) isn't in BusyTeX's data packages; MarkForge bundles it and
    // mounts it as an extra TEXMF tree at /pgf/texmf-dist.
    this.pipeline = new BusytexPipeline(
      this.base + 'busytex.js', this.base + 'busytex.wasm',
      pkgs, [pkgs[0]], [PGF_ROOT],
      this.print, function () {}, true, BusytexPipeline.ScriptLoaderDocument);
    this.pgf = this.loadPgf();
    this.ready = Promise.all([this.pipeline.Module, this.pgf]);
  }

  MarkForgeTex.prototype.loadPgf = function () {
    var self = this;
    return Promise.all([
      fetch(this.base + 'pgf.index.json').then(function (r) { return r.json(); }),
      fetch(this.base + 'pgf.bundle').then(function (r) { return r.arrayBuffer(); })
    ]).then(function (res) {
      self.pgfIndex = res[0];
      self.pgfBlob = new Uint8Array(res[1]);
      self.pgfProvides = new Set(self.pgfIndex
        .map(function (e) { return e[0]; })
        .filter(function (p) { return /\.sty$/.test(p); })
        .map(function (p) { return p.split('/').pop().replace(/\.sty$/, '').toLowerCase(); }));
    });
  };

  MarkForgeTex.prototype.mountPgf = function (Module) {
    if (Module.__mfPgfMounted) return;
    var FS = Module.FS, PATH = Module.PATH, p = this.pipeline, blob = this.pgfBlob;
    var dirs = new Set(['/']);
    this.pgfIndex.forEach(function (e) {
      var abs = PGF_ROOT + '/texmf-dist/' + e[0];
      p.mkdir_p(FS, PATH, PATH.dirname(abs), dirs);
      FS.writeFile(abs, blob.subarray(e[1], e[1] + e[2]));
    });
    Module.__mfPgfMounted = true;
  };

  function exists(FS, path) {
    try { return FS.analyzePath(path).exists; } catch (e) { return false; }
  }
  function readText(FS, path) {
    return exists(FS, path) ? FS.readFile(path, { encoding: 'utf8' }) : '';
  }

  /**
   * files: [{path, contents}] where contents is a string (text) or Uint8Array (binary) or null (directory).
   * Returns {pdf: Uint8Array|null, exitCode, passes, bibtex, log, fullLog, millis, dataPackages}.
   */
  MarkForgeTex.prototype.compile = async function (files, mainTex, opts) {
    opts = opts || {};
    var maxPasses = opts.maxPasses || 4;
    var started = Date.now();
    var p = this.pipeline;
    await this.pgf;
    var pgfProvides = this.pgfProvides;

    var resolved = await p.data_package_resolver.resolve(files, mainTex, null);
    var entries = Object.keys(resolved).map(function (k) { return [k, resolved[k]]; });
    var used = Array.from(new Set(entries.filter(function (e) { return e[1].used && e[1].source && e[1].source !== 'local'; })
      .map(function (e) { return e[1].source; }))).sort();
    var unresolved = entries.filter(function (e) {
      return e[1].used && e[1].source == null && !pgfProvides.has(String(e[0]).toLowerCase());
    }).map(function (e) { return e[0]; });
    var all = p.data_package_resolver.data_packages_js.slice();
    if (unresolved.length > 0 || opts.allPackages) used = all;
    var result = await this.runPasses(files, mainTex, used, maxPasses);
    // The quick resolver only reads \usepackage lines; a class or \input'd file it missed shows up
    // as "File `x' not found". Retry once with every bundled data package before giving up.
    if (!result.pdf && NOT_FOUND.test(result.log) && used.length < all.length) {
      this.print('retrying with all TeX Live data packages: ' + (NOT_FOUND.exec(result.log) || [])[1]);
      result = await this.runPasses(files, mainTex, all, maxPasses);
    }
    result.millis = Date.now() - started;
    return result;
  };

  MarkForgeTex.prototype.runPasses = async function (files, mainTex, used, maxPasses) {
    var p = this.pipeline;
    p.Module = p.reload_module_if_needed(p.Module == null, p.env, p.project_dir, used);
    var Module = await p.Module;
    var FS = Module.FS, PATH = Module.PATH;
    this.mountPgf(Module);

    if (FS.analyzePath(p.project_dir).object.mount.mountpoint === p.project_dir) FS.unmount(p.project_dir);
    FS.mount(FS.filesystems.MEMFS, {}, p.project_dir);
    var dirs = new Set(['/', p.project_dir]);
    files.slice().sort(function (a, b) { return a.path < b.path ? -1 : 1; }).forEach(function (f) {
      var abs = PATH.join(p.project_dir, f.path);
      if (f.contents == null) { p.mkdir_p(FS, PATH, abs, dirs); return; }
      p.mkdir_p(FS, PATH, PATH.dirname(abs), dirs);
      FS.writeFile(abs, f.contents);
    });
    FS.chdir(PATH.join(p.project_dir, PATH.dirname(mainTex)));

    var texName = PATH.basename(mainTex);
    var stem = texName.replace(/\.tex$/, '');
    var memHeader = Uint8Array.from(Module.HEAPU8.slice(0, p.mem_header_size));
    var run = function (cmd) {
      // Emscripten's callMain() prepends the program name to the array it is given, so a reused
      // array would make the 2nd pass run "busytex /bin/busytex pdflatex ..." and exit 1. Copy it.
      var r = Module.callMainWithRedirects(cmd.slice(), false);
      // BusyTeX's applets aren't re-entrant: restore pristine memory after every run.
      Module.HEAPU8.fill(0);
      Module.HEAPU8.set(memHeader);
      return r;
    };
    var pdflatex = ['pdflatex', '--no-shell-escape', '--interaction=nonstopmode', '--halt-on-error',
      '--file-line-error', '--output-format=pdf', '--fmt', p.fmt.pdftex, texName];

    var wantBib = files.some(function (f) { return /\.(tex|ltx)$/.test(f.path) && typeof f.contents === 'string' && CITES.test(f.contents); });
    var passes = 0, bibtexRan = false, exitCode = 0, log = '', fullLog = [];
    while (passes < maxPasses) {
      p.remove(FS, stem + '.log');
      var r = run(pdflatex);
      passes++;
      log = readText(FS, stem + '.log');
      exitCode = r.exit_code;
      fullLog.push('=== pdflatex pass ' + passes + ' (exit ' + exitCode + ') ===\n' + log);
      if (!log && (r.stdout || r.stderr)) {
        // The engine stopped before writing a .log; keep what it printed.
        log = (r.stdout || '') + (r.stderr ? '\n' + r.stderr : '');
        fullLog.push(log);
      }
      this.print('pass ' + passes + ' exit ' + exitCode);
      if (exitCode !== 0) break;
      if (wantBib && !bibtexRan && exists(FS, stem + '.aux')) {
        var b = run(['bibtex8', '--8bit', stem + '.aux']);
        bibtexRan = true;
        fullLog.push('=== bibtex8 (exit ' + b.exit_code + ') ===\n' + readText(FS, stem + '.blg') + (b.stdout ? '\n' + b.stdout : ''));
        continue;
      }
      if (!RERUN.test(log)) break;
    }

    var pdfPath = stem + '.pdf';
    var pdf = exitCode === 0 && exists(FS, pdfPath) ? FS.readFile(pdfPath) : null;
    return {
      pdf: pdf, exitCode: exitCode, passes: passes, bibtex: bibtexRan, log: log,
      fullLog: fullLog.join('\n\n'), millis: 0, dataPackages: Module.data_packages_js || used
    };
  };

  window.MarkForgeTex = MarkForgeTex;
})();
