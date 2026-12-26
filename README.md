# MarkForge

An offline Android reader and studio for Markdown, LLM output, LaTeX and PDF, with an iOS 26–style Liquid Glass interface.

> **Status: all 4 phases in.** Liquid Glass shell and customizer, Markdown/LLM reader with Quick Paste, PDF reader with reading themes and Theme Studio, and an on-device LaTeX studio that compiles with a real TeX engine on the phone's CPU.

Every push to `main` is built, tested on an Android 14 emulator and published as **MarkForge.apk** on the [latest release](../../releases/tag/latest). From 0.5.0 on, builds are signed with the same key, so new versions install as updates (see `app/signing/README.md`).

## What works in this build

- **Liquid Glass chrome**: floating pill tab bar with a spring-animated selection lens, glass cards, pills and top bars. Real backdrop blur on Android 12+ (via [Haze](https://github.com/chrisbanes/haze)); a denser frosted fill on Android 8–11. Specular rim, inner luminosity and press springs on every glass surface.
- **Glass customizer** (Settings): Liquid Glass / Material You / Flat, light/dark/system, blur, frost, edge sheen, tint, and a moving/still/plain mesh backdrop. Changes preview live and persist in DataStore.
- **Opening files**: system picker, recent-files library (Room), and "Open with MarkForge" / share targets for `.md`, `.markdown`, `.txt`, `.tex` and `.pdf`, including files that WhatsApp and Telegram send as `application/octet-stream`. Text shared from another app (e.g. a copied ChatGPT answer) lands in Quick Paste.
- **Markdown reader** (fully offline): CommonMark + GFM via markdown-it (tables that scroll sideways, task lists, footnotes, `> [!NOTE]`/`[!TIP]`/`[!IMPORTANT]`/`[!WARNING]`/`[!CAUTION]` callouts), highlight.js code blocks with a language label, Copy button and optional line numbers, **MathJax 3.2.2** (SVG output) and **Mermaid 11** diagrams, a contents sheet, find-in-document, reading progress, reading-theme switcher, and Export as PDF through Android's print dialog. Raw HTML in Markdown is allowed but scripts, event handlers and `javascript:` links are stripped.
- **LLM math handling**: before Markdown parsing, `MathNormalizer` lifts out `$…$`, `$$…$$`, `\(…\)`, `\[…\]` and bare `\begin{align}`-style environments, so `_`, `\\` and `|` inside formulas are never mangled. `$` inside fenced code or inline code is never treated as math, and prices like "$5 and $10" stay text (Pandoc's rules).
- **Quick Paste**: paste box with *Paste from clipboard* and *Clear*; *Preview* opens the reader in temporary mode (the draft lives only in the app's cache until you clear it); from there *Save* writes a `.md` to the in-app library, or *Export .md to a folder* writes anywhere through the system file picker. Text shared to MarkForge from another app lands in the paste box.
- **PDF reader**: Android `PdfRenderer` with continuous vertical scroll or sideways page swiping, pinch and double-tap zoom (1–5×, re-rendered sharp after each pinch), a page scrubber, thumbnail strip, go-to-page and sharing. Bitmaps are capped at 10 MP per page and kept in a heap-sized LRU cache. Password-protected PDFs show a clear message instead of crashing.
- **PDF reading themes**: Original, Warm paper, Dark (a *smart* invert that rotates hue back so red figures stay red), Night (black and warm white, about 16:1 contrast) and Custom (any page and text colors), all as color matrices tested in pure Kotlin.
- **Theme Studio** (Settings → Reading): edit font (Sans, Serif, Editorial, Mono, বাংলা), size, line height, paragraph spacing, text width, margins, all five colors (swatches or hex) and the code theme, with a live preview and contrast warnings; save as a new theme or update your own. Presets are never overwritten.
- **Storage** (Settings): saved-note and temporary-file sizes, and a cleanup that keeps your paste draft.
- **LaTeX studio** (LaTeX tab): projects in `filesDir/latex_projects/<name>/` with five templates that are compile-tested in CI (article, two-column paper with BibTeX, math assignment, Beamer, CV); **Import folder** or **Import .zip** creates a project from a folder or a .zip on the phone, like Overleaf's Upload Project (for example Overleaf's *Download → Source* zip; a zip holding one folder gives that folder's contents; `.git`, `__MACOSX` and hidden files are skipped, entries can't escape the project folder, and the main `.tex` is detected); a file tree that lists each folder's files under it (folders can be folded), where tapping a folder makes it the target for new files (`.tex` is added when no extension is typed), new folders, uploaded files, folders, .zip files and images, with the same actions in each folder's menu; rename, delete, set main file; image import into `images/` with one-tap `\includegraphics` (WebP is converted to PNG because pdfTeX can't read WebP); a code editor with line numbers, syntax colors, auto-closing `{ } [ ] ( ) $ $`, automatic `\end{…}` after `\begin{…}`, and a snippet bar; **Compile** with multi-pass pdfLaTeX + BibTeX, **no time limit** (a running-time counter and a **Stop** button that ends even a compile that never finishes), and automatic larger TeX memory for documents that hit "TeX capacity exceeded"; an error list with plain-language hints that jumps to the line; and the PDF beside the source on wide screens or one tap away on phones. Projects export as `.zip`, PDFs to any folder.
- **Fonts bundled**: Noto Sans, Noto Serif, Noto Sans Bengali, JetBrains Mono.
- **Reading themes defined**: 8 presets (Liquid Glass Light/Dark, Warm Paper, AMOLED Midnight, Nord, Academic Serif, GitHub Clean, Dracula), contrast-tested against WCAG (body text ≥ 7:1, links and headings ≥ 4.5:1). The reader that uses them arrives in Phase 2.

## Roadmap

| Phase | Scope |
|---|---|
| 1 ✅ | Gradle modules, CI, data layer, Liquid Glass design system + customizer, app shell, intent routing |
| 2 ✅ | Markdown reader: CommonMark + GFM, offline MathJax 3 (incl. `\[…\]` / `\(…\)` LLM delimiters), Highlight.js, Mermaid, TOC, search, export to PDF; Quick Paste with temporary read mode and Save as `.md` |
| 3 ✅ | Full PDF reader (zoom, thumbnails, page jump, Sepia/Dark/Night/custom color matrices); reader Theme Studio |
| 4 ✅ | LaTeX studio: projects, templates, image import, editor with snippets, and an **on-device pdfTeX engine compiled to WebAssembly**, with the TeX package set **bundled inside the APK** so compiling works offline from first launch. Multi-pass + BibTeX, log parsing with tap-to-jump errors |

## Architecture

```mermaid
graph TD
  app[":app — shell, navigation, intents, DI (Koin)"]
  md[":feature:markdown"]
  tex[":feature:latex"]
  pdf[":feature:pdf"]
  set[":feature:settings"]
  ds[":core:designsystem — Liquid Glass components, theme, fonts"]
  data[":core:data — Room, DataStore, SAF, library"]
  model[":core:model — pure Kotlin models"]
  app --> md & tex & pdf & set
  md & tex & pdf & set --> ds & data
  ds --> model
  data --> model
```

- **`:core:model`** – `DocumentType`, `ReaderTheme` + presets, `GlassStyleConfig` (self-clamping), LaTeX project/compile models, WCAG contrast math, JSON codec.
- **`:core:data`** – Room (recent files, bookmarks, custom themes), DataStore settings, SAF reads/writes with BOM handling and a size cap, file-name sanitizing and path-traversal protection, the in-app Markdown library.
- **`:core:designsystem`** – `LiquidGlassSurface`, `LiquidGlassNavBar`, `LiquidGlassTopBar`, `LiquidGlassCard`, `GlassPillButton`, `MeshGradientBackdrop`, customizer controls, and `GlassTokens` (pure render math, unit tested).
- **`:feature:*`** – one module per tab. Settings is complete for Phase 1; the others hold entry screens that later phases replace.

### How the reader works

`reader.html` (bundled in `feature/markdown/src/main/assets/reader/`) loads markdown-it, its footnote plugin and highlight.js up front; MathJax (2.2 MB) and Mermaid (2.5 MB) load only when a document actually contains math or a diagram. Kotlin sends one JSON payload (normalized Markdown, the extracted math list, and the theme as CSS variables); the page sends back the table of contents. Theme changes re-style the page without re-rendering it.

### How the on-device LaTeX engine works

There is no server and no fake HTML-to-PDF step: MarkForge runs **pdfTeX 1.40.25 and bibtex8 from TeX Live 2023**, compiled to WebAssembly by the [BusyTeX](https://github.com/busytex/busytex) project, inside a hidden WebView on the phone's CPU.

- **What's bundled** (inside the APK, `assets/tex/`): `busytex.wasm` (30 MB) and BusyTeX's TeX Live data packages: `texlive-basic` (with the prebuilt `pdflatex.fmt`), Ubuntu's `texlive-latex-base`, `-latex-recommended`, `-latex-extra`, `-fonts-recommended` and `-science`. BusyTeX doesn't include PGF/TikZ (Ubuntu ships it in `texlive-pictures`), and Beamer depends on it, so MarkForge adds the official **PGF/TikZ 3.1.10** (the version in TeX Live 2023) as a separate TEXMF tree, built by `tools/texbundle/build_pgf_bundle.py` from the checksummed release.
- **Build-time download**: the ~214 MB engine is too big for git (GitHub rejects files over 100 MB), so `:feature:latex`'s `fetchTexBundle` task downloads the pinned BusyTeX release files listed in `feature/latex/texbundle.lock.json` and verifies each **SHA-256** before packaging. The APK itself needs no network.
- **Type 1 fonts stored decrypted**: encrypted Type 1 data (Latin Modern, AMS, URW, …) looks random and doesn't compress, so `trim_bundle.py` removes the eexec and charstring encryption (Adobe Type 1 spec, ch. 7) and the package loader re-applies it when the package loads, giving pdfTeX the original bytes. Every font is round-trip checked in Python, and the JavaScript re-encryption is checked against it in Node at build time. This alone takes about 9 MB off the APK.
- **Trimmed for pdfLaTeX** (`tools/texbundle/trim_bundle.py`, needs `python3`; `pip install lz4` makes it fast): XeTeX/LuaTeX formats and packages, OpenType/TrueType fonts, AFM metrics, `.dtx` sources, documentation, scripts and METAFONT sources are removed, along with five large niche packages (`hwemoji`, `fithesis`, `media9`, `beamertheme-npbt`, `ghsystem`). That takes the TeX data from about 300 MB to 145 MB uncompressed. Packages are repacked uncompressed (the APK's compression does better than BusyTeX's LZ4) and without BusyTeX's IndexedDB cache, which would otherwise store a second copy of the whole bundle in the app's data on first use.
- **Large documents** (`markforge_tex.js`): TeX Live's default capacities (5,000,000 words of main memory, etc.) are used first, so ordinary documents stay light on memory. When a document stops with *TeX capacity exceeded*, the engine restarts with larger limits (about 13M, then 35M words of main memory, plus larger pool, save, stack and font memory) and compiles again. There is no time limit.
- **Memory**: the engine starts with 512 MB of WebAssembly memory. BusyTeX zeroed all of it after every TeX run and copied the upper 450 MB once per engine load to check it was empty, which made all of it resident; MarkForge zeroes only the part a run touched, keeps the 64 MB header copy once per engine, and `trim_bundle.py` patches out the check. The renderer's peak for an ACM paper went from about 1.6 GB to about 0.85 GB (hello world: 0.83 → 0.4 GB), and data packages load one at a time.
- **Worker** (`assets/tex/engine_worker.js`): pdfTeX runs in a Web Worker started from a blob URL; the page (`engine_bridge.js`) forwards its requests to `WebViewAssetLoader`, so nothing reaches the network. Stop terminates the worker at once and starts a new one; a worker that runs out of memory dies alone instead of the WebView renderer.
- **Driver** (`assets/tex/markforge_tex.js`): reuses BusyTeX's module loader and package resolver, so a document only loads the data packages it needs, then runs its own pass loop like latexmk: `pdflatex` → `bibtex8`, `makeindex` and the glossaries when their input changed → `pdflatex`, repeating until nothing changes (max 5), so `\ref`, `\cite`, the table of contents and page numbers resolve. BusyTeX's stock pipeline runs pdflatex only once without a bibliography. As on Overleaf, **an error doesn't cost the PDF**: TeX carries on after a missing image or an undefined command, and the PDF comes with the error list. Every TEXMF tree gets an `ls-R` file database; BusyTeX left all but one without, so each file and font was searched in 2,300 folders (a 97-page report took 91 s per pass, now 8 s, the same as pdfTeX on a computer). biblatex documents use its BibTeX backend instead of Biber, and `minted` prints code uncoloured (no Pygments).
- **Android host** (`TexEngine`): the WebView loads `https://appassets.androidplatform.net/assets/tex/engine.html` through `WebViewAssetLoader` (WASM served as `application/wasm`); project files are served from the project folder (and nothing outside it); the PDF streams back over the JS bridge into `<main>.pdf`; the full log is written to `<main>.log` and parsed into errors, warnings and bad boxes with file and line (`TexLogParser`, tested against real logs from this engine).
- **Verified in CI**: `RealCompileSmokeTest` runs the exact shipped (trimmed, Brotli-compressed) assets in headless Chrome, both through the driver directly and through the app's own `engine.html` + bridge + worker (including a document that needs more TeX memory, and Stop on a compile that never ends), and compiles a document using `amsmath`, `graphicx` (PNG), `booktabs`, `enumitem`, `listings`, `hyperref`, TikZ and a BibTeX citation (must produce `%PDF-` with no undefined references), a document loading about 25 common packages (`siunitx`, `tcolorbox`, `algorithmicx`, `cleveref`, `microtype`, `natbib`, `mathtools`, `titlesec`, …), every bundled template, a Beamer deck, a broken file (must give a PDF and report `broken.tex:4:`), and one with a byte order mark, glossary, index, `minted`, Courier and a missing image. On the emulator, the minified release APK is also driven end to end (`tools/devicesmoke/release_smoke.py`): create a project, compile it to PDF, render shared Markdown.

**Limitations, honestly stated**
- pdfLaTeX only (no XeLaTeX/LuaLaTeX), so system fonts via `fontspec` aren't available.
- Packages outside the bundled sets (for example `acmart`, `IEEEtran`, `newtx`, `pgfplots`) are **downloaded automatically** (`PackageDownloads`): before the first compile, `TexDependencies` reads the project's `.tex`/`.cls`/`.sty` files for the classes, packages, TikZ libraries, themes, languages and styles they ask for, and everything the app doesn't have is downloaded together, with what those packages need in turn. What only TeX can find out (fonts, conditional files) comes from the log, followed by another compile. Which package has a file comes from an index of TeX Live 2023 that ships with the app; packages come from the TeX Live 2023 final repository (the same release as the engine), and packages newer than that from the current TeX Live. Downloaded packages stay on the phone and work offline, and a compile loads only the ones its project uses; the LaTeX tab shows them and can remove them, and downloading can be switched off. Documents with `\usepackage[T1]{fontenc}` but no `lmodern` are compiled with Latin Modern instead of downloading the 60 MB cm-super. Documents written for XeLaTeX/LuaLaTeX (`fontspec`, `polyglossia`, `unicode-math`) are reported as such. CI's `PackageDownloadCompileTest` runs ACM, IEEE, Springer LNCS, Elsevier, pgfplots, biblatex and other documents, and a capstone report imported as a .zip, through the real engine and the download loop on every push; `release_smoke.py` imports, downloads and compiles the same report in the minified release APK.
- Fonts that only exist as METAFONT sources can't be generated on the phone. The common ones of `bbm` ship as ready-made bitmaps (`tools/texbundle/make_pk.py`).
- The first compile loads TeX Live into memory and takes noticeably longer; large documents (especially TikZ-heavy Beamer decks) can take tens of seconds on a phone. The engine's WebView can use several hundred MB of RAM; if Android stops it, MarkForge says so and restarts it on the next compile.

### App size

| | 0.4.2 (debug) | 0.5.0 | 0.6.0 |
|---|---|---|---|
| Whole APK | 171 MB | ~58 MB | **~45 MB** |
| TeX engine + TeX Live data in the APK | ~150 MB | ~51 MB | ~39 MB |
| App code (R8 shrinking, release build) | ~12 MB | ~3 MB | ~3 MB |

0.6.0 stores Type 1 fonts decrypted (about 9 MB less, see above) and ships the pdfTeX WebAssembly
engine and the TeX Live packages Brotli-compressed (`trim_bundle.py --brotli`, about 14 MB less
than the APK's own deflate). `TexEngine` decompresses them as the WebView reads them, which adds
roughly a second to the engine's start; the engine log notes the time for each file.

### How the glass works

Two blur sources are layered. In-content glass (cards, pills) samples only the mesh gradient behind the content. The floating tab bar samples everything (mesh + scrolling content), so text visibly blurs as it passes beneath it. On API < 31 there is no blur; `GlassTokens` raises the fill opacity to a readable minimum instead.

## Build

Requirements: JDK 17 and the Android SDK (platform 35).

```bash
./gradlew :core:model:test testDebugUnitTest   # all unit tests
./gradlew lintDebug
./gradlew assembleDebug                        # app/build/outputs/apk/debug/
```

CI (`.github/workflows/build.yml`) runs the same per-module gates in dependency order (model → data → designsystem → features → app), then the full test + lint + assemble pass, and uploads the APK.

## License

App code: MIT. Bundled fonts: SIL Open Font License 1.1 (Noto, JetBrains Mono). Reader JS: markdown-it (MIT), highlight.js (BSD-3), MathJax (Apache-2.0), Mermaid (MIT). TeX engine: BusyTeX scripts (MIT); the WebAssembly binary and TeX Live data are covered by their respective TeX Live licenses; PGF/TikZ is under the LPPL/GPL as distributed by its authors.
