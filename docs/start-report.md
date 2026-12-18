# Media Widget â€” project start report

Date: 2026-12-18
Workspace: `<workspace>`

## 1. What was in the workspace

- The workspace was **empty** (no files, no README, no notes) and **not a git repository**
  (`git status` returned "not a git repository"). Version control was therefore left alone.
- One environment issue was encountered and fixed first: the DSH Windows sandbox could not
  provision the workspace because the folder lacked an effective `WRITE_OWNER` right for the
  signed-in user. The bundled ACL diagnosis/repair script added a full-control allow entry for
  the signed-in user on `<workspace>` (contents and owner unchanged). Backup
  and report are in `<workspace-acl-recovery>\`
  (report `acl-report-f23e20bfab154fd9b4283fa71a713baa.jsonl`, recovery script
  `acl-backup-a913fd330f084b7eac0f9fbf1893940a.json.ps1`). This folder is outside the project
  workspace; keep or delete it as you prefer.

## 2. Toolchain used

- Android Studio bundled JBR JDK 25 (`C:\Program Files\Android\Android Studio\jbr`)
- Android SDK `%LOCALAPPDATA%\Android\Sdk`, platforms `android-36` and `android-37.0`,
  build-tools `37.0.0`
- Official `android` CLI 1.1.17205650 (`cmdline-tools\latest\bin\android.exe`)
- Emulator `medium_phone` (API 36, Android 16, google_apis_playstore, x86_64)

## 3. What was created

Scaffolded with the official CLI:

```
android create empty-activity --name "Media Widget" --application-id com.mediawidget.app --namespace com.mediawidget.app --output .
```

The template generated AGP 9.0.1, Gradle 9.1.0 wrapper, Kotlin 2.3.20, Compose BOM 2026.03.01,
compileSdk/targetSdk 37, minSdk 24. The template's sample navigation/data demo code (Navigation3,
serialization plugin, DataRepository, MainScreen/ViewModel and their tests) was replaced with a
Media Widget specific app:

- `app/src/main/kotlin/com/mediawidget/app/widget/MediaWidget.kt` â€” `GlanceAppWidget` UI: dark
  rounded card with artwork placeholder, title, artist, previous / play-pause / next controls;
  whole widget opens `MainActivity`.
- `.../widget/MediaWidgetReceiver.kt` â€” `GlanceAppWidgetReceiver` (registered AppWidget provider).
- `.../widget/MediaWidgetActions.kt` â€” Glance `ActionCallback`s for play/pause, previous, next.
- `.../widget/MediaWidgetStateStore.kt` â€” per-widget playback state persisted in Glance
  `PreferencesGlanceStateDefinition` and re-rendered with `updateAppWidgetState` + `update`.
- `.../widget/WidgetPlaybackState.kt` â€” playback state model, transitions, and `DemoPlaylist`
  (3 placeholder tracks) standing in for a real media source.
- `app/src/main/kotlin/com/mediawidget/app/ui/home/MediaWidgetHomeScreen.kt` â€” minimal Compose app
  shell with setup steps, an "Add widget to home screen" pin button (`AppWidgetManager.requestPinAppWidget`,
  API 26+ when the launcher supports it), and a note that playback is demo data for now.
- `app/src/main/res/xml/media_widget_info.xml` â€” 4x2 resizable home-screen widget info.
- `app/src/main/res/layout/media_widget_loading.xml`, vector icons
  `ic_{music_note,play,pause,skip_previous,skip_next}.xml`, updated strings and manifest receiver.
- Dependencies: added Jetpack Glance 1.2.0 (`androidx.glance:glance`, `androidx.glance:glance-appwidget`);
  removed unused Navigation3 / serialization / coroutines-test entries.
- `gradle.properties`: added `android.suppressUnsupportedCompileSdk=37.0`.
- Tests: local JUnit `WidgetPlaybackStateTest` (4 tests) and instrumented
  `MediaWidgetHomeScreenTest` (compiled via `assembleDebugAndroidTest`).
- `README.md` â€” project overview, layout, toolchain, build/run commands and next steps.

## 4. Decisions and deviations

- **AGP version**: kept the official CLI template's AGP 9.0.1 / Gradle 9.1.0 instead of bumping to
  a newer AGP. AGP 9.0.1 prints an advisory warning that it was tested only up to compile SDK 36.1
  when compiling against the installed platform android-37.0 (`compileSdk = 37`). The build
  succeeds; the warning is silenced with `android.suppressUnsupportedCompileSdk=37.0`, as AGP
  itself suggests. Upgrading AGP is an optional follow-up and would need its matching Gradle
  version.
- **Playback is a demo playlist**: no real media integration yet. The widget's play/pause/skip
  actions drive a small built-in playlist persisted per widget, so the widget and its actions can
  be used and verified end to end. Real `MediaSession` / notification-listener integration is the
  next milestone.
- **Pin button added to the app shell**: lets the app ask the launcher to place the widget. It is
  disabled with an explanation on API < 26 or launchers without `isRequestPinAppWidgetSupported`.
- **No widget-picker preview layout**: the launcher picker shows the app icon placeholder for now
  (optional `previewLayout` / `previewImage` is a follow-up).
- **No git repo**: per the task instructions, version control setup was left alone.
- **Sandbox note**: `android` CLI and Gradle had to be run with escalated (full-access) sandbox
  permissions because they write caches under `%USERPROFILE%\.gradle` / `%USERPROFILE%\.android`
  and temp folders outside the workspace; the emulator also had to be launched with escalation.

## 5. Build and run evidence

All commands run from `<workspace>` with `JAVA_HOME` and `ANDROID_HOME` set.

| Step | Command | Result |
| --- | --- | --- |
| Baseline template build | `.\gradlew.bat assembleDebug --console=plain` | `BUILD SUCCESSFUL in 2m 1s` (downloaded Gradle 9.1.0 + deps) |
| Full build + tests | `.\gradlew.bat assembleDebug testDebugUnitTest assembleDebugAndroidTest --console=plain` | `BUILD SUCCESSFUL in 15s` |
| Unit tests | `app/build/test-results/testDebugUnitTest/*.xml` | `WidgetPlaybackStateTest`: tests=4, failures=0, errors=0, skipped=0 |
| Debug APK | `app/build/outputs/apk/debug/app-debug.apk` | 14,023,236 bytes; manifest contains `com.mediawidget.app.widget.MediaWidgetReceiver` with `APPWIDGET_UPDATE` filter and `android.appwidget.provider` metadata |
| Instrumented test APK | `app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk` | 1,003,314 bytes; compiles and packages |
| Emulator boot | `emulator -avd medium_phone -no-window -no-audio -no-boot-anim -no-snapshot-save -gpu swiftshader_indirect` | `sys.boot_completed=1` after 31s; API 36 / Android 16 / 1080x2400 |
| Install | `adb install -r app\build\outputs\apk\debug\app-debug.apk` | `Success` |
| Launch | `adb shell am start -W -n com.mediawidget.app/.MainActivity` | `Status: ok`, `LaunchState: COLD`; `topResumedActivity=com.mediawidget.app/.MainActivity` |
| Widget provider registration | `adb shell dumpsys appwidget` | provider `com.mediawidget.app/com.mediawidget.app.widget.MediaWidgetReceiver`, `resizeMode=3`, `widgetCategory=1` |
| Widget picker | long-press home â†’ Widgets â†’ search "Media" | "Media Widget", 4 x 2, description shown |
| Add to home screen | tap "Add widget to home screen" in app â†’ "Add to home screen" in launcher dialog | widget id 4 bound to Nexus Launcher (`Widgets: [0] id=4`, span 4x2) |
| Widget rendering | `adb shell screencap` after HOME | dark card with note icon, "Midnight Drive / Demo Playlist", previous / play / next buttons |
| Play/pause action | `adb shell input tap 500 460` on the widget | play icon changed to pause icon (playing) |
| Next action | `adb shell input tap 640 460` on the widget | title changed to "Neon Skyline", pause icon retained |
| Widget body tap | `adb shell input tap 850 500` | `topResumedActivity=com.mediawidget.app/.MainActivity` (tap on body opens app) |
| Crash check | `adb logcat -d` filtered for `FATAL EXCEPTION` / `AndroidRuntime` | none |

The emulator was shut down afterwards with `adb emu kill`.

Screenshots kept in `app/build/outputs/screenshots/` (build output, ignored by git):

- `app_home_v2.png` â€” app shell with the "Add widget to home screen" button
- `pin1_dialog.png` â€” launcher pin-widget dialog
- `home_with_widget.png` â€” Media Widget rendered on the home screen (paused, first demo track)
- `widget_after_play_tap.png` â€” after tapping play (pause icon shown)
- `widget_after_next_tap.png` â€” after tapping next ("Neon Skyline", playing)

## 6. Where the project stands / next steps

The project builds cleanly, unit tests pass, the APK installs and launches on `medium_phone`, and
the Glance widget can be added to the home screen and its actions work on-device.

Suggested next steps for the owner:

1. Wire the widget to a real media source: `MediaSessionManager.getActiveSessions()` via a
   notification-listener permission flow, or a `MediaBrowser` connection to a chosen player; route
   play/pause/skip actions to the real player.
2. Show real album art and a playback progress bar in the widget.
3. Add a widget-picker preview layout and, if needed, a configuration activity.
4. Decide whether to upgrade AGP to a release officially supporting compile SDK 37 (and align the
   Gradle wrapper version), once the official `android` CLI template moves to it.
5. Optional: initialise git and commit this starting point if version control is wanted.
