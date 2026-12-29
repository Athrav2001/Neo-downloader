# Android CI Setup

This repository uses GitHub Actions workflows for Android builds:

- `.github/workflows/android_build_debug.yml` — builds debug APKs (`arm64-v8a`, `armeabi-v7a`, `universal`) on push/PR to `main` and on manual dispatch.
- `.github/workflows/android_build_release.yml` — builds and signs release APKs on manual dispatch and publishes a GitHub prerelease.

## What the workflows do

- Install Temurin JDK 21
- Install Android SDK packages:
  - `platforms;android-36`
  - `build-tools;36.1.0`
- Build APKs (`:app:assembleDebug` or `:app:assembleRelease :app:createReleaseSignedBinaryRelease`)
- Upload APK artifacts to the workflow run

## Secrets (release workflow only)

- `NDM_KEYSTORE_FILE` (base64-encoded keystore or `file:`/`base64:` URI)
- `NDM_KEYSTORE_FILE_PASSWORD`
- `NDM_KEYSTORE_KEY_ALIAS`
- `NDM_KEYSTORE_KEY_PASSWORD`

No keystore secrets are required for the debug workflow.

## Local Android build

```bash
./gradlew :app:assembleDebug
```

Signed packaging task:

```bash
./gradlew :app:createBinariesForCi
```
