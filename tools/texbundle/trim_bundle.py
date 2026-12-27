#!/usr/bin/env python3
"""Trims BusyTeX's TeX Live data packages down to what pdfLaTeX + BibTeX can use on a phone.

MarkForge only runs pdflatex and bibtex8, but BusyTeX's packages also carry XeTeX/LuaTeX formats,
LuaTeX/XeTeX-only packages, OpenType fonts, AFM metrics, documentation sources (.dtx), scripts and
METAFONT sources. None of those can be used by pdfTeX, so they are removed here.

Each package is rewritten as a plain (uncompressed) Emscripten data package: the APK's own
compression shrinks it far better than the original LZ4 chunks did, and files no longer need
decompressing on the phone. The loader's IndexedDB cache is also removed: the data is already on
the device, so caching it would store the whole TeX bundle a second time in app data.

With --brotli, the .data packages and busytex.wasm in <out_dir> are then Brotli-compressed
(<name>.br, the original removed): about 14 MB smaller than the APK's own deflate. TexEngine
decompresses them while serving them to the WebView. Needs "pip install brotli"; without it the
files stay uncompressed (bigger APK, same behaviour).

Usage: trim_bundle.py [--brotli] <in_dir> <out_dir> <package> [<package> ...]
Writes <out_dir>/<package>.data and <out_dir>/<package>.js and prints a size report.
"""
import hashlib
import json
import os
import re
import sys

try:
    import lz4.block as _lz4

    def lz4_decompress(chunk, size):
        return _lz4.decompress(chunk, uncompressed_size=size)
except ImportError:  # pure-Python fallback (slower)
    def lz4_decompress(src, size):
        dst = bytearray()
        i, n = 0, len(src)
        while i < n:
            token = src[i]; i += 1
            lit = token >> 4
            if lit == 15:
                while True:
                    b = src[i]; i += 1; lit += b
                    if b != 255:
                        break
            dst += src[i:i + lit]; i += lit
            if i >= n:
                break
            off = src[i] | (src[i + 1] << 8); i += 2
            ml = token & 15
            if ml == 15:
                while True:
                    b = src[i]; i += 1; ml += b
                    if b != 255:
                        break
            ml += 4
            start = len(dst) - off
            for k in range(ml):
                dst.append(dst[start + k])
        return bytes(dst[:size])

LZ4_CHUNK = 2048

# ---------------------------------------------------------------------------------------------
# Type 1 fonts (.pfb) are stored with their eexec and charstring encryption removed.
#
# Encrypted Type 1 data looks random, so neither the APK's deflate nor anything else can shrink
# it: Latin Modern + AMS fonts are 13 MB and stay 12 MB compressed. Decrypted, the same bytes
# compress to under half. The encryption is a fixed, reversible byte transform (Adobe Type 1
# spec, ch. 7), so the package loader (LOADER below, t1Encrypt) re-applies it when the package is
# loaded and pdfTeX reads byte-for-byte the original file. Every font is round-trip checked here;
# one that doesn't come back identical is stored unchanged.
# ---------------------------------------------------------------------------------------------
_EEXEC_R, _CS_R, _C1, _C2 = 55665, 4330, 52845, 22719
_CS_TOKEN = re.compile(rb"(\d+) (RD|-\|) ")


def _t1_decrypt(data, r):
    out = bytearray(len(data))
    for i, c in enumerate(data):
        out[i] = c ^ (r >> 8)
        r = ((c + r) * _C1 + _C2) & 0xFFFF
    return bytes(out)


def _t1_encrypt(data, r):
    out = bytearray(len(data))
    for i, p in enumerate(data):
        c = p ^ (r >> 8)
        out[i] = c
        r = ((c + r) * _C1 + _C2) & 0xFFFF
    return bytes(out)


def _t1_charstrings(buf, f):
    """Applies f to every "<n> RD <n bytes>" (or "-|") binary block, scanning left to right."""
    out, pos = bytearray(), 0
    while True:
        m = _CS_TOKEN.search(buf, pos)
        if not m:
            out += buf[pos:]
            return bytes(out)
        n, start = int(m.group(1)), m.end()
        if start + n > len(buf):
            out += buf[pos:]
            return bytes(out)
        out += buf[pos:start]
        out += f(buf[start:start + n])
        pos = start + n


