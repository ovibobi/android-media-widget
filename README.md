# Media Widget

**Your media controls, on the home screen.** A one-row (4×1) Android media widget for any player — themed, live and private by design.

[![License: GPL-3.0-or-later](https://img.shields.io/badge/license-GPL--3.0--or--later-blue?style=flat-square)](LICENSE)
[![Release v1.3.1](https://img.shields.io/badge/release-v1.3.1-4F46E5?style=flat-square)](https://github.com/ovibobi/android-media-widget/releases)
[![Android 7.0+](https://img.shields.io/badge/Android-7.0%2B-3DDC84?style=flat-square&logo=android&logoColor=white)](#-quick-start)
[![Kotlin 2.3](https://img.shields.io/badge/Kotlin-2.3-7F52FF?style=flat-square&logo=kotlin&logoColor=white)](docs/development.md)

[![Download APK](https://img.shields.io/badge/Download-APK-4F46E5?style=for-the-badge&logo=android&logoColor=white)](https://github.com/ovibobi/android-media-widget/releases)
[![Install guide](https://img.shields.io/badge/Install_guide-docs-0EA5E9?style=for-the-badge&logo=bookstack&logoColor=white)](docs/install.md)
[![Documentation](https://img.shields.io/badge/Documentation-docs-64748B?style=for-the-badge&logo=github&logoColor=white)](#-documentation)

## ✨ Widget styles

**Now playing** — album art, playing-app badge, title / artist, previous / play-pause / next, elapsed / duration and live progress in one 4×1 row. Four real captures from the phone show the theme, intensity, background, text-color and accent range:

<div align="center">
  <img src="docs/screenshots/style-dark-violet.png" alt="Media Widget — Dark · Violet style: Wasn't Expecting That by Jamie Lawson" width="410">
  <br>
  <sub><b>Dark · Violet</b> — the default in dark mode</sub>
  <br><br>
  <img src="docs/screenshots/style-light-coral.png" alt="Media Widget — Light · Coral style: Summer Moved On by a-ha" width="410">
  <br>
  <sub><b>Light · Coral</b> — white card, Coral accent</sub>
  <br><br>
  <img src="docs/screenshots/style-dark-teal.png" alt="Media Widget — Dark · Teal style: Summer Moved On by a-ha" width="410">
  <br>
  <sub><b>Dark · Teal</b> — another accent preset</sub>
  <br><br>
  <img src="docs/screenshots/style-vivid-custom-bg.png" alt="Media Widget — Vivid · Custom background style: Summer Moved On by a-ha" width="410">
  <br>
  <sub><b>Vivid · Custom background</b> — custom card color and opacity</sub>
</div>

[✨ Styles](#-widget-styles) · [🎨 Features](#-features) · [📸 Screenshots](#-screenshots) · [🚀 Quick start](#-quick-start) · [📚 Docs](#-documentation) · [📝 Changelog](CHANGELOG.md) · [📄 License](#-license)

## ✨ Features

- 🎨 **Make it yours** — System, Light or Dark theme; Soft or Vivid color intensity; Auto or Custom background (hue, lightness and opacity sliders); Auto or Custom text color with a contrast guard and **Use Auto text**; eight accent presets plus a Custom accent.
- 🧩 **App default + per-widget looks** — the app's Appearance settings are saved as the default for new widgets. Existing widgets keep their own look and can be edited from the launcher's long-press **Edit** menu, copied from the default with **Use app default**, or removed cleanly.
- 🎵 **Any media player, live in place** — mirrors whatever the active media session is playing (the same session that powers the notification-shade controls), so YouTube Music, Spotify, Tidal, podcasts, browsers and more work; it shows album art, title/artist, the playing-app badge, progress, elapsed / duration and previous / play-pause / next controls, updating every second without redrawing the widget.
- 🏠 **Live Home preview + easy add** — the app shows the real styled widget with the current default summary, a compact notification-access row and an Add-widget card. Place it from the Android widget picker or the in-app quick-add button; on Xiaomi/HyperOS allow **Home screen shortcuts** if prompted, with a clear manual fallback dialog otherwise.
- 🔒 **Private by design** — no network permission, no ads, no tracking or analytics.

## 📸 Screenshots

Real captures from the app, dark and light:

| App home — dark | App home — light | Appearance — dark |
| :---: | :---: | :---: |
| ![App home in dark theme with the live widget preview, Appearance default summary, Notification access Active and Add-widget card](docs/screenshots/app-home-dark.jpg) | ![App home in light theme with the live widget preview, Appearance default summary and Add-widget card](docs/screenshots/app-home-light.jpg) | ![Appearance screen in dark theme with sticky preview, theme and intensity selectors and accent swatches](docs/screenshots/app-appearance-dark.jpg) |
| **Appearance — light** | **Per-widget config** | **Text contrast guard** |
| ![Appearance screen in light theme with sticky preview and compact selectors](docs/screenshots/app-appearance-light.jpg) | ![Per-widget appearance config with Use app default, Done and Cancel](docs/screenshots/app-widget-config.jpg) | ![Custom text color showing a low-contrast warning with the Use Auto text action](docs/screenshots/app-contrast-guard.jpg) |

## 🚀 Quick start

1. **Get the app — choose one:**
    - 📦 **Install the release APK** — download `media-widget-<version>.apk` from the [Releases page](https://github.com/ovibobi/android-media-widget/releases), verify its SHA-256, and follow the [direct-APK install guide](docs/install.md). Play Protect blocks the APK until scanning is paused, and notification access needs the **Allow restricted settings** toggle for sideloaded apps — the guide covers both with step-by-step screenshots.
    - 🏗️ **Build from source** — see [Development](docs/development.md). With `JAVA_HOME` and `ANDROID_HOME` set, run `.\gradlew.bat assembleDebug`, install `app\build\outputs\apk\debug\app-debug.apk` with `adb install -r`, and grant notification access with `adb shell cmd notification allow_listener com.mediawidget.app/com.mediawidget.app.media.MediaNotificationListener`.
2. 📱 **Add the widget** — allow notification access from the app's **Notification access** row, then long-press an empty area of the home screen → **Widgets** → **Media Widget** and drag it onto the home screen, or use the in-app **Add widget to home screen** button. On Xiaomi/HyperOS, allow **Home screen shortcuts** under **App info → Other permissions** if prompted; if the pin dialog cannot open, the app shows the manual picker steps.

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

- 📝 [Engineering log](docs/media-integration-report.md) — detailed record of the media-integration work, badge design iterations and verification captures.
- 📋 [Project start report](docs/start-report.md) — initial design decisions and setup notes.
- 🎨 [Design mockups](docs/mockups/) — HTML explorations of the 4×1 widget layout, app-icon badge treatments and icon concepts.

## 📄 License

Media Widget is licensed under the **GNU General Public License v3.0 or later** (GPL-3.0-or-later). See [LICENSE](LICENSE) for the full license text. The source code is available at [ovibobi/android-media-widget](https://github.com/ovibobi/android-media-widget).

Third-party components retain their own licenses: AndroidX, Kotlin, Material Icons and the AOSP-derived theme files are Apache-2.0, and JUnit (used only for tests) is EPL-1.0. See [NOTICE](NOTICE) for the Material Icons and AOSP/Material Theme Builder attributions.
