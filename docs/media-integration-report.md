# Media Widget â€” live media integration report

Date: 2026-12-18
Workspace: `<workspace>`

## Goal

Connect the home-screen widget to whatever is actually playing on the phone â€” like the media
controls in the notification shade â€” for any player that publishes an Android media session
(YouTube Music, Tidal, Spotify, podcasts, browsers, ...): show the current track, artist, album art
and progress, and send play/pause, previous and next to that player.

## What changed

- **Replaced the demo playlist** (`WidgetPlaybackState.kt`, `MediaWidgetStateStore.kt` and their
  PreferencesGlanceStateDefinition-based state) with a live media-session layer:
  - `media/MediaNotificationListener.kt` â€” `NotificationListenerService` declared in the manifest
    with `BIND_NOTIFICATION_LISTENER_SERVICE`; enabling Media Widget under system **Notification
    access** lets the app read active sessions and receive session-change callbacks.
  - `media/MediaSessionRepository.kt` â€” singleton tracking all active `MediaController`s:
    registers `OnActiveSessionsChangedListener` + per-controller callbacks; picks the session to
    mirror (playing first, else most recently changed; sessions without metadata or playback
    state are ignored); extracts title/artist/album/duration/artwork; computes available actions
    from `PlaybackState.actions`; extrapolates playback position 1x/second while playing for the
    progress bar; loads artwork from metadata bitmaps (`ART`/`ALBUM_ART`, downscaled to 192 px) or
    from `ART_URI`/`ALBUM_ART_URI` via `loadThumbnail`/stream fallback; forwards play/pause,
    skip-to-next and skip-to-previous to the selected controller's `TransportControls`.
  - `media/NowPlayingState.kt` â€” immutable snapshot model plus pure helpers
    (`progressFraction`, `formatTime`, `pickActiveSessionIndex`).
  - `MediaWidgetApplication.kt` â€” starts tracking in `Application.onCreate` and calls
    `MediaWidget().updateAll()` on every state change, so widgets refresh even after the app
    process / Glance session was restarted.
- **Widget** (`widget/MediaWidget.kt`, `widget/MediaWidgetActions.kt`):
  - Renders live state via `MediaSessionRepository.state.collectAsState()` inside Glance
    `provideContent`: album art (rounded, cropped) or note placeholder, title, artist, previous /
    play-pause / next buttons (dimmed when the player reports the action as unsupported),
    `LinearProgressIndicator` + `elapsed / duration` text when duration is known.
  - Placeholder cards for "Show what's playing â€” Tap to allow notification access" and
    "Nothing playing â€” Start a track in Spotify, YouTube Music, Tidal or any player".
  - Widget body tap opens the session owner's app (resolved launcher component, backed by a
    `<queries>` MAIN/LAUNCHER entry in the manifest), falling back to our MainActivity.
- **App shell** (`ui/home/MediaWidgetHomeScreen.kt`, `MainActivity.kt`): shows a one-time
  notification-access setup card with a button opening
  `Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS`; once granted shows a live "Now playing" card
  (title, artist, player name, playing/paused state, progress bar and play/pause/skip buttons) and
  a "Manage access" link; refreshes on `onResume`.
- **Manifest**: added `MediaWidgetApplication`, the `MediaNotificationListener` service, and a
  `<queries>` block for resolving player launch activities.
- **Strings / README**: updated for the live behavior; demo strings replaced.
- **Tests**:
  - `test/.../media/NowPlayingStateTest.kt` (8 tests: progress fraction/clamping, time formatting,
    active-session selection rules).
  - `androidTest/.../media/MediaSessionRepositoryTest.kt` (creates a real `MediaSession` with
    metadata, a 400Ã—400 artwork bitmap and duration; grants notification access via
    `cmd notification allow_listener`; asserts the repository picks it up, exposes title/artist/
    duration/actions/artwork <= 192 px, and that `togglePlayPause`/`skipNext`/`skipPrevious`
    deliver `onPause`/`onPlay`/`onSkipToNext`/`onSkipToPrevious` to the session and update state).
  - existing `MediaWidgetHomeScreenTest.kt` kept.

## Verification

