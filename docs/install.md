# Install the APK directly (sideload)

You can install a release APK straight from the phone's browser or file manager instead of building
from source. Download `quoo-<version>.apk` from the
[Releases page](https://github.com/ovibobi/quoo/releases) (for example
[`v1.0`](https://github.com/ovibobi/quoo/releases/tag/v1.0)), then check its SHA-256 before
installing: `Get-FileHash .\quoo-<version>.apk -Algorithm SHA256` (or
`certutil -hashfile quoo-<version>.apk SHA256`) on Windows, `sha256sum quoo-<version>.apk`
on Linux/macOS. For example, the v1.0 release APK (published before the Quoo rename as
`media-widget-v1.0.apk`) has digest
`6ebbafd8ed19bb462265ef8ce8ae15c03572671e0c065117446618180aed2d3e` (also published in
`SHA256SUMS.txt` with the release).

> **Coming from Media Widget v1.3.x?** Media Widget has been renamed to **Quoo** with a new package
> ID (`com.quoo.app`), so Quoo installs alongside the old app instead of updating it. Remove the old
> widget, uninstall Media Widget, install Quoo v1.4.0 or later, allow notification access for Quoo, re-add
> the widget and redo your appearance settings. Settings do not carry over. Both releases are
> signed with the same release signing key.

Android's Google Play Protect blocks this APK when it is installed from outside the Play Store,
because Quoo declares the notification-listener service it uses to read media sessions
("This app can request access to sensitive data"). The steps below were captured on a Xiaomi 17
Ultra running Android 17 / HyperOS 4.0.4; labels and menu paths vary by Android version and OEM
(for example some builds expose an additional **Enhanced fraud protection** toggle under
**Settings → Security & privacy → Google Play Protect**). The screenshots show Quoo v1.4.0 with
the current Coral Q icon and `quoo-v1.4.0.apk`; the current release is v1.4.1 and installs the same
way as `quoo-<version>.apk`.

1. **Open the downloaded APK** in Files / Downloads and tap `quoo-<version>.apk`.
2. **Allow installs from this source.** Android shows *Permission required* ("your phone currently
   isn't allowed to install unknown apps from this source") for File Manager. Tap **Settings** and
   turn on **Allow from this source**. (If you tap the APK from the browser's Downloads list
   instead, allow that browser.)
3. **Tap Install.** Returning to the installer shows **Install this app?** — tap **Install**.
4. **Play Protect blocks the install.** *Google Play Protect — App blocked to protect your device*
   only offers **OK**; tapping it ends in *App not installed*. The app cannot be installed while
   Play Protect scanning is active.
5. **Open Play Protect settings.** In the Play Store tap your profile avatar → **Play Protect** →
   the gear icon, or open **Settings → Privacy → Google Play Protect** (it opens the same screen).
6. **Turn off Scan apps with Play Protect.** Choose **Pause** in the confirmation dialog (scanning
   stays off until it is turned back on, or automatically resumes the next day) or **Turn off**;
   confirm with the phone's fingerprint or PIN. The settings page then reads *App scanning is
   paused. It will automatically turn on again tomorrow.*
7. **Install the APK again** from Files → **Install** on the **Install this app?** prompt. When the
   check passes, the installer shows *Passed security tests — No risks detected* (Quoo,
   Version 1.4.0) with an **Open** button.
8. **Open Quoo.** The app opens on its home screen: the real widget preview shows the
   placeholder state, and the compact **Notification access** row shows *Off* with an **Allow
   access** button.
9. **Open notification access settings.** Tap **Allow access**; Android
   Settings opens the **Notification read, reply and control** list (Android 17's name for
   notification access; older versions call it **Notification access** or **Device & app
   notifications**). Tap **Quoo** under **Not allowed**.
10. **Allow the restricted setting.** On the Quoo page **Allow notification access** is
    greyed out and labelled *Controlled by restricted setting* (Android restricts sensitive
    permissions for apps installed outside an app store). Tap it once to see the *App was denied
    access* dialog, then tap **Close**. Open **Settings → Apps → Manage apps → Quoo** (or
    long-press the app icon → **App info**), scroll to **Advanced settings** and turn on **Allow
    restricted settings**. On HyperOS this is a switch on the App info page; on other Android
    versions it lives in the App info **⋮** menu. Return to **Notification read, reply and
    control** and open **Quoo** again.
11. **Turn on Allow notification access.** Turn on **Allow notification access** (leave the four
    category switches — **Real-time**, **Conversations**, **Notifications**, **Silent** — on).
    HyperOS then shows a **Danger** warning about *"Read and control notifications"*: tick **I'm
    aware of the possible risks, and assume all possible consequences voluntarily**, wait for the
    **OK** countdown to finish, and tap **OK**. Plain Android shows a standard *Allow notification
    access?* confirmation instead.
12. **Confirm the app is connected.** Back in Quoo the **Notification access** row shows
    *Active* with **Manage**, the Home screen preview shows the current track in the real styled
    widget, and the **Appearance** button and **Add the widget to your home screen** card are
    below.
13. **Re-enable Play Protect.** Go back to Play Store → **Play Protect** → settings and turn **Scan
    apps with Play Protect** back on. You can also revoke **Install unknown apps** for the file
    manager under **Settings → Apps → Special app access → Install unknown apps** (or the
    *Permission required* → **Settings** page) once the install is done.

| Step | Screenshot |
| --- | --- |
| Step 1 — Tap the downloaded APK in Files | ![Files Downloads view showing quoo-v1.4.0.apk with the Quoo icon](install/01-open-apk.png) |
| Step 2 — Android asks for permission to install unknown apps | ![Permission required dialog for File Manager](install/02-permission-required.png) |
| Step 2 — Allow from this source for File Manager | ![Install unknown apps: Allow from this source for File Manager](install/03-install-unknown-apps.png) |
| Step 3 — Install this app? | ![Install this app? prompt for Quoo](install/04-install-prompt.png) |
| Step 4 — Google Play Protect blocks the install | ![Google Play Protect: App blocked to protect your device](install/05-play-protect-blocked.png) |
| Step 4 — App not installed | ![App not installed dialog for Quoo](install/06-app-not-installed.png) |
| Step 5 — Play Protect settings (before) | ![Play Protect settings with Scan apps with Play Protect on](install/07-play-protect-settings.png) |
| Step 6 — Pause app scanning confirmation | ![Pause app scanning instead dialog](install/08-pause-app-scanning.png) |
| Step 6 — App scanning paused | ![Play Protect settings with app scanning paused](install/09-scan-paused.png) |
| Step 7 — Installer verification passed | ![Passed security tests, Quoo 1.4.0, Open](install/10-installed.png) |
| Step 8 — Quoo home before access | ![Quoo home screen with placeholder widget preview and Notification access Off / Allow access](install/11-app.png) |
| Step 9 — Settings: Notification read, reply and control list | ![Android Settings notification access list with Quoo not allowed](install/12-notification-access-settings.png) |
| Step 10 — Allow notification access is controlled by restricted setting | ![Quoo notification access page showing Controlled by restricted setting](install/13-restricted-setting-warning.png) |
| Step 10 — App was denied access dialog | ![App was denied access dialog with Close button](install/13b-app-was-denied-access-dialog.png) |
| Step 10 — Allow restricted settings in App info | ![Quoo App info with Allow restricted settings off under Advanced settings](install/14-allow-restricted-settings.png) |
| Step 11 — Allow notification access switch now available | ![Quoo notification access detail page with Allow notification access off and the four category switches on](install/15-allow-notification-access.png) |
| Step 11 — HyperOS Danger warning | ![Danger warning for Read and control notifications with acknowledgment checkbox and OK countdown](install/16-hyperos-danger-warning.png) |
| Step 11 — Tick the acknowledgment and tap OK | ![Danger warning with the acknowledgment checked and OK enabled](install/17-hyperos-danger-confirmed.png) |
| Step 11 — Notification access granted | ![Quoo notification access page with Allow notification access and all categories on](install/18-notification-access-granted.png) |
| Step 12 — App after access is granted | ![Quoo home showing live real widget preview, Appearance row with default summary, Notification access Active and Add the widget card](install/19-app-after-access.png) |

To use the widget: allow notification access from the app's **Notification access** row (or via
`adb shell cmd notification allow_listener com.quoo.app/com.quoo.app.media.MediaNotificationListener`),
then long-press an empty area of the home
screen, tap **Widgets**, find **Quoo**, and drag it onto the home screen (or use the
in-app **Add widget to home screen** button). On Xiaomi/HyperOS the quick-add button may require
allowing **Home screen shortcuts** for Quoo under **App info → Other permissions**; if
the pin dialog cannot open, the app shows the manual widget-picker steps and a **Permissions**
button that opens the permission screen. After adding a widget, use the **Appearance** button in
the app to choose its default theme, colors and accent; existing widgets keep their own look and
can be edited from the launcher's long-press **Edit** menu.

## Adding and styling the widget

| Quick-add fallback on Xiaomi/HyperOS | Appearance & per-widget settings |
| --- | --- |
| ![Add the widget from your home screen fallback dialog with manual launcher-picker steps, Close and Permissions buttons](screenshots/quick-add-fallback.jpg) | ![Appearance screen with Randomise appearance, theme, intensity, background, text and accent options](screenshots/app-appearance-light.jpg) |
