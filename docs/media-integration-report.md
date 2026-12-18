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

## Follow-up: in-place updates — classic RemoteViews + partial updates (2026-12-18)

### Reported problems

1. While a track played, the progress bar did not advance by itself; it only jumped to the current
   position when the widget was tapped (play/next/previous).
2. Interacting with the widget flashed/redrew it again — the whole card blinked and elements
   rearranged, like the earlier per-second blink but now only on interaction.

### Root causes

- After the earlier blink fix the widget is event-driven (no 1 s Glance state ticks), so its
  progress bar only refreshed when a media event changed `widgetState`.
- Every change — including the updates triggered by play/pause/next/previous — went through a full
  Glance `RemoteViews` update. HyperOS tears down and re-inflates the widget on every full
  RemoteViews update, so each interaction caused the blink/rearrangement.
- Additionally, the button `ActionCallback`s called `MediaSessionRepository.ensureStarted(context)`,
  which re-queried `getActiveSessions()`. That produced fresh `MediaController` objects; the
  repository treated a new controller instance as a new selection and reset `selectedArtwork` to
  null before reloading it asynchronously. The result was an extra state emission with no artwork:
  the emulator recording showed the placeholder tile flashing for ~2 frames on every tap.

### Fix

- **Widget re-implemented with classic RemoteViews + partial updates** (Glance dependency
  removed; `widget/MediaWidget.kt` and `MediaWidgetActions.kt` deleted):
  - `res/layout/media_widget_root.xml`: stable-id one-row layout — full-bleed artwork box
    (`art_box` with a rounded-left `widget_art_bg` + `clipToOutline` clipping the album art;
    left corners follow the card, right edge square), title/artist, round buttons
    (`widget_control_bg` / `widget_control_primary_bg`), right-aligned `Chronometer` +
    duration `TextView`, `ProgressBar` with a rounded `widget_progress_drawable`, and a
    placeholder group for "nothing playing" / "access needed".
  - `widget/MediaWidgetReceiver.kt`: `AppWidgetProvider` that only performs the full render
    (`updateAppWidget`) on `onUpdate` / `onAppWidgetOptionsChanged`.
  - `widget/MediaWidgetRenderer.kt`: collects `MediaSessionRepository.state`; on each state change
    sends **one partial update** (`AppWidgetManager.partiallyUpdateAppWidget`) with the content
    actions (texts, artwork bitmap, play/pause icon and content description, enabled/alpha state of
    the buttons, clock base/started, duration text, progress, placeholder visibility, root click
    PendingIntent). While a track is playing, a 1 s ticker sends a progress-only partial update
    (`setProgressBar`) so the bar advances in place. The elapsed clock (`Chronometer`) still ticks
    inside the launcher without any update from the app.
  - `widget/MediaWidgetActionReceiver.kt`: receives the button PendingIntent broadcasts and calls
    `MediaSessionRepository.togglePlayPause()` / `skipNext()` / `skipPrevious()`. It no longer
    calls `ensureStarted()` on every tap.
- **Repository fixes** (`media/MediaSessionRepository.kt`): fresh `MediaController` instances for
  the same session no longer reset the artwork (`updateArtworkLocked` decides by artwork source
  key); inline artwork bitmaps are scaled synchronously in `updateArtworkLocked` so a track change
  publishes new text and new artwork in a single state; the obsolete `widgetState` flow and
  `shouldPublishWidgetState()` gating were removed (single `state` flow).
- `MediaWidgetApplication` starts `MediaWidgetRenderer`; `NowPlayingState.kt` gained
  `progressLevel()` for the integer `ProgressBar` scale (unit tested).
- `gradle/libs.versions.toml` / `app/build.gradle.kts`: Jetpack Glance dependencies removed.

### Verification