| Step | Command | Result |
| --- | --- | --- |
| Unit tests | `.\gradlew.bat assembleDebug testDebugUnitTest assembleDebugAndroidTest --console=plain` | `BUILD SUCCESSFUL`; `NowPlayingStateTest`: tests=8, failures=0, errors=0 |
| Instrumented tests (emulator-5554, API 36) | `ANDROID_SERIAL=emulator-5554 .\gradlew.bat connectedDebugAndroidTest --console=plain` | `BUILD SUCCESSFUL`; 2 tests run, 0 failures, 0 skipped (`MediaSessionRepositoryTest.activeSession_isMirroredAndControlled`, `MediaWidgetHomeScreenTest.headline_andWidgetSetupSteps_areShown`) |
| App shell, access granted, nothing playing (emulator) | install + `adb shell cmd notification allow_listener com.mediawidget.app/com.mediawidget.app.media.MediaNotificationListener` + launch | Screenshot `app/build/outputs/screenshots/emu_app_no_session.png`: "Now playing / Nothing playing right now", "Manage access" link |
| Widget placeholder (emulator) | pin widget from app, HOME, screenshot | Screenshot `emu_widget_nothing_playing.png`: "Nothing playing â€” Start a track in Spotify, YouTube Music, Tidal or any player" |
| Live session â†’ app shell + widget (emulator) | temporary `VisualSessionHoldTest` creating a real playing `MediaSession` ("Midnight City" / "Demo Artist", 4:00, generated gradient artwork) and holding it for 60 s | App screenshot `emu_app_live.png`: "Midnight City / Demo Artist / Playing in Media Widget / 0:49 / 4:00" with progress bar and pause button. Widget screenshot `emu_widget_playing.png`: artwork, title, artist, pause button, progress bar at 1:01 / 4:00 (advanced from 0:49 â†’ ticker works) |
| Widget tap â†’ pause (emulator) | `adb shell input tap` on the widget's pause button while the test session played | Screenshot `emu_widget_paused.png`: play icon shown, `0:42 / 4:00`, session callback paused the session |
| Widget tap â†’ next (emulator) | `adb shell input tap` on the widget's next button | Screenshot `emu_widget_next_track.png`: title changed to "Neon Lights", pause icon, `0:02 / 3:00` (new track started at 0:00, progress advancing) |
| Temporary visual test removed | deleted `VisualSessionHoldTest.kt`, rebuilt | `BUILD SUCCESSFUL`; final `app-debug.apk` 14,728,478 bytes (15:43), `app-debug-androidTest.apk` 1,010,213 bytes (15:44) |
| Phone install (Xiaomi phone, Android 17, wireless adb) | `adb -s <phone-ip>:<port> install -r app-debug.apk` + `adb shell cmd notification allow_listener ...` + launch | `Success`; listener listed in `enabled_notification_listeners`; phone app screenshot: "Now playing / Nothing playing right now" (no active session at that moment); home screenshot `phone_home_widget.png`: widget shows the new "Nothing playing" state; 2 widget instances are bound to the HyperOS launcher |
| Real third-party playback on phone | Owner started playing "Damn" by Nat Lefkoff (album "Heavy Lifting") in **YouTube Music**; widget on the phone's home screen mirrored it live | `dumpsys media_session`: `package=com.google.android.apps.youtube.music`, `state=PLAYING`, `metadata: size=9, description=Damn, Nat Lefkoff, Heavy Lifting`. Screenshot `phone_widget_youtubemusic_live.png`: widget shows the YouTube Music album art (readable artwork), "Damn", "Nat Lefkoff", pause button, progress bar and "0:07 / 4:52" |
| Widget pause against real player | `adb shell input tap` on the widget's pause button while YouTube Music played | `dumpsys media_session` switched to `state=PAUSED, position=17012`; screenshot `phone_widget_paused.png`: widget switched to play icon and "0:17 / 4:52". The live play/resume tap could not be isolated cleanly because the phone was in use at that moment (YouTube Music was back to `state=PLAYING` at position 18.9 s shortly afterwards); play delivery is covered by the automated `MediaSessionRepositoryTest` |

Notes:

- `connectedDebugAndroidTest` force-stops and uninstalls the app on the emulator at the end of a
  run, which removes its widgets from the emulator home screen; the widget was re-pinned during
  the visual check.
- On the phone, YouTube Music (`com.google.android.apps.youtube.music`) and Tidal
  (`com.aspiro.tidal`) are installed, and its media session stack had 0 active sessions at test
  time (the HyperOS "Music & Audio" widget showed a paused track with no live session behind it),
  so a real third-party playback check on the phone is pending the owner pressing play in one of
  their apps.

## Decisions

- **Notification access is the enabler.** This is the only supported way for a normal app to see
  every player's media session (including YouTube Music, Tidal, Spotify) the way the system media
  controls do. `MediaSessionManager.getActiveSessions(listenerComponent)` is used; no player-specific
  APIs.
- **One active session at a time.** Playing sessions win; among equal states the most recently
  changed session wins; sessions with neither metadata nor playback state are ignored.
- **Progress is displayed and ticked locally** while playing; seeking from the widget is left as a
  follow-up.
- **Action availability follows the player.** `PlaybackState.actions` decides whether previous /
  play-pause / next are enabled; if a player reports `actions = 0`, all three are enabled so the
  transport controls can still be attempted.