def _pfb_segments(pfb):
    segs, i = [], 0
    while i < len(pfb):
        if pfb[i] != 0x80 or i + 1 >= len(pfb):
            return None
        kind = pfb[i + 1]
        if kind == 3:
            segs.append((3, b""))
            return segs if i + 2 == len(pfb) else None
        if kind not in (1, 2) or i + 6 > len(pfb):
            return None
        n = int.from_bytes(pfb[i + 2:i + 6], "little")
        segs.append((kind, pfb[i + 6:i + 6 + n]))
        i += 6 + n
    return None


def _pfb_join(segs):
    out = bytearray()
    for kind, d in segs:
        out += bytes([0x80, kind])
        if kind != 3:
            out += len(d).to_bytes(4, "little") + d
    return bytes(out)


def t1_plain(pfb):
    """Decrypted form of a .pfb, or None if it isn't one this transform handles exactly."""
    segs = _pfb_segments(pfb)
    if not segs or [k for k, _ in segs].count(2) != 1:
        return None
    plain = _pfb_join([(k, _t1_charstrings(_t1_decrypt(d, _EEXEC_R), lambda cs: _t1_decrypt(cs, _CS_R)) if k == 2 else d) for k, d in segs])
    return plain if t1_encrypted(plain) == pfb else None


def t1_encrypted(plain):
    """Inverse of t1_plain (what the loader does in JavaScript)."""
    segs = _pfb_segments(plain)
    return _pfb_join([(k, _t1_encrypt(_t1_charstrings(d, lambda cs: _t1_encrypt(cs, _CS_R)), _EEXEC_R) if k == 2 else d) for k, d in segs])

# Paths are matched against the part after "texmf-dist/".
DROP_PREFIXES = (
    "source/", "doc/", "scripts/", "xdvi/",
    "tex/latex-dev/", "tex/luatex/", "tex/lualatex/", "tex/xelatex/", "tex/xetex/",
    "tex/optex/", "tex/context/", "tex/luameta",
    "fonts/afm/", "fonts/opentype/", "fonts/truetype/", "fonts/source/",
    "texmf-var/web2c/xetex/", "texmf-var/web2c/luahbtex/", "texmf-var/web2c/luatex/",
    # Large, niche packages (emoji images, one university's thesis class, Flash media, …).
    "tex/latex/hwemoji/", "tex/latex/fithesis/", "tex/latex/media9/",
    "tex/latex/beamertheme-npbt/", "tex/latex/ghsystem/",
    # Dummy-text PDFs, HTML conversion and one company's slide theme; XeTeX font mappings.
    "tex/latex/duckuments/", "tex/latex/lwarp/", "tex/latex/huawei/", "fonts/misc/xetex/",
)
DROP_EXTENSIONS = (".lua", ".luc", ".jar", ".otf", ".ttf", ".ttc", ".afm", ".mf", ".dtx", ".ins", ".py", ".pl", ".log")
# Only the format MarkForge runs (busytex_pipeline.js: fmt.pdftex) is kept.
KEEP_FORMATS = {"pdflatex.fmt"}


def keep(path):
    rel = path.split("texmf-dist/", 1)[1] if "texmf-dist/" in path else path.lstrip("/")
    if rel.startswith(DROP_PREFIXES):
        return False
    low = path.lower()
    if low.endswith(DROP_EXTENSIONS):
        return False
    if low.endswith(".fmt") and os.path.basename(path) not in KEEP_FORMATS:
        return False
    return True


