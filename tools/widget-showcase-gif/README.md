# Widget showcase GIF generator

Generates the animated Media Widget style-showcase assets used in the README and
promotion posts. It renders a self-contained HTML/SVG page in headless Microsoft Edge
frame by frame, then assembles the PNG frames into palette-optimised GIFs with Pillow
and numpy — **no phone, emulator, adb or ffmpeg involved**.

> These are **synthetic renders based on the accepted widget-appearance mockup**, not
> phone captures: the widget geometry, palette/contrast math and controls mirror the
> accepted "hybrid" widget design and the README hero captures (`docs/screenshots/style-*.png`),
> and all eight cover artworks are original inline-SVG gradients/shapes. No copyrighted
> album art, photos, webfonts or network resources are used.

## What it generates

| Output (committed path) | Variant | Details |
| --- | --- | --- |
| `docs/screenshots/widget-styles-showcase-stage.gif` | `stage` | **Used in the README** (first item under `## ✨ Widget styles`). 900×260 rounded deep-stage panel with drop shadow and ambient indigo/rose glow; 360 frames @ 25 fps, 14.4 s seamless loop, 255-colour global palette + opaque/transparent index 0, **2.54 MB** (2,658,376 bytes). |
| `docs/screenshots/widget-styles-showcase.gif` | `transparent` | Transparent rounded widget strip, 840×206 — the same footprint as the static README hero strips. 360 frames @ 25 fps, 14.4 s loop, **3.01 MB** (3,159,912 bytes). Saved for promotion/social use; not embedded in the README. |
| `docs/screenshots/widget-styles-showcase-poster.png` | `stage` | Frame 0 of the stage GIF (Dark · Violet) at 900×260 RGBA, unquantised with an anti-aliased analytic corner mask, 99 KB. Useful as a fallback image, OG/social preview or README hero still. |
| `docs/screenshots/widget-styles-contact-sheet.png` | `transparent` frames | 1300×1056 2×4 contact sheet of all 8 styles with palette/contrast captions, 414 KB. Reference for reviews and promotion. |

The sequence (1.8 s per style = 1.4 s hold + 0.4 s horizontal slide, 14.4 s total):

| # | Style | Track (fictional) | State | Card background | Text | Accent (glyph) |
| --- | --- | --- | --- | --- | --- | --- |
| 1 | Dark · Violet | Midnight Bloom — Ari Solis | playing | `#14141B` | `#F5F5FA` | Violet `#7C5CFF` (white) |
| 2 | Light · Coral | Golden Hour — Mira Vale | paused | `#F4F4F8` | `#16161D` | Coral `#E5533D` (white) |
| 3 | Dark · Teal | Salt & Stars — Koi Harbour | playing | `#14141B` | `#F5F5FA` | Teal `#0D9488` (white) |
| 4 | Vivid · Custom Indigo + Coral | Neon Reverie — Juno Park | playing | custom hue 250 / L 17 (vivid) `#1A1145` | `#F5F5FA` | Coral vivid `#F2482F` (white) |
| 5 | Soft Pastel · Blue | Sea Glass — Lila North | paused | custom hue 212 / L 88 `#D5E0EB` | `#16161D` | Custom `#2F6FEE` (hue 220, L 56; white) |
| 6 | Dark · Custom Plum (58% opacity) | Velvet Static — Cinder Club | playing | custom hue 280 / L 32 @ 58% `#5B346F` over the stage/wallpaper (effective `#3D274C`) | `#F5F5FA` | Custom peach `#F2A35F` (**ink `#14141B`** glyph) |
| 7 | Light · Warm Amber | Sunday Static — Wren | paused | custom hue 38 / L 90 `#EFE8DC` | `#16161D` | Amber `#CC7A00` (white) |
| 8 | Dark · Pink | Afterglow — Sable June | playing | `#14141B` | `#F5F5FA` | Pink `#D946A8` (white) |

