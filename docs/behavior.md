# Current behavior and known limitations

## Current behavior

- **Widget**:
  - Notification access not granted → card "Show what's playing — Tap to allow notification
    access"; tapping opens the app.
  - Access granted, nothing playing → card "Nothing playing — Start a track in Spotify, YouTube
    Music, Tidal or any player".
  - Active session → one-row (4×1) card in the selected appearance (default: dark System-themed
    card, Soft intensity, Auto background/text, Violet accent): full-bleed square album art flush
    with the card's left edge (rounded left corners matching the card's 24 dp radius, square right
    edge) with the playing app's monochrome badge in the bottom-right corner, title + artist and
    the round previous / play-pause / next buttons, a right-aligned `elapsed / duration` clock, and
    a progress bar running across the full content width underneath the text and the buttons. The
    bar and clock advance every second while playing; everything is updated in place.
    The progress bar and clock row always stay visible; while a player has not reported a duration
    yet they show just the elapsed clock and an empty bar.
    Horizontally resizable (`minWidth` 250 dp, `minResizeWidth` 180 dp, `targetCellWidth` 4,
    `targetCellHeight` 1).
    In the launcher's widget picker it is shown with a static preview of this layout
    (`previewLayout`, API 31+, with sample "Song title / Artist name" content and the note badge)
    and a `previewImage` bitmap fallback for older launchers. Style examples are in the
    [README widget styles](../README.md#-widget-styles) gallery.
- **Appearance & per-widget looks**:
  - **Appearance screen** (shared by the main app default and per-widget config; fixed/sticky
    preview at the top with the options scrolling below):
    - **Randomise appearance**: a full-width tonal shuffle button fixed directly under the sticky
      preview (same placement on the main Appearance screen and per-widget config) rolls a complete
      new look: uniform Theme (System/Light/Dark) and Color intensity (Soft/Vivid), **always Custom
      Background** (uniform hue 0–359°, lightness 0–100 %, opacity in the readable 88–100 % range)
      and **always Custom Accent** (uniform hue 0–359°, lightness 0–100 %), plus Text color Custom
      on ~45 % of draws (hue 0–359°, lightness 0–100 % when Custom) and Auto otherwise (Auto values
      unchanged). Background lightness, accent, text and hue fields are sampled uniformly from their
      full slider domains with no pre-restricted safe bands or polarity-based forcing; only
      background opacity keeps its 88–100 % restriction, and readability validation is the only
      other filter.
      Candidates are checked with the existing palette/contrast resolver against the custom
      background composited over both black and white worst-case backdrops and the normal dark/light
      anchors; only looks with title, secondary (artist/clock) and control text ≥ 4.5:1, accent ≥ 3:1
      and auto-ink play/pause glyph ≥ 3:1 are accepted (retrying up to 500 candidate attempts plus
      500 fallback draws using the same ranges, then a fixed readable always-custom look as last
      resort), so
      randomise never triggers the contrast warning or accent note. Combinations that cannot be
      guaranteed readable are filtered out by this rejection step (for example muddy mid-tone
      backgrounds with Auto text, or many low-contrast custom-text/custom-accent pairings), so the
      output distribution is readability-filtered even though sampling spans the full ranges (with
      opacity kept at 88–100 %). It avoids
      repeating the current visible look immediately, updates the
      preview/controls/swatches/sliders (Background and Accent always in Custom mode), shows a brief
      toast such as `Randomised · Light · Vivid · Custom accent`, and repeated taps reroll. On the
      main screen it randomises the saved app default like any manual edit (existing widgets keep
      their look, new widgets inherit it); in per-widget config it changes only the draft (Done
      saves, Cancel discards). Reset still restores the existing defaults (System / Soft / Auto /
      Auto / Violet).
    - **Theme**: System / Light / Dark.
    - **Color intensity**: Soft / Vivid (overall saturation, with more saturated Vivid presets).
    - **Background**: Auto / Custom — Custom shows Hue (0–360°), Lightness (0–100%) and Opacity
      (0–100%) sliders; only the widget card is affected and opacity lets the wallpaper show
      through.
    - **Text color**: Auto / Custom — Custom shows Hue/Lightness; a compact contrast warning
      appears only below 4.5:1 with a **Use Auto text** action (no verbose "passes" banner).
    - **Accent color**: eight round presets (each with Soft/Vivid variants) plus a **Custom** pill
      with Hue/Lightness sliders; the play/pause circle is a solid accent circle with a
      contrast-aware glyph, with no color wheel and no ring. A subtle note warns when a custom
      accent is close to the card color.
    - Custom sliders exist only while their section is set to Custom; switching back to Auto
      remembers the custom values. Selector controls use rounded tracks with a bold selected pill;
      the app bar has **Reset** in the main app.
    - Screenshots: [Appearance (dark)](screenshots/app-appearance-dark.jpg),
      [Appearance (light)](screenshots/app-appearance-light.jpg),
      [per-widget config](screenshots/app-widget-config.jpg) and
      [text contrast guard](screenshots/app-contrast-guard.jpg).
  - **App default vs per-widget**: the main app's Appearance screen edits and saves the **app
    default**. New widgets start from a copy of the current app default. Existing placed widgets
    keep their own look and are not repainted or changed when the app default changes (on a
    default change, widgets without an explicit entry are first given a copy of the previous
    default so they keep their look). Each widget's appearance is stored per `appWidgetId`; a
    widget without an entry falls back to the app default.
  - **Per-widget edit**: the add-widget configuration (launcher widget picker or quick-add) and
    the launcher long-press **Edit** action open the same Appearance screen with a compact
    "Widget appearance" header. It starts pre-filled from the app default for a new widget, or
    from the widget's own look when editing. **Use app default** copies the current default into
    the draft/preview; **Done** saves that widget and repaints only it; **Cancel** discards the
    draft (and cancels placement on add). Removing a widget deletes its stored per-widget entry.
- **App shell**: the top bar is **Media Widget** and the screen shows a live preview of the real
  styled 4×1 widget (same layout, tokens and placeholder states as the home-screen widget, driven
  by the current media session and the current app default). Directly below it is the
  **Appearance** button with a summary such as `Default: Dark · Soft · Violet`, followed by a
  short default-vs-existing note, a compact **Notification access** row (Active + Manage, or Off +
  Allow access when not granted) and a compact **Add widget** card with three steps and the
  **Add widget to home screen** quick-add button.
  Screenshots: [app home (dark)](screenshots/app-home-dark.jpg) and
  [app home (light)](screenshots/app-home-light.jpg).
  - **Quick-add on Xiaomi/HyperOS**: the button asks Android's launcher to pin the widget. HyperOS
    gates this on the per-app **Home screen shortcuts** special permission (**App info → Other
    permissions**). If the launcher does not open the pin prompt or silently ignores the request,
    the app shows a fallback dialog with the manual launcher-picker steps and a **Permissions**
    button that opens MIUI's permission editor (falling back to App info). The launcher widget
    picker flow works regardless. Screenshot:
    [quick-add fallback](screenshots/quick-add-fallback.jpg).
- **System theme**: the app chrome and the Home widget preview follow the system light/dark theme
  immediately. Widgets whose Theme is System repaint on device light/dark toggles on the first
  toggle while the app process is alive; widgets explicitly set to Light or Dark stay fixed.
- **Persistence/restarts**: the renderer starts in `Application.onCreate`; a fresh process
  re-applies the current media session state to each bound widget using its own appearance (or
  the app default), in place with a partial update plus two delayed confirmation passes (or a full
  update when the widget cannot be visible). Returning to the home screen (screen on, unlock,
  home key, our app going to the background) refreshes the media session repository and re-syncs
  every bound widget in place; screen-off performs an invisible full update and pauses the
  progress ticker until wake. The app default and per-widget appearance entries are stored in
  `SharedPreferences`.
- **Album artwork and memory**: only the widget-sized cover (at most 192 px, about 144 KB) is kept
  in memory. Inline artwork published by players is compared by a small content signature (size
  plus sampled pixels) instead of keeping the original bitmap, full-resolution copies are recycled
  as soon as the widget copy is made, and player metadata is read at most once per update instead
  of once for every active session. Full-size album art is therefore not retained between tracks
  or after playback stops, with no visible change: artwork, badge, staged metadata updates and
  per-widget styles behave as before.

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
5. **Optional** — per-widget player preference, and upgrading AGP once a release tested against
   compile SDK 37 is chosen by the official `android` CLI template (template currently pins AGP
   9.0.1 / Gradle 9.1.0).
6. **System theme after force-stop** — Android does not deliver configuration-change broadcasts to
   manifest receivers, so System-themed widgets repaint via the running app process. If the
   process was force-stopped, the next media event or app open repaints with the current theme.
7. **Widget re-sync while the process is killed** — screen/wake/home broadcasts are dynamic
   receivers (Android does not deliver them to manifest receivers since API 26), so they work while
   the app process is alive, which the bound notification listener normally keeps it. If HyperOS
   force-stops or hard-freezes the process, the next media event, widget button broadcast, app
   open or notification-listener reconnect re-syncs it; gesture-navigation home returns are covered
   by the low-frequency in-place self-heal timer.
