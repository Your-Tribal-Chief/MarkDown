#!/usr/bin/env python3
"""Trims BusyTeX's TeX Live data packages down to what pdfLaTeX + BibTeX can use on a phone.

MarkForge only runs pdflatex and bibtex8, but BusyTeX's packages also carry XeTeX/LuaTeX formats,
LuaTeX/XeTeX-only packages, OpenType fonts, AFM metrics, documentation sources (.dtx), scripts and
METAFONT sources. None of those can be used by pdfTeX, so they are removed here.

Each package is rewritten as a plain (uncompressed) Emscripten data package: the APK's own
compression shrinks it far better than the original LZ4 chunks did, and files no longer need
decompressing on the phone. The loader's IndexedDB cache is also removed: the data is already on
the device, so caching it would store the whole TeX bundle a second time in app data.

Usage: trim_bundle.py <in_dir> <out_dir> <package> [<package> ...]
Writes <out_dir>/<package>.data and <out_dir>/<package>.js and prints a size report.
"""
import hashlib
import json
import os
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
    var loadPackage = function(metadata) {
      var PACKAGE_NAME = '@NAME@.data';
      var REMOTE_PACKAGE_BASE = '@NAME@.data';
      var REMOTE_PACKAGE_NAME = Module['locateFile'] ? Module['locateFile'](REMOTE_PACKAGE_BASE, '') : REMOTE_PACKAGE_BASE;
      function fetchRemotePackage(packageName, callback) {
        fetch(packageName).then(function(r) {
          if (!r.ok) throw new Error(r.status + ' : ' + r.url);
          return r.arrayBuffer();
        }).then(callback, function(e) { console.error('package error: ' + e); throw e; });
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
            // canOwn: the file's bytes stay a view into the package buffer (no copy).
            Module['FS_createDataFile'](f['filename'], null, byteArray.subarray(f['start'], f['end']), true, true, true);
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
    js = header + "\n" + LOADER.replace("@NAME@", name).replace("@META@", json.dumps(meta, separators=(",", ":")))
    open(os.path.join(out_dir, name + ".data"), "wb").write(blob)
    open(os.path.join(out_dir, name + ".js"), "w", encoding="latin-1").write(js)


def main():
    in_dir, out_dir, packages = sys.argv[1], sys.argv[2], sys.argv[3:]
    os.makedirs(out_dir, exist_ok=True)
    grand_before = grand_after = 0
    for name in packages:
        js, meta, data = read_package(os.path.join(in_dir, name + ".js"), os.path.join(in_dir, name + ".data"))
        kept, blob, pos = [], bytearray(), 0
        for f in sorted(meta["files"], key=lambda f: f["filename"]):
            if not keep(f["filename"]):
                continue
            chunk = data[f["start"]:f["end"]]
            kept.append({"filename": f["filename"], "start": pos, "end": pos + len(chunk)})
            blob += chunk
            pos += len(chunk)
        write_package(name, js, kept, bytes(blob), out_dir)
        grand_before += len(data)
        grand_after += len(blob)
        print(f"{name:40s} {len(meta['files']):5d} -> {len(kept):5d} files  {len(data)/1e6:6.1f} -> {len(blob)/1e6:6.1f} MB")
    print(f"{'total':40s} {'':20s}{grand_before/1e6:6.1f} -> {grand_after/1e6:6.1f} MB (uncompressed)")


if __name__ == "__main__":
    main()
