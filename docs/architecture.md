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
   compared by a compact content signature — dimensions plus a 16×16 sampled pixel grid — rather
   than by track text or by retaining the source bitmap, so when a player publishes a skip in
   stages (new title first, new bitmap in a later metadata update with identical text) the widget's
   cover catches up as soon as the new bitmap arrives instead of keeping the previous song's
   artwork. `publishStateLocked` reads each controller's playback state once and reads
   `MediaController.metadata` at most once per publish — skipping it for non-selected sessions that
   already have a playback state — because each metadata read unparcels a fresh full-resolution
   copy of inline artwork. Only the ≤ 192 px copy is kept in memory: the full-resolution inline
   bitmap is recycled right after scaling or after a duplicate-content check, so full-size album
   art is never retained indefinitely. If the player exposes no artwork, a music-note placeholder
   is shown.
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
   change in place with `AppWidgetManager.partiallyUpdateAppWidget(...)`, except when the widget
   cannot be visible (screen off or our own UI in front), where a full update refreshes the base
   RemoteViews retained by AppWidgetService without a visible blink:
   - content state changes (track/artist/artwork, playing-app badge, play/pause icon, button
     availability, clock base, duration text, progress, placeholder vs. content) are a single
     partial update;
   - while a track plays, a 1 s ticker sends a tiny progress-only partial update
     (`setProgressBar`), so the bar advances by itself without touching any other view;
   - the elapsed clock is a native `Chronometer` that ticks inside the launcher process on its own.
   - **Re-sync / stale-widget recovery**: partial updates only apply to the launcher's live widget
     view tree and are not the base RemoteViews retained by AppWidgetService, so a launcher that
     drops them while the home screen is hidden (or re-inflates from an older base) can show stale
     content until something sends a fresh update. `MediaWidgetRenderer` therefore:
     - uses a **full** `updateAppWidget` whenever the widget certainly cannot be visible (screen
       off, or one of our own activities is in the foreground), keeping the retained base views
       current without a visible HyperOS re-inflation blink;
     - re-syncs bound widgets in place (content partial at 0 / 350 / 1200 ms, after refreshing the
       repository) on `ACTION_SCREEN_ON`, `ACTION_USER_PRESENT` (screen unlock), the legacy home-key
       `CLOSE_SYSTEM_DIALOGS` broadcast, when our UI goes to the background, when the notification
       listener reconnects, and after a fresh-process initial sync;
     - sends a full update on `ACTION_SCREEN_OFF` (invisible) and pauses the 1 s ticker while the
       display is off, resuming it on wake;
     - re-applies full content in place every 5 s while playing (reusing the existing ticker, no
       extra wakeups) and every 10 s while paused with the screen on and our UI backgrounded
       (`IDLE_RESYNC_MS`) as a self-heal for gesture-navigation returns from another app, which
       send no home-key broadcast. This stops while the screen is off or our app is foreground;
     - renders a live-advanced playback position during re-sync passes so the Chronometer base and
       progress bar never jump backwards.
   - the clock row and progress bar are always part of the layout while a session is shown: if a
     player briefly omits the duration while skipping (empty bar + elapsed clock only), nothing is
     hidden, so the vertically centred row never jumps up and down.
   - appearance changes repaint only palette properties (card fill/opacity, text/control/accent/
     progress colors, placeholder tile) in place, using each widget's own resolved palette.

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

## Appearance, per-widget settings and the home preview

- **Model and palette**: `appearance/WidgetAppearance.kt` holds theme (System/Light/Dark),
  intensity (Soft/Vivid), background mode + hue/lightness/opacity, text mode + hue/lightness, and
  accent preset (0–7) or custom hue/lightness, with defaults System / Soft / Auto / Auto / Violet.
  `appearance/AppearancePalette.kt` is a pure-Kotlin engine (no Android graphics calls) that
  resolves an immutable `WidgetPalette` for an appearance + `systemDark`: card fill with opacity,
  effective background for auto text/contrast, title/secondary/control-track colors, accent and
  contrast-aware on-accent glyph color, placeholder tile, and contrast levels/notes. All palette
  rules are JVM-tested.
- **Storage and inheritance**: `AppearancePrefsCodec` / `AppearanceStore` persist the **app
  default** under the existing `appearance_*` keys in `widget_appearance` SharedPreferences
  (legacy global values migrate directly as the default) and explicit **per-widget entries** under
  `widget_<appWidgetId>_appearance_*`. `AppearanceState` provides fallback
  (`widgets[id] ?: appDefault`), copy-on-add, delete-on-remove and `appearanceSummary` (for
  example `Dark · Soft · Violet`). When the app default changes, any placed widget without an entry is seeded with
  a copy of the previous default, so existing widgets keep their look and are never repainted by
  default edits; new widgets inherit the new default.
  `AppearancePalette.resolveForWidget(state, id, systemDark)` is the single per-widget resolution
  path.