Motion: horizontal slide between styles (`easeInOutCubic`, new style enters from the
right), real-time progress fill + elapsed clock tick for playing styles, a gentle
two-beat play-circle pulse for paused styles, and a subtle alternating Ken Burns zoom
(1.025× ↔ 1.085×) on each cover during its hold. The loop is seamless: style 8 slides back
into style 1, and frame 0 is the settled Dark · Violet widget (so the poster/first frame
is clean).

## Files

```
tools/widget-showcase-gif/
  frame-generator.html   Self-contained HTML + CSS + inline SVG + JS: palette engine ported
                         from the accepted hybrid mockup, widget markup, 8 original covers,
                         STYLES sequence, timeline (window.renderAt(ms), window.__meta)
  capture.mjs            Node 22+ script: drives headless Edge over the DevTools Protocol
                         (CDP), captures 360 PNG frames per variant at 2x (1680x412 /
                         1800x520), or a single settled style still (--style)
  assemble.py            Python (Pillow + numpy): 2x -> 1x Lanczos downscale, shared global
                         palette, exact nearest-colour quantiser + ordered dither, analytic
                         corner mask, GIF writing, validation, poster, contact sheet,
                         optional light/dark previews
  regenerate.ps1         One-command regeneration for Windows PowerShell 5.1+
  requirements.txt       Python packages for assemble.py (Pillow 13.0.0, numpy 2.5.5)
  README.md              This file
```

The app, Gradle build and CI have **no dependency** on these tools; nothing here is
packaged into the APK.

## Scratch / cache convention (`.cache/<tool-name>/`)

All local generator/tool temp data lives under **`.cache/<tool-name>/`** at the repo root and
is git-ignored (see `.gitignore`). For this tool that is **`.cache/widget-showcase-gif/`**:
raw 2x frames (`frames-transparent/`, `frames-stage/`), optional Python packages (`py/`) or
virtualenv (`venv/`), static stills (`stills/`), review previews (`widget-styles-preview-*.png`)
and validation reports all stay there; Edge's throwaway browser profile is kept in the OS temp
folder. `.cache/`, `__pycache__/`, `*.pyc`, `*.pyo`, `.venv/`, `venv/`, `.pytest_cache/` and
`node_modules/` are listed in `.gitignore`, so scratch files never show up in `git status` or
flood the VS Code git view. Only final assets (`docs/screenshots/`) and sources (`tools/`)
belong in git — do not commit anything from `.cache/`. Future tools should follow the same
rule and keep scratch data under `.cache/<tool-name>/`.

## Prerequisites

* **Node.js 22+** on `PATH` (uses built-in `fetch` and `WebSocket`; no npm packages).
* **Microsoft Edge** (or Chromium-based Edge) installed. `capture.mjs` auto-detects the
  default Windows and macOS install locations, then falls back to `msedge.exe` /
  `microsoft-edge` on `PATH`; set the `EDGE_PATH` environment variable to override.
* **Python 3.10+** (tested with Python 3.14 on Windows 11) with the packages in
  `requirements.txt` (`Pillow==13.0.0`, `numpy==2.5.5`). Install them into the git-ignored
  cache (recommended; `regenerate.ps1` reuses them automatically) or a venv:

  ```powershell
  # from the repo root — cache-local packages (git-ignored); regenerate.ps1 picks them up
  python -m pip install --target .cache\widget-showcase-gif\py -r tools\widget-showcase-gif\requirements.txt

  # alternative: a cache-local virtualenv
  python -m venv .cache\widget-showcase-gif\venv
  .cache\widget-showcase-gif\venv\Scripts\python.exe -m pip install -r tools\widget-showcase-gif\requirements.txt
  # then run regenerate.ps1 with: -Python .cache\widget-showcase-gif\venv\Scripts\python.exe
  ```

  Or use any active Python environment that already has Pillow + numpy, or install into a
  custom folder (`python -m pip install --target <dir> -r tools/widget-showcase-gif/requirements.txt`)
  and pass `-ToolsPath <dir>` to `regenerate.ps1`.

On Windows, the capture step launches headless Edge (child processes + IPC + loopback
DevTools port). If you are running inside a restricted process sandbox (such as an Orca
worker sandbox) that blocks Edge, run the command outside that sandbox.

## Regenerate

