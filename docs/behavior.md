# Current behavior and known limitations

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
