# Media Widget

A one-row (4×1) home-screen media widget for Android, built with Kotlin: a Jetpack Compose app
shell and a classic Android `RemoteViews` widget that updates its views in place.

The widget mirrors whatever is playing on the phone — the same media session that powers the media
controls in the notification shade. Any app that publishes a media session works: YouTube Music,
Tidal, Spotify, podcasts, browsers, etc. It shows the current track, artist, album art and playback
progress, and its buttons send play/pause, previous and next to the active player.

## Screenshots

Real captures from the phone (Tidal on a white album cover — playing on the left, paused on the
right). The small monochrome glyph in the corner of the artwork is the playing app's own icon
(Tidal's diamonds):

| Playing (Tidal) | Paused (Tidal) |
| --- | --- |
| ![Media Widget playing: "Are You OK?" by Camilla Sparksss](docs/screenshots/widget-playing.png) | ![Media Widget paused: "Are You OK?" by Camilla Sparksss](docs/screenshots/widget-paused.png) |

The one-row (4×1) widget shows full-bleed album artwork with the playing app's monochrome badge in
the bottom-right corner, title and artist, previous / play-pause / next buttons, a right-aligned
`elapsed / duration` clock and a progress bar spanning the full content width underneath the text
and the buttons. While a track plays, the clock and progress bar advance in place every second
without redrawing the rest of the widget.

## What is in the project

```
app/src/main/kotlin/com/mediawidget/app/
  MediaWidgetApplication.kt        Starts media tracking + the widget renderer
  MainActivity.kt                  Launcher activity (edge-to-edge Compose shell)
  ui/home/MediaWidgetHomeScreen.kt App shell: notification-access flow, now-playing card,
                                   "Add widget to home screen" pin button (API 26+)
  ui/theme/                        Material 3 theme for the app shell
  media/
    MediaNotificationListener.kt   NotificationListenerService that grants access to media sessions
    MediaSessionRepository.kt      Tracks active MediaControllers, selected session, metadata,
                                   artwork, playback position estimation and transport controls
    NowPlayingState.kt             Snapshot model + selection/progress/time formatting helpers
  widget/
    MediaWidgetReceiver.kt         AppWidgetProvider: full render of the widget layout
    MediaWidgetActionReceiver.kt   Receives the widget buttons' broadcasts (prev / play-pause / next)
    MediaWidgetRenderer.kt         Classic RemoteViews renderer: full render + in-place partial updates
                                   + 1 s progress-bar ticker while playing
app/src/main/res/
  xml/media_widget_info.xml        AppWidgetProviderInfo (4x1 one-row, horizontally resizable, home screen)
  layout/media_widget_root.xml     The widget layout (stable view ids for partial updates)
  layout/media_widget_loading.xml  Placeholder shown until the first full render
  layout/widget_picker_preview.xml Static 4×1 preview shown in the launcher's widget picker
  drawable/widget_preview_art.xml  Preview artwork tile (gradient + note glyph)
  drawable/widget_*.xml            Card/artwork/control/progress backgrounds
  drawable/ic_{play,pause,skip_previous,skip_next,music_note}.xml  Widget icons
  drawable-nodpi/widget_preview_{badge,image}.png  Preview badge (note glyph + halo) and the
                                   previewImage bitmap fallback for older launchers
docs/
  screenshots/widget-{playing,paused}.png  The README captures above
```

## How the media integration works

1. **Access** — `MediaNotificationListener` is a `NotificationListenerService`. When the user
   enables **Media Widget** under system **Notification access**, Android lets
   `MediaSessionManager.getActiveSessions(listenerComponent)` return a `MediaController` for every
   player that currently exposes a media session, and delivers
   `OnActiveSessionsChangedListener` updates. This is the same mechanism Android uses for the
   media controls in the notification shade; it works with any player, not a fixed list of apps.
2. **Tracking** — `MediaSessionRepository` keeps callbacks on all active controllers
   (`onMetadataChanged`, `onPlaybackStateChanged`, `onSessionDestroyed`), picks the session to
   mirror (playing sessions first, then the most recently active one) and publishes a
   `NowPlayingState` `StateFlow` on every media event. Playback position is estimated from the
   player's `PlaybackState` (reported position + elapsed time × speed using
   `lastPositionUpdateTime`); duration comes from the player's metadata. The app shell advances
   the position locally every 500 ms while playing.
