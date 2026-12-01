#!/usr/bin/env python3
"""Builds the PGF/TikZ runtime bundle that MarkForge mounts at /pgf/texmf-dist in the TeX engine.

BusyTeX's TeX Live data packages don't include PGF (Ubuntu ships it in texlive-pictures), and
Beamer depends on it. This takes the official pgf-tikz release (TDS zip, version matching
TeX Live 2023), keeps only the runtime tex/ tree, and writes:
  pgf.bundle      all files concatenated
  pgf.index.json  [[path, offset, size], ...] relative to texmf-dist/
Usage: build_pgf_bundle.py <pgf_3.1.10.tds.zip> <out_dir>
"""
import hashlib, json, sys, zipfile, os

EXPECTED_SHA256 = None  # filled from the lock file below when present
zip_path, out_dir = sys.argv[1], sys.argv[2]
lock = os.path.join(os.path.dirname(__file__), 'pgf.lock.json')
if os.path.exists(lock):
    EXPECTED_SHA256 = json.load(open(lock))['sha256']
digest = hashlib.sha256(open(zip_path, 'rb').read()).hexdigest()
if EXPECTED_SHA256 and digest != EXPECTED_SHA256:
    sys.exit(f'checksum mismatch: {digest} != {EXPECTED_SHA256}')

index, blob, offset = [], bytearray(), 0
with zipfile.ZipFile(zip_path) as z:
    for name in sorted(z.namelist()):
        if not name.startswith('tex/') or name.endswith('/'):
            continue
        data = z.read(name)
        index.append([name, offset, len(data)])
        blob += data
        offset += len(data)
os.makedirs(out_dir, exist_ok=True)
open(os.path.join(out_dir, 'pgf.bundle'), 'wb').write(bytes(blob))
json.dump(index, open(os.path.join(out_dir, 'pgf.index.json'), 'w'), separators=(',', ':'))
print(f'{len(index)} files, {len(blob)} bytes, zip sha256 {digest}')