- **Refresh strategy.** Glance composition collects the repository `StateFlow`, and the
  `Application` additionally calls `updateAll()` on state changes to cover process/session
  restarts.

## Remaining / next steps

1. Confirm live playback on the phone with the owner's music apps (YouTube Music / Tidal).
2. Optional: tap-to-seek on the widget progress bar (`TransportControls.seekTo`).
3. Optional: session picker when several players have paused active sessions.
4. Optional: widget-picker preview layout, widget configuration activity, and AGP upgrade when
   the official template moves to an AGP tested against compile SDK 37.

## Follow-up: widget blinking while playing (2026-12-18)

### Reported problem

While music was playing, the whole widget visibly refreshed about once per second and its
elements jumped into place.

### Reproduction

- **Emulator (Pixel Launcher, API 36)**: recorded 10 s of the home screen while a test
  `MediaSession` played and analyzed every frame. The launcher applied each update in place: the
  largest frame-to-frame change in the widget area was 0.068 %, limited to the seconds digit and
  the progress-bar tip. No full-widget redraw was visible on Pixel Launcher.
- **Phone (Xiaomi, HyperOS, Android 17)**: muted media volume, resumed YouTube Music from the
  widget, recorded 12 s of the home screen with `screenrecord`, then paused playback and restored
  the volume. Frame analysis showed 9 refresh events in 10 s where the **entire widget area
  changed** (up to 74 % / 62 % of the widget region changed, then ~16 % / 11 % on the way back).
  A contact sheet of one event (frames 88–97) shows the widget completely **gone for 2–3 frames**
  (wallpaper visible) and then re-inflated — the jump reported by the owner.

Root cause: the repository emitted a new state every second from a local position ticker (to
advance the Glance `LinearProgressIndicator` and `elapsed / duration` text). Each state change
triggered a Glance recomposition and a full RemoteViews update; HyperOS re-inflates the widget on
every update, while Pixel Launcher reapplies in place.

### Fix

1. **No more timer-driven widget updates.** `MediaSessionRepository` no longer ticks. Position is
   estimated from the player's `PlaybackState` (`position + elapsed × speed` using
   `lastPositionUpdateTime`). The repository publishes `state` (every media event, for the app
   shell) and `widgetState`, which only re-emits when something the widget renders changes
   (title, artist, artwork, play state, available controls, session, access, duration) or when
   the position jumps away from the expected value by > 2 s (seek / track restart). Pure logic
   lives in `shouldPublishWidgetState()` and is unit-tested.
2. **Self-ticking elapsed time.** The widget's `elapsed / duration` text is now a native
   `Chronometer` (plus a `TextView` for ` / duration` because HyperOS ignores Chronometer's
   format string) embedded into the Glance layout with `AndroidRemoteViews`
   (`res/layout/widget_elapsed_time.xml`). It ticks inside the launcher process, so no RemoteViews
   update is sent while a track plays.
3. **Progress bar moved to the app shell.** The Glance `LinearProgressIndicator` was removed from
   the widget (it cannot advance without periodic updates on HyperOS). The app's "Now playing"
   card still shows a live progress bar and `m:ss / m:ss`, ticking locally every 500 ms via
   `livePositionMs()`.
4. `MediaWidgetApplication` now collects `widgetState` (instead of `state`) for its `updateAll()`
   refresh, and the widget composition collects `widgetState` as well.

### Verification after the fix

| Check | Result |
| --- | --- |
| Unit tests | `NowPlayingStateTest`: 12 tests, 0 failures (adds `formatClockTime`, `livePositionMs`, `shouldPublishWidgetState` cases: ordinary progress does not republish; track change / play state / seek / new session do) |
| Instrumented tests (emulator API 36) | `connectedDebugAndroidTest`: 2 tests, 0 failures, 0 skipped (`MediaSessionRepositoryTest.activeSession_isMirroredAndControlled`, `MediaWidgetHomeScreenTest.headline_andWidgetSetupSteps_areShown`) |
| Emulator recording, fixed build | 10 s while playing: 0 transitions with > 1 % changed pixels; only tiny 1 Hz changes at the clock text (`bbox=(163,212)-(170,222)`), i.e. the Chronometer ticking itself; widget screenshot shows `01:03 / 04:00` |
| Phone recording, fixed build (HyperOS) | Muted media, resumed YouTube Music from the widget, recorded 12 s, paused and restored volume: 0 transitions with > 1 % changed pixels (previously 9 events up to 74 %); only the clock text changes once per second (`bbox=(156,188)-(163,198)`); the single widget update at playback start is from the play-state change. Contact sheet frames 15/100/200/330 show `01:04`, `01:07`, `01:10`, `01:14` / `04:52` with the widget fully stable |
| Phone widget layout | Shows album art, title, artist, controls and `01:02 / 04:52`; initial Chronometer-only format was fixed by adding the separate duration `TextView` |

