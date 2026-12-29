# Neo Downloader

An Android multi-module download manager and built-in browser built with Kotlin, Jetpack Compose, Decompose, Koin, OkHttp, Okio, and FFmpegKit.

## Features

- **Multi-connection HTTP downloader** with dynamic part splitting, resume support, pause/retry controls, speed throttling, and queues.
- **HLS (`.m3u8`) downloader** with segment management, `#EXT-X-MAP` init segment handling, and optional remuxing to `.mp4` via FFmpegKit.
- **Built-in browser** with media sniffing/grabber, tabs, bookmarks, history, session restore, and hardened WebView defaults.
- **AdBlocker** supporting hosts-format lists, zip packs (with safety limits), and basic ABP/uBO `||domain^` rules.
- **In-app updater** with GitHub Releases integration and SHA-256 checksum verification when `.sha256` release assets are provided.
- **Background service & notifications** with per-download pause/resume controls.

## Project Structure

- `app/` — Android application, UI, built-in browser, AdBlock, foreground service, and DI wiring.
- `downloader/core/` — HTTP/HLS download engines, destinations, queues, and persistence.
- `downloader/monitor/` — Reactive download state and speed monitoring.
- `shared/` — Shared Compose utilities, resources, config/DataStore helpers, updater, auto-start, and app logic.
- `buildSrc/` & `compositeBuilds/` — Gradle conventions, APK signing, versioning, and CI helpers.

## Building

Requires **JDK 21** and Android SDK (`platforms;android-36`, `build-tools;36.1.0`).

### Debug APK

```bash
./gradlew :app:assembleDebug
```

### Signed Release APK

Configure signing credentials via environment variables or `local.properties` (never commit secrets or keystores):

- `NDM_KEYSTORE_FILE`
- `NDM_KEYSTORE_FILE_PASSWORD`
- `NDM_KEYSTORE_KEY_ALIAS`
- `NDM_KEYSTORE_KEY_PASSWORD`

```bash
./gradlew :app:assembleRelease :app:createReleaseSignedBinaryRelease
```

### Unit Tests

```bash
./gradlew :shared:utils:testDebugUnitTest :downloader:core:testDebugUnitTest
```

## CI

See [ANDROID_CI.md](ANDROID_CI.md) for GitHub Actions workflow details.