def read_package(js_path, data_path):
    js = open(js_path, encoding="latin-1").read()
    i = js.rindex('loadPackage({"files"')
    j = js.index("});", i)
    meta = json.loads(js[i + len("loadPackage("):j + 1])
    raw = open(data_path, "rb").read()
    k = js.find("var compressedData = ")
    if k < 0:
        return js, meta, raw
    cd, _ = json.JSONDecoder().raw_decode(js, k + len("var compressedData = "))
    total = max(f["end"] for f in meta["files"]) if meta["files"] else 0
    out = bytearray()
    for k, (off, size, ok) in enumerate(zip(cd["offsets"], cd["sizes"], cd["successes"])):
        want = min(LZ4_CHUNK, total - k * LZ4_CHUNK)
        chunk = raw[off:off + size]
        out += lz4_decompress(chunk, want) if ok else chunk[:want]
    if len(out) < total:
        raise SystemExit(f"{js_path}: decompressed {len(out)} bytes, expected {total}")
    return js, meta, bytes(out[:total])


LOADER = r"""
  var Module = typeof BusytexPipeline !== 'undefined' ? BusytexPipeline : {};
  if (!Module.expectedDataFileDownloads) Module.expectedDataFileDownloads = 0;
  Module.expectedDataFileDownloads++;
  (function() {
    if (Module['ENVIRONMENT_IS_PTHREAD'] || Module['$ww']) return;
@T1JS@
    var loadPackage = function(metadata) {
      var PACKAGE_NAME = '@NAME@.data';
      var REMOTE_PACKAGE_BASE = '@NAME@.data';
      var REMOTE_PACKAGE_NAME = Module['locateFile'] ? Module['locateFile'](REMOTE_PACKAGE_BASE, '') : REMOTE_PACKAGE_BASE;
      function fetchRemotePackage(packageName, callback) {
        // In MarkForge's engine worker, self.mfFetchBuffer hands out each package's bytes once and
        // shares them between engine reloads (no second copy, no second decompression).
        var got = (typeof self !== 'undefined' && self.mfFetchBuffer) ? self.mfFetchBuffer(packageName) : fetch(packageName).then(function(r) {
          if (!r.ok) throw new Error(r.status + ' : ' + r.url);
          return r.arrayBuffer();
        });
        got.then(callback, function(e) { console.error('package error: ' + e); throw e; });
      }
      function runWithFS() {
        var dirs = metadata['dirs'];
        for (var d = 0; d < dirs.length; d++) {
          var p = dirs[d], slash = p.lastIndexOf('/');
          Module['FS_createPath'](slash === 0 ? '/' : p.substring(0, slash), p.substring(slash + 1), true, true);
        }
        function processPackageData(arrayBuffer) {
          var byteArray = new Uint8Array(arrayBuffer);
          var files = metadata['files'];
          for (var i = 0; i < files.length; i++) {
            var f = files[i];
            var bytes = byteArray.subarray(f['start'], f['end']);
            // Type 1 fonts are stored decrypted (they compress far better); re-encrypt them.
            if (f['t1']) bytes = t1Encrypt(bytes);
            // canOwn: the file's bytes stay a view into the package buffer (no copy).
            Module['FS_createDataFile'](f['filename'], null, bytes, true, true, true);
          }
          Module['removeRunDependency']('datafile_' + PACKAGE_NAME);
        }
        Module['addRunDependency']('datafile_' + PACKAGE_NAME);
        if (!Module.preloadResults) Module.preloadResults = {};
        Module.preloadResults[PACKAGE_NAME] = { fromCache: false };
        // No IndexedDB cache: the package is already stored on the device.
        fetchRemotePackage(REMOTE_PACKAGE_NAME, processPackageData);
      }
      if (Module['calledRun']) {
        runWithFS();
      } else {
        if (!Module['preRun']) Module['preRun'] = [];
        Module['preRun'].push(runWithFS);
      }
    };
    loadPackage(@META@);
  })();
"""