From the repo root:

```powershell
# both GIFs + stage poster + contact sheet -> docs/screenshots/
# (scratch frames, previews, reports and cached deps -> .cache/widget-showcase-gif/)
powershell -ExecutionPolicy Bypass -File tools\widget-showcase-gif\regenerate.ps1

# first run only: install Pillow/numpy into the git-ignored cache (network once),
# and also write light/dark review previews into the cache
powershell -ExecutionPolicy Bypass -File tools\widget-showcase-gif\regenerate.ps1 -InstallDeps -ReviewArtifacts

# packages from a cache-local venv or custom folder
powershell -ExecutionPolicy Bypass -File tools\widget-showcase-gif\regenerate.ps1 `
  -Python .cache\widget-showcase-gif\venv\Scripts\python.exe
powershell -ExecutionPolicy Bypass -File tools\widget-showcase-gif\regenerate.ps1 `
  -ToolsPath .cache\widget-showcase-gif\py

# only one variant, or different compression settings
powershell -ExecutionPolicy Bypass -File tools\widget-showcase-gif\regenerate.ps1 -Variant stage
powershell -ExecutionPolicy Bypass -File tools\widget-showcase-gif\regenerate.ps1 -Dither 8 -DitherFlat 16
```

`regenerate.ps1` parameters: `-Variant transparent|stage|both` (default `both`),
`-OutDir` (default `docs\screenshots`), `-BuildDir` (default `.cache\widget-showcase-gif`;
git-ignored scratch for raw 2x frames, validation reports, previews and cached deps; override
to put scratch elsewhere), `-ToolsPath` (optional folder containing Pillow/numpy; when omitted
the script reuses `.cache\widget-showcase-gif\py` if present, otherwise the active Python),
`-Python` (default `python`), `-InstallDeps` (run `pip install --target
.cache\widget-showcase-gif\py -r requirements.txt` first; only needed once and is the only
step that uses the network), `-Dither` (10), `-DitherFlat` (16), `-PaletteColors` (255),
`-ReviewArtifacts` (also write light/dark preview PNGs into `BuildDir`). It creates the cache
folder itself and writes:

* `docs/screenshots/widget-styles-showcase.gif` (transparent, no poster)
* `docs/screenshots/widget-styles-showcase-stage.gif` (stage)
* `docs/screenshots/widget-styles-showcase-poster.png` (stage frame 0)
* `docs/screenshots/widget-styles-contact-sheet.png` (from the transparent run)
* raw 2x frames, validation JSON reports and optional previews in `BuildDir` (`.cache/`, git-ignored)

The pipeline is deterministic (same Edge/fonts/Pillow/numpy → same bytes), so
regenerating without changes reproduces the committed assets.

### Equivalent manual commands (cross-platform)

```powershell
# 1. capture 2x PNG frames (defaults to .cache/widget-showcase-gif/frames-<variant>/; --out <dir> overrides)
node tools/widget-showcase-gif/capture.mjs --variant transparent
node tools/widget-showcase-gif/capture.mjs --variant stage

# 2. assemble (deps from .cache/widget-showcase-gif/py, a venv, or any Python with Pillow+numpy)
$env:PYTHONPATH = ".cache\widget-showcase-gif\py"
python tools/widget-showcase-gif/assemble.py --frames .cache/widget-showcase-gif/frames-transparent `
  --out docs/screenshots --name widget-styles-showcase --no-poster `
  --contact-sheet docs/screenshots/widget-styles-contact-sheet.png `
  --report .cache/widget-showcase-gif/validation-report-widget-styles-showcase.json

python tools/widget-showcase-gif/assemble.py --frames .cache/widget-showcase-gif/frames-stage `
  --out docs/screenshots --name widget-styles-showcase-stage `
  --poster-name widget-styles-showcase-poster.png `
  --report .cache/widget-showcase-gif/validation-report-widget-styles-showcase-stage.json
```

