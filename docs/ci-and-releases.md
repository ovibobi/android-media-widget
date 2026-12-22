# CI and releases

`.github/workflows/android-ci.yml` runs on pushes to `main`, pull requests to `main`, version
tags `v*`, and manual dispatches:

- **Build check** (`build` job, every trigger): runs `testDebugUnitTest assembleDebug` with JDK 21
  and Android SDK platform 37.0 / build-tools 37.0.0, and uploads the debug APK as the
  `quoo-debug-apk` workflow artifact (kept for 14 days).
- **Release** (`release` job, `v*` tags only, after the build check passes): builds the APK,
  verifies its signature with `apksigner`, writes `SHA256SUMS.txt`, requests a GitHub build
  provenance attestation with `actions/attest-build-provenance`, and publishes a GitHub Release
  for the tag containing the APK, `SHA256SUMS.txt`, and (when created) the attestation bundle
  `quoo-<tag>.apk.attestation.json`.

The release build does not rewrite `versionCode` / `versionName`; bump them in
`app/build.gradle.kts` before tagging a new version.

## Release notes

User-facing release notes are plain and non-technical:

- **`CHANGELOG.md`** (repository root) holds the "What's new" highlights for every release,
  newest first, with headings like `## [v1.3] - 2026-12-20`.
- **`fastlane/metadata/android/en-US/changelogs/<versionCode>.txt`** holds the short store
  changelog (under 500 characters) shown by F-Droid and Google Play, e.g. `4.txt` for
  versionCode 4 / v1.3.

When a `v*` tag is pushed, the release job's **Prepare release notes** step extracts the
matching `CHANGELOG.md` section (a tag like `v1.3` also matches `v1.3.0` and vice versa)
and prepends it as `## What's new` to the GitHub Release body, above the existing
APK/commit/signing/workflow links and the **Verify the download** / **Verify build
provenance** sections. If no matching section exists, it falls back to the Fastlane
changelog for the current `versionCode`; if that is missing too, the release is still
published without a "What's new" section.

When bumping a version, update all three together:

1. `versionCode` / `versionName` in `app/build.gradle.kts`.
2. A new `## [vX.Y] - YYYY-MM-DD` section at the top of `CHANGELOG.md`, in plain language
   without developer jargon.
3. `fastlane/metadata/android/en-US/changelogs/<versionCode>.txt` with a short matching
   summary.

Technical and developer details stay in the commit history and pull requests. To add or
fix release notes on an already-published release, edit the notes file (keeping the
`## What's new` section and the verification footer produced by the workflow) and run:

```sh
gh release edit <tag> --repo ovibobi/quoo --notes-file release-notes.md
```

## Release signing

If the repository has all four of the following Actions secrets, the release job signs the
release APK with that keystore and publishes `quoo-<tag>.apk`. If none are set, it falls
back to a debug-signed APK named `quoo-<tag>-debug-signed.apk`. If only some are set, the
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
  -alias quoo -keyalg RSA -keysize 2048 -validity 10000
base64 -w0 release.keystore > release.keystore.base64   # macOS: base64 -i release.keystore
```

```powershell
# PowerShell equivalent
[Convert]::ToBase64String([IO.File]::ReadAllBytes("release.keystore")) | Set-Content -NoNewline release.keystore.base64
```

Then add the four secrets in GitHub under **Settings → Secrets and variables → Actions**, or with
`gh secret set RELEASE_KEYSTORE_BASE64 < release.keystore.base64` and the same command for the
other three. The Gradle build reads signing values only from the `QUOO_KEYSTORE_FILE`,
`QUOO_KEYSTORE_PASSWORD`, `QUOO_KEY_ALIAS` and `QUOO_KEY_PASSWORD`
environment variables; no signing material is stored in the repository.

## Verifying a release

```sh
sha256sum -c SHA256SUMS.txt
gh attestation verify quoo-<tag>.apk --repo ovibobi/quoo \
  --signer-workflow ovibobi/quoo/.github/workflows/android-ci.yml
```

> **Attestation plan requirement:** GitHub artifact attestations are available for public
> repositories on all current plans, but for private repositories only on GitHub Enterprise
> Cloud. This repository is public, and releases since v1.3 include the attestation bundle
> alongside the APK and `SHA256SUMS.txt` (for example the historical
> `media-widget-v1.3.1.apk.attestation.json`, published under the old app name before the Quoo
> rename). The workflow still marks the attestation step
> `continue-on-error`: if it ever fails, the run summary and release notes warn and the APK plus
> `SHA256SUMS.txt` are still published.