| Check | Result |
| --- | --- |
| Build + unit tests | `gradlew assembleDebug testDebugUnitTest assembleDebugAndroidTest` → `BUILD SUCCESSFUL`; `NowPlayingStateTest`: 11 tests, 0 failures |
| Instrumented tests (emulator API 36) | `ANDROID_SERIAL=emulator-5554 gradlew connectedDebugAndroidTest`: 2 tests, 0 failures, 0 skipped |
| Emulator: playing recording (12 s, no interaction) | 0 frame transitions > 1 %; clock seconds digit changes each second (`bbox=(411,98)-(418,108)` at 540×1200) and the progress-bar tip advances in place (`bbox≈(235,106)-(441,121)`) — the bar now moves on its own |
| Emulator: tap pause + next recording (after fix) | No placeholder flash, no blank frames. Pause tap: only the play/pause icon (`0.34 %`) and clock/bar (`0.3 %`) change. Next tap: title/artist/controls (`2.2 %`) and bar reset; artwork region unchanged (same test bitmap). Contact sheet: `app/build/outputs/screenshots/emu_after_fix_interaction_frames.png` |
| Phone (HyperOS): play, 8 s playback, next, pause — 16 s `screenrecord` | Frame analysis of the widget area: **0 transitions > 50 %** (no blank/re-inflate frames), 1 transition > 10 % = 16.7 % limited to the artwork region when the next track's cover arrived ("Oceans" → "Faded from the Winter"), title/artist/controls 2.7 %, all other changes ≤ 0.43 %. Per second while playing: clock seconds digit changes (`bbox=(417,88)-(424,98)`) and the progress-bar tip grows in place (`bbox≈(176..190,105..110)`). Contact sheet: `phone_remoteviews_play_next_pause_frames.png` |
| Phone final state | `Faded from the Winter — Iron & Wine`, paused, `00:02 / 03:17`, real cover art; play/pause/next/previous all delivered to YouTube Music (`dumpsys media_session` confirmed PLAYING/PAUSED and track changes) |

Trade-off: the widget no longer uses Jetpack Glance (the app shell remains Jetpack Compose).
Glance re-emits full RemoteViews trees on every state change, which HyperOS re-inflates; classic
RemoteViews with `partiallyUpdateAppWidget` is the mechanism that updates existing views in place,
which is what makes both the self-advancing progress bar and flash-free interactions possible.

## Follow-up: artwork sync and stable progress bar (2026-12-18)

### Reported problems

1. The artwork was sometimes wrong: the widget showed the previous song's cover instead of the new
   one (out of sync with the title).
2. On next/previous the progress bar disappeared for a moment and the whole row shifted up and
   down.

### Root causes

- **Stale artwork** — players commonly publish a skip in two metadata updates: first the new
  title/artist (often still carrying the previous bitmap), then the new bitmap while the text stays
  identical. `MediaSessionRepository.updateArtworkLocked()` built its source key as
  `package|title|artist|album|bitmap`, so the second update had the same key and was ignored: the
  widget kept the old cover until the next title change.
- **Disappearing progress bar / layout jump** — `MediaWidgetRenderer.buildRemoteViews()` set
  `clock_row` and `progress_bar` to `GONE` whenever `durationMs <= 0`. Players omit the duration
  for a moment when skipping tracks, so the vertically centred content column briefly shrank,
  hiding the bar and moving the title/buttons down, then grew back.

### Fix

- `MediaSessionRepository`: added `currentInlineArtwork`; inline artwork is now compared by content
  (`===` or `Bitmap.sameAs`) independently of the track text, so a bitmap arriving for the same
  title/artist/album replaces the cover immediately (and `artworkRequestId` invalidates pending URI
  loads). Pending artwork is cleared together with the selection. URI artwork keeps its URI in the
  source key.
- `MediaWidgetRenderer`: the clock row and progress bar are never hidden in the content state. If
  the duration is unknown they show the ticking elapsed clock and an empty progress track
  (`progress = 0`), keeping the column height — and therefore every element's position — constant.
  The 1 s progress ticker still runs only when a duration is known.
- `MediaSessionRepositoryTest`: new `artwork_followsBitmapChangesEvenWhenTrackTextStaysTheSame`
  test simulates a staged skip (new text + old bitmap, then same text + new bitmap 300×150, then
  another bitmap 100×200) and checks the mirrored artwork changes to 192×96 and then 96×192.

### Verification