# JavaScript twin of t1_encrypted(); tools/texbundle/t1_check.mjs checks the two agree on every font.
T1JS = r"""
    function t1Crypt(b, s, e, r) {
      for (var i = s; i < e; i++) { var c = b[i] ^ (r >> 8); b[i] = c; r = ((c + r) * 52845 + 22719) & 0xFFFF; }
    }
    function t1Charstrings(b, s, e) {
      // Same scan as the Python _CS_TOKEN regex: the first " RD " or " -| " preceded by digits.
      var pos = s;
      for (var i = s; i + 3 < e; i++) {
        var a = b[i + 1], z = b[i + 2];
        if (b[i] !== 32 || b[i + 3] !== 32 || !((a === 82 && z === 68) || (a === 45 && z === 124))) continue;
        var k = i;
        while (k > pos && b[k - 1] >= 48 && b[k - 1] <= 57) k--;
        if (k === i) continue;
        var n = 0;
        for (var d = k; d < i; d++) n = n * 10 + (b[d] - 48);
        var start = i + 4;
        if (start + n > e) return;
        t1Crypt(b, start, start + n, 4330);
        pos = start + n;
        i = pos - 1;
      }
    }
    function t1Encrypt(src) {
      var b = new Uint8Array(src);
      for (var i = 0; i + 6 <= b.length && b[i] === 0x80 && b[i + 1] !== 3; ) {
        var n = b[i + 2] | (b[i + 3] << 8) | (b[i + 4] << 16) | (b[i + 5] << 24), s = i + 6;
        if (b[i + 1] === 2) { t1Charstrings(b, s, s + n); t1Crypt(b, s, s + n, 55665); }
        i = s + n;
      }
      return b;
    }
    if (typeof module !== 'undefined' && module.exports) module.exports.t1Encrypt = t1Encrypt;
"""


def write_package(name, header_js, files, blob, out_dir):
    dirs = set()
    for f in files:
        parts = f["filename"].split("/")[1:-1]
        for k in range(1, len(parts) + 1):
            dirs.add("/" + "/".join(parts[:k]))
    meta = {
        "files": files,
        "dirs": sorted(dirs, key=lambda d: (d.count("/"), d)),
        "remote_package_size": len(blob),
        "package_uuid": "sha256-" + hashlib.sha256(blob).hexdigest(),
    }
    # Keep the "// \ProvidesPackage{…}" lines: busytex_pipeline.js reads them to pick packages.
    header = "\n".join(l for l in header_js.split("\n") if l.startswith("//"))
    js = header + "\n" + LOADER.replace("@T1JS@", T1JS).replace("@NAME@", name).replace("@META@", json.dumps(meta, separators=(",", ":")))
    open(os.path.join(out_dir, name + ".data"), "wb").write(blob)
    stale = os.path.join(out_dir, name + ".data.br")
    if os.path.exists(stale):
        os.remove(stale)
    open(os.path.join(out_dir, name + ".js"), "w", encoding="latin-1").write(js)


CHECK_JS = r"""
const fs = require('fs'), path = require('path'), crypto = require('crypto');
const out = {};
for (const name of process.argv.slice(2)) {
  const js = path.resolve(name + '.js');
  const { t1Encrypt } = require(js);
  const src = fs.readFileSync(js, 'latin1');
  const i = src.lastIndexOf('loadPackage({"files"'), j = src.indexOf('});', i);
  const meta = JSON.parse(src.slice(i + 'loadPackage('.length, j + 1));
  const data = fs.readFileSync(name + '.data');
  for (const f of meta.files) if (f.t1) out[f.filename] = crypto.createHash('sha256').update(t1Encrypt(data.subarray(f.start, f.end))).digest('hex');
}
process.stdout.write(JSON.stringify(out));
"""


def check_js_loader(out_dir, packages, expected):
    """Runs the generated loader's t1Encrypt in Node and compares it with the Python reference."""
    import shutil
    import subprocess
    if not expected:
        return
    node = shutil.which("node")
    if node is None:
        print("note: node not found, skipped the JavaScript Type 1 check (CI runs it)")
        return
    script = os.path.join(out_dir, ".t1check.js")
    open(script, "w").write(CHECK_JS)
    try:
        got = json.loads(subprocess.run([node, script] + packages, cwd=out_dir, check=True, capture_output=True, text=True).stdout)
    finally:
        os.remove(script)
    bad = [k for k, v in expected.items() if got.get(k) != v]
    if bad:
        raise SystemExit(f"JavaScript Type 1 re-encryption differs for {len(bad)} fonts, e.g. {bad[:3]}")
    print(f"Type 1 check: {len(expected)} fonts re-encrypt byte-for-byte in JavaScript")


