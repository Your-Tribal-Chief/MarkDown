#!/usr/bin/env python3
"""Makes bitmap (PK) fonts for the fonts that TeX Live has only as METAFONT sources, and adds them to
the engine's PGF bundle (assets/tex/pgf.bundle + pgf.index.json, mounted at /pgf/texmf-dist).

pdfTeX on a computer runs METAFONT for these (mktexpk); on the phone it can't, and a document that
uses one, such as \\mathbbm{1} from the bbm package, ended without a PDF. Run once by hand on a
machine with TeX Live (mktexpk, kpsewhich); the result is committed.

Usage: make_pk.py <assets/tex dir>
"""
import json, os, re, subprocess, sys, tempfile

DPI = 600
FD_FILES = ["ubbm.fd", "ubbmss.fd", "ubbmtt.fd"]


def wanted():
    """(font, dpi) for every size the .fd files map to a font."""
    out = set()
    for fd in FD_FILES:
        path = subprocess.run(["kpsewhich", fd], capture_output=True, text=True).stdout.strip()
        if not path:
            continue
        text = re.sub(r"%.*", "", open(path, encoding="latin-1").read())
        for body in re.findall(r"\\DeclareFontShape\{[^}]*\}\{[^}]*\}\{[^}]*\}\{[^}]*\}\s*\{(.*?)\}\s*\{", text, re.S):
            sizes = []
            for tok in re.findall(r"<[^>]*>|[^<>\s][^<>]*", body.replace("\n", " ")):
                tok = tok.strip()
                if tok.startswith("<"):
                    if tok != "<->":
                        sizes.append(tok[1:-1])
                    continue
                gen = re.match(r"s?gen\s*\*\s*(\w+)", tok)
                font = re.match(r"(?:s?fixed)?\s*\*?\s*(\w+)$", tok)
                for s in sizes:
                    if "-" in s:
                        continue
                    size = float(s)
                    if gen:
                        name = gen.group(1) + ("%g" % size)
                        out.add((name, DPI))
                    elif font:
                        design = design_size(font.group(1))
                        if design and size <= 21:
                            out.add((font.group(1), round(DPI * size / design)))
                sizes = []
    return sorted(out)


def design_size(font):
    path = subprocess.run(["kpsewhich", font + ".tfm"], capture_output=True, text=True).stdout.strip()
    if not path:
        return None
    data = open(path, "rb").read()
    lh = int.from_bytes(data[2:4], "big")
    assert lh >= 2
    return int.from_bytes(data[28:32], "big") / (1 << 20)


def main():
    assets = sys.argv[1]
    index = json.load(open(os.path.join(assets, "pgf.index.json")))
    blob = open(os.path.join(assets, "pgf.bundle"), "rb").read()
    keep = [e for e in index if not e[0].startswith("fonts/pk/")]
    blob = blob[:max(e[1] + e[2] for e in keep)]
    count = size = 0
    with tempfile.TemporaryDirectory() as tmp:
        for font, dpi in wanted():
            r = subprocess.run(["mktexpk", "--mfmode", "ljfour", "--bdpi", str(DPI), "--mag", f"{dpi}/{DPI}", "--dpi", str(dpi), font], capture_output=True, text=True, env={**os.environ, "VARTEXFONTS": tmp})
            made = r.stdout.strip().splitlines()[-1] if r.stdout.strip() else ""
            if not os.path.isfile(made):
                print("not made:", font, dpi, r.stderr.strip().splitlines()[-1:])
                continue
            data = open(made, "rb").read()
            keep.append([f"fonts/pk/ljfour/public/markforge/{font}.{dpi}pk", len(blob), len(data)])
            blob += data
            count, size = count + 1, size + len(data)
    json.dump(keep, open(os.path.join(assets, "pgf.index.json"), "w"), separators=(",", ":"))
    open(os.path.join(assets, "pgf.bundle"), "wb").write(blob)
    print(f"{count} bitmap fonts, {size / 1e3:.0f} KB")


if __name__ == "__main__":
    main()
