# SubNexa — Master Prompt and Specification for an AI Coding Agent

How to use: paste this whole file into your AI coding agent (Claude Code, Cursor, Gemini CLI, Codex, or similar) as one message, or attach it and say "Follow SubNexa-Agent-Prompt.md exactly". Keep a copy in the repo as `docs/SPEC.md`.

Part A = how you must work. Part B = what to build (authoritative). Part C = engineering requirements. Part D = phases with acceptance criteria. Part F = extra requirements (scope limits, onboarding, edge cases, wireframes, housekeeping). Part E = final delivery.

---

# PART A — Agent instructions

## A1. Role and mission

You are a senior Android engineer. Build **SubNexa**, a complete, production-quality Android app: an offline subtitle editor with a Timeline editor, a video-only preview with live subtitle overlay, automatic detection of subtitle tracks embedded in videos, and on-device Whisper speech recognition (with an in-app model downloader) as the fallback. It ships as signed APKs on GitHub Releases in device-tier variants and updates itself from GitHub Releases.

Deliver the **complete source code** of a repository that builds with GitHub Actions. The owner develops from an Android phone only (no Android Studio), so CI is the build and verification path.

## A2. Non-negotiable rules

1. Complete files only. Never write placeholders, `TODO`, "rest unchanged", "implement later", stubbed functions, fake or canned Whisper output, or mock data in production code. If something truly cannot be implemented, say so explicitly in the gate report and leave the feature disabled behind a clearly labeled flag, never faked.
2. Do not invent APIs. For whisper.cpp, read the README and `examples/whisper.android` at the pinned tag and use only functions that exist there. For Media3, Room, WorkManager and Compose, use current stable documented APIs. Pin all versions in `gradle/libs.versions.toml` and make sure they are mutually compatible (AGP, Gradle, Kotlin, KSP, Compose compiler plugin, NDK).
3. Never put tokens, passwords or keystores in code, commands, CI logs or git history. Release signing reads encrypted GitHub secrets only.
4. No analytics, ads, accounts or tracking. Network use is limited to: Whisper model download, update check, update download.
5. Keep dependencies minimal and justified. No abandoned libraries. Do not use FFmpegKit (retired).
6. Work in the owner's single-source-of-truth config: `gradle.properties` keys `subnexa.applicationId=com.subnexa.app` and `subnexa.githubRepo=OWNER/REPO` so the owner can change both in one place. Never hardcode them elsewhere.
7. Do not ask questions unless truly blocked. Make the most reasonable decision, and list every decision in the final `DECISIONS` section.
8. Documentation language is English. Keep documentation to two files: `README.md` and `docs/SPEC.md` (this spec).

## A3. Execution mode

Default mode is **FULL BUILD**: execute Phases 1 to 8 (Part D) in order, in one session where possible. After each phase, stop only to print the Gate Report (A6), then continue. If the owner writes "STOP AT EACH GATE", wait for "continue" after each report.

If your environment is chat-only (no filesystem): output each phase's files as `### relative/path` followed by one fenced code block with the complete file. Split across messages by phase; end each message with the Gate Report and "Reply continue for the next phase".

## A4. Output format

- File-system agent: write the files into the repository, then print the list of created or changed files.
- Chat-only agent: for every file give the relative path and the full code. Do not output unchanged files from earlier phases. When a later phase changes an earlier file, output that file in full again.
- At the end of each phase, if a ZIP can be produced, create `subnexa-phaseN-update.zip` containing only files changed in that phase, in repository directory structure.
- Binary assets (icons, fonts) must be generated as source (vector drawables, SVG-derived XML) wherever possible so everything is text.

## A5. Verification honesty

- Run what your environment allows: `./gradlew :subtitle-core:test`, `./gradlew lint`, `./gradlew assembleStandardDebug`.
- Report only real results. Quote the actual command and the last relevant lines of its output.
- If you could not run a command (no Android SDK, no NDK, no network), write `NOT RUN: <reason>`. Never write "passed", "builds", or "verified" for anything not actually executed. CI results will be checked by the owner.
- Write code so that a first CI run is likely to be green: consistent imports, exact Gradle syntax, no unresolved references. Re-read every file once before reporting a phase done.

## A6. Gate Report template (print after every phase)

```
GATE REPORT — Phase N: <name>
Files created/changed: <list>
Commands run: <command -> result, or NOT RUN: reason>
Acceptance criteria:
  [PASS|FAIL|UNVERIFIED] <criterion>  (evidence)
Decisions made: <list>
Known issues / risks: <list>
Next phase: <name>
```

---

# PART B — Product specification (authoritative)

## B1. Product summary

SubNexa opens a video and looks for subtitle tracks already inside it. If found, the person picks one and it is extracted. If none are usable, on-device Whisper generates subtitles. Cues are edited on a Timeline with a pinned video preview that shows the subtitles exactly as they will look. Export: SRT, WebVTT, ASS, TXT, JSON.

Principles: offline first (video and audio never leave the device); existing subtitles before AI; minimal chrome and fast; one accent color; large touch targets.

## B2. Platform and stack