- **Randomise appearance**: `appearance/AppearanceRandomiser.kt` is a pure-Kotlin component with an
  injectable/seeded `Random` that rolls a complete look within the model's integer slider ranges —
  uniform Theme (System/Light/Dark) and Color intensity (Soft/Vivid), always Custom background
  (uniform hue 0–359°, lightness 0–100°, opacity 88–100°), always Custom accent (uniform hue
  0–359°, lightness 0–100°) and always Custom text. Background, accent, Theme and Intensity are
  drawn uniformly with no contrast filtering or polarity forcing; the 88–100 % opacity restriction
  is the only pre-restricted field. Text hue/lightness are drawn uniformly over 0–359° / 0–100° and
  retried — changing only the text colour, keeping the rolled background/accent/theme/intensity
  fixed, up to 50 attempts — until title, secondary and control text all reach the **2:1** floor
  via the same palette/contrast resolver (`AppearancePalette.resolveOnBackdrop(...)` over black and
  white backdrop composites at the chosen opacity, plus the normal dark/light anchors). Exhausted
  retries use the higher-contrast fixed near-white/near-black Custom text colour, with Auto only as
  a final safety net. The old strict 4.5 text / 3 accent / no-warning rejection is gone, so
  randomised looks may show the manual contrast warning and/or accent note (the existing manual
  warning behavior is unchanged); the play/pause glyph still uses the palette's automatic readable
  white/dark ink. The visible signature avoids
  immediate repeats and fixed readable custom looks are the last-resort fallback. The Appearance
  screen's fixed tonal shuffle button sits directly under the sticky preview and calls the normal
  update path (app default save/seeding on the main screen; draft-only edits in per-widget config)
  with a short summary toast.
- **Per-widget flow**: `WidgetConfigActivity` (`android:configure` + `widgetFeatures="reconfigurable"`)
  opens for add (pre-filled from the app default) and long-press Edit
  (pre-filled from the widget's own entry/fallback). **Use app default** copies the current
  default into the draft; **Done** writes `writeWidget(id, draft)` and fully renders only that
  widget; **Cancel** returns `RESULT_CANCELED` (discarding the draft / cancelling placement).
  `MediaWidgetReceiver.onDeleted` removes the widget's stored entry.
- **RemoteViews application**: `RemoteViewsPalette` tints white shape/vector resources on the
  widget with opaque `setColorFilter` colors plus `setImageAlpha` (SRC_ATOP needs an opaque filter;
  alpha is applied separately) and sets text/progress colors. `widget_card_clip` gives the root a
  symmetric 24 dp transparent clip outline so full-bleed artwork is clipped to the rounded-left
  corners while the card color/opacity still comes from `card_bg`. The prev/next/play circles use
  distinct drawable resources (`widget_control_prev_shape`, `widget_control_primary_shape`,
  `widget_control_next_shape`) because HyperOS's widget renderer shares tint state between
  ImageViews using the same `src`. The play button remains one solid accent circle with an
  auto-ink glyph and no ring.
- **Per-widget rendering and theme repaint**: full renders, partial media-state updates, the
  progress ticker and explicit appearance updates resolve each widget's palette from its own id
  (API < 31 progress bitmaps are built per widget).
  `MediaSessionRepository.refresh` is called on wake/unlock/home/app-background re-syncs so
  controllers and playback state that changed while the process was cached are reloaded; it keeps
  each surviving session's last-activity timestamp so a refresh does not reshuffle which paused
  session is mirrored.
  `MediaWidgetApplication.onConfigurationChanged(newConfig)` supplies the authoritative night-mode
  value; a runtime `ACTION_CONFIGURATION_CHANGED`
  receiver (registered exported) is kept as a fallback. `MediaWidgetRenderer.onConfigurationChanged`
  coalesces triggers with a generation counter and applies the palette at 80 ms plus a confirmation
  pass at +500 ms, using the explicit override or re-reading the settled configuration — covering
  stale `uiMode` reads and launchers dropping a single partial update. The Compose app chrome and
  Home preview use `isSystemInDarkTheme()`, so they follow light/dark immediately.
- **Home shell and Appearance UI**: `ui/widget/MediaWidgetCard.kt` renders the real 4×1 widget in
  Compose with matching metrics/tokens (24 dp rounded card, 90 dp rounded-left art, badge,
  30/34 dp controls, clock, 4 dp progress, placeholder state) and is shared by the Home screen
  live preview (interactive media controls) and the Appearance screen's sticky preview.
  `MediaWidgetHomeScreen` shows the live widget preview, the Appearance button with summary,
  compact notification-access row and Add-widget card. `ui/appearance/AppearanceScreen.kt` is
  shared by the main app default (auto-saved, Reset) and per-widget config (Use app default,
  Done/Cancel): sticky preview, fixed Randomise appearance button, compact Theme + inline Color
  intensity, Background, Text color
  (compact contrast warning + Use Auto text below 4.5:1), Accent swatches + Custom pill, hidden
  custom sliders with remembered values, and the reference segmented-selector style.
  Screenshots of the Home preview, Appearance and per-widget config are in the
  [README widget styles and screenshots](../README.md#-widget-styles) gallery.
- **Pin-widget quick-add**: `widget/WidgetPin.kt` calls `AppWidgetManager.requestPinAppWidget`
  with a non-null success-callback `PendingIntent` and manifest `WidgetPinReceiver` (seeds a new
  widget with an app-default copy and renders it). It polls bound widget ids plus activity
  lifecycle/window focus for 1.2 s to distinguish a silent add from an opened pin/config UI from a
  silent refusal. Refusals open an in-app fallback dialog with manual picker steps and a
  `Permissions` button that deep-links to MIUI's permission editor
  (`miui.intent.action.APP_PERM_EDITOR`) before falling back to App info. The manifest declares
  `com.android.launcher.permission.INSTALL_SHORTCUT` for launchers that gate pinning on the
  per-app "Home screen shortcuts" special permission (Xiaomi/HyperOS).