Add `--previews --preview-dir .cache/widget-showcase-gif` for the light/dark review PNGs.
Useful `assemble.py` flags: `--dither` (0 disables ordered dithering; lower = smaller,
cleaner flat areas, higher = smoother gradients), `--dither-flat` (squared error above
which dithering kicks in), `--palette-colors` (default 255 + transparent slot = 256),
`--previews --preview-dir <dir>` (light/dark edge checks from decoded GIF frames; use a
folder under `.cache/`),
`--report <path>` (default writes `validation-report-<name>.json` next to the frames, i.e.
inside the `.cache/` frames folder),
`--contact-sheet <path>`, `--no-poster`, `--poster-name`, `--duration <ms>` (override
GIF frame delay).

## Customize

Everything is plain source in `frame-generator.html` (open it directly in a browser to
iterate, or use the static-frame URLs below):

* **Style sequence, tracks, colours:** the `STYLES` array. Each entry takes a `state`
  using the accepted mockup's palette-engine fields: `theme` (`dark`/`light`),
  `intensity` (`soft`/`vivid`), `bgMode` (`auto`/`custom`), `bgHue`, `bgL`, `bgOpacity`,
  `textMode` (`auto`/`custom`), `textHue`, `textL`, `accentPreset` (0–7, or 8 = custom)
  and `accentHue`/`accentL`. Accent presets: Violet, Blue, Teal, Green, Amber, Coral,
  Pink, Slate (each with soft/vivid hexes). Add, remove or reorder entries freely —
  `resolvePalette` enforces the soft/vivid saturation rules, auto-contrast text, and
  white-or-ink play/pause glyph. Keep accent contrast against the effective background
  ≥ 3:1 and text contrast ≥ 4.5:1 for tasteful results.
* **Cover art:** the `ART` object holds eight inline-SVG covers (gradient ids `a1-*` …
  `a8-*`). Add a new SVG string and reference it from a style's `art` field. Keep the
  viewBox `0 0 201 206` and unique gradient ids.
* **Tracks/clock/progress:** `track: { title, artist, duration (seconds), elapsed0 }` and
  `playing: true|false`. Playing styles advance progress/clock in real time; paused styles
  hold still except for the play-circle pulse. Longer durations make the progress fill
  move more slowly (the shipped 1:48–4:11 mix moves ~4–8 px per hold).
* **Durations, fps, loop length:** `FPS`, `HOLD_MS`, `TRANS_MS` near the top of the
  `<script>`. GIF delays are stored in centiseconds, so keep `1000 / FPS` a multiple of
  10 ms (25 fps = 40 ms works; 30 fps would round). The frame count, manifest and capture
  loop adapt automatically. Re-run capture + assemble after changing them. (The
  `--previews` frame picks 0/45/225 in `assemble.py` assume the default timeline;
  they are optional review images only.)
* **Size, padding, stage colours, corner radius:** `VARIANTS` (`transparent`: 840×206;
  `stage`: 900×260 with 30/27 px padding), the stage background gradient and shadow in
  `buildScaffold()`, and `.w-*` CSS rules (title/artist sizes, controls, progress bar).
  The analytic corner radius comes from `outerRadius` in `window.__meta` (48 for the
  strip, 44 for the stage) and is applied in `assemble.py`.
* **Captions / contact sheet text:** the README caption lives in `README.md`; the contact
  sheet header, cell captions and palette/contrast detail lines are in
  `make_contact_sheet()` in `assemble.py`. The GIF comment metadata is in `assemble.py`.
* **Embedded README layout:** `README.md` → `## ✨ Widget styles` uses the stage GIF at
  `width="900"` with a `<sub>` caption, followed by the four static phone captures.

## Render a single static style frame (README heroes, OG/social images)

Open `frame-generator.html` with URL parameters, or use headless Edge to write a PNG
directly (rounded, antialiased corners on a transparent background):

* `frame-generator.html?variant=stage&style=3` — settled frame for style 3
  (`style=1..8`; 1 = Dark · Violet, 3 = Dark · Teal, …). Add `&t=<ms>` instead of `style`
  for any moment on the 14.4 s loop (e.g. `t=1560` for a mid-slide frame).
* `variant=transparent` (default) gives the 840×206 widget strip with transparent corners;
  `variant=stage` gives the 900×260 stage panel.