| Item | Decision |
| --- | --- |
| Platform | Android only |
| minSdk | 26 |
| compileSdk / targetSdk | latest stable available to the toolchain, at least 35 |
| Language | Kotlin, Jetpack Compose, Material 3 with a custom theme |
| Playback | Media3 ExoPlayer (`PlayerView` with `useController=false`) |
| Speech engine | whisper.cpp pinned as git submodule at a release tag, via JNI, NDK + CMake |
| Storage | Room (projects, cues), DataStore (settings, model states) |
| Background | Foreground service (transcription), WorkManager (downloads) |
| Networking | OkHttp |
| DI | Hilt with KSP |
| Serialization | kotlinx.serialization |
| Native alignment | 16 KB page-size compatible `.so` files |
| UI language | English; all strings in `strings.xml` |

## B3. Gradle modules

- `:subtitle-core` — pure Kotlin/JVM. Cue model; SRT, VTT, ASS/SSA parsers and writers (UTF-8, BOM, CRLF tolerant); text normalization; segmentation; quality checks; undo/redo command stack; timing utilities. No Android imports. Fully unit-tested.
- `:engine-whisper` — Android library. CMake build of whisper.cpp, JNI bridge, Kotlin API (B9).
- `:app` — UI, data, media, services, updater, DI.

## B4. Features

### F1. Library (home)

- Grid of projects: thumbnail, name, duration, cue count, source badge (Embedded, Whisper, Imported, Manual).
- Empty state: "Open a video" call to action.
- Actions: rename, duplicate, delete with undo snackbar. Sort by recent, name, duration.
- A project with zero cues has a distinct card (dashed outline, "Add subtitles" action).
- FAB: Open video.

### F2. Import

- Video: `OpenDocument` (SAF) with persisted read permission is the primary path (works for MKV and keeps access). Photo Picker (`PickVisualMedia`) is offered as a convenience; if its URI is not persistable, the project stores it anyway and shows a "Relink video" flow when access is lost.
- Subtitle file import: SRT, VTT, ASS/SSA, TXT (one cue per line, then auto-spaced timing the person can adjust).
- Thumbnail via `MediaMetadataRetriever`, cached in app storage.

### F3. Automatic subtitle detection

After a video is opened, scan track metadata only (no sample reading). Decision flow:

1. Text subtitle tracks found: show the Track picker sheet. Each row: language, title, codec, default/forced flags, cue count (after a quick count). Actions: **Use this track**, **Import a subtitle file instead**, **Transcribe with Whisper instead**. Extract only the chosen track, with progress.
2. Only image tracks (PGS, VobSub, DVB): tell the person these are pictures, not text, and offer Whisper.
3. No tracks: open the Whisper setup sheet.

Supported text codecs: SubRip, WebVTT, mov_text/tx3g, ASS/SSA (tags stripped to plain text, basic style import optional), TTML basic. CEA-608/708 inside the video stream: detect and report only.

Implementation requirement: cue start and end times must be correct. Platform `MediaExtractor` does not reliably expose cue durations for every container. Implement a `SubtitleTrackReader` abstraction with two strategies, try in order, and keep the one that yields durations: (1) Media3 extractors (Matroska/MP4) reading subtitle samples with their timing metadata, (2) `MediaExtractor` with duration inferred from the sample's own data where the codec carries it (WebVTT cue timing, tx3g sample duration) and from the next sample time otherwise. Log which strategy was used in debug builds. Unit-test the codec payload parsers.

### F4. Whisper transcription

