# Media Widget

A one-row (4×1) home-screen media widget for Android, built with Kotlin: a Jetpack Compose app
shell and a classic Android `RemoteViews` widget that updates its views in place.

The widget mirrors whatever is playing on the phone — the same media session that powers the media
controls in the notification shade. Any app that publishes a media session works: YouTube Music,
Tidal, Spotify, podcasts, browsers, etc. It shows the current track, artist, album art and playback
progress, and its buttons send play/pause, previous and next to the active player.

The widget is customizable from the app's **Appearance** screen: choose a System, Light or Dark
theme; Soft or Vivid color intensity; an automatic or custom background (with opacity); automatic
or custom text color with a contrast guard; and one of eight accent presets or a custom accent.
Your main-app settings are saved as the default for new widgets, while existing widgets keep their
own look and can be edited from the launcher's long-press **Edit** menu. The app home screen shows
a live preview of the real styled widget with the current default summary, plus a compact
notification-access row and an Add-widget card.

Media Widget has no network permission, no ads, and no tracking or analytics.

## ✨ Widget styles

Real widget captures from the phone showing a few style combinations — dark cards plus a white
**Light · Coral** card with the Coral accent (third-to-last accent swatch, `#E5533D`):

| Dark · Violet | Light · Coral |
| --- | --- |
| ![Media Widget — Dark · Violet: "Wasn't Expecting That" by Jamie Lawson](docs/screenshots/style-dark-violet.png) | ![Media Widget — Light · Coral: "Summer Moved On" by a-ha](docs/screenshots/style-light-coral.png) |

| Dark · Teal | Vivid · Custom background |
| --- | --- |
| ![Media Widget — Dark · Teal: "Summer Moved On" by a-ha](docs/screenshots/style-dark-teal.png) | ![Media Widget — Vivid · Custom background: "Summer Moved On" by a-ha](docs/screenshots/style-vivid-custom-bg.png) |

## ✨ Features

- 🎨 **Widget appearance** — System, Light or Dark theme; Soft or Vivid color intensity; Auto or
  Custom background with hue/lightness/opacity; Auto or Custom text color with a contrast guard
  and **Use Auto text**; eight accent presets plus a Custom accent.
- 🧩 **App default + per-widget looks** — the main app's Appearance settings are saved as the
  default for new widgets; existing widgets keep their own look and can be edited from the
  launcher's long-press **Edit** menu, copied from the default with **Use app default**, or
  removed cleanly.
- 🏠 **Live Home preview** — the app shows the real styled widget with the current default
  summary, plus compact notification-access and Add-widget cards.
- 🎵 **Any media player** — mirrors the active media session (album art, title/artist, playing-app
  badge, progress, elapsed/duration) with previous / play-pause / next controls that update in
  place without redrawing the widget.
- 📌 **Easy add** — use the Android widget picker or the in-app quick-add button; on Xiaomi/HyperOS
  allow **Home screen shortcuts** if prompted, and a clear manual fallback appears otherwise.
- 🔒 **Private by design** — no network permission, no ads, no tracking or analytics.

## Table of contents

