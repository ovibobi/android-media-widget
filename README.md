<h1 align="center"><img src="docs/screenshots/quoo-icon.png" alt="Quoo app icon — coral Q with a play button on white" width="112" height="112" align="absmiddle"> Quoo</h1>

**Your media controls, on the home screen.** A one-row (4×1) Android media widget for any player — themed, live and private by design.

[![License: GPL-3.0-or-later](https://img.shields.io/badge/license-GPL--3.0--or--later-blue?style=flat-square)](LICENSE)
[![Release v1.4.1](https://img.shields.io/badge/release-v1.4.1-4F46E5?style=flat-square)](https://github.com/ovibobi/quoo/releases)
[![Android 7.0+](https://img.shields.io/badge/Android-7.0%2B-3DDC84?style=flat-square&logo=android&logoColor=white)](#-quick-start)
[![Kotlin 2.3](https://img.shields.io/badge/Kotlin-2.3-7F52FF?style=flat-square&logo=kotlin&logoColor=white)](docs/development.md)

[![Download APK](https://img.shields.io/badge/Download-APK-4F46E5?style=for-the-badge&logo=android&logoColor=white)](https://github.com/ovibobi/quoo/releases)
[![Install guide](https://img.shields.io/badge/Install_guide-docs-0EA5E9?style=for-the-badge&logo=bookstack&logoColor=white)](docs/install.md)
[![Documentation](https://img.shields.io/badge/Documentation-docs-64748B?style=for-the-badge&logo=github&logoColor=white)](#-documentation)

<div align="center">
  <img src="docs/screenshots/widget-styles-showcase-stage.gif" alt="Animated preview of Quoo style combinations (8 looks)" width="900">
  <br>
  <sub><b>Animated style showcase</b> — eight looks cycling in a 14-second loop</sub>
</div>

> **Renamed to Quoo in v1.4.0.** Media Widget is now **Quoo**, with the new package ID
> `com.quoo.app`. Because the package ID changed, Quoo installs alongside the old app instead of
> updating it: if you sideloaded Media Widget v1.3.x, remove the old widget, uninstall Media
> Widget, install Quoo v1.4.0, allow notification access for Quoo, re-add the widget and redo your
> appearance settings. Settings do not carry over. Both releases are signed with the same release
> signing key.

## ✨ Widget styles

**Now playing** — album art, playing-app badge, title / artist, previous / play-pause / next, elapsed / duration and live progress in one 4×1 row. Four real phone captures below show the theme, intensity, background, text-color and accent range:

<div align="center">
  <img src="docs/screenshots/style-dark-violet.png" alt="Quoo — Dark · Violet style: Wasn't Expecting That by Jamie Lawson" width="410">
  <br>
  <sub><b>Dark · Violet</b> — the default in dark mode</sub>
  <br><br>
  <img src="docs/screenshots/style-light-coral.png" alt="Quoo — Light · Coral style: Summer Moved On by a-ha" width="410">
  <br>
  <sub><b>Light · Coral</b> — white card, Coral accent</sub>
  <br><br>
  <img src="docs/screenshots/style-dark-teal.png" alt="Quoo — Dark · Teal style: Summer Moved On by a-ha" width="410">
  <br>
  <sub><b>Dark · Teal</b> — another accent preset</sub>
  <br><br>
  <img src="docs/screenshots/style-vivid-custom-bg.png" alt="Quoo — Vivid · Custom background style: Summer Moved On by a-ha" width="410">
  <br>
  <sub><b>Vivid · Custom background</b> — custom card color and opacity</sub>
</div>

[✨ Styles](#-widget-styles) · [🎨 Features](#-features) · [📸 Screenshots](#-screenshots) · [🚀 Quick start](#-quick-start) · [📚 Docs](#-documentation) · [❓ FAQ](#-faq) · [📝 Changelog](CHANGELOG.md) · [📄 License](#-license)

## ✨ Features

- 🎨 **Make it yours** — System, Light or Dark theme; Soft or Vivid color intensity; Auto or Custom background (hue, lightness and opacity sliders); Auto or Custom text color with a contrast guard and **Use Auto text**; eight accent presets plus a Custom accent. Tap **Randomise appearance** for a fresh, readable look that always uses a custom background and accent.
- 🧩 **App default + per-widget looks** — the app's Appearance settings are saved as the default for new widgets. Existing widgets keep their own look and can be edited from the launcher's long-press **Edit** menu, copied from the default with **Use app default**, or removed cleanly.
- 🎵 **Any media player, live in place** — mirrors whatever the active media session is playing (the same session that powers the notification-shade controls), so YouTube Music, Spotify, Tidal, podcasts, browsers and more work; it shows album art, title/artist, the playing-app badge, progress, elapsed / duration and previous / play-pause / next controls, updating every second without redrawing the widget.
- 🏠 **Live Home preview + easy add** — the app shows the real styled widget with the current default summary, a compact notification-access row and an Add-widget card. Place it from the Android widget picker or the in-app quick-add button; on Xiaomi/HyperOS allow **Home screen shortcuts** if prompted, with a clear manual fallback dialog otherwise.
- 🔒 **Private by design** — no network permission, no ads, no tracking or analytics.

## 📸 Screenshots

Real captures from the app, dark and light:

| App home — dark | App home — light | Appearance — dark |
| :---: | :---: | :---: |
| ![Quoo app home in dark theme with the live widget preview, Appearance default summary (Default: Dark · Soft · Violet), Notification access Active and Add the widget card](docs/screenshots/app-home-dark.jpg) | ![Quoo app home in light theme with the live widget preview, Appearance default summary (Default: Light · Soft · Violet), Notification access Active and Add the widget card](docs/screenshots/app-home-light.jpg) | ![Appearance screen in dark theme with preview, Randomise appearance, theme, color intensity, background, text color and accent swatches](docs/screenshots/app-appearance-dark.jpg) |
| **Appearance — light** | **Per-widget config** | **Text contrast guard** |
| ![Appearance screen with Theme Light selected, light preview card, Randomise appearance and accent swatches](docs/screenshots/app-appearance-light.jpg) | ![Quoo widget appearance per-widget sheet (This widget only · 4x1) with Use app default, Randomise appearance and Done](docs/screenshots/app-widget-config.jpg) | ![Custom text color (Hue 220°, Lightness 35°) showing a Very low contrast · 2.2:1 warning with the Use Auto text action](docs/screenshots/app-contrast-guard.jpg) |

## 🚀 Quick start

1. **Get the app — choose one:**
    - 📦 **Install the release APK** — download `quoo-<version>.apk` from the [Releases page](https://github.com/ovibobi/quoo/releases), verify its SHA-256, and follow the [direct-APK install guide](docs/install.md). Play Protect blocks the APK until scanning is paused, and notification access needs the **Allow restricted settings** toggle for sideloaded apps — the guide covers both with step-by-step screenshots.
    - 🏗️ **Build from source** — see [Development](docs/development.md). With `JAVA_HOME` and `ANDROID_HOME` set, run `.\gradlew.bat assembleDebug`, install `app\build\outputs\apk\debug\app-debug.apk` with `adb install -r`, and grant notification access with `adb shell cmd notification allow_listener com.quoo.app/com.quoo.app.media.MediaNotificationListener`.
2. 📱 **Add the widget** — allow notification access from the app's **Notification access** row, then long-press an empty area of the home screen → **Widgets** → **Quoo** and drag it onto the home screen, or use the in-app **Add widget to home screen** button. On Xiaomi/HyperOS, allow **Home screen shortcuts** under **App info → Other permissions** if prompted; if the pin dialog cannot open, the app shows the manual picker steps.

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

## ❓ FAQ

### Why does Quoo need notification access — is that safe?

Android only lets an app read and control other players' media sessions through a notification-listener service. Quoo uses that access only for the active media session's metadata and transport controls (play / pause / previous / next). It does not read or store notification content, has no `INTERNET` permission, and has no ads, analytics or accounts; settings are stored locally. You can check the [manifest](app/src/main/AndroidManifest.xml) and source, verify the release checksum, or build it from source.

### Why is there no `INTERNET` permission? / "No permissions at all?"

It really has no `INTERNET` permission. The manifest's only `uses-permission` is `com.android.launcher.permission.INSTALL_SHORTCUT`, used for Xiaomi/HyperOS **Home screen shortcuts** when pinning the widget; notification access is a system-granted listener service, not a normal internet permission. There are no ads, analytics, accounts or network libraries in the app either. You can inspect [`app/src/main/AndroidManifest.xml`](app/src/main/AndroidManifest.xml) or [build it yourself](docs/development.md).

### Does it work with Spotify, YouTube Music or other players?

Yes — it mirrors whichever Android media session is active (the same session behind the notification-shade controls), so it works with apps that publish one, including Spotify, YouTube Music, Tidal, podcasts, browsers and local players. It doesn't integrate with any single service's API and has no internet permission. It mirrors one active session at a time; some apps don't expose readable artwork, in which case it shows a placeholder.

### What are the known limitations?

- Seeking is display-only — tapping the progress bar doesn't seek yet.
- It mirrors one active media session at a time (playing, else the most recently changed), so there's no picker when several players have paused sessions.
- Some players only publish an artwork URI other apps can't read; it falls back to a placeholder.
- Some players announce a skip in two steps, so a new title can briefly show the old cover until the new artwork arrives.
- System-themed widgets repaint on the next media event or app open after a force-stop.
- The widget is a 4×1 row and horizontally resizable (180 dp minimum width).
- On Xiaomi/HyperOS, the quick-add button needs **Home screen shortcuts** allowed under **App info → Other permissions**. If the pin prompt doesn't open, the app shows a fallback dialog and the launcher widget picker (long-press home → **Widgets** → **Quoo**) works regardless.

See [Current behavior and known limitations](docs/behavior.md) for the full details.

### Play Protect says "App blocked" or "App not installed" — how do I install it?

This is normal for APKs installed from a browser/file manager that request notification-listener access (Android 13+ restricted settings). The [install guide](docs/install.md) walks through it with screenshots; in short:

1. Allow installs from the file manager/browser you're using.
2. When Play Protect says **App blocked**, open Play Store → **Play Protect** → settings and pause scanning for the install.
3. Install the APK again.
4. Open the app → **Allow access** → **Quoo** in notification access. If **Allow notification access** is greyed out, open **App info → Advanced settings → Allow restricted settings**, then go back.
5. Turn on **Allow notification access** (on HyperOS, tick the **Danger** acknowledgment and wait for **OK**).
6. Turn Play Protect scanning back on afterwards.

Labels vary by Android version and OEM; the guide was captured on a Xiaomi 17 Ultra with Android 17 / HyperOS 4.0.4. Only do this for an app/source you trust.

### Why isn't it on F-Droid yet?

F-Droid's inclusion policy requires new apps to be actively maintained in public for at least 6 months (with a few exceptions, such as proven users or an author already maintaining other F-Droid apps). The first merge request was closed on that basis in December 2026, so releases continue on GitHub while a resubmission is planned around June 2027. Until then, install from [GitHub Releases](https://github.com/ovibobi/quoo/releases), or add `https://github.com/ovibobi/quoo` in [Obtainium](https://github.com/ImranR98/Obtainium) for update notifications.

### Why isn't it on Google Play?

There's no Google Play listing yet — that's still a pending decision. Play requires a $25 developer account, identity verification, and for new personal accounts a closed test with 12+ testers for 14 days. For now the signed APK, SHA-256 checksum, build attestation and install guide are on [GitHub Releases](https://github.com/ovibobi/quoo/releases).

### How do I verify the APK?

Download the APK and `SHA256SUMS.txt` from [GitHub Releases](https://github.com/ovibobi/quoo/releases), then compare the digest (`sha256sum -c SHA256SUMS.txt`, or `Get-FileHash` / `certutil -hashfile` on Windows). You can also verify the build provenance attestation:

```sh
gh attestation verify quoo-<version>.apk --repo ovibobi/quoo \
  --signer-workflow ovibobi/quoo/.github/workflows/android-ci.yml
```

See [CI and releases](docs/ci-and-releases.md#verifying-a-release) for details.

### Is this AI-generated?

AI coding tools were used as part of building Quoo under the maintainer's direction. The code is GPL-3.0-or-later and public, the release APK is published with a SHA-256 checksum and a GitHub build provenance attestation, and the maintainer reviews and maintains the app. If that's a dealbreaker for you, that's understandable.

### Can I fork, modify or bundle it?

Yes — Quoo is licensed under GPL-3.0-or-later. Keep the license and [NOTICE](NOTICE), and use your own name and icon for forks without implying endorsement or affiliation. Source: [ovibobi/quoo](https://github.com/ovibobi/quoo).

## 📄 License

Quoo is licensed under the **GNU General Public License v3.0 or later** (GPL-3.0-or-later). See [LICENSE](LICENSE) for the full license text. The source code is available at [ovibobi/quoo](https://github.com/ovibobi/quoo).

Third-party components retain their own licenses: AndroidX, Kotlin, Material Icons and the AOSP-derived theme files are Apache-2.0, and JUnit (used only for tests) is EPL-1.0. See [NOTICE](NOTICE) for the Material Icons and AOSP/Material Theme Builder attributions.
