# Changelog

All notable changes to this project will be documented in this file.

## [Unreleased]

### Security
- Removed hardcoded release keystore password fallback from `app/build.gradle.kts`.
- Hardened `SignApkTask` (`@Internal` secrets, caching disabled, owner-only temp keystore permissions, `env:` password passing).
- Fixed shell command injection in `CreateDmgTask` by executing arguments directly without `sh -c`.
- Changed internal broadcast receivers to `RECEIVER_NOT_EXPORTED` and scoped internal broadcast intents with `setPackage(context.packageName)`.
- Restricted `NeoBrowserUrlResolver` to `http://`, `https://`, and `about:blank`, and validated bookmark URLs on save.
- Hardened `DownloadInterceptor` with public-host SSRF checks, cross-origin credential stripping, bounded manifest reads, `HEAD` requests, and connection cleanup.
- Added SHA-256 release checksum generation (`buildSrc`) and verification (`shared/updater`).
- Replaced regex-based `wildcardMatch` with a linear-time iterative matcher to prevent ReDoS.
- Switched `DownloadCredentialsFromCurl.generateCurlCommands()` to POSIX single-quote escaping.
- Replaced `FFmpegKit.execute(String)` with `FFmpegKit.executeWithArguments(Array)`.
- Tightened `AndroidManifest.xml` (`SingleDownloadPageActivity` non-exported, `maxSdkVersion` on legacy storage permissions, `PROPERTY_SPECIAL_USE_FGS_SUBTYPE`).

### Fixed
- Fixed `FileHandle` / FD leak in `SegmentedDownloadDestination` and added `onPartCompleted` cleanup hook.
- Fixed inverted `strictMode == false` check in `HttpPartDownloader`.
- Fixed HLS remux temp file collision, premature source deletion, file overwrite risk, and `contentLength = 0` overwrite.
- Fixed `HLSResponseInfo` unbounded manifest read, inverted MIME check, and `requiresAuth`.
- Fixed `HLSPartDownloader` non-2xx segment responses being treated as permanent cancellations.
- Fixed `PartDownloader` loop condition, missing `break`, unclosed socket on `stop()`, and thread start race.
- Fixed `AdBlockFiltersManager` source deletion on transient failure, custom source wipe on launch, zip-bomb risk, and async initialization; added ABP `||domain^` rule parsing.
- Moved `AdBlockStoragePaths` from shared external Downloads to app-internal `filesDir/adblock`.
- Fixed `AdBlocker` cache poisoning, `.js` bypass, and substring whitelist bypass in `WebViewHolder`.
- Fixed notification `PendingIntent` `requestCode` collision and `DownloadSystemService` foreground service compliance.
- Fixed `HeadlessComposeRuntime` busy loop and `CancellationException` swallowing.
- Fixed `ConfigBaseSettingsByMapConfig.saveData()` wiping unrelated keys.
- Fixed `BaseUpdateApplier.preparing` permanent lock, `AndroidDirectLinkUpdateApplier` inverted APK sort order, and `ArtifactUtil` regex/nullability.
- Fixed `FileExtensions.tryAtomicMove()` deleting target before copy fallback succeeded.
- Fixed `FlowOperators.interval` shared state and `FlowOperators.chunked` off-by-one drop.
- Fixed `EmptyFileCreator` 0-byte crash, `IncompleteFileUtil` UTF-8 truncation, `DirectoryPickerActivity` literal `"null"` extra, and `androidBinaries` multi-ABI packaging.
- Configured `PROJECT_GITHUB_OWNER`, `PROJECT_GITHUB_REPO`, and `PROJECT_SOURCE_CODE` for GitHub updater integration.
