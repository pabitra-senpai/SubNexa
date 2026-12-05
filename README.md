# SubNexa

![SubNexa banner](docs/banner.svg)

Offline subtitle editor for Android. Open a video, use subtitles already embedded in it, or generate them on the device with whisper.cpp. Edit on a timeline with a WYSIWYG preview, then export SRT, WebVTT, ASS, TXT or JSON.

**No accounts, no analytics, no ads.** Video and audio never leave the device. Network access is used only to download Whisper models and to check/download app updates from GitHub Releases.

## Current status

The repository is built in eight phases (see [docs/SPEC.md](docs/SPEC.md), the authoritative specification). Each phase ends with a Gate Report in the agent session. The source tree is complete at the end of Phase 8; check the release tags for published APKs.

## Build

The owner builds from a phone using GitHub Actions; no Android Studio is required.

Local build requirements: JDK 17, Android SDK platform 36, build-tools 36.0.0, NDK `27.2.12479018`, CMake 3.22.1 and the `whisper.cpp` submodule.

```sh
git submodule update --init --recursive
./gradlew :subtitle-core:test lint assembleStandardDebug
```

Debug APKs are unsigned with the debug key. Release APKs use the keystore described below.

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

## Versioning

`versionCode = major * 10000 + minor * 100 + patch` (for example, `1.2.0` → `10200`).

Beta tags are `vMAJOR.MINOR.PATCH-beta.N`. The `versionName` carries the beta component; the `versionCode` is `base * 100 + N` so it stays unique and strictly increasing, and a later stable release always has a higher code than its betas.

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

Whisper.cpp and Whisper model weights are MIT licensed. Media3, Room, WorkManager, Hilt, OkHttp, DataStore and Compose are Apache-2.0 licensed. Full license details are shown in the app's About screen. Only a rolling local diagnostic log is kept; it contains no video names or paths.

The authoritative engineering specification is [docs/SPEC.md](docs/SPEC.md).