3. **Artwork** — album art is taken from `METADATA_KEY_ART` / `METADATA_KEY_ALBUM_ART` (scaled to
   192 px for the widget; inline bitmaps are scaled synchronously so a track change publishes text
   and artwork together) or, when only a URI is published, loaded from `METADATA_KEY_ART_URI` /
   `METADATA_KEY_ALBUM_ART_URI` (content thumbnails with a stream fallback). Inline bitmaps are
   compared by content rather than only by track text, so when a player publishes a skip in stages
   (new title first, new bitmap in a later metadata update with identical text) the widget's cover
   catches up as soon as the new bitmap arrives instead of keeping the previous song's artwork.
   If the player exposes no artwork, a music-note placeholder is shown.
   A small **monochrome badge of the playing app** is overlaid in the bottom-right corner of the
   artwork (22 dp glyph, 6 dp inset): a white glyph over a **soft dark halo on all sides** (the
   glyph silhouette enlarged ~1.3 dp and Gaussian-blurred, ~1.8 dp sigma, 62 % black — no
   directional offset, chosen as option O2 from
   `docs/mockups/widget-4x1-app-icon-badge-soft-outline.html` and blurred manually on the small
   cached badge mask) so it stays legible on light and busy covers. The glyph comes from the
   app's Android 13+ monochrome icon layer, else its adaptive foreground layer tinted white
   (API 26+), else the music-note fallback; the visible glyph is normalized to fill the badge box
   and cached per package so it swaps instantly when another player takes over.
4. **Actions** — widget buttons use explicit `PendingIntent` broadcasts to
   `MediaWidgetActionReceiver`, which calls `MediaSessionRepository.togglePlayPause()` /
   `skipNext()` / `skipPrevious()` → the selected controller's `TransportControls`
   (`play`/`pause`/`skipToNext`/`skipToPrevious`). Buttons the player reports as unsupported
   (`PlaybackState.actions`) are dimmed and disabled. Tapping the widget body opens the player
   that owns the session (or the app when there is no session).
5. **Rendering** — `MediaWidgetRenderer` renders the one-row layout once per widget
   (`MediaWidgetReceiver.onUpdate` → `AppWidgetManager.updateAppWidget`) and applies every later
   change in place with `AppWidgetManager.partiallyUpdateAppWidget(...)`:
   - content state changes (track/artist/artwork, playing-app badge, play/pause icon, button
     availability, clock base, duration text, progress, placeholder vs. content) are a single
     partial update;
   - while a track plays, a 1 s ticker sends a tiny progress-only partial update
     (`setProgressBar`), so the bar advances by itself without touching any other view;
   - the elapsed clock is a native `Chronometer` that ticks inside the launcher process on its own.
   - the clock row and progress bar are always part of the layout while a session is shown: if a
     player briefly omits the duration while skipping (empty bar + elapsed clock only), nothing is
     hidden, so the vertically centred row never jumps up and down.

### Why classic RemoteViews + partial updates (HyperOS blink fix)

The widget was originally built with Jetpack Glance. Glance always produces a complete RemoteViews
tree on every state change, and HyperOS tears down and re-inflates the widget view hierarchy on
every full RemoteViews update — the whole widget blinked and its elements jumped into place. That
happened every second when a progress ticker drove Glance state, so the ticker was removed and the
widget became event-driven; the blinking then remained on interactions (play/pause/next) and the
progress bar no longer moved on its own.

The widget now uses a classic `AppWidgetProvider` + XML layout with stable view ids, and applies
changes with **partial RemoteViews updates** (`RemoteViews.reapply` onto the existing view
hierarchy). On HyperOS this updates text, icons, artwork, clock and progress in place: no blank
frames, no re-inflation, no elements moving — both while playing (bar + clock advancing every
second) and when pressing play/pause, next or previous. Jetpack Glance is no longer a dependency.