| Check | Result |
| --- | --- |
| Build + unit tests | `gradlew assembleDebug testDebugUnitTest assembleDebugAndroidTest` → `BUILD SUCCESSFUL`; `NowPlayingStateTest`: 11 tests, 0 failures |
| Instrumented tests (emulator API 36) | `connectedDebugAndroidTest`: 3 tests, 0 failures, 0 skipped (`activeSession_isMirroredAndControlled`, `artwork_followsBitmapChangesEvenWhenTrackTextStaysTheSame`, `headline_andWidgetSetupSteps_areShown`) |
| Emulator: staged skip recording (title/artist without duration + old bitmap for 1.2 s, then same text with duration + new bitmap) | Progress-bar track brightness stayed 43.7–44.5 across all 24 frames (never hidden); play-button centroid stayed at y=67.96–68.00 (no layout shift); artwork changed from the pink/purple test cover to the new green/yellow cover at the second metadata update while the title stayed "Neon Lights" (previously the old cover stuck). Contact sheet: `app/build/outputs/screenshots/emu_staged_skip_stable_layout_art_sync.png` |
| Phone (HyperOS + Tidal): play, next, next, pause recording (219 frames) | Progress-bar band brightness 51.7–52.1 across all frames; play-button centroid x=399.53–399.57, y=59.99–60.04 (no vertical movement); artwork mean colour changed across the three tracks (white "tell me more" → "001.5 Chemin Vert" → blue "Pointillism"), each new cover replacing the previous one in place one frame after the new title arrived. No transition > 50 %; the two > 10 % transitions were 16.9 % and 17.4 %, confined to the artwork region. Contact sheet: `phone_next_prev_stable_bar_art_sync_frames.png` |

Note: when a player announces a skip in two steps, the new title can be on screen for a frame or
two with the previous cover until the player supplies the new bitmap (observed with Tidal, ~1
frame). The widget updates in place as soon as that bitmap arrives; it cannot show a cover the
player has not published yet.

## Follow-up: playing-app monochrome badge — A + M2 + S1 (2026-12-18)

### Design rounds

Three HTML mockups explored showing the playing app's icon in the 4×1 widget:

- `docs/mockups/widget-4x1-app-icon.html` — round 4: four placements (A badge on artwork,
  B beside clock, C start of progress bar, D icon + app name), full-colour icons.
- `docs/mockups/widget-4x1-app-icon-mono.html` — round 4b: monochrome treatments M1 (dark chip,
  white glyph), M2 (bare glyph), M3 (accent glyph), with notes on how the real glyph is obtained
  (Android 13+ monochrome layer → API 26+ adaptive foreground tinted → music-note fallback).
- `docs/mockups/widget-4x1-app-icon-badge-shadow.html` — round 4c: dark treatments under the bare
  white glyph on four cover types (near-white, bright gradient, busy black/white, dark):
  S1 soft shadow (mock round-4b look), S2 outline + offset shadow, S3 stronger + subtle scrim.

Owner's pick: **A (badge on artwork) + M2 (bare white glyph) + S1 (soft shadow)**.

### Implementation

- `media/NowPlayingState.kt`: new `appBadge: Bitmap?` field.
- `media/MediaSessionRepository.kt`:
  - `appBadgeCache` / `appBadgeLoading` guarded by the repository lock; `appBadgeLocked()` returns
    the cached badge or schedules rendering on the existing background scope and publishes the
    finished bitmap via `_state.value = current.copy(appBadge = badge)` when it is still the active
    package.
  - `buildAppBadge()` renders a 30 dp bitmap (22 dp glyph box + 4 dp shadow padding at the current
    density): first draws the glyph mask offset 1 dp down with `BlurMaskFilter(1.1 dp)` in 85 %
    black (`PorterDuffColorFilter(SRC_IN)`), then draws the white glyph on top (S1 soft shadow).
  - `loadMonochromeGlyph()` rasterizes `AdaptiveIconDrawable.monochrome` (API 33+), else
    `AdaptiveIconDrawable.foreground` tinted white (API 26+), else `R.drawable.ic_music_note`
    (legacy icons) at 2× in a transparent bitmap, scans the visible alpha bounds and fits that
    bounds into the 22 dp glyph box. This normalizes the visual glyph size across apps (themed
    layers carry large safe-zone padding; the fallback note does not) and matched the mock's
    badge size on the first phone test after replacing a fixed overscan.
- `res/layout/media_widget_root.xml`: new `app_badge` ImageView (`30 dp`, `bottom|end`, 2 dp
  end/bottom margins → 22 dp glyph 6 dp inside the artwork corner) inside `art_box`, `gone` by
  default.
- `widget/MediaWidgetRenderer.kt`: content partial updates now include the badge
  (`setImageViewBitmap` + visible when present, `gone` otherwise); placeholder states hide the
  content group so no badge is shown without a session.
