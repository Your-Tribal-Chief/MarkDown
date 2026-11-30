# MarkForge

An offline Android app for reading Markdown, previewing LLM output with math, compiling LaTeX to PDF on the phone's own CPU, and reading PDFs — wrapped in an iOS 26–style Liquid Glass interface.

> **Status: Phase 1 of 4.** The app shell, Liquid Glass design system, storage layer, and "Open with MarkForge" handling are in place. The readers and the LaTeX compiler land in later phases; the table below is kept current.

## Build status by phase

| Phase | Modules | What works |
|---|---|---|
| **1 — current** | `:core:model`, `:core:data`, `:core:designsystem`, `:app` | Glass shell with floating tab bar, live blur (Android 12+) with frosted fallback (8–11), glass customizer, recent files, SAF file picking, VIEW/SEND intent routing, LaTeX project storage with 5 starter templates |
| 2 | `:feature:markdown` | GFM rendering, offline MathJax 3, Highlight.js, Mermaid, TOC, search, Quick Paste preview & save, export to PDF |
| 3 | `:feature:pdf`, `:feature:settings` | `PdfRenderer` viewer with zoom, thumbnails, reading tints; Theme Studio |
| 4 | `:feature:latex` | Editor, image import, on-device WASM pdfTeX with bundled TeX packages, log parser, multi-pass + BibTeX |

## Architecture

```mermaid
graph TD
  app[":app — navigation, intents, DI (Koin)"]
  md[":feature:markdown"] --> ds
  tex[":feature:latex"] --> data
  pdf[":feature:pdf"] --> ds
  set[":feature:settings"] --> ds
  app --> md & tex & pdf & set
  app --> ds[":core:designsystem — Liquid Glass"]
  app --> data[":core:data — Room, DataStore, SAF"]
  ds --> model[":core:model — pure Kotlin"]
  data --> model
```

- **`:core:model`** — pure Kotlin: documents, LaTeX projects, compile results, reading themes (8 presets, all WCAG AA), glass settings with clamping, safe file-name rules (keeps Bangla and other scripts).
- **`:core:data`** — Room (recent files, bookmarks, custom themes), DataStore (glass settings, stored as tolerant JSON), SAF reading with BOM-aware UTF-8/UTF-16 decoding, and a sandboxed LaTeX project store that rejects path traversal.
- **`:core:designsystem`** — `LiquidGlassSurface`, `LiquidGlassNavBar`, `LiquidGlassTopBar`, `LiquidGlassCard`, `LiquidPillButton`, `MeshGradientBackdrop`. Glass = Haze backdrop blur + frosted fill + user tint + top-edge inner glow + 1 dp specular rim + spring press. `GlassMath` maps settings to paint values and is unit-tested.
- **`:app`** — five tabs (Library, Paste, LaTeX, PDF, Settings) and a pure `IntentRouter` that prefers the file name over the MIME type, since WhatsApp and Telegram often send `.md` as `text/plain` or `application/octet-stream`.

## How the on-device LaTeX engine will work (Phase 4)

No server and no HTML-to-PDF shortcut. A WebAssembly build of **pdfTeX** runs inside a headless WebView on the phone's CPU. The project folder is mounted into the engine's in-memory filesystem, the engine runs as many passes as references need (plus BibTeX when a `.bib` exists), and the real `.pdf` it writes is copied back into the project folder. The TeX format file and the package set (`amsmath`, `amssymb`, `graphicx`, `geometry`, `xcolor`, `hyperref`, `booktabs`, `enumitem`, `listings`, TikZ basics, Beamer) are **bundled in the APK**, so compiling works offline from first launch. This makes the APK large. Exact engine source, version, and size will be documented here when Phase 4 ships.

## Building

Requirements: JDK 17, Android SDK 35.

```bash
./gradlew test            # unit tests, all modules
./gradlew lintDebug
./gradlew assembleDebug   # app/build/outputs/apk/debug/app-debug.apk
```

Every push to `main` runs the same commands on GitHub Actions and uploads the APK as the **MarkForge-debug-apk** artifact (Actions tab → latest run → Artifacts).

## Tech

Kotlin 2.1, Jetpack Compose (Material 3), Haze, Room, DataStore, Koin, kotlinx.serialization. Min SDK 26, target SDK 35.
