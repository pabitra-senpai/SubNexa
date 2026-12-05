# Third-party notices

SubNexa ships the following third-party components. The same list is shown in
the app under **Settings → About and licenses**.

| Component | License | Use |
| --- | --- | --- |
| [whisper.cpp](https://github.com/ggml-org/whisper.cpp) | MIT | On-device speech recognition |
| [OpenAI Whisper model weights](https://github.com/openai/whisper) | MIT | Downloaded only when the user asks for a model |
| [AndroidX Media3](https://developer.android.com/media/media3) | Apache-2.0 | Video playback and media extraction |
| [Jetpack Compose](https://developer.android.com/jetpack/compose) | Apache-2.0 | User interface |
| [Room](https://developer.android.com/training/data-storage/room) | Apache-2.0 | Local project and cue database |
| [DataStore](https://developer.android.com/topic/libraries/architecture/datastore) | Apache-2.0 | Settings and update state |
| [WorkManager](https://developer.android.com/topic/libraries/architecture/workmanager) | Apache-2.0 | Model downloads and daily update checks |
| [Hilt](https://dagger.dev/hilt/) | Apache-2.0 | Dependency injection |
| [OkHttp](https://square.github.io/okhttp/) | Apache-2.0 | Model and update downloads |
| [Kotlin](https://kotlinlang.org), [kotlinx.coroutines](https://github.com/Kotlin/kotlinx.coroutines), [kotlinx.serialization](https://github.com/Kotlin/kotlinx.serialization) | Apache-2.0 | Language and runtime libraries |

The full license texts are distributed with each upstream project. whisper.cpp
is pinned to v1.9.6 (`96ec4d9823e9d0211944172da35f9f29134af990`). Whisper model
files are downloaded from the URLs recorded in `models.json` and verified by
size and SHA-256 before use.