- `res/values/strings.xml`: `widget_playing_app` content description.
- `MediaSessionRepositoryTest`: new `appBadge_isRenderedForPlayingPackage` checks the badge is
  generated for the playing package with the expected 30 dp-box dimensions and non-empty pixels.

### Verification

| Check | Result |
| --- | --- |
| Build + unit tests | `gradlew assembleDebug testDebugUnitTest assembleDebugAndroidTest` → `BUILD SUCCESSFUL`; `NowPlayingStateTest`: 11 tests, 0 failures |
| Instrumented tests (emulator API 36) | `connectedDebugAndroidTest`: 4 tests, 0 failures, 0 skipped — `activeSession_isMirroredAndControlled`, `artwork_followsBitmapChangesEvenWhenTrackTextStaysTheSame`, `appBadge_isRenderedForPlayingPackage`, `headline_andWidgetSetupSteps_areShown` |
| Phone (Xiaomi 17 Ultra, HyperOS, Android 17) with Tidal | Badge rendered from Tidal's actual monochrome layer (diamond/wave glyph), white glyph with soft shadow, 22 dp glyph 6 dp inside the artwork corner, updated in place by partial updates. Checked on a black cover with white rune ("Melisma"), a white cover ("SÉNOUFO" — glyph + soft shadow remained legible) and a photo cover ("Pardonnez-nous de vivre" — visible over the bright building). No layout shift, no flash. |

Both README screenshots were refreshed from the phone with the badge visible:
`docs/screenshots/widget-playing.png` (Tidal, white cover "SÉNOUFO") and
`docs/screenshots/widget-paused.png` (YouTube Music, paused on "Lucy" — YouTube Music's own
monochrome badge). Wider captures and 2× zooms are kept in
`app/build/outputs/screenshots/phone_widget_app_badge_*.png`.

## Follow-up: badge dark treatment refined to O2 soft halo (2026-12-18)

### Additional mockup rounds

- `docs/mockups/widget-4x1-app-icon-badge-outline.html` — round 4d: **S2b · outline only** (S2's
  ~1 px dark outline without any shadow).
- `docs/mockups/widget-4x1-app-icon-badge-soft-outline.html` — round 4e: all-around treatments
  with no directional offset — **O1 · soft outline** (tight blur) and **O2 · soft halo** (wider,
  softer dark aura), next to S1 and S2b.

Owner's final pick: **O2 · soft halo**.

### Implementation

- `MediaSessionRepository.buildAppBadge()`: replaced the S1 offset shadow with the O2 halo — the
  glyph silhouette is enlarged by 1.4/24 of the glyph box on every side, Gaussian-blurred with
  sigma = 2/24 of the glyph box, laid down as 62 % black (no offset), then the white glyph is
  drawn on top at its normal size. Glyph box stays 22 dp; badge padding increased from 4 dp to
  6 dp so the halo is never clipped.
- **Blur implementation note:** the first O2 attempt used `Paint.maskFilter =
  BlurMaskFilter(2 dp)` on `Canvas.drawBitmap` and looked wrong on the phone — on the white cover
  only a thin, uneven dark rim was visible instead of a halo. An on-device experiment dumping two
  test bitmaps showed why: `BlurMaskFilter` had no effect on `drawBitmap` (the dark pass was just
  the enlarged silhouette; the bitmap-mask test rendered no halo at all), while the same filter on
  `drawCircle` rendered a normal soft blur. That Android quirk was fixed by blurring manually: the
  alpha channel of the dilated glyph mask is run through a separable Gaussian convolution
  (clamped edges; at the test phone's density the 95×95 mask takes ~0.6 M multiply-adds, once per
  app package) and written as black at 62 % alpha, then the white glyph is drawn on top. This is
  deterministic, works on minSdk 24, and matches the SVG filter used in the mock.
- `res/layout/media_widget_root.xml`: `app_badge` ImageView is now 34 dp (22 dp glyph + 6 dp
  padding) placed flush at the artwork's bottom-right corner, keeping the glyph 6 dp inside the
  corner.
- `MediaSessionRepositoryTest`: expected badge bitmap dimensions updated to glyph + 2 × 6 dp pad.

### Verification

