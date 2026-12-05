import org.gradle.api.tasks.testing.Test
import org.gradle.api.tasks.testing.logging.TestExceptionFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

val applicationIdValue: String = providers.gradleProperty("subnexa.applicationId").get()
val githubRepoValue: String = providers.gradleProperty("subnexa.githubRepo").get()
val versionNameValue: String = providers.gradleProperty("versionName").orElse("0.1.0").get()
val versionCodeValue: Int = providers.gradleProperty("versionCode").orElse("100").get().toInt()
val keystorePath: String? = System.getenv("KEYSTORE_PATH")

android {
    namespace = "com.subnexa.app"
    compileSdk = libs.versions.compileSdk.get().toInt()
    buildToolsVersion = libs.versions.buildTools.get()
    ndkVersion = libs.versions.ndk.get()

    defaultConfig {
        applicationId = applicationIdValue
        minSdk = libs.versions.minSdk.get().toInt()
        targetSdk = libs.versions.targetSdk.get().toInt()
        versionCode = versionCodeValue
        versionName = versionNameValue
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("String", "GITHUB_REPO", "\"$githubRepoValue\"")
    }

    flavorDimensions += "tier"
    productFlavors {
        create("lite") {
            dimension = "tier"
            ndk { abiFilters += "armeabi-v7a" }
            buildConfigField("String", "VARIANT", "\"lite\"")
            buildConfigField("String", "MAX_MODEL_TIER", "\"base\"")
            buildConfigField("int", "DEFAULT_THREADS", "2")
            buildConfigField("String", "NATIVE_LIB_NAME", "\"subnexa_whisper\"")
            buildConfigField("boolean", "REQUIRES_DOTPROD", "false")
        }
        create("standard") {
            dimension = "tier"
            ndk { abiFilters += "arm64-v8a" }
            buildConfigField("String", "VARIANT", "\"standard\"")
            buildConfigField("String", "MAX_MODEL_TIER", "\"small\"")
            buildConfigField("int", "DEFAULT_THREADS", "4")
            buildConfigField("String", "NATIVE_LIB_NAME", "\"subnexa_whisper\"")
            buildConfigField("boolean", "REQUIRES_DOTPROD", "false")
        }
        create("pro") {
            dimension = "tier"
            ndk { abiFilters += "arm64-v8a" }
            buildConfigField("String", "VARIANT", "\"pro\"")
            buildConfigField("String", "MAX_MODEL_TIER", "\"large-v3-turbo\"")
            buildConfigField("int", "DEFAULT_THREADS", "6")
            buildConfigField("String", "NATIVE_LIB_NAME", "\"subnexa_whisper_pro\"")
            buildConfigField("boolean", "REQUIRES_DOTPROD", "true")
        }
        create("universal") {
            dimension = "tier"
            ndk { abiFilters += listOf("armeabi-v7a", "arm64-v8a") }
            buildConfigField("String", "VARIANT", "\"universal\"")
            buildConfigField("String", "MAX_MODEL_TIER", "\"large-v3-turbo\"")
            buildConfigField("int", "DEFAULT_THREADS", "4")
            buildConfigField("String", "NATIVE_LIB_NAME", "\"subnexa_whisper\"")
            buildConfigField("boolean", "REQUIRES_DOTPROD", "false")
        }
    }

    signingConfigs {
        if (keystorePath != null) {
            create("release") {
                storeFile = file(keystorePath)
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS")
                keyPassword = System.getenv("KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
            isDebuggable = true
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (keystorePath != null) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    ksp {
        arg("room.schemaLocation", "$projectDir/schemas")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlin {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }

    packaging {
        jniLibs {
            useLegacyPackaging = false
        }
        resources {
            excludes += setOf("META-INF/{AL2.0,LGPL2.1}", "META-INF/*.kotlin_module")
        }
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }

    tasks.withType<Test>().configureEach {
        testLogging {
            events("failed", "skipped")
            exceptionFormat = TestExceptionFormat.FULL
            showExceptions = true
            showCauses = true
            showStackTraces = true
            showStandardStreams = true
        }
    }

    lint {
        abortOnError = true
        checkReleaseBuilds = true
    }

}

// AGP 9 removed the legacy applicationVariants API; use the Variant API instead.
androidComponents {
    onVariants { variant ->
        val abi = when (variant.flavorName) {
            "lite" -> "armeabi-v7a"
            "standard", "pro" -> "arm64-v8a"
            else -> "universal"
        }
        val fileName = if (abi == "universal") {
            "SubNexa-$versionNameValue-universal.apk"
        } else {
            "SubNexa-$versionNameValue-${variant.flavorName}-$abi.apk"
        }
        variant.outputs.forEach { output -> output.outputFileName.set(fileName) }
    }
}

dependencies {
    implementation(project(":subtitle-core"))
    implementation(project(":engine-whisper"))

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.animation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.hilt.navigation.compose)
    implementation(libs.androidx.hilt.work)

    implementation(libs.hilt.android)
    ksp(libs.hilt.android.compiler)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.datastore)

    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.ui)
    implementation(libs.androidx.media3.common)
    implementation(libs.androidx.media3.extractor)

    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.androidx.documentfile)

    debugImplementation(libs.androidx.compose.ui.test.manifest)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.mockwebserver)
    testImplementation(libs.androidx.room.testing)
    testImplementation(libs.androidx.work.testing)

    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.hilt.android.testing)
    kspAndroidTest(libs.hilt.android.compiler)
}