Trade-off: the widget no longer draws a moving progress bar, only a self-ticking elapsed/total
time. Restoring a bar on the widget would require either periodic updates (brings the HyperOS
blink back) or replacing the Glance widget with a classic RemoteViews provider using
`partiallyUpdateAppWidget` (leaves the Glance-based widget architecture).

## Follow-up: one-row (4×1) redesign — variant B (2026-12-18)

### Design exploration

The owner explored a narrower one-row widget through HTML mockups (shown inline in chat, saved
under `docs/mockups/`):

- `widget-4x1.html` — round 1: compact classic, compact + progress, full-bleed artwork, light theme.
- `widget-4x1-round2.html` — round 2: full-bleed artwork + wide progress bar variants.
- `widget-4x1-round3.html` — round 3: fixed the dark strip left of the artwork (the mock card's
  horizontal padding was in front of the art); artwork now flush with the card's left edge.
  Variant chosen by the owner: **B · Flush-left art + longer bar, clock above**.

### Implemented widget (variant B)

- `res/xml/media_widget_info.xml`: 4×1 provider — `minWidth=250dp`, `minHeight=40dp`,
  `minResizeWidth=180dp`, `minResizeHeight=40dp`, `resizeMode=horizontal`,
  `targetCellWidth=4`, `targetCellHeight=1` (was 4×2 with `minHeight=110dp`).
- `widget/MediaWidget.kt`:
  - root `Row`: dark card `#14141B`, 24 dp corner radius, clickable (opens the player), right
    padding 14 dp only — the artwork is flush with the card's left/top/bottom edges;
  - full-bleed square artwork (`LocalSize`-based size: full cell height, clamped 56–112 dp and
    ≤31 % of the width so narrower resizes keep room for text/buttons); album art or the dark
    note placeholder both use 24 dp rounded corners, which match the card's left corners and
    remove the old inset/padding strip;
  - right column: row 1 title (15 sp bold) + artist (11.5 sp) with previous / play-pause / next
    buttons (30 dp / 34 dp accent / 30 dp, 6 dp gaps, 15–17 dp icons); row 2 the self-ticking
    `elapsed / duration` Chronometer + total TextView right-aligned (`android:gravity="end"` in
    `res/layout/widget_elapsed_time.xml` — required because the embedded RemoteViews fills the
    row width); row 3 `LinearProgressIndicator` at 4 dp height spanning the full content column
    width, underneath both the text and the buttons;
  - progress is computed from `widgetState` (`progressFraction(positionMs, durationMs)`), so the
    bar updates only on real media events/seeks and never triggers periodic redraws; the clock
    still ticks inside the launcher's Chronometer. Hidden when the player reports no duration.
  - placeholder cards (no session / no notification access) use the same flush-left 90 dp
    artwork tile with a note icon + title/body.

### Verification

| Check | Result |
| --- | --- |
| Build + unit tests | `gradlew assembleDebug testDebugUnitTest assembleDebugAndroidTest` → `BUILD SUCCESSFUL`; `NowPlayingStateTest`: 12 tests, 0 failures |
| Instrumented tests (emulator API 36) | `ANDROID_SERIAL=emulator-5554 gradlew connectedDebugAndroidTest`: 2 tests run, 0 failures, 0 skipped (`MediaSessionRepositoryTest.activeSession_isMirroredAndControlled`, `MediaWidgetHomeScreenTest.headline_andWidgetSetupSteps_areShown`) |
| Provider info (emulator + phone) | `dumpsys appwidget`: `min=(64001x10241)` (250×40 dp), `minResize=(46081x10241)`, `resizeMode=1` (horizontal), `widgetCategory=1` |
| Emulator: pin fresh widget during a playing test session | Rendered as one row (~356×109 dp cell on Pixel Launcher): album art flush left (no dark strip), title "Damn" / "Nat Lefkoff", right-aligned `01:27 / 04:52`, 4 dp progress bar spanning the full content column under title, clock and buttons |
| Emulator: widget actions | Tap play/pause → play icon, `00:42 / 04:52`, bar at 42/292; tap next → "Neon Lights / Demo Artist", pause icon, `00:02 / 03:00` |
| Phone (HyperOS): fresh widget pinned via the app's "Add widget to home screen" button | One-row widget rendered at the top of the home page with real YouTube Music data ("Donna / The Lumineers", `00:07 / 03:06`, real album art flush left, right-aligned clock, full-width content bar). Old 4×2-bound instances persist in their old slots until removed/re-added. |

Screenshots: `app/build/outputs/screenshots/widget_4x1_emu_playing.png`,
`widget_4x1_emu_paused.png`, `widget_4x1_emu_next.png`, `phone_widget_4x1_youtubemusic.png`.
