# Development

## Project structure

```
app/src/main/kotlin/com/mediawidget/app/
  MediaWidgetApplication.kt        Starts media tracking + renderer; watches theme, screen/wake and
                                   app lifecycle changes for widget re-syncs
  MainActivity.kt                  Launcher activity (edge-to-edge Compose shell)
  appearance/
    WidgetAppearance.kt            Appearance model/defaults, accent presets, saturation rules
    AppearancePalette.kt           Pure-Kotlin palette/contrast engine (JVM-testable)
    AppearanceRandomiser.kt        Full-range randomise roll + 2:1 text retry/fallback
    AppearanceStore.kt             SharedPreferences codec + app-default/per-widget store
    AppearanceState.kt             Pure app-default + per-widget state, fallback/seeding, summary
  ui/home/MediaWidgetHomeScreen.kt App shell: real styled widget preview, Appearance button,
                                   notification-access row, compact Add-widget card/pin button
  ui/appearance/AppearanceScreen.kt Shared compact Appearance screen (app default + per-widget
                                   config), sticky preview, selector controls, Reset/Use app default
  ui/widget/MediaWidgetCard.kt     Compose rendering of the real 4x1 widget (Home + previews)
  ui/theme/                        Material 3 theme for the app shell
  media/
    MediaNotificationListener.kt   NotificationListenerService that grants access to media sessions
    MediaSessionRepository.kt      Tracks active MediaControllers, selected session, metadata,
                                   artwork, playback position estimation and transport controls
    NowPlayingState.kt             Snapshot model + selection/progress/time formatting helpers
  widget/
    MediaWidgetReceiver.kt         AppWidgetProvider: full render + per-widget cleanup on delete
    MediaWidgetActionReceiver.kt   Receives the widget buttons' broadcasts (prev / play-pause / next)
    MediaWidgetRenderer.kt         Classic RemoteViews renderer: per-widget palettes, full render +
                                   in-place partial updates, wake/home re-sync passes, 1 s ticker
                                   with periodic content self-heal, system-theme repaint passes
    WidgetRefreshPolicy.kt         Pure policy: full vs partial update mode, resync-trigger actions,
                                   progress-ticker guards
    RemoteViewsPalette.kt          Applies palette tokens to RemoteViews (opaque tint + imageAlpha)
    WidgetConfigActivity.kt        Launcher add/reconfigure per-widget config (Use app default/Done/Cancel)
    WidgetPin.kt                   requestPinAppWidget helper, outcome policy, WidgetPinReceiver
app/src/main/res/
  xml/media_widget_info.xml        AppWidgetProviderInfo (4x1 one-row, resizable, configurable)
  layout/media_widget_root.xml     The widget layout (stable view ids for partial updates)
  layout/media_widget_loading.xml  Placeholder shown until the first full render
  layout/widget_picker_preview.xml Static 4×1 preview shown in the launcher's widget picker
  drawable/widget_preview_art.xml  Preview artwork tile (gradient + note glyph)
  drawable/widget_*.xml            White shape resources tinted/alpha-set at render time:
                                   card/card_clip, artwork, distinct prev/primary/next controls,
                                   progress
  drawable/ic_{play,pause,skip_previous,skip_next,music_note}.xml  Widget icons
  drawable-nodpi/widget_preview_{badge,image}.png  Preview badge (note glyph + halo) and the
                                   previewImage bitmap fallback for older launchers
docs/
  install.md                       Direct-APK install/sideload guide
  architecture.md                  Media integration, RemoteViews blink fix, appearance store,
                                   theme repaint and pin-widget flow
  behavior.md                      Current behavior, appearance/per-widget rules, known limitations
  development.md                   This file: project structure, toolchain/build, tests
  ci-and-releases.md               CI workflow, release signing and verification
  screenshots/                     README hero style strips and fresh app captures
                                   (widget-{playing,paused}.png kept for the engineering log)
  install/                         Direct-APK install, notification-access and current-app captures (see install.md)
  mockups/                         Design exploration HTML mockups
  media-integration-report.md      Engineering log
  start-report.md                  Project start report
tools/
  widget-showcase-gif/             README showcase GIF generator (see its README.md)
```

## Toolchain and build

| Tool | Version / location |
| --- | --- |
| Android Gradle Plugin | 9.0.1 (from the official `android` CLI `empty-activity` template) |
| Gradle | 9.1.0 (wrapper, `gradle/wrapper/gradle-wrapper.properties`) |
| Kotlin | 2.3.20 |
| Compose BOM | 2026.03.01 |
| compileSdk / targetSdk | 37 (`platforms/android-37.0`, `build-tools/37.0.0`) |
| minSdk | 24 |
| JDK | 17 or newer to run Gradle (local: Android Studio bundled JBR 25; CI and F-Droid: JDK 21); Kotlin/Java target 17 |

`local.properties` points at the local Android SDK and is ignored by git.

```powershell
# From the project root, with JAVA_HOME and ANDROID_HOME set (or use Android Studio's terminal)
.\gradlew.bat assembleDebug
.\gradlew.bat testDebugUnitTest
.\gradlew.bat assembleDebugAndroidTest
.\gradlew.bat connectedDebugAndroidTest   # needs a running emulator/device; grants listener via adb shell

# Install and launch on a running emulator / device
adb install -r app\build\outputs\apk\debug\app-debug.apk
adb shell am start -n com.mediawidget.app/.MainActivity

# Grant notification access from a dev machine instead of tapping through Settings:
adb shell cmd notification allow_listener com.mediawidget.app/com.mediawidget.app.media.MediaNotificationListener
```

