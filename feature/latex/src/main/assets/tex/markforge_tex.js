/* MarkForge on-device LaTeX driver.
 *
 * Runs the real TeX Live pdfTeX + bibtex8 (BusyTeX WebAssembly build) on the phone's CPU.
 * BusyTeX's own pipeline runs pdflatex only once when there's no bibliography, so cross
 * references and the table of contents would never resolve. This driver reuses BusyTeX's
 * module loader and package resolver but runs its own pass loop:
 *     pdflatex -> [bibtex8 -> pdflatex] -> pdflatex ... until TeX stops asking for a rerun.
 *
 * Large documents: TeX Live's default capacities (texmf.cnf: 5,000,000 words of main memory and
 * so on) are kept for ordinary documents, so they stay light on a phone's memory. When a document
 * runs into one ("TeX capacity exceeded"), the engine restarts with larger limits and compiles it
 * again, up to the largest tier. There is no time limit.
 *
 * Works in a page (the CI smoke test) and in a Web Worker (the app, see engine_worker.js).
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
  // Packages downloaded on the phone (TexPackages.kt) form one more TEXMF tree, searched last.
  var EXTRA_ROOT = '/mfextra';
  var PDFTEX_MAP = '/texlive/texmf-dist/texmf-var/fonts/map/pdftex/updmap/pdftex.map';
  var NOT_FOUND = /File `([^']+)' not found/;
  var CAPACITY = /TeX capacity exceeded, sorry \[([^\]=]+)/;

  // kpathsea reads these from the environment before texmf.cnf. main_memory itself only matters
  // when building a format, so extra memory comes from extra_mem_top/extra_mem_bot. Values stay
  // inside pdfTeX's compiled-in maximums (sup_* in tex.ch).
  var LIMIT_TIERS = [
    null,
    {
      // About 13M words of main memory (~100 MB) instead of 5M.
      extra_mem_top: '4000000', extra_mem_bot: '4000000', font_mem_size: '12000000', pool_size: '12500000',
      max_strings: '1000000', strings_free: '1000', buf_size: '1000000', save_size: '400000',
      stack_size: '30000', param_size: '30000', nest_size: '2000', max_in_open: '50', expand_depth: '30000'
    },
    {
      // About 35M words of main memory (~280 MB): 7x TeX Live's default.
      extra_mem_top: '15000000', extra_mem_bot: '15000000', font_mem_size: '20000000', pool_size: '40000000',
      max_strings: '2000000', strings_free: '1000', buf_size: '4000000', save_size: '1000000',
      stack_size: '60000', param_size: '32000', nest_size: '4000', max_in_open: '100', expand_depth: '100000'
    }
  ];

  function MarkForgeTex(base, print, scriptLoader) {
    this.base = base || '';
    this.print = print || function () {};
    var pkgs = DATA_PACKAGES.map(function (p) { return this.base + p + '.js'; }, this);
    // PGF/TikZ (and so Beamer) isn't in BusyTeX's data packages; MarkForge bundles it and
    // mounts it as an extra TEXMF tree at /pgf/texmf-dist.
    this.pipeline = new BusytexPipeline(
      this.base + 'busytex.js', this.base + 'busytex.wasm',
      pkgs, [pkgs[0]], [PGF_ROOT, EXTRA_ROOT],
      this.print, function () {}, true, scriptLoader || BusytexPipeline.ScriptLoaderDocument);
    this.tier = 0;
    this.extras = [];
    this.extrasVersion = '';
    this.extraProvides = new Set();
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

  /** files: [{path (relative to texmf-dist), contents: Uint8Array}] downloaded on the phone. */
  MarkForgeTex.prototype.setExtras = function (files, version) {
    this.extras = files || [];
    this.extrasVersion = version || '';
    this.extraProvides = new Set(this.extras
      .map(function (f) { return f.path; })
      .filter(function (p) { return /\.(sty|cls)$/.test(p); })
      .map(function (p) { return p.split('/').pop().replace(/\.(sty|cls)$/, '').toLowerCase(); }));
  };

  MarkForgeTex.prototype.mountExtras = function (Module) {
    if (Module.__mfExtras === this.extrasVersion) return;
    var FS = Module.FS, PATH = Module.PATH;
    var dirs = new Set(['/']);
    // Packages are added to an engine that may already hold earlier ones: folders can exist.
    var mkdirs = function (dir) {
      if (dirs.has(dir)) return;
      mkdirs(PATH.dirname(dir));
      if (!exists(FS, dir)) FS.mkdir(dir);
      dirs.add(dir);
    };
    var maps = [];
    this.extras.forEach(function (f) {
      var abs = EXTRA_ROOT + '/texmf-dist/' + f.path;
      mkdirs(PATH.dirname(abs));
      // canOwn: the file stays a view into the downloaded bundle instead of a second copy.
      if (exists(FS, abs)) FS.unlink(abs);
      FS.createDataFile(PATH.dirname(abs), PATH.basename(abs), f.contents, true, true, true);
      if (/^fonts\/map\/(dvips|pdftex)\/.*\.map$/.test(f.path)) maps.push(new TextDecoder('latin1').decode(f.contents));
    });
    // Font packages need their map lines in pdftex.map (what updmap would do on a computer).
    if (exists(FS, PDFTEX_MAP)) {
      if (Module.__mfBaseMap == null) Module.__mfBaseMap = FS.readFile(PDFTEX_MAP, { encoding: 'utf8' });
      FS.writeFile(PDFTEX_MAP, Module.__mfBaseMap + (maps.length ? '\n% MarkForge: downloaded packages\n' + maps.join('\n') + '\n' : ''));
    }
    Module.__mfExtras = this.extrasVersion;
  };

  /** End of the highest 64 KB block above [floor] that isn't all zero (scanning from the top). */
  function dirtyTop(u8, floor) {
    var words = new Int32Array(u8.buffer, 0, u8.length >> 2);
    var BLOCK = 16384; // 64 KB of 32-bit words
    for (var end = words.length; end > floor >> 2; end -= BLOCK) {
      var start = Math.max(end - BLOCK, 0);
      for (var i = end - 1; i >= start; i--) {
        if (words[i] !== 0) return Math.min(u8.length, end * 4);
      }
    }
    return floor;
  }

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
    var extraProvides = this.extraProvides;

    var resolved = await p.data_package_resolver.resolve(files, mainTex, null);
    var entries = Object.keys(resolved).map(function (k) { return [k, resolved[k]]; });
    var used = Array.from(new Set(entries.filter(function (e) { return e[1].used && e[1].source && e[1].source !== 'local'; })
      .map(function (e) { return e[1].source; }))).sort();
    var unresolved = entries.filter(function (e) {
      var name = String(e[0]).toLowerCase();
      return e[1].used && e[1].source == null && !pgfProvides.has(name) && !extraProvides.has(name);
    }).map(function (e) { return e[0]; });
    var all = p.data_package_resolver.data_packages_js.slice();
    // A downloaded class or package can need anything (acmart loads dozens of packages), and the
    // resolver can't see inside it: load every bundled data package then.
    var usesExtra = entries.some(function (e) { return e[1].used && extraProvides.has(String(e[0]).toLowerCase()); });
    if (unresolved.length > 0 || usesExtra || opts.allPackages) used = all;
    var preamble = opts.preamble || '';
    var result = await this.runPasses(files, mainTex, used, maxPasses, preamble);
    // The quick resolver only reads \usepackage lines; a class or \input'd file it missed shows up
    // as "File `x' not found". Retry once with every bundled data package before giving up.
    if (!result.pdf && NOT_FOUND.test(result.log) && used.length < all.length) {
      this.print('retrying with all TeX Live data packages: ' + (NOT_FOUND.exec(result.log) || [])[1]);
      used = all;
      result = await this.runPasses(files, mainTex, used, maxPasses, preamble);
    }
    // A large document hit one of TeX's capacities: restart the engine with larger limits.
    while (!result.pdf && CAPACITY.test(result.log) && this.tier < LIMIT_TIERS.length - 1) {
      var what = CAPACITY.exec(result.log)[1].trim();
      this.tier++;
      this.print('large document: more TeX memory (tier ' + this.tier + ', ' + what + ')');
      this.setLimits(this.tier);
      p.Module = p.reload_module(p.env, p.project_dir, used, false);
      result = await this.runPasses(files, mainTex, used, maxPasses, preamble);
    }
    result.limitsTier = this.tier;
    result.millis = Date.now() - started;
    return result;
  };

  /** Applies capacity tier [tier]; takes effect for the next engine (re)load. */
  MarkForgeTex.prototype.setLimits = function (tier) {
    var env = this.pipeline.env;
    LIMIT_TIERS.forEach(function (t) { if (t) Object.keys(t).forEach(function (k) { delete env[k]; }); });
    if (LIMIT_TIERS[tier]) Object.assign(env, LIMIT_TIERS[tier]);
  };

  /**
   * [preamble]: TeX code run before the main file (e.g. "\\RequirePackage{lmodern}" when the
   * document's fonts exist only as bitmaps), as "pdflatex -jobname=main '<preamble>\\input{main.tex}'".
   */
  MarkForgeTex.prototype.runPasses = async function (files, mainTex, used, maxPasses, preamble) {
    var p = this.pipeline;
    p.Module = p.reload_module_if_needed(p.Module == null, p.env, p.project_dir, used);
    var Module = await p.Module;
    var FS = Module.FS, PATH = Module.PATH;
    this.mountPgf(Module);
    this.mountExtras(Module);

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
    // The pristine first 64 MB (static data and stack), restored after every run. Captured once
    // per engine: it is the same for every compile, and a copy per compile costs 64 MB each time.
    if (!Module.__mfHeader) Module.__mfHeader = Module.HEAPU8.slice(0, p.mem_header_size);
    var memHeader = Module.__mfHeader;
    var run = function (cmd) {
      // Emscripten's callMain() prepends the program name to the array it is given, so a reused
      // array would make the 2nd pass run "busytex /bin/busytex pdflatex ..." and exit 1. Copy it.
      var r = Module.callMainWithRedirects(cmd.slice(), false);
      // BusyTeX's applets aren't re-entrant: restore pristine memory after every run. The engine
      // starts with 512 MB of WebAssembly memory but a run touches only the lower part; zeroing
      // all of it (as BusyTeX does) makes every page resident, so only the touched part is zeroed
      // and the rest is never backed by RAM.
      Module.HEAPU8.fill(0, 0, dirtyTop(Module.HEAPU8, p.mem_header_size));
      Module.HEAPU8.set(memHeader);
      return r;
    };
    var pdflatex = ['pdflatex', '--no-shell-escape', '--interaction=nonstopmode', '--halt-on-error',
      '--file-line-error', '--output-format=pdf', '--fmt', p.fmt.pdftex]
      .concat(preamble ? ['--jobname=' + stem, preamble + '\\input{' + texName + '}'] : [texName]);

    var wantBib = files.some(function (f) { return /\.(tex|ltx)$/.test(f.path) && typeof f.contents === 'string' && CITES.test(f.contents); });
    var passes = 0, bibtexRan = false, exitCode = 0, log = '', fullLog = [];
    while (passes < maxPasses) {
      p.remove(FS, stem + '.log');
      var r = run(pdflatex);
      passes++;
      log = readText(FS, stem + '.log');
      exitCode = r.exit_code;
      fullLog.push('=== pdflatex pass ' + passes + ' (exit ' + exitCode + ') ===\n' + log);
      // kpathsea reports fonts it couldn't find (and couldn't generate) on the console only.
      var kp = ((r.stdout || '') + '\n' + (r.stderr || '')).split('\n').filter(function (l) { return /kpathsea|mktex/.test(l); });
      if (kp.length) fullLog.push('=== kpathsea ===\n' + kp.slice(0, 40).join('\n'));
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

  MarkForgeTex.LIMIT_TIERS = LIMIT_TIERS;
  self.MarkForgeTex = MarkForgeTex;
})();
