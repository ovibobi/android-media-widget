# Development

## Project structure

```
app/src/main/kotlin/com/mediawidget/app/
  MediaWidgetApplication.kt        Starts media tracking + the widget renderer
  MainActivity.kt                  Launcher activity (edge-to-edge Compose shell)
  ui/home/MediaWidgetHomeScreen.kt App shell: notification-access flow, now-playing card,
                                   "Add widget to home screen" pin button (API 26+)
  ui/theme/                        Material 3 theme for the app shell
  media/
    MediaNotificationListener.kt   NotificationListenerService that grants access to media sessions
    MediaSessionRepository.kt      Tracks active MediaControllers, selected session, metadata,
                                   artwork, playback position estimation and transport controls
    NowPlayingState.kt             Snapshot model + selection/progress/time formatting helpers
  widget/
    MediaWidgetReceiver.kt         AppWidgetProvider: full render of the widget layout
    MediaWidgetActionReceiver.kt   Receives the widget buttons' broadcasts (prev / play-pause / next)
    MediaWidgetRenderer.kt         Classic RemoteViews renderer: full render + in-place partial updates
                                   + 1 s progress-bar ticker while playing
app/src/main/res/
  xml/media_widget_info.xml        AppWidgetProviderInfo (4x1 one-row, horizontally resizable, home screen)
  layout/media_widget_root.xml     The widget layout (stable view ids for partial updates)
  layout/media_widget_loading.xml  Placeholder shown until the first full render
  layout/widget_picker_preview.xml Static 4×1 preview shown in the launcher's widget picker
  drawable/widget_preview_art.xml  Preview artwork tile (gradient + note glyph)
  drawable/widget_*.xml            Card/artwork/control/progress backgrounds
  drawable/ic_{play,pause,skip_previous,skip_next,music_note}.xml  Widget icons
  drawable-nodpi/widget_preview_{badge,image}.png  Preview badge (note glyph + halo) and the
                                   previewImage bitmap fallback for older launchers
docs/
  install.md                       Direct-APK install/sideload guide
  architecture.md                  How the media integration works + RemoteViews blink fix
  behavior.md                      Current behavior, known limitations and next steps
  development.md                   This file: project structure, toolchain/build, tests
  ci-and-releases.md               CI workflow, release signing and verification
  screenshots/widget-{playing,paused}.png  The main README captures
  install/                         Direct-APK install and notification-access captures (see install.md)
  mockups/                         Design exploration HTML mockups
  media-integration-report.md      Engineering log
  start-report.md                  Project start report
```

## Toolchain and build

| Tool | Version / location |
| --- | --- |
| Android Gradle Plugin | 9.0.1 (from the official `android` CLI `empty-activity` template) |
| Gradle | 9.1.0 (wrapper, `gradle/wrapper/gradle-wrapper.properties`) |
| Kotlin | 2.3.20 |
| Compose BOM | 2026.03.01 |
| compileSdk / targetSdk | 37 (`platforms/android-37.0`, `build-tools/37.0.0`) |
| minSdk | 24 |
| JDK | 17 or newer to run Gradle (local: Android Studio bundled JBR 25; CI and F-Droid: JDK 21); Kotlin/Java target 17 |

`local.properties` points at the local Android SDK and is ignored by git.

```powershell
# From the project root, with JAVA_HOME and ANDROID_HOME set (or use Android Studio's terminal)
.\gradlew.bat assembleDebug
.\gradlew.bat testDebugUnitTest
.\gradlew.bat assembleDebugAndroidTest
.\gradlew.bat connectedDebugAndroidTest   # needs a running emulator/device; grants listener via adb shell

# Install and launch on a running emulator / device
adb install -r app\build\outputs\apk\debug\app-debug.apk
adb shell am start -n com.mediawidget.app/.MainActivity

# Grant notification access from a dev machine instead of tapping through Settings:
adb shell cmd notification allow_listener com.mediawidget.app/com.mediawidget.app.media.MediaNotificationListener
```

Note: AGP 9.0.1 was tested up to compile SDK 36.1, so it prints an advisory warning for
compile SDK 37.0. The build succeeds; `android.suppressUnsupportedCompileSdk=37.0` in
`gradle.properties` silences the warning as AGP documents.

Release builds are set up for reproducible output across environments: build-tools 37.0.0 is
pinned, the Kotlin compiler runs on the Gradle JVM with `jvmTarget = 17` (no separately
provisioned JDK 17 toolchain), the prebuilt AndroidX native libraries are never stripped, and the
non-deterministic baseline-profile (`ArtProfile`) tasks are disabled. GitHub Actions uses JDK 21 to
match F-Droid's buildserver.

## Tests

- `app/src/test/.../media/NowPlayingStateTest.kt` – local JUnit tests for progress/time formatting,
  `progressLevel`, live-position extrapolation and active-session selection.
- `app/src/androidTest/.../media/MediaSessionRepositoryTest.kt` – end-to-end instrumented test
  that grants notification access via adb shell, creates a real `MediaSession` with metadata,
  artwork and duration, and verifies the repository mirrors it and forwards pause/play/next/previous
  through `TransportControls`; also verifies that a bitmap change published for the same
  title/artist/album replaces the mirrored artwork (staged skip metadata) and that the playing
  app's badge bitmap is rendered for the session's package.
- `app/src/androidTest/.../ui/home/MediaWidgetHomeScreenTest.kt` – Compose UI test asserting the
  home screen headline and widget setup steps are displayed.