Note: AGP 9.0.1 was tested up to compile SDK 36.1, so it prints an advisory warning for
compile SDK 37.0. The build succeeds; `android.suppressUnsupportedCompileSdk=37.0` in
`gradle.properties` silences the warning as AGP documents.

Release builds are set up for reproducible output across environments: build-tools 37.0.0 is
pinned, the Kotlin compiler runs on the Gradle JVM with `jvmTarget = 17` (no separately
provisioned JDK 17 toolchain), the prebuilt AndroidX native libraries are never stripped, and the
non-deterministic baseline-profile (`ArtProfile`) tasks are disabled. GitHub Actions uses JDK 21 to
match F-Droid's buildserver.

## Tests

- `app/src/test/.../appearance/AppearancePaletteTest.kt` – local JUnit tests for HSL conversion,
  luminance/contrast, alpha helpers, palette resolution for themes/intensities/backgrounds/text/
  accents, transition/contrast notes and tint helpers.
- `app/src/test/.../appearance/AppearanceStateTest.kt` – per-widget preference keys and round-trip,
  legacy-global migration, fallback/copy-on-add/delete cleanup, existing-widget preservation on
  app-default edits/reset, per-widget palette resolution, System-theme light/dark flipping and
  `appearanceSummary`.
- `app/src/test/.../appearance/WidgetAppearanceTest.kt` – defaults, clamping/sanitizing, enum
  parsing, existing global preference codec round-trip and accent preset values.
- `app/src/test/.../appearance/AppearanceRandomiserTest.kt` – 15 local JUnit tests covering the
  Randomise appearance roll over 1000+ seeded rolls: always Custom background, accent and text;
  uniform full-range hues/lightness for background and accent (mid-tones and endpoints included),
  opacity restricted to 88–100, Theme/Intensity full range; 2:1 title/secondary/control text floor
  across worst-case black/white backdrops and anchors; per-role text retry keeping background and
  accent fixed; fixed readable Custom text fallback on zero/exhausted attempts and fixed last-resort
  looks; auto-ink glyph ≥ 3:1; manual contrast warning/accent note allowed; deterministic seeds,
  no immediate repeat, System theme resolution and unchanged defaults/Reset behavior.
- `app/src/test/.../widget/WidgetPinTest.kt` – pure quick-add outcome decision (refused, silent
  add, launcher UI opened, silent ignore → fallback).
- `app/src/test/.../widget/WidgetRefreshPolicyTest.kt` – full/partial update mode selection
  (invisible vs visible widget), progress-ticker guards (screen off, paused, no duration, no
  widgets), wake/unlock/home partial re-sync actions, screen-off full re-sync and unrelated
  actions ignored.
- `app/src/test/.../media/NowPlayingStateTest.kt` – local JUnit tests for progress/time formatting,
  `progressLevel`, live-position extrapolation and active-session selection.
- `app/src/test/.../media/ArtworkSignatureTest.kt` – pure-Kotlin tests for the inline-artwork content
  signature used to detect bitmap changes without retaining the source bitmap: stable signature for
  identical content, dimension changes, sampled corner/center pixel changes and 1×1 artwork.
  Total: **87 JVM unit tests**.
- `app/src/androidTest/.../media/MediaSessionRepositoryTest.kt` – end-to-end instrumented test
  that grants notification access via adb shell, creates a real `MediaSession` with metadata,
  artwork and duration, and verifies the repository mirrors it and forwards pause/play/next/previous
  through `TransportControls`; also verifies that a bitmap change published for the same
  title/artist/album replaces the mirrored artwork (staged skip metadata) and that the playing
  app's badge bitmap is rendered for the session's package.
- `app/src/androidTest/.../ui/home/MediaWidgetHomeScreenTest.kt` – Compose UI test asserting the
  home screen headline, widget setup steps, real widget preview, Appearance button and
  Notification access row are displayed.

## README showcase GIF

The animated style-showcase GIF at the top of the README (`docs/screenshots/widget-styles-showcase-stage.gif`)
is rendered from an HTML/SVG frame generator based on the accepted widget mockup, not captured from a
phone. To regenerate or customize it — or the transparent strip variant, poster PNG and contact sheet —
see [`tools/widget-showcase-gif/README.md`](../tools/widget-showcase-gif/README.md). The tooling needs
Node.js, Microsoft Edge and Python with Pillow/numpy; it adds no app, Gradle or CI dependency.

Put any generator/tool scratch data (cached Python packages or venvs, extracted frames, previews,
validation reports, downloaded helpers) under the repo-local, git-ignored `.cache/<tool-name>/` folder
— e.g. `.cache/widget-showcase-gif/`; `.gitignore` also covers `__pycache__/`, `*.pyc`, `*.pyo`,
`.venv/`, `venv/`, `.pytest_cache/` and `node_modules/`. Keep temporary files out of tracked folders
and out of other hidden worktree-root folders.
