# Media Widget

A one-row (4×1) home-screen media widget for Android, built with Kotlin: a Jetpack Compose app
shell and a classic Android `RemoteViews` widget that updates its views in place.

The widget mirrors whatever is playing on the phone — the same media session that powers the media
controls in the notification shade. Any app that publishes a media session works: YouTube Music,
Tidal, Spotify, podcasts, browsers, etc. It shows the current track, artist, album art and playback
progress, and its buttons send play/pause, previous and next to the active player.

## Table of contents

- 📸 [Screenshots](#-screenshots)
- 🚀 [Quick start](#-quick-start)
- 📚 [Documentation](#-documentation)
  - 📲 [Install the APK directly (sideload)](docs/install.md)
  - 🏗️ [Architecture and media integration](docs/architecture.md)
  - ⚙️ [Current behavior and known limitations](docs/behavior.md)
  - 🛠️ [Development](docs/development.md)
  - 🔄 [CI and releases](docs/ci-and-releases.md)
- 📂 [Other docs](#-other-docs)
- 📄 [License](#-license)

## 📸 Screenshots

Real captures from the phone (Tidal on a white album cover — playing on the left, paused on the
right). The small monochrome glyph in the corner of the artwork is the playing app's own icon
(Tidal's diamonds):

| Playing (Tidal) | Paused (Tidal) |
| --- | --- |
| ![Media Widget playing: "Are You OK?" by Camilla Sparksss](docs/screenshots/widget-playing.png) | ![Media Widget paused: "Are You OK?" by Camilla Sparksss](docs/screenshots/widget-paused.png) |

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
  toggle for sideloaded apps; the guide covers both with 19 screenshots.
- 🏗️ **Build from source:** see [Development](docs/development.md). With `JAVA_HOME` and
  `ANDROID_HOME` set, run `.\gradlew.bat assembleDebug`, install
  `app\build\outputs\apk\debug\app-debug.apk` with `adb install -r`, and grant notification access
  with
  `adb shell cmd notification allow_listener com.mediawidget.app/com.mediawidget.app.media.MediaNotificationListener`.
- 📱 **Use the widget:** allow notification access from the app's setup card, then long-press an
  empty area of the home screen, tap **Widgets**, find **Media Widget**, and drag it onto the home
  screen (or use the in-app **Add widget to home screen** button).

## 📚 Documentation

| Document | What it covers |
| --- | --- |
| 📲 [Install the APK directly (sideload)](docs/install.md) | Downloading and verifying a release APK, the Google Play Protect workaround, enabling notification access (including the restricted setting), 19 step-by-step screenshots, and adding the widget to the home screen. |
| 🏗️ [Architecture and media integration](docs/architecture.md) | How notification-listener access, session tracking, artwork and the playing-app badge, transport actions, and in-place partial widget updates work; why classic `RemoteViews` replaced Jetpack Glance on HyperOS. |
| ⚙️ [Current behavior and known limitations](docs/behavior.md) | Widget and app-shell states, sizing and widget-picker preview, restart persistence, and the known limitations / next steps. |
| 🛠️ [Development](docs/development.md) | Project structure and file layout, toolchain versions, Gradle build / install / test commands, and the test suites. |
| 🔄 [CI and releases](docs/ci-and-releases.md) | GitHub Actions workflow triggers, the build check and release jobs, release signing secrets, artifact attestation, and verifying a release. |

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
