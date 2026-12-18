# Media Widget

A home-screen media widget for Android, built with Kotlin, Jetpack Compose (app shell) and
Jetpack Glance (the widget itself).

The widget mirrors whatever is playing on the phone — the same media session that powers the media
controls in the notification shade. Any app that publishes a media session works: YouTube Music,
Tidal, Spotify, podcasts, browsers, etc. It shows the current track, artist, album art and playback
progress, and its buttons send play/pause, previous and next to the active player.

## What is in the project

```
app/src/main/kotlin/com/mediawidget/app/
  MediaWidgetApplication.kt        Starts media tracking and pushes state changes to all widgets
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
    MediaWidget.kt                 GlanceAppWidget + composable widget UI
    MediaWidgetReceiver.kt         GlanceAppWidgetReceiver (the AppWidget provider)
    MediaWidgetActions.kt          Glance ActionCallbacks: play/pause, previous, next
app/src/main/res/
  xml/media_widget_info.xml        AppWidgetProviderInfo (4x1 one-row, horizontally resizable, home screen)
  layout/media_widget_loading.xml  Placeholder layout shown while Glance renders
  layout/widget_elapsed_time.xml   Self-ticking Chronometer + duration text embedded in the widget
  drawable/ic_{play,pause,skip_previous,skip_next,music_note}.xml  Widget icons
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
   mirror (playing sessions first, then the most recently active one) and publishes two
   `StateFlow`s:
   - `state` — the full `NowPlayingState` (updated on every media event; used by the app shell,
     which advances the playback position locally every 500 ms while playing).
   - `widgetState` — re-emits only when something the widget renders changes (track, artist,
     artwork, play state, available controls, session, access) or when the position jumps away
     from where the widget expects it (a seek or track restart). Ordinary one-second playback
     progress is deliberately filtered out, so the widget is **not** refreshed every second while
     a track plays.
   Playback position is estimated from the player's `PlaybackState` (reported position + elapsed
   time × speed using `lastPositionUpdateTime`); duration comes from the player's metadata.
3. **Artwork** — album art is taken from `METADATA_KEY_ART` / `METADATA_KEY_ALBUM_ART` (downscaled
   to 192 px for the widget) or, when only a URI is published, loaded from
   `METADATA_KEY_ART_URI` / `METADATA_KEY_ALBUM_ART_URI` (content thumbnails with a stream
   fallback). If the player exposes no artwork, a music-note placeholder is shown.
4. **Actions** — widget buttons go through Glance `ActionCallback`s into
   `MediaSessionRepository.togglePlayPause()` / `skipNext()` / `skipPrevious()`, which call the
   selected controller's `TransportControls` (`play`/`pause`/`skipToNext`/`skipToPrevious`).
   Buttons the player reports as unsupported (`PlaybackState.actions`) are dimmed and inert.
   Tapping the widget body opens the player that owns the session.
5. **Rendering** — `MediaWidget.provideGlance` exposes the repository `StateFlow` to the Glance
   composition (`collectAsState`), and `MediaWidgetApplication` also calls
   `MediaWidget().updateAll()` whenever `widgetState` changes so widgets refresh even after the
   app process (and its Glance session) was restarted. While a track plays, the widget's
   `elapsed / duration` text ticks by itself inside a native `Chronometer` embedded with Glance's
   `AndroidRemoteViews`, so no RemoteViews updates are needed between events.
   The 4×1 widget renders full-bleed album artwork flush against the card's left edge, title +
   artist and the round prev / play-pause / next buttons on the first row, the right-aligned
   `elapsed / duration` clock on its own line, and a progress bar spanning the full content width
   underneath both the text and the buttons. The bar is driven by `widgetState`, so it updates on
   real events (play/pause, seek, track change) and stays still in between.

### Why the widget is event-driven (HyperOS / MIUI blink fix)

An earlier version ticked the repository state once per second so a Glance
`LinearProgressIndicator` and the elapsed time advanced. On Pixel Launcher those updates are
applied in place, but on HyperOS every RemoteViews update re-inflates the widget: the whole
widget disappeared for a few frames and its elements jumped back into place about once per
second while music played. The widget now updates only on real media events (track change,
play/pause, seek, skip, session/access change); the elapsed clock is rendered by a `Chronometer`
in `res/layout/widget_elapsed_time.xml`, which ticks in the launcher process without any update
from the app. The widget's progress bar reflects the position at the last event/seek (it does not
move continuously on the widget); the continuously moving progress bar lives in the app's own
"Now playing" card.

## Current behavior

- **Widget**:
  - Notification access not granted → card "Show what's playing — Tap to allow notification
    access"; tapping opens the app.
  - Access granted, nothing playing → card "Nothing playing — Start a track in Spotify, YouTube
    Music, Tidal or any player".
  - Active session → dark one-row (4×1) card: full-bleed square album art flush with the card's
    left edge (corners follow the card's 24 dp radius), title + artist, previous / play-pause /
    next buttons, a right-aligned self-ticking `elapsed / duration` clock, and a progress bar
    running across the full content width underneath the text and the buttons. Horizontally
    resizable (`minWidth` 250 dp, `minResizeWidth` 180 dp, `targetCellWidth` 4,
    `targetCellHeight` 1; the artwork scales with the cell height, capped at ~31 % of the width).
    It is redrawn only when the track, artwork, play state, available controls, seek position or
    geometry change — not once per second while playing.
- **App shell**: shows notification-access state (with a button to open the system notification
  access settings) and a live "Now playing" card with the same controls, plus the instructions and
  pin button for adding the widget.
- **Persistence/restarts**: widgets restore from the active media sessions whenever the process
  starts (`Application.onCreate`, listener reconnect, widget composition or any widget tap).

## Known limitations / next steps

1. **Seeking** — progress is display-only on both the widget (bar updates on play/pause/seek/
   track change, it does not animate continuously) and in the app shell; tapping to seek is not
   implemented yet (the transport calls can be extended with `seekTo`).
   **Existing widgets** placed with the old 4×2 provider stay in their 4×2 cell after updating
   until they are removed and added again (the new provider asks for a 4×1 cell).
2. **Session selection** — the widget mirrors one session at a time (playing, else most recently
   changed). It does not show a picker when several players have active paused sessions.
3. **Artwork URIs** to another app's private content provider may be unreadable without that
   provider granting access; players that only publish an inaccessible URI fall back to the note
   placeholder. Bitmap metadata and readable URIs work.
4. **Widget-picker preview** — the launcher picker still shows the app icon rather than a preview
   layout.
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
| Jetpack Glance | 1.2.0 |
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

To use the widget: allow notification access from the app's setup card (or via
`adb shell cmd notification allow_listener ...`), then long-press an empty area of the home
screen, tap **Widgets**, find **Media Widget**, and drag it onto the home screen (or use the
in-app **Add widget to home screen** button).

## Tests

- `app/src/test/.../media/NowPlayingStateTest.kt` – local JUnit tests for progress/time formatting,
  live-position extrapolation, widget-state update gating (no redraw for ordinary progress, redraw
  for visible changes and seeks) and active-session selection.
- `app/src/androidTest/.../media/MediaSessionRepositoryTest.kt` – end-to-end instrumented test
  that grants notification access via adb shell, creates a real `MediaSession` with metadata,
  artwork and duration, and verifies the repository mirrors it and forwards pause/play/next/previous
  through `TransportControls`.
- `app/src/androidTest/.../ui/home/MediaWidgetHomeScreenTest.kt` – Compose UI test asserting the
  home screen headline and widget setup steps are displayed.