## Current behavior

- **Widget**:
  - Notification access not granted → card "Show what's playing — Tap to allow notification
    access"; tapping opens the app.
  - Access granted, nothing playing → card "Nothing playing — Start a track in Spotify, YouTube
    Music, Tidal or any player".
  - Active session → dark one-row (4×1) card: full-bleed square album art flush with the card's
    left edge (rounded left corners matching the card's 24 dp radius, square right edge) with the
    playing app's monochrome badge in the bottom-right corner, title + artist and the round
    previous / play-pause / next buttons, a right-aligned `elapsed / duration` clock, and a
    progress bar running across the full content width underneath the text and the buttons. The
    bar and clock advance every second while playing; everything is updated in place.
    The progress bar and clock row always stay visible; while a player has not reported a duration
    yet they show just the elapsed clock and an empty bar.
    Horizontally resizable (`minWidth` 250 dp, `minResizeWidth` 180 dp, `targetCellWidth` 4,
    `targetCellHeight` 1).
    In the launcher's widget picker it is shown with a static preview of this layout
    (`previewLayout`, API 31+, with sample "Song title / Artist name" content and the note badge)
    and a `previewImage` bitmap fallback for older launchers.
- **App shell**: shows notification-access state (with a button to open the system notification
  access settings) and a live "Now playing" card with the same controls, plus the instructions and
  pin button for adding the widget.
- **Persistence/restarts**: the renderer starts in `Application.onCreate`; a fresh process
  re-applies the current media session state to all bound widgets with a partial update.

## Known limitations / next steps

1. **Seeking** — progress is display-only on the widget and in the app shell; tapping to seek is
   not implemented yet (the transport calls can be extended with `seekTo`).
   Widgets placed with the old 4×2 provider keep their old cell size until they are removed and
   added again (the current provider asks for a 4×1 cell).
2. **Session selection** — the widget mirrors one session at a time (playing, else most recently
   changed). It does not show a picker when several players have active paused sessions.
3. **Artwork URIs** to another app's private content provider may be unreadable without that
   provider granting access; players that only publish an inaccessible URI fall back to the note
   placeholder. Bitmap metadata and readable URIs work.
4. **Staged player metadata** — some players announce a skip in two steps (new title/artist first,
   new cover bitmap a moment later). The widget updates in place at each step, so the new title
   may be visible for a frame or two with the previous cover until the player supplies the new
   bitmap, at which point the cover is replaced immediately.
5. **Optional** — widget configuration activity, per-widget player preference, and upgrading AGP
   once a release tested against compile SDK 37 is chosen by the official `android` CLI template
   (template currently pins AGP 9.0.1 / Gradle 9.1.0).

## Toolchain and build

| Tool | Version / location |
| --- | --- |
| Android Gradle Plugin | 9.0.1 (from the official `android` CLI `empty-activity` template) |
| Gradle | 9.1.0 (wrapper, `gradle/wrapper/gradle-wrapper.properties`) |
| Kotlin | 2.3.20 |
| Compose BOM | 2026.03.01 |
| compileSdk / targetSdk | 37 (`platforms/android-37.0`, `build-tools/37.0.0`) |
| minSdk | 24 |
| JDK | Android Studio bundled JBR 25 (`C:\Program Files\Android\Android Studio\jbr`), toolchain 17 for Kotlin |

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

## CI and releases

`.github/workflows/android-ci.yml` runs on pushes to `main`, pull requests to `main`, version
tags `v*`, and manual dispatches:

- **Build check** (`build` job, every trigger): runs `testDebugUnitTest assembleDebug` with JDK 17
  and Android SDK platform 37.0 / build-tools 37.0.0, and uploads the debug APK as the
  `media-widget-debug-apk` workflow artifact (kept for 14 days).
- **Release** (`release` job, `v*` tags only, after the build check passes): builds the APK,
  verifies its signature with `apksigner`, writes `SHA256SUMS.txt`, requests a GitHub build
  provenance attestation with `actions/attest-build-provenance`, and publishes a GitHub Release
  for the tag containing the APK, `SHA256SUMS.txt`, and (when created) the attestation bundle
  `media-widget-<tag>.apk.attestation.json`.

The release build does not rewrite `versionCode` / `versionName`; bump them in
`app/build.gradle.kts` before tagging a new version.

### Release signing

If the repository has all four of the following Actions secrets, the release job signs the
release APK with that keystore and publishes `media-widget-<tag>.apk`. If none are set, it falls
back to a debug-signed APK named `media-widget-<tag>-debug-signed.apk`. If only some are set, the
job fails fast with an error naming the missing secrets.

| Secret | Value |
| --- | --- |
| `RELEASE_KEYSTORE_BASE64` | base64 encoding of the keystore file (`.jks` / `.p12`) |
| `RELEASE_KEYSTORE_PASSWORD` | keystore password |
| `RELEASE_KEY_ALIAS` | key alias inside the keystore |
| `RELEASE_KEY_PASSWORD` | key password |

Create a keystore once and keep it out of the repository (`.gitignore` ignores `*.jks`,
`*.keystore` and `keystore.properties`):

```sh
keytool -genkeypair -v -keystore release.keystore -storetype PKCS12 \
  -alias mediawidget -keyalg RSA -keysize 2048 -validity 10000
base64 -w0 release.keystore > release.keystore.base64   # macOS: base64 -i release.keystore
```

```powershell
# PowerShell equivalent
[Convert]::ToBase64String([IO.File]::ReadAllBytes("release.keystore")) | Set-Content -NoNewline release.keystore.base64
```

Then add the four secrets in GitHub under **Settings → Secrets and variables → Actions**, or with
`gh secret set RELEASE_KEYSTORE_BASE64 < release.keystore.base64` and the same command for the
other three. The Gradle build reads signing values only from the `MEDIA_WIDGET_KEYSTORE_FILE`,
`MEDIA_WIDGET_KEYSTORE_PASSWORD`, `MEDIA_WIDGET_KEY_ALIAS` and `MEDIA_WIDGET_KEY_PASSWORD`
environment variables; no signing material is stored in the repository.

### Verifying a release

```sh
sha256sum -c SHA256SUMS.txt
gh attestation verify media-widget-<tag>.apk --repo ovibobi/media-widget \
  --signer-workflow ovibobi/media-widget/.github/workflows/android-ci.yml
```

> **Attestation plan requirement:** GitHub artifact attestations are available for public
> repositories on all current plans, but for private repositories only on GitHub Enterprise
> Cloud. This repository is private, so unless it is made public or the account is upgraded to
> GitHub Enterprise Cloud, the attestation step fails: the workflow marks that step
> `continue-on-error`, warns in the run summary and release notes, and still publishes the APK
> plus `SHA256SUMS.txt`.

To use the widget: allow notification access from the app's setup card (or via
`adb shell cmd notification allow_listener ...`), then long-press an empty area of the home
screen, tap **Widgets**, find **Media Widget**, and drag it onto the home screen (or use the
in-app **Add widget to home screen** button).

## Tests

- `app/src/test/.../media/NowPlayingStateTest.kt` – local JUnit tests for progress/time formatting,
  `progressLevel`, live-position extrapolation and active-session selection.
- `app/src/androidTest/.../media/MediaSessionRepositoryTest.kt` – end-to-end instrumented test
  that grants notification access via adb shell, creates a real `MediaSession` with metadata,
  artwork and duration, and verifies the repository mirrors it and forwards pause/play/next/previous
  through `TransportControls`; also verifies that a bitmap change published for the same
  title/artist/album replaces the mirrored artwork (staged skip metadata) and that the playing
  app's badge bitmap is rendered for the session's package.
- `app/src/androidTest/.../ui/home/MediaWidgetHomeScreenTest.kt` – Compose UI test asserting the
  home screen headline and widget setup steps are displayed.
