# SubNexa

![SubNexa banner](docs/banner.svg)

Offline subtitle editor for Android. Open a video, use subtitles already embedded in it, or generate them on the device with whisper.cpp. Edit on a timeline with a WYSIWYG preview, then export SRT, WebVTT, ASS, TXT or JSON.

**No accounts, no analytics, no ads.** Video and audio never leave the device. Network access is used only to download Whisper models and to check/download app updates from GitHub Releases.

## Current status

The repository is built in eight phases (see [docs/SPEC.md](docs/SPEC.md), the authoritative specification). Each phase ends with a Gate Report in the agent session. The source tree is complete at the end of Phase 8; check the release tags for published APKs.

Phase 8 adds the in-app updater (stable and beta channels, variant-matched APK download, SHA-256 and signing-certificate verification, PackageInstaller confirmation), Settings (theme, default model and language, snapping, Wi-Fi only, update channel, daily checks, storage and cache, diagnostics), About and licenses, and the one-time What's new dialog.

## Features

- Open a video and read embedded text subtitle tracks, import SRT/VTT/ASS/JSON, or transcribe on-device with whisper.cpp.
- Timeline editing with drag, trim, snapping, multi-select, find/replace, undo/redo, quality checks and a WYSIWYG preview.
- Export SRT, WebVTT, ASS, TXT or JSON through the system document picker or share sheet.
- Model manager with resumable, SHA-256-verified downloads and local `.bin` import.
- Offline-first: no accounts, analytics or ads. The only network calls are model downloads and app-update checks.

## Build

The owner builds from a phone using GitHub Actions; no Android Studio is required.

Local build requirements: JDK 17, Gradle 9.5.0 (wrapper), AGP 9.3.3, Android SDK platform 37 (`platforms;android-37.0`), build-tools 36.0.0, NDK `27.2.12479018`, CMake 3.22.1 and the `whisper.cpp` submodule.

```sh
git submodule update --init --recursive
./gradlew :subtitle-core:test lint assembleStandardDebug
```

Debug APKs are unsigned with the debug key. Release APKs use the keystore described below.

Unit tests (pure JVM) cover subtitle parsing/writing, normalization, segmentation, quality checks, undo/redo, audio windowing, timeline math, model downloads and update version logic:

```sh
./gradlew :subtitle-core:test :app:testStandardDebugUnitTest
```

## Verification status

This source tree was authored on a phone without an Android SDK, NDK or device. Local Gradle, native and instrumentation runs are therefore **NOT RUN**; use the GitHub Actions CI run as the authoritative build result. The updater unit tests, lint and all four debug APK assemblies are executed by `.github/workflows/ci.yml`.

## Permissions

- `INTERNET` — model downloads and update checks only.
- `ACCESS_NETWORK_STATE` — enforce the Wi-Fi-only download preference.
- `POST_NOTIFICATIONS` — optional download/transcription/update notifications.
- `FOREGROUND_SERVICE` + `FOREGROUND_SERVICE_DATA_SYNC` / `FOREGROUND_SERVICE_MEDIA_PROCESSING` — long transcription and model downloads.
- `REQUEST_INSTALL_PACKAGES` — required for the in-app updater; Android still asks for confirmation for every install.
- `WAKE_LOCK` — keep long work alive.

## Configuration

Two values live only in `gradle.properties`:

```properties
subnexa.applicationId=com.subnexa.app
subnexa.githubRepo=pabitra-senpai/SubNexa
```

They are read by Gradle and exposed to the app through `BuildConfig`; do not hardcode them anywhere else.

## Release variants

All variants share one application id and one signing key, so any variant can update another in place.

| Variant | Target phones | ABI | Native flags | Models offered | Threads |
| --- | --- | --- | --- | --- | --- |
| lite | Android 8+, 2-3 GB RAM, older 32-bit chips | armeabi-v7a | NEON baseline | tiny, base | 2 |
| standard | 4-6 GB RAM (default) | arm64-v8a | ARMv8-A + NEON | up to small | 4 |
| pro | 8 GB+ RAM, recent chips | arm64-v8a | ARMv8.2-A + dotprod + fp16 | up to large-v3-turbo | 6 |
| universal | unsure / testing | both ABIs | baseline | all, RAM-gated | auto |

