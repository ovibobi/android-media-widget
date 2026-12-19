# Architecture and media integration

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
   `mockups/widget-4x1-app-icon-badge-soft-outline.html` and blurred manually on the small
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

## Why classic RemoteViews + partial updates (HyperOS blink fix)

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
