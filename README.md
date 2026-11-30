# MarkForge

An offline Android reader and studio for Markdown, LLM output, LaTeX and PDF, with an iOS 26–style Liquid Glass interface.

> **Status: Phase 1 of 4.** This build contains the app shell, the Liquid Glass design system and its customizer, the data layer, file opening ("Open with MarkForge" and the share sheet), a plain-text viewer and a basic PDF page viewer. The features listed under *Roadmap* are not in the app yet.

The debug APK is built by GitHub Actions on every push: open the latest run under **Actions → build** and download the `MarkForge-debug-apk` artifact.

## What works in this build

- **Liquid Glass chrome**: floating pill tab bar with a spring-animated selection lens, glass cards, pills and top bars. Real backdrop blur on Android 12+ (via [Haze](https://github.com/chrisbanes/haze)); a denser frosted fill on Android 8–11. Specular rim, inner luminosity and press springs on every glass surface.
- **Glass customizer** (Settings): Liquid Glass / Material You / Flat, light/dark/system, blur, frost, edge sheen, tint, and a moving/still/plain mesh backdrop. Changes preview live and persist in DataStore.
- **Opening files**: system picker, recent-files library (Room), and "Open with MarkForge" / share targets for `.md`, `.markdown`, `.txt`, `.tex` and `.pdf`, including files that WhatsApp and Telegram send as `application/octet-stream`. Text shared from another app (e.g. a copied ChatGPT answer) lands in Quick Paste.
- **Viewers (temporary)**: plain text for Markdown/LaTeX, page rendering for PDFs with `PdfRenderer`.
- **Fonts bundled**: Noto Sans, Noto Serif, Noto Sans Bengali, JetBrains Mono.
- **Reading themes defined**: 8 presets (Liquid Glass Light/Dark, Warm Paper, AMOLED Midnight, Nord, Academic Serif, GitHub Clean, Dracula), contrast-tested against WCAG (body text ≥ 7:1, links and headings ≥ 4.5:1). The reader that uses them arrives in Phase 2.

## Roadmap

| Phase | Scope |
|---|---|
| 1 ✅ | Gradle modules, CI, data layer, Liquid Glass design system + customizer, app shell, intent routing |
| 2 | Markdown reader: CommonMark + GFM, offline MathJax 3 (incl. `\[…\]` / `\(…\)` LLM delimiters), Highlight.js, Mermaid, TOC, search, export to PDF; Quick Paste with temporary read mode and Save as `.md` |
| 3 | Full PDF reader (zoom, thumbnails, page jump, Sepia/Dark/Night/custom color matrices); reader Theme Studio |
| 4 | LaTeX studio: projects, templates, image import, editor with snippets, and an **on-device pdfTeX engine compiled to WebAssembly**, with the TeX package set **bundled inside the APK** so compiling works offline from first launch. Multi-pass + BibTeX, log parsing with tap-to-jump errors |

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

App code: MIT. Bundled fonts: SIL Open Font License 1.1 (Noto, JetBrains Mono).