APK names: `SubNexa-<versionName>-<variant>-<abi>.apk` (the universal APK is `SubNexa-<versionName>-universal.apk`).

whisper.cpp v1.9.6 builds ISA-specific native libraries at compile time rather than dispatching at runtime on arm64 (its Android example produces separate `whisper`, `whisper_v8fp16_va` and `whisper_vfpv4` shared objects). SubNexa therefore ships a baseline arm64 library and a second ARMv8.2 library, and the app selects one after a CPU guard. ggml's runtime feature detection tunes kernels inside each build, but it cannot make an `armv8.2-a+fp16` binary safe on an older arm64 chip.

## In-app updater

The app checks `update.json` from the latest GitHub Release (stable channel) or the public Releases API (beta channel). Checks run at most once every 12 hours, manually from **Settings → Updates**, and daily in the background when enabled.

1. The sheet shows version, notes, size and the actions **Update now**, **Later** and **Skip this version**.
2. The download always uses the APK for the installed flavor (`lite`, `standard`, `pro` or `universal`); the app never falls back to another variant.
3. The APK is verified against the SHA-256 in `update.json`, then its signing certificate is compared with the installed app's certificate.
4. Android's PackageInstaller asks for confirmation. If "install unknown apps" is off, the sheet links to the system setting; SubNexa never installs silently.
5. After the update, the release notes are shown once as **What's new**.

Debug-signed and release-signed builds cannot update each other. Install an official release once; the updater then works normally. `update.json` is generated by `release.yml` with the same versionCode formula as the app.

## Versioning

`versionCode = major * 10000 + minor * 100 + patch` (for example, `1.2.0` → `10200`).

Beta tags are `vMAJOR.MINOR.PATCH-beta.N`. The `versionName` carries the beta component; the `versionCode` is `base * 100 + N` so every beta build is unique and increasing inside the beta channel. Because that code is higher than the stable code for the same base version, the updater does not automatically move a beta install back to the matching stable release; install the stable APK from GitHub Releases once if you want to leave the beta channel. Stable releases always use the documented `base` formula.

## Release keystore (one time)

Create a keystore **once**, outside any CI run:

```sh
keytool -genkeypair -v -keystore subnexa-release.jks -alias subnexa \
  -keyalg RSA -keysize 2048 -validity 10000
```

Back it up somewhere outside the phone (and outside the repository). Losing it means you can no longer publish an update that installs over existing releases.

In the GitHub repository settings, add four secrets: `KEYSTORE_BASE64` (the base64 of the keystore file), `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`. Never put a token or a keystore in a command, a source file or a commit.

## Releasing

1. Set both `subnexa.*` values in `gradle.properties`.
2. Push to `main` and confirm the CI run is green.
3. Tag and push, for example:
   ```sh
   git tag v1.0.0 && git push origin v1.0.0
   ```
4. `release.yml` decodes the keystore from secrets, builds all four signed APKs, writes `SHA256SUMS.txt` and `update.json`, generates notes and publishes the pre-release or stable GitHub Release.

`update.json` is a plain download from the latest release; the beta channel reads the GitHub Releases API without a token embedded in the app.

## Privacy and licenses

Whisper.cpp and Whisper model weights are MIT licensed. Media3, Room, WorkManager, Hilt, OkHttp, DataStore and Compose are Apache-2.0 licensed. Full license details are shown in the app's About screen and in [docs/THIRD_PARTY.md](docs/THIRD_PARTY.md). Only a rolling local diagnostic log is kept; it contains no video names or paths, and **Settings → Share diagnostic log** is the only way to export it.

The authoritative engineering specification is [docs/SPEC.md](docs/SPEC.md).