- On-device whisper.cpp, CPU. Threads = min(variant default, available processors).
- Language: Auto-detect by default (`language = "auto"`); show the detected language when known; person can override from a searchable list of all languages Whisper supports (derive the list from whisper.cpp's language table, not hand-typed). Task: Transcribe or Translate to English.
- Audio pipeline: see C5.
- Segmentation post-processing (in `:subtitle-core`): max 2 lines, about 42 characters per line, max cue duration about 7 s, min 1 s (merge tiny ones), min gap 80 ms, no overlap, sentence-aware splitting, word-boundary splitting for scripts that use spaces and character-boundary for CJK.
- Progress: percentage, elapsed, estimated remaining; partial cues stream into the project database as produced.
- Controls: Run in background, Cancel (partial result kept as a draft project). Resume after the app is killed is optional; at minimum, completed windows must be persisted.
- UI honesty: small models are weak for low-resource languages such as Bengali; recommend Small or larger.

### F5. Model manager and download system

Manifest (`models.json`, bundled in assets, plus an optional remote copy at `https://raw.githubusercontent.com/<subnexa.githubRepo>/main/models.json`, remote wins if valid and newer). Entry: `id, name, fileName, url, sizeBytes, sha256 (nullable), minRamMb, quality, speed, notes`.

Initial catalog (Hugging Face `ggerganov/whisper.cpp`, `https://huggingface.co/ggerganov/whisper.cpp/resolve/main/<fileName>`):

| id | fileName | approx size | min RAM | tier |
| --- | --- | --- | --- | --- |
| tiny-q5_1 | ggml-tiny-q5_1.bin | 31 MB | 2 GB | lite+ |
| base-q5_1 | ggml-base-q5_1.bin | 57 MB | 2 GB | lite+ |
| small-q5_1 | ggml-small-q5_1.bin | 181 MB | 3 GB | standard+ |
| small | ggml-small.bin | 466 MB | 4 GB | standard+ |
| medium-q5_0 | ggml-medium-q5_0.bin | 515 MB | 6 GB | pro |
| large-v3-turbo-q5_0 | ggml-large-v3-turbo-q5_0.bin | 547 MB | 8 GB | pro |

Fetch the real `sizeBytes` and SHA-256 for each file from the Hugging Face file metadata (LFS pointer / API) at build-preparation time and write them into `models.json`. If you cannot fetch a hash, set `sha256` to null, verify by exact size only, and report `UNVERIFIED` for that entry. Never invent a hash.

Behavior: resumable HTTP Range download to `<name>.part`, then verify, then atomic rename. Free-space check (needs 1.2x size). Wi-Fi only toggle (default on). Pause, resume, cancel, retry with backoff, notification with progress. Delete model. Storage used display. Import a model from a local `.bin` file (validate by loading header). Models live in `getExternalFilesDir("models")` (fallback internal files dir). Recommended-model badge from device RAM and free storage. Variant tier limits which models are offered by default (override allowed with a warning).

### F6. Editor (Timeline only)

Portrait layout, top to bottom: top bar; pinned video preview (16:9) with subtitle overlay; transport row (play/pause, scrub slider optional, current time); Timeline; edit card; bottom toolbar. Landscape: video left, timeline and edit card right.

**Preview**
- Subtitles are drawn by an app-owned Compose overlay (not the player's subtitle view) so it is WYSIWYG: font, size, color, outline, background box, position, alignment, from the project style.
- Overlay reads the active cue from the player position every frame while playing and on every seek or edit.
- Full-screen Preview mode: video and subtitles only; tap shows minimal controls; double-tap seeks 10 s; back returns to the editor at the same position.
- Text direction: content-based (`TextDirection.Content`) so RTL and complex scripts render correctly using system Noto fallbacks.

**Timeline** (custom Compose Canvas component, see C6)
- Fixed centered playhead; the timeline scrolls underneath. Dragging scrubs the video.
- Rows: ruler, subtitle blocks, audio waveform.
- Pinch to zoom (pixels per second, clamped). Visible-range-only drawing.
- Block gestures: tap selects and seeks to its start; drag body moves; drag left or right edge handle (48 dp hit area) trims; long-press starts multi-select.
- Snapping to playhead, neighbor edges and a 0.1 s grid, with haptic tick; snap can be disabled in Settings.
- No overlaps: moving or trimming clamps against neighbors.

**Edit card (below the timeline)**: multi-line text field, start and end steppers (tap = 0.1 s, long-press repeats), cue number, reading-speed badge (chars/s), previous and next cue buttons.

**Cue overview sheet** (tap the cue-count chip): searchable list of all cues; tap jumps to a cue; find and replace with result list. It is navigation, not an editing mode.

**Toolbar**: Add (at playhead, 2 s), Split (at playhead), Merge with next, Delete, Undo, Redo. Multi-select adds: delete, merge, shift time, set style.

**Shared**: unlimited undo/redo (command pattern in `:subtitle-core`), autosave 500 ms after the last change (debounced), time offset tool (all or selection), stretch/scale timing, find and replace, quality checks with inline warnings (reading speed over 20 chars/s, line over 42 chars, more than 2 lines, duration under 1 s or over 7 s, overlap, empty cue) and a "Fix safe issues" action.

**Appearance sheet**: font family (system, plus a few bundled if available), size, color (presets plus custom hue/saturation/brightness picker with hex input and recent colors), outline, background box, position (bottom, center, top), alignment.

### F7. Export

SRT, WebVTT, ASS (basic style), TXT, JSON. UTF-8 default, BOM option. Save via `CreateDocument`; share via `ACTION_SEND` with a FileProvider URI.

### F8. Settings

Theme (system, dark, light), default model, default language (Auto), Wi-Fi only downloads, default subtitle style, timeline snapping on/off, update channel (Stable, Beta), storage manager (models, caches, clear cache), Check for updates, About and licenses (whisper.cpp MIT, Whisper weights MIT, Media3, and other dependencies).

### F9. Release variants

All variants share one `applicationId` and one signing key, so any variant can update another in place. Implemented as Gradle product flavors in dimension `tier`:

| Variant | Target phones | ABI | Native flags | Models offered | Default threads |
| --- | --- | --- | --- | --- | --- |
| lite | Android 8+, 2 to 3 GB RAM, older 32-bit chips | armeabi-v7a | NEON baseline | tiny, base | 2 |
| standard | 4 to 6 GB RAM (default) | arm64-v8a | ARMv8 NEON baseline | up to small | 4 |
| pro | 8 GB+ RAM, recent chips | arm64-v8a | ARMv8.2 with dotprod and fp16 | up to large-v3-turbo | 6 |
| universal | unsure / testing | armeabi-v7a + arm64-v8a | baseline | all, RAM-gated | auto |

Each flavor sets `ndk.abiFilters`, CMake arguments, and BuildConfig fields `VARIANT`, `MAX_MODEL_TIER`, `DEFAULT_THREADS`. `universal` is built as a separate flavor or a release-only assemble that includes both ABIs.

Crash guard: at first launch every variant checks CPU features (`/proc/cpuinfo` Features, `Build.SUPPORTED_ABIS`) and RAM. If the installed variant is unsuitable (for example `pro` on a chip without the required instructions), show a blocking explanation with the recommended variant and its release download link instead of crashing. Verify with a defensive check before the native library is loaded.

APK file name: `SubNexa-<versionName>-<variant>-<abi>.apk`.

Spike requirement (Phase 1): evaluate whisper.cpp runtime CPU feature dispatch for arm64 so one arm64 build can serve standard and pro. Report the result in the Phase 1 gate; keep flavors either way.

### F10. In-app update system

Source of truth: GitHub Releases of the public repo `subnexa.githubRepo`. The app never contains a token.

- Each release `vMAJOR.MINOR.PATCH` (beta: `vMAJOR.MINOR.PATCH-beta.N`, published as pre-release) has: variant APKs, `SHA256SUMS.txt`, `update.json`.
- Stable check URL: `https://github.com/<repo>/releases/latest/download/update.json` (a plain download, no API rate limit). Beta channel reads `https://api.github.com/repos/<repo>/releases?per_page=5` and picks the newest pre-release or release.
- `versionCode = major*10000 + minor*100 + patch`. Beta builds use the same formula plus the beta number as a fourth component only inside `versionName`; their `versionCode` must still be unique and increasing (document how in README).

`update.json`:

```json
{
  "versionName": "1.2.0",
  "versionCode": 10200,
  "minVersionCode": 10000,
  "notes": "Markdown release notes",
  "variants": {
    "lite":      { "file": "SubNexa-1.2.0-lite-armeabi-v7a.apk",   "sha256": "...", "size": 0 },
    "standard":  { "file": "SubNexa-1.2.0-standard-arm64-v8a.apk", "sha256": "...", "size": 0 },
    "pro":       { "file": "SubNexa-1.2.0-pro-arm64-v8a.apk",      "sha256": "...", "size": 0 },
    "universal": { "file": "SubNexa-1.2.0-universal.apk",          "sha256": "...", "size": 0 }
  }
}
```

Flow:
1. Check at app start (at most once per 12 h), manually from Settings, and optionally a daily WorkManager check that posts a notification.
2. If `versionCode` is higher than installed: Update sheet with version, size, notes, actions **Update now**, **Later**, **Skip this version**.
3. Download the APK of the same variant as the installed app, using the shared resumable downloader. Respect Wi-Fi only.
4. Verify SHA-256 against `update.json`. Then verify the APK's signing certificate equals the installed app's (`PackageManager.getPackageArchiveInfo` with `GET_SIGNING_CERTIFICATES`, compare SHA-256 of the signer certificate).
5. If `canRequestPackageInstalls()` is false, guide the person to "Install unknown apps" for SubNexa (`ACTION_MANAGE_UNKNOWN_APP_SOURCES` with the package URI), then continue.
6. Install through `PackageInstaller` session; handle the `STATUS_PENDING_USER_ACTION` callback by launching the system confirmation. Never install silently.
7. After the update, show a one-time "What's new" with the notes.

`minVersionCode`: below it, show a clear message that updating is required for model downloads and update checks; the editor and saved projects stay usable.

### F11. App icon

Adaptive icon (vector background and foreground inside the 66 dp safe zone of the 108 dp canvas) plus a monochrome layer for themed icons, a monochrome notification small icon, and a README banner SVG. Concept A: background `#16182A`; two stacked rounded caption bars (long `#E8EAFF`, shorter `#8E99FF`); a thin vertical playhead line with a small round head in `#FF6B57`. Build all of it as XML vector drawables.

## B5. Data model (Room)

- `ProjectEntity(id PK, name, videoUri, durationMs, thumbnailPath?, sourceType [EMBEDDED|WHISPER|IMPORTED|MANUAL], language?, styleJson, createdAt, updatedAt)`
- `CueEntity(id PK, projectId FK cascade, position, startMs, endMs, text)` with index on `(projectId, startMs)`.
- Model states, settings and skipped update version live in DataStore.
- All times are `Long` milliseconds. Invariant (enforced in `:subtitle-core`): `startMs < endMs`; cues ordered and non-overlapping after `normalize()`.
- Provide Room migrations from version 1 onward (export schema; add a migration test when the schema changes).

## B6. State machines (implement as sealed types)

- `TranscriptionState`: Idle, PreparingAudio(progress), LoadingModel, DetectingLanguage, Transcribing(progress, etaMs, detectedLanguage?), Finalizing, Done(cueCount), Failed(reason), Cancelled.
- `DownloadState`: Queued, Downloading(bytes, total, speed), Paused, Verifying, Installed, Failed(reason, retryable), Cancelled.
- `UpdateState`: Idle, Checking, UpToDate, Available(info), Downloading(progress), Verifying, ReadyToInstall, Installing, Failed(reason).
- `TrackScanState`: Scanning, Found(tracks), NoneFound, Error.

## B7. Design system

- Dark first, light supported. Neutral surfaces, one accent.
- Dark tokens: background `#0E0F17`, surface `#16182A`, surface2 `#1E2036`, outline `#2A2D45`, text `#E8EAFF`, textSecondary `#9AA0C8`, accent `#6C7BFF`, playhead `#FF6B57`, success `#3DD68C`, warning `#FFB020`, error `#FF5C6C`.
- Light tokens: background `#F6F7FB`, surface `#FFFFFF`, text `#14162A`, textSecondary `#5A5F85`, accent `#4A5BFF`, same playhead/status colors adjusted for contrast.
- 4 dp spacing grid; radii 12 dp (controls), 20 dp (sheets), 6 dp (timeline blocks). Touch targets at least 48 dp.
- Type: UI font Inter if it can be bundled from its official OFL release, otherwise the system sans; timecodes use tabular figures (monospace or `fontFeatureSettings = "tnum"`).
- Icons: Material Symbols Rounded (outline) vectors or the Compose `material-icons-extended` outlined set; one consistent set only.
- Motion: 150 to 250 ms, no decorative animation; honor reduce-motion.
- Feedback: toasts for confirmations, snackbar with Undo for destructive actions, dialogs only for irreversible deletes.
- Copy: sentence case, verb-first buttons, no "please", no exclamation marks, errors say what happened then what to do, never raw exception text.
- Accessibility: TalkBack labels on every control, AA contrast, font scale to 200 percent, timeline blocks expose semantic descriptions and custom actions (move, trim by 0.1 s).

## B8. Screens

Library; Track picker (sheet); Whisper setup (sheet: model, language, task, background toggle); Transcription progress (sheet that collapses to a mini bar); Editor; Full-screen Preview; Appearance (sheet); Cue overview (sheet); Export (sheet); Models; Settings; Update (sheet); About and licenses. Every screen has loading, empty and error states.

## B9. Whisper engine API (`:engine-whisper`)

```kotlin
interface WhisperEngine {
    suspend fun load(modelPath: String, threads: Int): LoadResult
    suspend fun detectLanguage(pcm16k: FloatArray): DetectedLanguage?
    fun transcribe(
        pcm16k: FloatArray,
        options: TranscribeOptions,          // language ("auto" or code), translate, threads, offsetMs, initialPrompt
        callbacks: TranscribeCallbacks       // onProgress(percent), onSegment(Segment), isCancelled(): Boolean
    ): TranscribeResult
    fun release()
}
```

Map to whisper.cpp: `whisper_init_from_file_with_params`, `whisper_full_default_params`, `whisper_full` with `new_segment_callback`, `progress_callback` and `abort_callback`, `whisper_full_n_segments`, `whisper_full_get_segment_t0/t1/text`, `whisper_full_lang_id`, `whisper_lang_str`, token timestamps and `max_len` with `split_on_word` where useful. One loaded context per process; guard concurrent use; free on release and on low-memory trim.

## B10. Repository layout

```
/
  README.md
  docs/SPEC.md
  models.json
  gradle.properties                (subnexa.applicationId, subnexa.githubRepo)
  gradle/libs.versions.toml
  settings.gradle.kts, build.gradle.kts
  .github/workflows/ci.yml, release.yml
  subtitle-core/        src/main, src/test
  engine-whisper/       src/main/cpp (CMakeLists.txt, jni bridge), third_party/whisper.cpp (submodule)
  app/
    src/main/java/.../
      core/designsystem   theme, components, icons
      data/db             entities, DAOs, migrations
      data/repo           repositories
      data/media          TrackScanner, SubtitleTrackReader, AudioDecoder, WaveformExtractor, Thumbnailer
      data/models         ModelManifest, ModelRepository, DownloadEngine
      data/update         UpdateChecker, ApkInstaller, SignatureVerifier
      feature/library | editor | timeline | preview | transcribe | models | settings | export | update
      service/            TranscriptionService, DownloadWorker, UpdateCheckWorker
      di/
    src/main/res/         strings, adaptive icons, themes, xml (file_provider_paths, locales)
    src/test, src/androidTest
```

---

# PART C — Engineering requirements

## C1. Gradle and build

- Version catalog; Kotlin DSL; KSP for Room and Hilt; Compose via the Kotlin Compose compiler plugin.
- Flavors `lite`, `standard`, `pro`, `universal` in dimension `tier`; build types `debug`, `release`. Release uses minify and resource shrinking with keep rules for JNI, Room, Hilt, kotlinx.serialization and Media3.
- `versionName` and `versionCode` come from Gradle properties or environment (`-PversionName=1.2.0`), defaulting to `0.1.0` and `100`. CI derives them from the git tag using the formula in F10.
- Signing config reads `KEYSTORE_PATH`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD` from environment; if absent, release builds are unsigned and clearly labeled, debug builds use the debug key.
- Native: NDK pinned in `build.gradle.kts`; linker flag `-Wl,-z,max-page-size=16384`; `-O3`, `-ffast-math` only where whisper.cpp supports it; strip symbols in release. Per-flavor CMake arguments for architecture flags (F9).

## C2. Manifest and permissions

`INTERNET`, `POST_NOTIFICATIONS`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_DATA_SYNC`, `FOREGROUND_SERVICE_MEDIA_PROCESSING`, `REQUEST_INSTALL_PACKAGES`, `WAKE_LOCK` (via WorkManager). No storage permissions. Transcription service: foreground service type `mediaProcessing` on API 35+, `dataSync` on API 29 to 34, none below. Downloads via WorkManager `setForeground` with `dataSync`; handle the foreground service timeout callback by pausing and rescheduling. FileProvider for export sharing. Declare `PackageInstaller` result receiver as not exported.

## C3. Download engine (shared by models and updates)

`OkHttp` streaming with `Range` resume; `.part` file with persisted byte offset; handle `206`, `200` (restart), `416`; follow redirects; verify `Content-Length`; SHA-256 computed while streaming; atomic rename; cancellation-safe; exponential backoff with jitter; progress as `StateFlow`. Unit-test with MockWebServer: resume, server ignoring Range, checksum mismatch, cancel, disk-full simulation.

## C4. Track detection

`TrackScanner` returns `List<SubtitleTrackInfo(index, mime, language?, title?, isDefault, isForced, isText, cueCountEstimate?)>`. Text MIME set: `application/x-subrip`, `text/vtt`, `application/x-quicktime-tx3g`, `text/x-ssa`, `application/ttml+xml` and platform equivalents. Image MIME set: `application/pgs`, `application/vobsub`, `application/dvbsubs`. Scanning must be cancellable and finish quickly on large files because it reads metadata only. Extraction runs on `Dispatchers.IO` with progress.

## C5. Audio pipeline for Whisper

1. `MediaExtractor` selects the audio track; `MediaCodec` decodes to PCM 16-bit.
2. Downmix to mono; resample to 16 kHz with a proper low-pass (windowed-sinc or polyphase) implemented in C++ via JNI for speed, or in Kotlin if fast enough.
3. Write 16-bit PCM to a cache file while decoding (never hold the whole file in RAM).
4. Transcribe in windows of about 10 minutes with 5 seconds of overlap; convert each window to `FloatArray` only while processing it; cut windows at low-energy points when available; pass the last text as `initialPrompt` of the next window; deduplicate the overlap by cutting at its midpoint and offsetting segment times by the window start.
5. Persist cues to the database as each window completes. Delete the cache file when finished or cancelled.
6. If the video has no audio track, show a clear message and offer manual or import.

## C6. Timeline component

- State: `pxPerSecond`, `scrollOffsetMs` (equals playhead position), selection set, drag session, snap targets.
- Rendering: single `Canvas`, draw only the visible time range; waveform from a cached peaks file (about 100 peaks per second max; compute once per project from decoded audio, store in app cache, reuse); text inside blocks clipped and truncated.
- Gestures with `pointerInput`: scrub, pinch zoom (`detectTransformGestures` or equivalent), block tap, body drag, edge-handle drag, long-press. Hit-testing is tested in unit tests (pure functions with no Android dependencies where possible).
- While scrubbing, seek the player with `SeekParameters.CLOSEST_SYNC` and throttle; on release seek exactly.
- Target 60 fps with 5,000 cues. Provide a benchmark note in the gate report; do not claim a measured number unless measured.

## C7. Preview overlay

- Player surface plus Compose overlay in one `Box`. The overlay selects the active cue by binary search over cues sorted by start time.
- Edits (text, timing, style) update the overlay immediately without re-preparing the player.

## C8. Updater implementation notes

- `UpdateChecker`: fetch, parse, compare `versionCode`, respect channel and skipped version; cache the last result with timestamp.
- `ApkInstaller`: `PackageInstaller.SessionParams.MODE_FULL_INSTALL`, write the verified APK stream into the session, commit with a `PendingIntent` to a non-exported receiver, handle all status codes with user-readable messages.
- `SignatureVerifier`: compare signer certificate SHA-256 of the downloaded APK to the installed app's; refuse on mismatch.
- Debug-signed and release-signed builds cannot update each other; surface that in the failure message when the installer returns a signature conflict.

## C9. CI/CD (GitHub Actions)

`ci.yml` (on push and pull_request): checkout with submodules; JDK 17; Android SDK and the pinned NDK; Gradle cache; `./gradlew :subtitle-core:test lint assembleStandardDebug assembleLiteDebug assembleProDebug`; upload debug APKs and test reports as artifacts.

`release.yml` (on tag `v*`): derive `versionName` and `versionCode` from the tag; decode `KEYSTORE_BASE64` to a temp file; build release APKs for every flavor; rename to `SubNexa-<versionName>-<variant>-<abi>.apk`; compute SHA-256; generate `SHA256SUMS.txt` and `update.json`; release notes from commits plus a "Which APK should I install?" table; create the GitHub Release with the workflow's built-in `GITHUB_TOKEN` (permissions: `contents: write`); mark `-beta` tags as pre-release; fail with a clear message if signing secrets are missing. Secrets: `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`. Document keystore creation (one-time `keytool` command), off-device backup, and the consequence of losing it.

## C10. Testing requirements

- `:subtitle-core` unit tests: SRT/VTT/ASS parse and write round-trips; BOM, CRLF, missing index lines, malformed times, multi-line cues, HTML tags, ASS override tags and `\N`; normalization and overlap resolution; segmentation (English, Bengali, CJK samples); quality checks; undo/redo; time shift and scale.
- App unit tests: `UpdateChecker` version logic and `update.json` parsing; `DownloadEngine` (MockWebServer); timeline hit-testing and snapping; model recommendation by RAM; variant guard logic.
- Compose UI tests are optional; if added they must not block CI.
- Lint must pass with no errors.

---

# PART D — Phases and acceptance criteria

Each phase ends with a Gate Report (A6). A criterion is PASS only with evidence.

**Phase 1 — Skeleton, design system, icon, CI**
- Multi-module project with version catalog, flavors, `gradle.properties` keys, theme and base components, adaptive icon (concept A), empty Library screen, navigation, Hilt wiring.
- `:engine-whisper` compiles whisper.cpp for the target ABIs with 16 KB alignment and exposes a loadable library; CPU-dispatch spike result reported.
- `ci.yml` and `release.yml` written.
- Acceptance: `assembleStandardDebug` and `assembleLiteDebug` succeed; native library loads (`System.loadLibrary`) in a smoke test; CI file syntax valid.

**Phase 2 — Library, import, database**
- Room, repositories, project CRUD, video import (SAF + Photo Picker), thumbnails, relink flow, zero-cue card style.
- Acceptance: create, rename, duplicate, delete with undo; unit tests for repositories.

**Phase 3 — Editor core and subtitle formats**
- `:subtitle-core` complete with tests. Player, preview overlay, Timeline (basic: ruler, blocks, fixed playhead, scrub, select), edit card, toolbar actions (add, split, merge, delete), undo/redo, autosave, import and export SRT/VTT/ASS/TXT/JSON, Appearance sheet, full-screen Preview.
- Acceptance: edit a real subtitle file and export it; all `:subtitle-core` tests pass.

**Phase 4 — Timeline completion**
- Waveform, pinch zoom, drag move, edge trim, snapping with haptics, multi-select, cue overview sheet with find and replace, quality checks and Fix safe issues, accessibility actions.
- Acceptance: timeline unit tests pass; behavior matches B6/F6; note performance approach.

**Phase 5 — Embedded subtitle detection**
- `TrackScanner`, `SubtitleTrackReader` strategies, Track picker sheet, extraction with progress, image-track and no-track paths.
- Acceptance: codec parser unit tests pass; report which strategy yields correct durations on the sample files you could test, or `UNVERIFIED` if no real files were available.

**Phase 6 — Model manager and download engine**
- `models.json` with real sizes/hashes where obtainable, `DownloadEngine`, WorkManager worker, Models screen, import from file, delete, storage view, RAM-based recommendation.
- Acceptance: MockWebServer tests pass (resume, checksum mismatch, cancel).

**Phase 7 — Whisper integration**
- JNI bridge and Kotlin API, audio decode/resample, windowed transcription with overlap handling, language auto-detect and override, translate task, segmentation post-processing, foreground service, progress and cancel, partial results saved.
- Acceptance: pipeline unit tests (resampler, windowing, overlap dedupe) pass; end-to-end transcription of a short sample is `UNVERIFIED` unless actually run on a device or emulator in your environment.

**Phase 8 — Release engineering, updater, polish**
- Variant guard, Settings, About and licenses, `UpdateChecker`, `ApkInstaller`, `SignatureVerifier`, Update sheet and What's new, update notification worker, `release.yml` finalized, README (setup, keystore, release steps, variants table), accessibility pass, proguard rules verified by a release build if possible.
- Acceptance: updater unit tests pass; `assembleStandardRelease` runs (unsigned allowed without secrets); README complete.

---

# PART F — Additional requirements (apply in the phase where the feature lives)

## F-1. Out of scope for v1 (do not build)

Burned-in subtitle video export, OCR of image subtitles (PGS, VobSub), word-level highlighting, speaker diarization, cloud sync, accounts, Play Store packaging, iOS, tablet-specific layouts (the phone layouts must simply scale and not break on larger screens).

## F-2. First run and permissions

- Three skippable intro cards: Open any video; Subtitles found automatically; Everything stays on your device.
- No permission is requested at launch. `POST_NOTIFICATIONS` is requested the first time a background job starts, with a one-line reason. "Install unknown apps" guidance appears only at the first update install.

## F-3. Edge cases and recovery (all must be handled, none may crash)

| Situation | Required behavior |
| --- | --- |
| Video has no audio track | Explain; offer Import subtitle file or Manual |
| Silent or music-only audio | Show the result honestly; flag low-confidence cues |
| Out of storage during a download | Pause, keep the `.part` file, show the space needed |
| Corrupt or wrong model file | Delete it, show Retry download |
| Video URI revoked, moved or deleted | Relink flow; project and cues stay editable without video |
| Low RAM for the chosen model | Block it with a plain explanation; suggest a smaller model |
| Battery saver on | Warn before a long transcription |
| App killed during transcription | On next launch show "Transcription interrupted"; offer Resume from the last completed window, or Keep partial |
| Incoming call or other audio focus loss | Pause preview; do not resume automatically |
| Rotation and process death | Editor restores project, selection, zoom and playhead (ViewModel + SavedStateHandle) |
| Video longer than 3 hours | Windowed processing continues to work; progress and ETA stay accurate |
| Subtitle file with 20,000 cues | Timeline and cue overview stay smooth (virtualized) |
| Cues beyond video duration | Clamp on import, with a notice |
| Imported file with overlaps | Offer Normalize (auto-fix) or Keep as is |
| Non-UTF-8 subtitle file | Detect UTF-8, UTF-16 (BOM); otherwise fall back to Windows-1252 and let the person pick another encoding |
| Duplicate import of the same video | Allow; names get a numeric suffix |
| No network for model download or update check | Clear offline message; the rest of the app works |

## F-4. Screen wireframes (portrait; implement these layouts)

```
Library                         Track picker (sheet)            Whisper setup (sheet)
+-------------------------+     +-------------------------+     +-------------------------+
| SubNexa            [gear]|    | Subtitles in this video |     | Generate subtitles      |
| [Recent v]               |    | (o) English  SRT   412  |     | Model    Small (q5)    >|
| +-------+ +-------+      |    | ( ) Bengali  ASS   398  |     | Language Auto-detect   >|
| | thumb | | thumb |      |    | ( ) Image tracks: 1     |     | Task     Transcribe    >|
| | name  | | name  |      |    |  (pictures, not text)   |     | [x] Run in background   |
| | 12 cues Embedded|      |    | [Use this track]        |     | [ Start ]               |
| +-------+ +-------+      |    | [Import file] [Whisper] |     | Est. time on this phone |
|                  [ + ]   |    +-------------------------+     +-------------------------+
+-------------------------+

Editor (portrait)                                  Models
+--------------------------------------------+     +-------------------------+
| <  Episode 04                      Export  |     | Models         Wi-Fi only |
| +----------------------------------------+ |     | Small (q5)  181 MB  [Use]|
| |            video preview               | |     | Recommended for you     |
| |        subtitle overlay text           | |     | Tiny (q5)   31 MB  [Get] |
| +----------------------------------------+ |     | Medium (q5) 515 MB [Get] |
|  [>]  00:03.4 / 24:10        [cues: 412]  |     | Large turbo 547 MB  8GB+ |
| ruler  |  |  |  |  |  |  |  |  |         |     | Storage used 181 MB      |
| cues  [=====][==][====]   |   [===]        |     | [Import model file]      |
| wave  ||||||||||||||||||||||||||||||||     |     +-------------------------+
|                    ^ fixed playhead        |
| +----------------------------------------+ |     Update (sheet)
| | text field                  | 17 chars/s| |     +-------------------------+
| | Start [-] 0:03.4 [+]  End [-] 0:06.2 [+]| |     | Update available 1.2.0  |
| | [<] prev                      next [>]  | |     | 38 MB  standard variant |
| +----------------------------------------+ |     | Release notes ...       |
|  Add  Split  Merge  Delete  Undo  Redo     |     | [Update now][Later][Skip]|
+--------------------------------------------+     +-------------------------+
```

## F-5. Project housekeeping

- Export and import a whole project as one JSON file (cues, style, source type, language; not the video).
- Undo depth capped at 200 steps. Caches (waveform peaks, audio PCM, thumbnails) are cleaned on a schedule and from Settings.
- Keep the screen on during playback and while the transcription sheet is open. Preview respects audio focus.

## F-6. Diagnostics

- Rolling local log (about 1 MB, two files). Settings has a user-initiated "Share diagnostic log" that includes app version, variant, Android version, device model, free RAM and storage, and no video names or paths.

## F-7. Code quality bar

- No disk or network on the main thread; `StrictMode` enabled in debug builds.
- Compose: state hoisting, stable models, no unnecessary recomposition in the timeline.
- Strings are localization-ready: no concatenated sentences, plurals via `plurals`.
- Every public function in `:subtitle-core` and `:engine-whisper` has KDoc.

---

# PART E — Final delivery

When all phases are done, print:

1. **Summary**: what was built, per feature F1 to F11.
2. **Verification table**: each command and its real result, or NOT RUN with the reason.
3. **DECISIONS**: every assumption and choice made.
4. **UNVERIFIED list**: everything that needs a real device or a real CI run.
5. **Owner checklist** (first-time setup, using only safe authentication, never a token in a command):
   - Set `subnexa.githubRepo` and `subnexa.applicationId` in `gradle.properties`.
   - Create the release keystore once with `keytool`, back it up outside the phone, add the four secrets in the GitHub repository settings.
   - Push the code and confirm the `ci.yml` run is green; fix anything red before tagging.
   - Release: create and push a tag, for example `git tag v1.0.0 && git push origin v1.0.0`; the workflow publishes the APKs, checksums and `update.json`.
6. **GitHub update commands** (Termux, run in the project directory; authenticate with `gh auth login` or SSH keys, never a token in the command):

```
cd ~/SubNexa
git pull origin main
unzip -o ~/storage/downloads/subnexa-phaseN-update.zip -d .
git status --short
git add -A
git commit -m "Phase N: <summary>"
git push origin main
```

First-time repository setup (the whisper.cpp submodule must be added once):

```
cd ~/SubNexa
git init -b main
git remote add origin git@github.com:OWNER/REPO.git
git submodule add https://github.com/ggml-org/whisper.cpp engine-whisper/third_party/whisper.cpp
git -C engine-whisper/third_party/whisper.cpp checkout <PINNED_TAG>
git add -A
git commit -m "Initial SubNexa project"
git push -u origin main
```

(The agent must replace `<PINNED_TAG>` with the exact tag it used and confirm the submodule URL against the whisper.cpp project's current location.)
