# Changelog

What's new in Quoo, written for people who use the app. Each section highlights the
changes you can see in a release; technical details stay in the commit history and pull
requests, and each GitHub Release includes the APK, checksum and download verification
details below its "What's new" section.

## [v1.4.1] - 2026-12-23

- **Fresh new look:** Quoo has a brand-new launcher icon — a coral Q with a play button inside, on a white background, plus a matching themed-icon layer for Android themed icons. Legacy launcher icons and the store listing icon match too.

## [v1.4.0] - 2026-12-22

- **New name: Quoo:** renamed to Quoo with a new package ID (`com.quoo.app`); v1.3.x sideloaders should remove the old widget, uninstall Media Widget, install Quoo v1.4.0, allow notification access for Quoo, re-add the widget and redo appearance settings; settings do not carry over; same release signing key.
- **New download name:** release APKs are now named `quoo-vX.Y.Z.apk` (this release is `quoo-v1.4.0.apk`). The widget, appearance options and private-by-design behaviour are otherwise the same as before.

## [v1.3.5] - 2026-12-21

- **Even more variety when randomising:** the **Randomise appearance** button now rolls background and accent colours completely freely across the full colour range — including all the mid-tones — so each tap gives a much wider mix of looks. Background opacity stays in the readable 88–100% range.
- **Text stays readable:** the text colour is re-rolled until it has enough contrast against the background, and the usual contrast hints still appear when a randomised look falls below the recommended contrast level.

## [v1.3.4] - 2026-12-21

- **More variety when randomising:** the **Randomise appearance** button now picks from the full range of background colours, accent colours and text colours — including more mid-tones and subtle looks — for a wider mix of styles each time you tap it. Background opacity stays within a readable 88–100% range.
- **Still easy to read:** every random look is still contrast-checked automatically, so text stays clearly readable.

## [v1.3.3] - 2026-12-21

- **New look, instantly:** a **Randomise appearance** button in Appearance (and per-widget edit) rolls a fresh complete style in one tap — always a custom background and custom accent colour, with a random theme, intensity and text colour.
- **Easy to read:** the randomiser automatically checks contrast, so text stays clearly readable (no low-contrast combinations) and tapping again gives another look.

## [v1.3.2] - 2026-12-21

- **Lighter on memory:** Media Widget now lets go of full-size album artwork once it has been shrunk for the widget, so memory use stays lower over time — especially after listening to several tracks or switching between players. The widget looks and works the same as before.

## [v1.3.1] - 2026-12-20

- **Widget updates reliably when you come back to the home screen:** after switching to another app or unlocking your phone, the widget now shows the current track, play/pause state and progress without needing to tap one of its buttons.
- **Stays in sync while you are away:** track changes and playback changes made from the notification shade or another app appear as soon as you return, and the progress bar and time keep advancing on their own while the widget is visible.

## [v1.3] - 2026-12-20

- **New look options:** Light / Dark theme, soft or vivid colours, custom background with opacity, custom text and accent colours.
- **Each widget can have its own style:** new widgets start from your latest look, and existing widgets keep theirs.
- **See it live:** the app home screen now shows your widget live, with an Appearance button right under it.
- **Easier adding the widget on Xiaomi phones,** with clear help if a permission is needed.
- **Reliable theme updates:** light/dark mode changes now update the widget reliably.

## [v1.2] - 2026-12-19

- **F-Droid ready:** a small Google Play-only packaging detail was removed so the release APK passes F-Droid's scanner.

## [v1.1] - 2026-12-19

- **Step-by-step install guide:** covers installing the APK directly, getting past Google Play Protect's block, and turning on notification access, with screenshots.
- **Ready for F-Droid:** open-source GPL-3.0-or-later license, F-Droid listing details (description, icon and screenshots), and builds anyone can reproduce and verify.
- **Clearer project pages:** README split into a short overview plus focused guides for installation, behavior, architecture and development.

## [v1.0] - 2026-12-18

- **One-row (4×1) home-screen media widget** with full-bleed album art, title and artist, previous / play-pause / next controls, elapsed time and a progress bar.
- **Works with any player that shares Android media controls** — YouTube Music, Spotify, Tidal, podcasts, browsers and more — showing what is playing and updating the progress live.
- **Playing app badge:** the artwork shows a small monochrome icon of the app that is playing.
- **App home screen:** shows whether notification access is on, a live Now playing card and an Add widget button; the launcher widget picker shows a real preview.
- **Private by design:** no ads, no tracking and no network permission.
- **Verified downloads:** each GitHub Release includes the APK, its checksum and signing/build verification details.