# Brotli settings: a 4 MB window keeps the decoder's memory small on the phone (several packages
# are read at once) and costs only ~0.4 MB of APK size compared with a 16 MB window.
BROTLI_QUALITY = 9
BROTLI_LGWIN = 22


def brotli_compress(out_dir, packages):
    try:
        import brotli
    except ImportError:
        print("note: python brotli module not found (pip install brotli); TeX data left uncompressed")
        return
    names = [p + ".data" for p in packages] + ["busytex.wasm"]
    before = after = 0
    for name in names:
        path = os.path.join(out_dir, name)
        if not os.path.exists(path):
            continue
        data = open(path, "rb").read()
        packed = brotli.compress(data, quality=BROTLI_QUALITY, lgwin=BROTLI_LGWIN)
        if brotli.decompress(packed) != data:
            raise SystemExit(f"brotli round trip failed for {name}")
        open(path + ".br", "wb").write(packed)
        os.remove(path)
        before += len(data)
        after += len(packed)
    print(f"brotli: {before/1e6:.1f} -> {after/1e6:.1f} MB ({len(names)} files)")


# BusyTeX's pdftex.map was made (by updmap) for its /texlive tree only. The packages under /texmf
# (Ubuntu's texlive-fonts-recommended, -science, …) bring Type 1 fonts with their own map files that
# nothing ever registered, so pdfTeX couldn't see 120 of the fonts it had: a document using Courier,
# stmaryrd, wasysym, marvosym, eurosym, txfonts, … ended in "Font … not found" without a PDF. These
# are the maps TeX Live enables for them (updmap.cfg).
EXTRA_MAPS = (
    "chemarrow.map", "stmaryrd.map", "yhmath.map", "epiolmec.map", "esint.map", "scanpages.map",
    "uag.map", "ubk.map", "ucr.map", "eurosym.map", "uhv.map", "manfnt.map", "marvosym.map",
    "mflogo.map", "unc.map", "upl.map", "pxfonts.map", "utm.map", "txfonts.map", "wasy.map", "uzc.map",
)
PDFTEX_MAP = "/texmf-var/fonts/map/pdftex/updmap/pdftex.map"
# File types a document asks for by name; bundled.txt lists them so the app knows what it needn't download.
LISTED = (".sty", ".cls", ".clo", ".def", ".cfg", ".ldf", ".fd", ".bst", ".tex", ".bbx", ".cbx", ".lbx", ".tfm", ".vf", ".pfb", ".enc")


def map_font(line):
    """The TeX font a map line is for, or None for a comment or blank line."""
    line = line.strip()
    return line.split()[0] if line and line[0] not in "%*#;" else None


def merge_maps(base, maps):
    """base (pdftex.map) plus the lines of maps for fonts it doesn't have yet."""
    have = {map_font(l) for l in base.splitlines()}
    added = []
    for text in maps:
        for line in text.splitlines():
            font = map_font(line)
            if font and font not in have:
                have.add(font)
                added.append(line.strip())
    return base.rstrip("\n") + "\n% MarkForge: fonts of the /texmf tree\n" + "\n".join(added) + "\n", len(added)


PIPELINE_PATCHES = [
    # After creating the engine, BusyTeX checks that memory above the 64 MB header is zero with
    # HEAP32.slice(...).every(...): slice() copies ~450 MB (a huge memory spike on a phone, and
    # seconds of work) to check memory that a fresh WebAssembly instance always has zeroed.
    (
        "if(!(this.mem_header_size % 4 == 0 && initialized_module.HEAP32.slice(this.mem_header_size / 4).every(x => x == 0)))",
        "if(!(this.mem_header_size % 4 == 0))",
    ),
]


