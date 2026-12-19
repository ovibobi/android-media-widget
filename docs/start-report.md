# Media Widget — project report

Last updated: 2026-12-18 (project started 2026-12-18)
Workspace: `<workspace>` (git repository `ovibobi/android-media-widget`, branch `main`)

> This file started as the kickoff report when the workspace was empty. It has been refreshed to
> describe the **current** project. For the chronological engineering log (every feature, fix and
> verification run) see [`media-integration-report.md`](media-integration-report.md).

## 1. Project summary

**Media Widget** is a one-row (4×1) home-screen media widget for Android that mirrors whatever is
playing on the phone — the same `MediaSession` that powers the notification-shade media controls —
and controls it with previous / play-pause / next buttons.

- **Player-agnostic**: uses `MediaSessionManager.getActiveSessions()` via a
  `NotificationListenerService`, so YouTube Music, Tidal, Spotify, podcasts, browsers, etc. all work
  without a per-app integration. Verified live with YouTube Music and Tidal.
- **App shell**: Jetpack Compose (Material 3) with the notification-access flow, a live
  "Now playing" card with controls, and an "Add widget to home screen" pin button (API 26+).
- **Widget**: classic Android `RemoteViews` (`AppWidgetProvider` + XML layout) with **partial
  in-place updates** (`AppWidgetManager.partiallyUpdateAppWidget`). This avoids launcher
  re-inflation (HyperOS blink) and lets the progress bar and elapsed clock advance every second
  while interactions update text/icons/artwork in place.
- **Widget layout** (chosen variant B from the HTML mockup rounds in `docs/mockups/`): dark 24 dp
  rounded card; full-bleed album art flush with the left edge (rounded left corners, square right
  edge) with the playing app's monochrome badge in the bottom-right corner (22 dp white glyph +
  soft dark halo all around); title + artist and round prev / play-pause / next buttons; right-aligned
  self-ticking `elapsed / duration` clock; a 4 dp progress bar spanning the full content column
  width underneath the text and buttons. 4×1 (`minWidth` 250 dp, `minHeight` 40 dp, horizontal
  resize only).
- **Docs & screenshots**: `README.md` (overview, screenshots, architecture, tests, build),
  `docs/media-integration-report.md` (engineering log), `docs/mockups/` (design explorations),
  `docs/screenshots/` (README captures from the phone).

## 2. Toolchain

- Android Studio bundled JBR JDK 25 (`C:\Program Files\Android\Android Studio\jbr`), Kotlin
  toolchain 17
- Android SDK: platforms `android-37.0`, build-tools `37.0.0`; `JAVA_HOME` / `ANDROID_HOME` set for
  Gradle; `android.suppressUnsupportedCompileSdk=37.0` in `gradle.properties`
- Official `android` CLI `1.1.17205650` scaffolded the project
- AGP 9.0.1, Gradle 9.1.0 (wrapper), Kotlin 2.3.20, Compose BOM 2026.03.01
- compileSdk / targetSdk 37, minSdk 24
- Emulator `medium_phone` (API 36, Android 16, google_apis_playstore, x86_64) for verification and
  instrumented tests; physical test device: Xiaomi 17 Ultra (HyperOS, Android 17) over wireless adb
- Jetpack Glance 1.2.0 was used for the first widget implementation and has since been **removed**
  (the widget is now classic RemoteViews)

## 3. Current project layout

```
app/src/main/kotlin/com/mediawidget/app/
  MediaWidgetApplication.kt        Starts media tracking + the widget renderer
  MainActivity.kt                  Launcher activity (edge-to-edge Compose shell)
  ui/home/MediaWidgetHomeScreen.kt App shell: notification-access flow, now-playing card, pin button
  ui/theme/                        Material 3 theme for the app shell
  media/
    MediaNotificationListener.kt   NotificationListenerService granting access to media sessions
    MediaSessionRepository.kt      Tracks active MediaControllers, selected session, metadata,
                                   artwork, position estimation and transport controls
    NowPlayingState.kt             Snapshot model + selection/progress/time formatting helpers
  widget/
    MediaWidgetReceiver.kt         AppWidgetProvider: full render of the widget layout
    MediaWidgetActionReceiver.kt   Receives widget button broadcasts (prev / play-pause / next)
    MediaWidgetRenderer.kt         RemoteViews renderer: full render + in-place partial updates
                                   + 1 s progress-bar ticker while playing
app/src/main/res/
  xml/media_widget_info.xml        AppWidgetProviderInfo (4x1 one-row, horizontally resizable)
  layout/media_widget_root.xml     Widget layout with stable view ids for partial updates
  layout/media_widget_loading.xml  Placeholder shown until the first full render
  layout/widget_picker_preview.xml Static 4×1 preview shown in the launcher's widget picker
  drawable/widget_*.xml            Card/artwork/control/progress backgrounds
  drawable/ic_{play,pause,skip_previous,skip_next,music_note}.xml  Widget icons
app/src/test/.../media/NowPlayingStateTest.kt              local JUnit tests (11)
app/src/androidTest/.../media/MediaSessionRepositoryTest.kt  end-to-end MediaSession tests (2)
app/src/androidTest/.../ui/home/MediaWidgetHomeScreenTest.kt Compose UI test (1)
docs/                            report, engineering log, mockups, README screenshots
```

