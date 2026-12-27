/* MarkForge on-device LaTeX driver.
 *
 * Runs the real TeX Live pdfTeX + bibtex8 (BusyTeX WebAssembly build) on the phone's CPU.
 * BusyTeX's own pipeline runs pdflatex only once when there's no bibliography, so cross
 * references and the table of contents would never resolve. This driver reuses BusyTeX's
 * module loader and package resolver but runs its own pass loop, like latexmk (and so Overleaf):
 *     pdflatex -> [bibtex8, makeindex, glossaries] -> pdflatex ... until nothing changes any more.
 *
 * Errors don't stop a compile. As on Overleaf, TeX carries on after an error (a missing image, an
 * undefined command) and the PDF is delivered together with the error list; only errors TeX can't
 * get past (a missing class or package) end without a PDF.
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
  var RERUN = /(Rerun to get|Label\(s\) may have changed|Citation\(s\) may have changed|Please rerun LaTeX|Rerun LaTeX|has changed\. Rerun)/;
  // Lists TeX writes on one pass and typesets on the next.
  var LISTS = /\.(toc|lof|lot|lol|loa|nav|bbl|ind|gls|acr|nls)$/;
  // Things a TeX Live package can provide: the app downloads it and compiles again (PackageDownloads.kt).
  var MISSING = /[Ff]ile `[^'\n]+\.(sty|cls|clo|ldf|def|fd|cfg|bbx|cbx|lbx|code\.tex)' not found|not loadable: Metric \(TFM\)|Font [^\s]+ at \d+ not found|cannot open (Type 1 font|encoding file)|couldn't open style file|kpathsea: Running mktex(tfm|mf)/;
  var SOURCE = /\.(tex|ltx|sty|cls|clo|def|bbx|cbx)$/i;
  var TEXT = /\.(tex|ltx|bib|sty|cls|bst|def|cfg|clo|txt|dtx|ins|bbx|cbx|lbx|csv|dat)$/i;
  var DEFAULT_PASSES = 5;

  var PGF_ROOT = '/pgf';
  // Packages downloaded on the phone (TexPackages.kt) form one more TEXMF tree, searched last.
  var EXTRA_ROOT = '/mfextra';
  // Every tree gets a file name database (ls-R, see indexTree) and is listed in braces, so that
  // texmf.cnf's "!!$TEXMFDIST" applies to each: TeX then looks names up in the databases only.
  // BusyTeX lists them with colons, which leaves all but the first without a database: every file
  // and font TeX asked for was searched in 2,300 folders, a minute and more per pass for a report.
  var TREES = ['/texlive/texmf-dist', '/texmf/texmf-dist', PGF_ROOT + '/texmf-dist', EXTRA_ROOT + '/texmf-dist'];
  var PDFTEX_MAP = '/texlive/texmf-dist/texmf-var/fonts/map/pdftex/updmap/pdftex.map';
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

  var LOG_LINES = { max_print_line: '2000', error_line: '254', half_error_line: '238' };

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
    // Long log lines: TeX's default of 79 characters cuts file names and messages in two.
    Object.assign(this.pipeline.env, LOG_LINES, { TEXMFDIST: '{' + TREES.join(',') + '}' });
    // A main file in a subfolder still finds what lies in the project's top folder (its class, its
    // images); the trailing colon stands for the default search path.
    var top = '.:' + this.pipeline.project_dir + ':';
    Object.assign(this.pipeline.env, { TEXINPUTS: top, BIBINPUTS: top, BSTINPUTS: top });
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
    // Drop what the previous project used and this one doesn't.
    var wanted = new Set(this.extras.map(function (f) { return EXTRA_ROOT + '/texmf-dist/' + f.path; }));
    (Module.__mfExtraFiles || []).forEach(function (abs) { if (!wanted.has(abs) && exists(FS, abs)) FS.unlink(abs); });
    Module.__mfExtraFiles = wanted;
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

  /** Writes [root]/ls-R, the list of all files kpathsea looks names up in (what mktexlsr does). */
  function indexTree(FS, root) {
    if (!exists(FS, root)) return;
    var out = ['% ls-R -- filename database for kpathsea; do not change this line.', ''];
    var visit = function (dir, shown) {
      var names = FS.readdir(dir).filter(function (n) { return n !== '.' && n !== '..'; });
      out.push(shown + ':');
      Array.prototype.push.apply(out, names);
      out.push('');
      names.forEach(function (n) {
        if (FS.isDir(FS.lookupPath(dir + '/' + n).node.mode)) visit(dir + '/' + n, shown + '/' + n);
      });
    };
    visit(root, '.');
    FS.writeFile(root + '/ls-R', out.join('\n'));
  }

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

  function latin1(bytes) {
    var out = '';
    for (var i = 0; i < bytes.length; i += 8192) out += String.fromCharCode.apply(null, bytes.subarray(i, i + 8192));
    return out;
  }
  function latin1Bytes(text) {
    var out = new Uint8Array(text.length);
    for (var i = 0; i < text.length; i++) out[i] = text.charCodeAt(i);
    return out;
  }

  var BIBLATEX = /\\(?:usepackage|RequirePackage)\s*(?:\[[^\]]*\])?\s*\{[^}]*\bbiblatex\b/;

  /**
   * The project's files as TeX gets them: byte for byte (a file in an old 8-bit encoding stays as it
   * is), except that
   *  - a UTF-8 byte order mark (Windows editors) is dropped: TeX would typeset it before \documentclass;
   *  - biblatex uses its BibTeX backend, because Biber (a Perl program) can't run here. A finished
   *    Biber .bbl without its .bib files (an arXiv source .zip) is used as it is instead.
   */
  function prepare(files) {
    var hasBib = files.some(function (f) { return /\.bib$/i.test(f.path); });
    var biberDone = !hasBib && files.some(function (f) {
      return /\.bbl$/i.test(f.path) && f.contents && /biblatex auxiliary file/.test(typeof f.contents === 'string' ? f.contents : latin1(f.contents.subarray(0, 400)));
    });
    return files.map(function (f) {
      if (f.contents == null || !SOURCE.test(f.path)) return f;
      var bytes = typeof f.contents === 'string' ? new TextEncoder().encode(f.contents) : f.contents;
      var text = latin1(bytes), before = text;
      if (text.slice(0, 3) === '\u00ef\u00bb\u00bf') text = text.slice(3);
      if (!biberDone) {
        text = text.replace(/\bbackend\s*=\s*\{?\s*biber\b\s*\}?/g, 'backend=bibtex');
        if (BIBLATEX.test(text) && !/\bbackend\s*=/.test(text)) {
          text = text.replace(BIBLATEX, function (m) { return '\\PassOptionsToPackage{backend=bibtex}{biblatex}' + m; });
        }
      }
      return { path: f.path, contents: text === before ? bytes : latin1Bytes(text) };
    });
  }

  /** The same files with text decoded, for the parts that read LaTeX (the package resolver). */
  function readable(files) {
    var utf8 = new TextDecoder('utf-8');
    return files.map(function (f) {
      return f.contents instanceof Uint8Array && TEXT.test(f.path) ? { path: f.path, contents: utf8.decode(f.contents) } : f;
    });
  }

  /**
   * files: [{path, contents}] where contents is a string (text) or Uint8Array or null (directory).
   * opts.stopOnMissing: end after the first pass that shows a missing TeX Live file, so the app can
   * download it before TeX spends more passes on an incomplete document.
   * Returns {pdf: Uint8Array|null, exitCode, passes, bibtex, log, fullLog, millis, dataPackages, stoppedOnMissing}.
   * exitCode 1 with a pdf: the document has errors, but TeX could make the PDF.
   */
  MarkForgeTex.prototype.compile = async function (files, mainTex, opts) {
    opts = opts || {};
    var maxPasses = opts.maxPasses || DEFAULT_PASSES;
    var started = Date.now();
    var p = this.pipeline;
    await this.pgf;
    var pgfProvides = this.pgfProvides;
    var extraProvides = this.extraProvides;

    files = prepare(files);
    var resolved = await p.data_package_resolver.resolve(readable(files), mainTex, null);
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
    var run = { maxPasses: maxPasses, preamble: opts.preamble || '', stopOnMissing: false };
    // The quick resolver only reads \usepackage lines; a class, \input'd file or font it missed shows
    // up as missing. Try again with every bundled data package before giving up.
    run.stopOnMissing = !!opts.stopOnMissing || used.length < all.length;
    var result = await this.runPasses(files, mainTex, used, run);
    if (result.stoppedOnMissing && used.length < all.length) {
      this.print('retrying with all TeX Live data packages: ' + (MISSING.exec(result.log) || [])[0]);
      used = all;
      run.stopOnMissing = !!opts.stopOnMissing;
      result = await this.runPasses(files, mainTex, used, run);
    }
    // A large document hit one of TeX's capacities: restart the engine with larger limits.
    while (CAPACITY.test(result.log) && this.tier < LIMIT_TIERS.length - 1) {
      var what = CAPACITY.exec(result.log)[1].trim();
      this.tier++;
      this.print('large document: more TeX memory (tier ' + this.tier + ', ' + what + ')');
      this.setLimits(this.tier);
      p.Module = p.reload_module(p.env, p.project_dir, used, false);
      result = await this.runPasses(files, mainTex, used, run);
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
   * opts.preamble: TeX code run before the main file (e.g. "\\RequirePackage{lmodern}" when the
   * document's fonts exist only as bitmaps), as "pdflatex -jobname=main '<preamble>\\input{main.tex}'".
   */
  MarkForgeTex.prototype.runPasses = async function (files, mainTex, used, opts) {
    var p = this.pipeline, print = this.print;
    p.Module = p.reload_module_if_needed(p.Module == null, p.env, p.project_dir, used);
    var Module = await p.Module;
    var FS = Module.FS, PATH = Module.PATH;
    this.mountPgf(Module);
    this.mountExtras(Module);
    if (Module.__mfIndexed !== this.extrasVersion) {
      var extrasOnly = Module.__mfIndexed !== undefined;
      (extrasOnly ? TREES.slice(3) : TREES).forEach(function (t) { indexTree(FS, t); });
      Module.__mfIndexed = this.extrasVersion;
    }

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
    var stem = texName.replace(/\.[^.]*$/, '');
    if (!exists(FS, 'minted.sty') && files.some(function (f) { return f.contents && SOURCE.test(f.path) && /\{[^}]*\bminted\b[^}]*\}/.test(latin1(f.contents)); })) {
      FS.writeFile('minted.sty', MINTED);
    }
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
    // No --halt-on-error: like Overleaf, get past errors and make the PDF.
    var pdflatex = ['pdflatex', '--no-shell-escape', '--interaction=nonstopmode',
      '--file-line-error', '--output-format=pdf', '--fmt', p.fmt.pdftex]
      .concat(opts.preamble ? ['--jobname=' + stem, opts.preamble + '\\input{' + texName + '}'] : [texName]);

    var passes = 0, exitCode = 0, log = '', fullLog = [];
    var pdfPath = stem + '.pdf', lastPdf = '.last.pdf';
    var tools = new Tools(FS, stem, run, print, function (title, text) { fullLog.push('=== ' + title + ' ===\n' + text); });
    var stoppedOnMissing = false;
    p.remove(FS, pdfPath);
    while (passes < opts.maxPasses) {
      p.remove(FS, stem + '.log');
      // Keep the previous pass's PDF in case this one can't finish.
      if (exists(FS, pdfPath)) { p.remove(FS, lastPdf); FS.rename(pdfPath, lastPdf); }
      var lists = tools.lists();
      var t0 = Date.now();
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
      print('pass ' + passes + ' exit ' + exitCode + ' ' + (Date.now() - t0) + ' ms');
      if (opts.stopOnMissing && (MISSING.test(log) || MISSING.test(kp.join('\n')))) { stoppedOnMissing = true; break; }
      if (!exists(FS, pdfPath) || CAPACITY.test(log)) break;
      if (passes >= opts.maxPasses) break;
      var ran = tools.update();
      if (opts.stopOnMissing && MISSING.test(tools.output)) { stoppedOnMissing = true; log += '\n' + tools.output; break; }
      if (!ran && !RERUN.test(log) && tools.lists() === lists) break;
    }

    var pdf = null;
    if (exists(FS, pdfPath)) pdf = FS.readFile(pdfPath);
    else if (exists(FS, lastPdf)) pdf = FS.readFile(lastPdf);
    if (pdf && !pdf.length) pdf = null;
    if (!pdf && exitCode === 0) exitCode = 1;
    return {
      pdf: pdf, exitCode: exitCode, passes: passes, bibtex: tools.ranBibtex, log: log, stoppedOnMissing: stoppedOnMissing,
      fullLog: fullLog.join('\n\n'), millis: 0, dataPackages: Module.data_packages_js || used
    };
  };

  /** The programs latexmk runs between passes; each runs again only when its input changed. */
  function Tools(FS, stem, run, print, report) {
    this.print = print;
    this.FS = FS; this.stem = stem; this.run = run; this.report = report;
    this.seen = {};
    this.output = '';
    this.ranBibtex = false;
  }

  Tools.prototype.here = function (re) {
    return this.FS.readdir('.').filter(function (n) { return re.test(n); }).sort();
  };

  /** What TeX's lists (contents, figures, bibliography, index) hold now. */
  Tools.prototype.lists = function () {
    var FS = this.FS;
    return this.here(LISTS).map(function (n) { return n + '\n' + latin1(FS.readFile(n)); }).join('\n');
  };

  Tools.prototype.changed = function (key, input) {
    if (!input || this.seen[key] === input) return false;
    this.seen[key] = input;
    return true;
  };

  /** Every .aux of the project: \include'd chapters write their own. */
  Tools.prototype.auxText = function (name, depth) {
    var self = this, text = exists(this.FS, name) ? latin1(this.FS.readFile(name)) : '';
    if ((depth || 0) > 5) return text;
    return text.replace(/\\@input\{([^}]+)\}/g, function (m, child) { return '\n' + self.auxText(child, (depth || 0) + 1); });
  };

  /** Runs what is due. Returns whether anything ran (another pass is needed then). */
  Tools.prototype.update = function () {
    var self = this, FS = this.FS, stem = this.stem, ran = false;
    this.output = '';
    this.here(/\.aux$/).forEach(function (aux) {
      var text = self.auxText(aux);
      if (!/\\bibdata\{/.test(text)) return;
      var input = (text.match(/\\(citation|bibdata|bibstyle)\{[^\n]*/g) || []).join('\n');
      if (!self.changed('bib:' + aux, input)) return;
      var name = aux.replace(/\.aux$/, ''), bbl = name + '.bbl';
      var given = exists(FS, bbl) ? FS.readFile(bbl) : null;
      self.print('bibtex ' + aux);
      // --wolfgang: bibtex8's largest capacities (biblatex's style needs more than the defaults).
      var r = self.run(['bibtex8', '--8bit', '--huge', aux]);
      self.ranBibtex = ran = true;
      var said = readText(FS, name + '.blg') + (r.stdout ? '\n' + r.stdout : '');
      self.output += said;
      self.report('bibtex8 ' + aux + ' (exit ' + r.exit_code + ')', said);
      // A .bbl that came with the project (arXiv) stays if its .bib files didn't.
      if (given && given.length && !(exists(FS, bbl) && /\\(bibitem|entry)\b/.test(latin1(FS.readFile(bbl))))) FS.writeFile(bbl, given);
    });
    var index = function (from, to, style, log) {
      if (!exists(FS, from) || !self.changed(from, latin1(FS.readFile(from)))) return;
      self.print('makeindex ' + from);
      var r = self.run(['makeindex'].concat(style ? ['-s', style] : [], ['-t', log, '-o', to, from]));
      ran = true;
      self.report('makeindex ' + from + ' (exit ' + r.exit_code + ')', readText(FS, log) || r.stderr || r.stdout || '');
    };
    this.here(/\.idx$/).forEach(function (idx) { index(idx, idx.replace(/idx$/, 'ind'), '', idx.replace(/idx$/, 'ilg')); });
    this.here(/\.nlo$/).forEach(function (nlo) { index(nlo, nlo.replace(/nlo$/, 'nls'), 'nomencl.ist', nlo.replace(/nlo$/, 'nlg')); });
    // glossaries: the .aux says which lists there are and which makeindex style they use.
    var main = exists(FS, stem + '.aux') ? latin1(FS.readFile(stem + '.aux')) : '';
    var ist = /\\@istfilename\{([^}]+\.ist)\}/.exec(main);
    if (ist) {
      var re = /\\@newglossary\{[^}]*\}\{([^}]*)\}\{([^}]*)\}\{([^}]*)\}/g, g;
      while ((g = re.exec(main))) index(stem + '.' + g[3], stem + '.' + g[2], ist[1], stem + '.' + g[1]);
    }
    return ran;
  };

  // minted colours code with Pygments, a Python program that can't run here. This stand-in accepts
  // the same commands and options and prints the code with fancyvrb, uncoloured.
  var MINTED = [
    '\\NeedsTeXFormat{LaTeX2e}',
    '\\ProvidesPackage{minted}[2023/12/18 v2.9 MarkForge stand-in (no Pygments: code is not coloured)]',
    '\\RequirePackage{keyval}\\RequirePackage{fvextra}\\RequirePackage{float}\\RequirePackage{xcolor}',
    '\\newif\\ifmf@newfloat\\newif\\ifmf@chapter\\newif\\ifmf@section',
    '\\DeclareOption{newfloat}{\\mf@newfloattrue}\\DeclareOption{chapter}{\\mf@chaptertrue}\\DeclareOption{section}{\\mf@sectiontrue}',
    '\\DeclareOption*{}\\ProcessOptions\\relax',
    '\\@for\\mf@key:=style,bgcolor,encoding,outencoding,escapeinside,envname,keywordcase,codetagify,firstnumber@,fontfamily@,cache,finalizecache,frozencache,'
      + 'autogobble,python3,funcnamehighlighting,mathescape,startinline,texcl,texcomments,stripnl,stripall,gobble@,ignorelexererrors,literatecomment,'
      + 'linenos@,spacecolor,tabcolor,bgcolorpadding,highlightcolor@,autogobble@,extrakeywords,extrakeywordsconstant,rubyerb,lexerlinenos\\do{%',
    '  \\edef\\mf@def{\\noexpand\\@ifundefined{KV@FV@\\mf@key}{\\noexpand\\define@key{FV}{\\mf@key}[true]{}}{}}\\mf@def}',
    '\\@ifundefined{KV@FV@linenos}{\\define@booleankey{FV}{linenos}{\\let\\FV@NumbersLeft@\\relax\\fvset{numbers=left}}{\\fvset{numbers=none}}}{}',
    '\\newcommand{\\setminted}[2][]{\\fvset{#2}}',
    '\\newcommand{\\setmintedinline}[2][]{}',
    '\\newcommand{\\usemintedstyle}[2][]{}',
    '\\newenvironment{minted}[2][]{\\VerbatimEnvironment\\begin{Verbatim}[#1]}{\\end{Verbatim}}',
    '\\newcommand{\\inputminted}[3][]{\\VerbatimInput[#1]{#3}}',
    '\\newcommand{\\mintinline}[2][]{\\Verb[#1]}',
    '\\newcommand{\\mint}[2][]{\\mf@mint}',
    '\\def\\mf@mint#1{\\def\\mf@mint@##1#1{\\par\\noindent\\texttt{\\detokenize{##1}}\\par}\\begingroup\\@makeother\\#\\@makeother\\$\\@makeother\\&\\@makeother\\_\\@makeother\\^\\@makeother\\%\\mf@mint@@}',
    '\\def\\mf@mint@@#1{\\mf@mint@#1\\endgroup}',
    '\\newcommand{\\newminted}[3][]{\\def\\mf@n{#1}\\ifx\\mf@n\\@empty\\def\\mf@n{#2code}\\fi',
    '  \\expandafter\\newenvironment\\expandafter{\\mf@n}{\\VerbatimEnvironment\\begin{Verbatim}[#3]}{\\end{Verbatim}}',
    '  \\expandafter\\newenvironment\\expandafter{\\mf@n *}[1]{\\VerbatimEnvironment\\begin{Verbatim}[#3,##1]}{\\end{Verbatim}}}',
    '\\newcommand{\\newmintinline}[3][]{\\def\\mf@n{#1}\\ifx\\mf@n\\@empty\\def\\mf@n{#2inline}\\fi\\expandafter\\newcommand\\csname\\mf@n\\endcsname[1][]{\\Verb[##1]}}',
    '\\newcommand{\\newmint}[3][]{\\def\\mf@n{#1}\\ifx\\mf@n\\@empty\\def\\mf@n{#2}\\fi\\expandafter\\newcommand\\csname\\mf@n\\endcsname[1][]{\\mf@mint}}',
    '\\newcommand{\\newmintedfile}[3][]{\\def\\mf@n{#1}\\ifx\\mf@n\\@empty\\def\\mf@n{#2file}\\fi\\expandafter\\newcommand\\csname\\mf@n\\endcsname[2][]{\\VerbatimInput[#3,##1]{##2}}}',
    '\\@ifundefined{c@listing}{\\ifmf@chapter\\newfloat{listing}{tbp}{lol}[chapter]\\else\\ifmf@section\\newfloat{listing}{tbp}{lol}[section]\\else\\newfloat{listing}{tbp}{lol}\\fi\\fi}{}',
    '\\newcommand{\\listingscaption}{Listing}\\newcommand{\\listoflistingscaption}{List of Listings}',
    '\\floatname{listing}{\\listingscaption}\\providecommand{\\listoflistings}{\\listof{listing}{\\listoflistingscaption}}',
    '\\endinput', ''
  ].join('\n');

  MarkForgeTex.LIMIT_TIERS = LIMIT_TIERS;
  self.MarkForgeTex = MarkForgeTex;
})();
