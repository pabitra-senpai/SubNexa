package com.subnexa.app.feature.about

/** One third-party component shown in About. */
data class LicenseEntry(
    val name: String,
    val license: String,
    val notice: String
)

/** Attribution list for every third-party component shipped in the APK. */
object ThirdPartyLicenses {
    val entries: List<LicenseEntry> = listOf(
        LicenseEntry(
            name = "whisper.cpp",
            license = "MIT License",
            notice = "Copyright (c) Georgi Gerganov and contributors. " +
                "On-device speech recognition. https://github.com/ggml-org/whisper.cpp"
        ),
        LicenseEntry(
            name = "OpenAI Whisper model weights",
            license = "MIT License",
            notice = "Copyright (c) OpenAI. Model weights are downloaded only when you ask for them."
        ),
        LicenseEntry(
            name = "AndroidX Media3",
            license = "Apache License 2.0",
            notice = "Video playback and media extraction. https://developer.android.com/media/media3"
        ),
        LicenseEntry(
            name = "Jetpack Compose",
            license = "Apache License 2.0",
            notice = "User interface toolkit. https://developer.android.com/jetpack/compose"
        ),
        LicenseEntry(
            name = "Room, DataStore, WorkManager, Hilt",
            license = "Apache License 2.0",
            notice = "Local database, preferences, background work and dependency injection."
        ),
        LicenseEntry(
            name = "OkHttp",
            license = "Apache License 2.0",
            notice = "HTTP client used only for model downloads and update checks. https://square.github.io/okhttp/"
        ),
        LicenseEntry(
            name = "Kotlin, kotlinx.coroutines, kotlinx.serialization",
            license = "Apache License 2.0",
            notice = "Programming language and runtime libraries. https://kotlinlang.org"
        )
    )
}