## 4. How it works

1. **Access** — the user enables **Media Widget** under system **Notification access**;
   `MediaNotificationListener` receives media-session callbacks.
2. **Tracking** — `MediaSessionRepository` registers callbacks on all active `MediaController`s,
   picks the session to mirror (playing first, else most recently active), estimates playback
   position from `PlaybackState` (`position + elapsed × speed`), reads duration/title/artist/album
   from metadata, and publishes a `NowPlayingState` `StateFlow`.
3. **Artwork** — inline bitmaps from `METADATA_KEY_ART` / `METADATA_KEY_ALBUM_ART` (scaled to
   192 px, synchronously so text + art publish together) or URI artwork
   (`METADATA_KEY_ART_URI` / `METADATA_KEY_ALBUM_ART_URI`, content thumbnails with stream
   fallback). Inline bitmaps are compared **by content**, so when a player publishes a skip in
   stages (new title first, new bitmap in a later metadata update with identical text) the cover is
   replaced as soon as the new bitmap arrives instead of sticking on the previous song's artwork.
   A monochrome **playing-app badge** is overlaid bottom-right on the artwork: white glyph over a
   soft dark halo on all sides (O2: silhouette enlarged ~1.3 dp, blurred ~2 dp radius, 62 % black,
   no offset), taken from the app's Android 13+ monochrome layer, else its adaptive foreground
   layer (API 26+), else the music-note fallback; the glyph's visible alpha bounds are normalized
   to the 22 dp badge box and cached per package.
4. **Actions** — buttons use explicit `PendingIntent` broadcasts to `MediaWidgetActionReceiver`,
   which calls `MediaSessionRepository.togglePlayPause()` / `skipNext()` / `skipPrevious()` →
   `TransportControls` on the selected controller. Unsupported buttons are dimmed/disabled. Tapping
   the widget body opens the player that owns the session (or the app when there is no session).
5. **Rendering** — `MediaWidgetRenderer` renders the layout once per widget
   (`MediaWidgetReceiver.onUpdate` → `updateAppWidget`) and applies all later changes with partial
   updates (`partiallyUpdateAppWidget`):
   - state changes (title/artist, artwork, play/pause icon, button availability, clock base,
     duration text, progress, placeholder vs. content) are a single partial update applied to the
     existing views;
   - a 1 s ticker sends progress-only partial updates while playing, so the bar advances by itself;
   - the elapsed clock is a native `Chronometer` that ticks in the launcher process;
   - the clock row and progress bar are always kept in the layout while a session is shown (empty
     bar + elapsed clock if the duration is briefly unknown), so skipping tracks never makes the
     row jump up or down.

## 5. Decisions and deviations

- **AGP version**: kept the template's AGP 9.0.1 / Gradle 9.1.0; AGP prints an advisory warning for
  compile SDK 37.0, silenced by `android.suppressUnsupportedCompileSdk=37.0` as AGP documents.
  Upgrading AGP remains an optional follow-up.
- **Real media sessions instead of demo data**: the initial demo playlist / Glance state store was
  replaced by `MediaSessionRepository` + `MediaNotificationListener`.
- **Classic RemoteViews instead of Jetpack Glance**: Glance always re-emits a full RemoteViews
  tree, which HyperOS re-inflates on every update (visible blink and elements jumping). The widget
  was redesigned as a classic `AppWidgetProvider` + XML layout using partial updates, which
  applies changes in place. This is what makes the self-advancing progress bar and flash-free
  interactions (play/pause/next/previous) possible on HyperOS.
- **4×1 one-row design, variant B**: chosen from HTML mockup rounds in `docs/mockups/`
  (`widget-4x1.html`, `widget-4x1-round2.html`, `widget-4x1-round3.html`): flush-left full-bleed
  artwork, title/artist + controls, right-aligned clock above a full-content-width progress bar.
  Earlier 4×2-bound widget instances on a launcher keep their old cell size until removed and
  re-added.
- **Always-visible progress bar**: fixed a layout jump during skips where hiding the bar when a
  player omitted duration shortened the centred content column.
- **Staged metadata**: some players (e.g. Tidal) announce a skip in two steps; the new title can be
  visible for a frame or two with the old cover until the player publishes the new bitmap, at
  which point the widget swaps it in immediately.