- ✨ [Widget styles](#-widget-styles)
- ✨ [Features](#-features)
- 📸 [Screenshots](#-screenshots)
- 🚀 [Quick start](#-quick-start)
- 📚 [Documentation](#-documentation)
  - 📲 [Install the APK directly (sideload)](docs/install.md)
  - 🏗️ [Architecture and media integration](docs/architecture.md)
  - ⚙️ [Current behavior and known limitations](docs/behavior.md)
  - 🛠️ [Development](docs/development.md)
  - 🔄 [CI and releases](docs/ci-and-releases.md)
  - 📝 [Changelog](CHANGELOG.md)
- 📂 [Other docs](#-other-docs)
- 📄 [License](#-license)

## 📸 Screenshots

Real captures from the app (dark and light themes). The home screen shows the live real styled
widget preview, the Appearance button with the current default summary, the compact notification
access row and the Add-widget card:

| App home (dark) | App home (light) |
| --- | --- |
| ![Media Widget app home dark with real widget preview and Default: Dark · Soft · Violet](docs/screenshots/app-home-dark.jpg) | ![Media Widget app home light with real widget preview and Default: Light · Soft · Violet](docs/screenshots/app-home-light.jpg) |
| **Appearance (dark)** | **Appearance (light)** |
| ![Appearance screen in dark theme: sticky preview, theme and intensity selectors, background sliders](docs/screenshots/app-appearance-dark.jpg) | ![Appearance screen in light theme with compact selectors and preview](docs/screenshots/app-appearance-light.jpg) |
| **Per-widget config** | **Text contrast guard** |
| ![Per-widget appearance config with Use app default, Done and Cancel](docs/screenshots/app-widget-config.jpg) | ![Custom text color with contrast warning and Use Auto text action](docs/screenshots/app-contrast-guard.jpg) |

The one-row (4×1) widget shows full-bleed album artwork with the playing app's monochrome badge in
the bottom-right corner, title and artist, previous / play-pause / next buttons, a right-aligned
`elapsed / duration` clock and a progress bar spanning the full content width underneath the text
and the buttons. While a track plays, the clock and progress bar advance in place every second
without redrawing the rest of the widget.

## 🚀 Quick start

- 📦 **Install a release APK (no build needed):** download `media-widget-<version>.apk` from the
  [Releases page](https://github.com/ovibobi/android-media-widget/releases), verify its SHA-256, and follow
  the step-by-step [direct-APK install guide](docs/install.md). Android's Play Protect blocks the
  APK until scanning is paused, and notification access needs the **Allow restricted settings**
  toggle for sideloaded apps; the guide covers both with step-by-step screenshots.
- 🏗️ **Build from source:** see [Development](docs/development.md). With `JAVA_HOME` and
  `ANDROID_HOME` set, run `.\gradlew.bat assembleDebug`, install
  `app\build\outputs\apk\debug\app-debug.apk` with `adb install -r`, and grant notification access
  with
  `adb shell cmd notification allow_listener com.mediawidget.app/com.mediawidget.app.media.MediaNotificationListener`.
- 📱 **Use the widget:** allow notification access from the app's **Notification access** row,
  then long-press an empty area of the home screen, tap **Widgets**, find **Media Widget**, and
  drag it onto the home
  screen (or use the in-app **Add widget to home screen** button). On Xiaomi/HyperOS the quick-add
  button may ask for **Home screen shortcuts** permission under **App info → Other permissions**;
  if the pin dialog cannot open, the app shows the manual picker steps.

## 📚 Documentation

| Document | What it covers |
| --- | --- |
| 📲 [Install the APK directly (sideload)](docs/install.md) | Downloading and verifying a release APK, the Google Play Protect workaround, enabling notification access (including the restricted setting), step-by-step screenshots, and adding and styling the widget. |
| 🏗️ [Architecture and media integration](docs/architecture.md) | How notification-listener access, session tracking, artwork and the playing-app badge, transport actions, classic `RemoteViews` partial updates, the palette/per-widget appearance store and the pin-widget flow work. |
| ⚙️ [Current behavior and known limitations](docs/behavior.md) | Widget and app-shell states, appearance options, app-default vs per-widget looks, quick-add and HyperOS permission fallback, sizing, restart persistence, and known limitations. |
| 🛠️ [Development](docs/development.md) | Project structure and file layout, toolchain versions, Gradle build / install / test commands, and the test suites. |
| 🔄 [CI and releases](docs/ci-and-releases.md) | GitHub Actions workflow triggers, the build check and release jobs, release signing secrets, release notes, artifact attestation, and verifying a release. |
| 📝 [Changelog](CHANGELOG.md) | Plain-language highlights of what's new in each release, newest first. |

## 📂 Other docs

- 📝 [Engineering log](docs/media-integration-report.md) — detailed record of the media-integration
  work, badge design iterations and verification captures.
- 📋 [Project start report](docs/start-report.md) — initial design decisions and setup notes.
- 🎨 [Design mockups](docs/mockups/) — HTML explorations of the 4×1 widget layout, app-icon badge
  treatments and icon concepts.

## 📄 License

Media Widget is licensed under the **GNU General Public License v3.0 or later**
(GPL-3.0-or-later). See [LICENSE](LICENSE) for the full license text. The source code is
available at [ovibobi/android-media-widget](https://github.com/ovibobi/android-media-widget).

Third-party components retain their own licenses: AndroidX, Kotlin, Material Icons and the
AOSP-derived theme files are Apache-2.0, and JUnit (used only for tests) is EPL-1.0. See
[NOTICE](NOTICE) for the Material Icons and AOSP/Material Theme Builder attributions.