def patch_pipeline(out_dir):
    """Applies PIPELINE_PATCHES to busytex_pipeline.js in out_dir (fails loudly if one no longer applies)."""
    path = os.path.join(out_dir, "busytex_pipeline.js")
    if not os.path.exists(path):
        return
    src = open(path, encoding="utf-8").read()
    for old, new in PIPELINE_PATCHES:
        if new in src:
            continue
        if old not in src:
            raise SystemExit(f"busytex_pipeline.js patch no longer applies: {old[:60]}...")
        src = src.replace(old, new)
    open(path, "w", encoding="utf-8").write(src)
    print(f"patched busytex_pipeline.js ({len(PIPELINE_PATCHES)} change)")


def main():
    args = sys.argv[1:]
    use_brotli = "--brotli" in args
    args = [a for a in args if a != "--brotli"]
    in_dir, out_dir, packages = args[0], args[1], args[2:]
    expected = {}
    os.makedirs(out_dir, exist_ok=True)
    grand_before = grand_after = 0
    loaded = {name: read_package(os.path.join(in_dir, name + ".js"), os.path.join(in_dir, name + ".data")) for name in packages}
    found = {}
    for _, meta, data in loaded.values():
        for f in meta["files"]:
            base = os.path.basename(f["filename"])
            if base in EXTRA_MAPS and "/fonts/map/" in f["filename"]:
                found[base] = data[f["start"]:f["end"]].decode("latin-1")
    listed, merged = set(), 0
    for name in packages:
        js, meta, data = loaded.pop(name)
        kept, blob, pos, fonts = [], bytearray(), 0, 0
        for f in sorted(meta["files"], key=lambda f: f["filename"]):
            if not keep(f["filename"]):
                continue
            chunk = data[f["start"]:f["end"]]
            if f["filename"].endswith(PDFTEX_MAP):
                text, merged = merge_maps(chunk.decode("latin-1"), [found[m] for m in EXTRA_MAPS if m in found])
                chunk = text.encode("latin-1")
            if f["filename"].lower().endswith(LISTED):
                listed.add(os.path.basename(f["filename"]))
            entry = {"filename": f["filename"], "start": pos, "end": pos + len(chunk)}
            if f["filename"].lower().endswith(".pfb"):
                plain = t1_plain(chunk)
                if plain is not None:
                    expected[f["filename"]] = hashlib.sha256(chunk).hexdigest()
                    chunk, entry["t1"] = plain, 1
                    fonts += 1
            kept.append(entry)
            blob += chunk
            pos += len(chunk)
        write_package(name, js, kept, bytes(blob), out_dir)
        grand_before += len(data)
        grand_after += len(blob)
        print(f"{name:40s} {len(meta['files']):5d} -> {len(kept):5d} files  {len(data)/1e6:6.1f} -> {len(blob)/1e6:6.1f} MB  ({fonts} Type 1 fonts stored decrypted)")
    print(f"{'total':40s} {'':20s}{grand_before/1e6:6.1f} -> {grand_after/1e6:6.1f} MB (uncompressed)")
    if len(found) != len(EXTRA_MAPS) or merged < 100:
        raise SystemExit(f"font maps: only {len(found)} of {len(EXTRA_MAPS)} maps found, {merged} fonts added")
    print(f"font maps: {merged} fonts of the /texmf tree made visible to pdfTeX")
    open(os.path.join(out_dir, "bundled.txt"), "w", encoding="utf-8").write("\n".join(sorted(listed)) + "\n")
    check_js_loader(out_dir, packages, expected)
    patch_pipeline(out_dir)
    # Sizes the app announces while decompressing, so the engine page can read into one buffer.
    sizes = {n: os.path.getsize(os.path.join(out_dir, n)) for n in [p + ".data" for p in packages] + ["busytex.wasm"] if os.path.exists(os.path.join(out_dir, n))}
    open(os.path.join(out_dir, "sizes.txt"), "w").write("".join(f"{n}\t{s}\n" for n, s in sorted(sizes.items())))
    if use_brotli:
        brotli_compress(out_dir, packages)


if __name__ == "__main__":
    main()