- **Playing-app badge (A + M2 + O2)**: mockups `docs/mockups/widget-4x1-app-icon.html`,
  `widget-4x1-app-icon-mono.html`, `widget-4x1-app-icon-badge-shadow.html`,
  `widget-4x1-app-icon-badge-outline.html` and `widget-4x1-app-icon-badge-soft-outline.html`
  explored where and how to show the playing app's icon. The owner chose **A** (badge on the
  artwork, bottom-right) and **M2** (bare monochrome glyph, no chip); the dark treatment went from
  S1 (soft shadow) through crisp outline and soft-outline tests and was finally set to **O2 · soft
  halo** (softer dark halo all around, no offset).
- **Pin button in the app shell**: `AppWidgetManager.requestPinAppWidget` (API 26+, launcher
  support checked).
- **Widget-picker preview**: the picker now shows a static preview of the real 4×1 layout via
  `previewLayout` (API 31+) with a `previewImage` bitmap fallback for older launchers.
- **No seeking**: progress is display-only on the widget and in the app shell.
- **Git**: the repo was initialised and pushed to GitHub (`ovibobi/android-media-widget`, private, branch
  `main`) after the initial scaffold. Per the owner's standing rule, commits and pushes are only
  made with explicit approval.
- **Sandbox note**: `android` CLI, Gradle and the emulator need escalated (full-access) sandbox
  permissions because they write caches under `%USERPROFILE%\.gradle` / `%USERPROFILE%\.android`
  and temp folders outside the workspace.

## 6. Verification (current)

| Check | Result |
| --- | --- |
| Build | `gradlew assembleDebug testDebugUnitTest assembleDebugAndroidTest` → `BUILD SUCCESSFUL` |
| Unit tests | `NowPlayingStateTest`: 11 tests, 0 failures (progress/time formatting, `progressLevel`, live-position extrapolation, active-session selection) |
| Instrumented tests (emulator API 36) | `connectedDebugAndroidTest`: 4 tests, 0 failures, 0 skipped — `MediaSessionRepositoryTest.activeSession_isMirroredAndControlled`, `artwork_followsBitmapChangesEvenWhenTrackTextStaysTheSame`, `appBadge_isRenderedForPlayingPackage`, `MediaWidgetHomeScreenTest.headline_andWidgetSetupSteps_areShown` |
| Widget provider | `dumpsys appwidget`: 4×1, `min=(64001x10241)` (250×40 dp), `resizeMode=1` horizontal, `widgetCategory=1`; `initialLayout`/layout ids valid |
| Emulator: live session | Rendered live test session with artwork, title/artist, clock and progress; pause/next/previous work; progress bar advances every second in place; partial updates produce only localized frame changes (no blank/re-inflate) |
| Emulator: staged skip | Progress-bar track never disappears, button position constant (no layout shift), artwork switches from old to new bitmap for the same title/artist/album |
| Phone (Xiaomi 17 Ultra, HyperOS, Android 17) | Live mirroring with YouTube Music and Tidal; in-place interaction recording: 0 frame transitions > 50 %, only artwork region changes on track change, bar tip and clock advance per second; staged-skip recording: progress-bar band constant (51.7–52.1), button centroid constant (no vertical shift), artwork mean colour changed correctly across all three tracks |
| Phone: playing-app badge (Tidal) | Real Tidal monochrome glyph shown bottom-right on the artwork (22 dp, 6 dp inset) with the O2 soft halo all around; verified on dark/photo covers and on a white cover ("Are You OK?", playing and paused) where the dumped badge bitmap and widget capture show an even soft halo on every side; updated in place, no layout shift |
| Launcher widget picker (HyperOS phone + Pixel Launcher emulator) | Shows a preview of the actual 4×1 widget layout (dark card, gradient note cover with badge, sample title/artist, controls, clock, progress bar) instead of the app icon; verified in HyperOS "Add Widget" and Pixel Launcher widget search. |
| Screenshots | Committed README captures in `docs/screenshots/`; wider verification contact sheets in `app/build/outputs/screenshots/` (build output, not committed) |

## 7. Where the project stands / next steps

The app is feature-complete for the current scope: real media-session mirroring, 4×1 widget with
in-place updates, live progress bar and clock, and working transport controls, verified on the
emulator and on a HyperOS phone. The docs are refreshed and the GitHub repository is up to date.

Suggested next steps if the owner wants to continue:

1. **Seeking** on the widget / in the app shell (`TransportControls.seekTo`).
2. **Multiple sessions**: a picker or per-widget player preference instead of "playing, else most
   recent".
3. **Widget configuration activity** (the picker preview is done).
4. **AGP upgrade** once an AGP release officially supporting compile SDK 37 is available (with the
   matching Gradle wrapper version).
5. Optional polish: show a dedicated "staged" state while a player announces a skip, and support
   longer/expanded widget sizes or a second layout for taller cells.
