# CI and releases

`.github/workflows/android-ci.yml` runs on pushes to `main`, pull requests to `main`, version
tags `v*`, and manual dispatches:

- **Build check** (`build` job, every trigger): runs `testDebugUnitTest assembleDebug` with JDK 21
  and Android SDK platform 37.0 / build-tools 37.0.0, and uploads the debug APK as the
  `media-widget-debug-apk` workflow artifact (kept for 14 days).
- **Release** (`release` job, `v*` tags only, after the build check passes): builds the APK,
  verifies its signature with `apksigner`, writes `SHA256SUMS.txt`, requests a GitHub build
  provenance attestation with `actions/attest-build-provenance`, and publishes a GitHub Release
  for the tag containing the APK, `SHA256SUMS.txt`, and (when created) the attestation bundle
  `media-widget-<tag>.apk.attestation.json`.

The release build does not rewrite `versionCode` / `versionName`; bump them in
`app/build.gradle.kts` before tagging a new version. User-facing release notes live in
`fastlane/metadata/android/en-US/changelogs/<versionCode>.txt` (e.g. `4.txt` for 1.3).

## Release signing

If the repository has all four of the following Actions secrets, the release job signs the
release APK with that keystore and publishes `media-widget-<tag>.apk`. If none are set, it falls
back to a debug-signed APK named `media-widget-<tag>-debug-signed.apk`. If only some are set, the
job fails fast with an error naming the missing secrets.

| Secret | Value |
| --- | --- |
| `RELEASE_KEYSTORE_BASE64` | base64 encoding of the keystore file (`.jks` / `.p12`) |
| `RELEASE_KEYSTORE_PASSWORD` | keystore password |
| `RELEASE_KEY_ALIAS` | key alias inside the keystore |
| `RELEASE_KEY_PASSWORD` | key password |

Create a keystore once and keep it out of the repository (`.gitignore` ignores `*.jks`,
`*.keystore` and `keystore.properties`):

```sh
keytool -genkeypair -v -keystore release.keystore -storetype PKCS12 \
  -alias mediawidget -keyalg RSA -keysize 2048 -validity 10000
base64 -w0 release.keystore > release.keystore.base64   # macOS: base64 -i release.keystore
```

```powershell
# PowerShell equivalent
[Convert]::ToBase64String([IO.File]::ReadAllBytes("release.keystore")) | Set-Content -NoNewline release.keystore.base64
```

Then add the four secrets in GitHub under **Settings → Secrets and variables → Actions**, or with
`gh secret set RELEASE_KEYSTORE_BASE64 < release.keystore.base64` and the same command for the
other three. The Gradle build reads signing values only from the `MEDIA_WIDGET_KEYSTORE_FILE`,
`MEDIA_WIDGET_KEYSTORE_PASSWORD`, `MEDIA_WIDGET_KEY_ALIAS` and `MEDIA_WIDGET_KEY_PASSWORD`
environment variables; no signing material is stored in the repository.

## Verifying a release

```sh
sha256sum -c SHA256SUMS.txt
gh attestation verify media-widget-<tag>.apk --repo ovibobi/android-media-widget \
  --signer-workflow ovibobi/android-media-widget/.github/workflows/android-ci.yml
```

> **Attestation plan requirement:** GitHub artifact attestations are available for public
> repositories on all current plans, but for private repositories only on GitHub Enterprise
> Cloud. This repository is private, so unless it is made public or the account is upgraded to
> GitHub Enterprise Cloud, the attestation step fails: the workflow marks that step
> `continue-on-error`, warns in the run summary and release notes, and still publishes the APK
> plus `SHA256SUMS.txt`.