```powershell
# 1x PNG with transparent rounded corners, e.g. 900x260 stage still of style 3 (Dark · Teal)
$cache = Join-Path (Get-Location) '.cache\widget-showcase-gif'   # run from the repo root; git-ignored
New-Item -ItemType Directory -Force -Path "$cache\stills","$cache\edge-profile" | Out-Null
& "C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe" --headless=new --disable-gpu `
  --hide-scrollbars --force-device-scale-factor=1 --window-size=900,260 `
  --default-background-color=00000000 --user-data-dir="$cache\edge-profile" `
  --screenshot="$cache\stills\style-3-stage.png" `
  "file:///<repo>/tools/widget-showcase-gif/frame-generator.html?variant=stage&style=3"

# 2x PNG (1800x520) through the CDP capture script (same renderer as the GIF frames);
# defaults to .cache/widget-showcase-gif/stills/style-3-stage.png, --out <dir> overrides
node tools/widget-showcase-gif/capture.mjs --variant stage --style 3
```

(Edge's CLI needs absolute paths for `--user-data-dir` and `--screenshot`, hence the `$cache`
variable; run the snippet from the repo root.) For the 840×206 transparent strip use
`--window-size=840,206` and `variant=transparent`. Layout sanity check without capturing:
`node tools/widget-showcase-gif/capture.mjs --variant transparent --inspect` (prints the
measured title/artist/controls/clock/progress boxes and writes
`layout-inspect-transparent.json` to `.cache/widget-showcase-gif/`).

## Validation

`assemble.py` validates every GIF it writes and exits non-zero on failure:

* parses the GIF89a blocks with its own parser (canvas size, 360 frames, delays summing
  to 14,400 ms, `loop=0`, `disposal=1` on every frame, transparency index 0, global colour
  table only, full first frame);
* decodes all 360 composited frames with Pillow and compares them pixel-by-pixel with the
  intended quantised frames (expected 0 mismatched pixels, 0 alpha mismatches);
* prints a summary line and writes the full report JSON (`validation-report-<name>.json`),
  by default next to the frames under `.cache/widget-showcase-gif/`, or to `--report <path>`.

Current assets (verified by regenerating them from this tool): both GIFs pass with
`pixelExact=True`, 360 frames, 14,400 ms, loop 0. The outputs were also cross-checked
during development with the Windows .NET GDI+ GIF decoder (360 frames, 14,400 ms, loop 0,
frame-39 pixels identical to Pillow). GIF transparency is 1-bit, so the rounded outer
corners are clean at display size but show slight stair-stepping under 4× zoom; the
poster PNG keeps the anti-aliased mask. The previews from `-ReviewArtifacts` composite
decoded GIF frames on white (`#FFFFFF`) and GitHub dark (`#0D1117`) for edge checks.

## Notes and credits

* **Palette engine, geometry and icons** are ported from the accepted hybrid widget
  appearance mockup (`accepted-widget-appearance/mockup-hybrid.html`, a design artifact not
  tracked in this repo): saturation levels (soft bg/text/accent 36/45/85%, vivid
  60/70/96%), auto-text luminance threshold 0.19, contrast helpers, 8 accent presets,
  12% skip-circle and 16% progress-track overlays, Material-style play/pause/skip/note
  paths. The widget geometry mirrors the README hero captures (`docs/screenshots/style-*.png`)
  and `app/src/main/res/layout/media_widget_root.xml` proportions at 840×206.
* **Artwork and track names** are original/fictional (inline SVG + invented titles and
  artists) so nothing copyrighted is shipped.
* **Fonts:** the renders use the system Segoe UI family (not bundled). On systems without
  Segoe UI the page falls back to `system-ui`; text metrics may shift slightly and
  regenerated frames will differ from the committed ones.
* **Tool versions:** the committed GIFs were produced with Microsoft Edge 159, Node 22.21,
  Python 3.14, Pillow 13.0.0 and numpy 2.5.5 on Windows; other versions may produce
  slightly different antialiasing or compression bytes while keeping the same layout and
  timeline.