| Check | Result |
| --- | --- |
| Build + unit tests | `gradlew assembleDebug testDebugUnitTest assembleDebugAndroidTest` → `BUILD SUCCESSFUL`; `NowPlayingStateTest`: 11 tests, 0 failures |
| Instrumented tests (emulator API 36) | `connectedDebugAndroidTest`: 4 tests, 0 failures, 0 skipped (badge test now expects the 34 dp-equivalent bitmap size) |
| Dumped badge bitmap (phone, Tidal's real monochrome layer, 95×95 px at density 2.79) | 4× zoom shows a symmetric soft dark halo all around the white diamond glyph (fading evenly on top, bottom, left and right), matching the round-4e O2 mock; saved as `app/build/outputs/screenshots/phone_widget_app_badge_o2_bitmap_zoom4.png`. |
| Phone (Xiaomi 17 Ultra, HyperOS, Android 17) with Tidal, white cover "Are You OK?" | Halo visible all around Tidal's monochrome glyph on the white album art (previously only a thin rim on some sides); captured both playing and paused states, badge updates in place, no layout shift. Both README screenshots refreshed from these captures: `docs/screenshots/widget-playing.png` ("Are You OK?" playing, 01:44 / 04:05) and `docs/screenshots/widget-paused.png` ("Are You OK?" paused, 01:43 / 04:05); originals kept as `app/build/outputs/screenshots/phone_widget_app_badge_o2_playing_white.png` and `phone_widget_app_badge_o2_paused_white.png`. |

## Follow-up: widget-picker preview shows the real layout (2026-12-18)

### What changed

The launcher's widget picker used to show only the app icon (no `previewLayout` / `previewImage`
in the provider info). Now it shows the actual one-row widget design:

- `res/layout/widget_picker_preview.xml` — static 4×1 `RemoteViews`-safe layout mirroring
  `media_widget_root.xml`: dark 24 dp card, full-bleed gradient cover with rounded left corners,
  sample title/artist ("Song title" / "Artist name"), round prev / pause / next buttons,
  right-aligned `01:12 / 03:45` clock, 4 dp progress bar at 32 %, and the playing-app badge
  (music-note fallback glyph with the O2 soft halo) bottom-right of the artwork.
- `res/drawable/widget_preview_art.xml` — gradient cover tile (`#FF5E62 → #FF8A5C → #7C5CFF`,
  rounded on the left) with the centered white note glyph.
- `res/drawable-nodpi/widget_preview_badge.png` (136×136, transparent) — white note glyph with the
  O2 halo (dilate 1.4, Gaussian σ 2, 62 % black) rendered with the same SVG filter as the round-4e
  mock; used in the preview layout at 34 dp so the 22 dp glyph sits 6 dp inside the corner.
- `res/drawable-nodpi/widget_preview_image.png` (752×180, transparent rounded corners) —
  `previewImage` bitmap fallback for launchers that do not support `previewLayout`
  (matches the preview layout content; rendered from an HTML replica at 2×).
- `res/values/strings.xml` — `widget_preview_{title,artist,time_elapsed,time_total}`.
- `res/xml/media_widget_info.xml` — added `android:previewLayout="@layout/widget_picker_preview"`
  and `android:previewImage="@drawable/widget_preview_image"`.
- README/docs updated: the widget-picker limitation is removed and the preview is described.

### Verification

| Check | Result |
| --- | --- |
| Build + unit tests | `gradlew assembleDebug testDebugUnitTest assembleDebugAndroidTest` → `BUILD SUCCESSFUL`; `NowPlayingStateTest`: 11 tests, 0 failures |
| Instrumented tests (emulator API 36) | `connectedDebugAndroidTest`: 4 tests, 0 failures, 0 skipped |
| Phone (Xiaomi 17 Ultra, HyperOS, Android 17) — Home screen edit → Widgets → scroll to Media Widget | The picker tile now shows the real 4×1 widget thumbnail (dark card, gradient note cover with badge, "Song title / Artist name", controls, `01:12 / 03:45`, progress bar) above the "Media Widget 4x1" label instead of the app icon. Captures: `phone_widget_picker_preview.png`, `phone_widget_picker_preview_zoom.png`. |
| Emulator (Pixel Launcher API 36) — long-press home → Widgets → search "media" → expand Media Widget | Widget picker card shows the same real preview image rendered from the preview layout, with "Media Widget / 4 × 1 / Home-screen media controls for whatever is playing on your phone." below it. Capture: `emu_widget_picker_preview.png`. |
