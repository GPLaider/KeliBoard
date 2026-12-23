import java.security.MessageDigest
import com.android.build.api.variant.ApplicationVariant
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    kotlin("android")
    kotlin("plugin.serialization") version "2.3.20"
    kotlin("plugin.compose") version "2.3.20"
}

android {
    compileSdk = 36

    defaultConfig {
        applicationId = "io.github.gplaider.keliboard"
        minSdk = 21
        targetSdk = 36
        versionCode = 4070
        versionName = "4.0.7"
        ndk {
            abiFilters.clear()
            abiFilters.addAll(listOf("armeabi-v7a", "arm64-v8a", "x86", "x86_64"))
        }
        proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = false
            isDebuggable = false
            isJniDebuggable = false
        }
        create("nouserlib") { // same as release, but does not allow the user to provide a library
            isMinifyEnabled = true
            isShrinkResources = false
            isDebuggable = false
            isJniDebuggable = false
        }
        debug {
            // "normal" debug has minify for smaller APK to fit the GitHub 25 MB limit when zipped
            // and for better performance in case users want to install a debug APK
            isMinifyEnabled = true
            isJniDebuggable = false
            applicationIdSuffix = ".debug"
        }
        create("runTests") { // build variant for running tests on CI that skips tests known to fail
            isMinifyEnabled = false
            isJniDebuggable = false
        }
        create("debugNoMinify") { // for faster builds in IDE
            isDebuggable = true
            isMinifyEnabled = false
            isJniDebuggable = false
            signingConfig = signingConfigs.getByName("debug")
            applicationIdSuffix = ".debug"
        }
        create("smoke") { // isolated install for device tests; never replaces a user's keyboard
            initWith(getByName("debugNoMinify"))
            applicationIdSuffix = ".smoke"
            matchingFallbacks += "debugNoMinify"
        }

        androidComponents.onVariants { variant: ApplicationVariant ->
            if (variant.buildType == "debug") {
                // got a little too big for GitHub after some dependency upgrades, so we remove the largest dictionary
                variant.androidResources.ignoreAssetsPatterns = listOf("main_ro.dict")
                variant.proguardFiles = emptyList()
                //noinspection ProguardAndroidTxtUsage we intentionally use the "normal" file here
                variant.proguardFiles.add(project.layout.buildDirectory.file(project.buildFile.parent + "/dontoptimize.pro"))
                variant.proguardFiles.add(project.layout.buildDirectory.file(project.buildFile.parent + "/proguard-rules.pro"))
            }
            variant.outputs.forEach { output ->
                if (output is com.android.build.api.variant.impl.VariantOutputImpl) {
                    output.outputFileName = "KeliBoard_${defaultConfig.versionName}-${variant.buildType}.apk"
                }
            }
        }
    }

    buildFeatures {
        viewBinding = true
        buildConfig = true
        compose = true
    }

    externalNativeBuild {
        ndkBuild {
            path = File("src/main/jni/Android.mk")
        }
    }
    ndkVersion = "28.0.13004108"

    packaging {
        jniLibs {
            // shrinks APK by 3 MB, zipped size unchanged
            useLegacyPackaging = true
        }
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlin {
        target {
            compilerOptions {
                jvmTarget.set(JvmTarget.JVM_17)
            }
        }
    }

    // see https://github.com/HeliBorg/HeliBoard/issues/477
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    namespace = "helium314.keyboard.latin"
    lint {
        abortOnError = true
    }
}

repositories {
    exclusiveContent {
        forRepository {
            ivy {
                name = "sherpaOnnxReleases"
                url = uri("https://github.com/k2-fsa/sherpa-onnx/releases/download")
                patternLayout { artifact("v[revision]/[artifact]-[revision].[ext]") }
                metadataSources { artifact() }
            }
        }
        filter { includeModule("org.k2fsa", "sherpa-onnx-static-link-onnxruntime") }
    }
}

// Resolve the exact runtime files lazily. Never depend on a manually populated directory.
val voiceInputs = configurations.create("voiceInputs") {
    isCanBeConsumed = false
    isTransitive = false
}
val voiceHashes = file("voice-deps.sha256").readLines().associate {
    it.substringAfter("  ") to it.substringBefore("  ")
}
fun Configuration.verifiedFiles(hashes: Map<String, String>) = elements.map { inputs ->
    val archives = inputs.map { it.asFile }
    check(archives.map { it.name }.toSet() == hashes.keys) { "Unexpected voice inputs" }
    archives.forEach { archive ->
        val digest = MessageDigest.getInstance("SHA-256")
        archive.inputStream().buffered().use { stream ->
            val buffer = ByteArray(65536)
            while (true) {
                val count = stream.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        val actual = digest.digest().joinToString("") { "%02x".format(it) }
        check(actual == hashes.getValue(archive.name)) { "Checksum mismatch for ${archive.name}" }
    }
    archives
}

dependencies {
    add(voiceInputs.name, "org.k2fsa:sherpa-onnx-static-link-onnxruntime:2.0.3@aar")
    add(voiceInputs.name, "org.apache.commons:commons-compress:1.28.0@jar")
    add(voiceInputs.name, "commons-io:commons-io:2.20.0@jar")
    add(voiceInputs.name, "org.apache.commons:commons-lang3:3.18.0@jar")
    add(voiceInputs.name, "commons-codec:commons-codec:1.19.0@jar")
    implementation(files(voiceInputs.verifiedFiles(voiceHashes)))

    // androidx
    implementation("androidx.core:core-ktx:1.17.0") // 1.18.0 requires minSdk 23
    implementation("androidx.recyclerview:recyclerview:1.4.0")
    implementation("androidx.autofill:autofill:1.3.0")
    implementation("androidx.viewpager2:viewpager2:1.1.0")

    // kotlin
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.11.0")

    // compose
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.5")
    // newer than 2025.11.01 contains androidx.compose.material:material-android:1.10.0, which requires minSdk 23
    // maybe it's possible to use tools:overrideLibrary="androidx.compose.material" as it's not used explicitly, but probably this is just going to crash
    implementation(platform("androidx.compose:compose-bom:2025.11.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")
    "debugNoMinifyImplementation"("androidx.compose.ui:ui-tooling")
    implementation("androidx.navigation:navigation-compose:2.9.8")
    implementation("sh.calvin.reorderable:reorderable:3.1.0") // for easier re-ordering
    implementation("com.github.skydoves:colorpicker-compose:1.1.3") // for user-defined colors

    // test
    testImplementation(kotlin("test"))
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.mockito:mockito-core:5.23.0")
    testImplementation("org.robolectric:robolectric:4.16.1")
    testImplementation("androidx.test:runner:1.7.0")
    testImplementation("androidx.test:core:1.7.0")
}

tasks.withType<Test>().configureEach {
    // Robolectric keeps several Android SDK sandboxes in the same test JVM.
    maxHeapSize = "1536m"

    // A live check must never reuse an offline test result or vice versa.
    val liveLinks = providers.environmentVariable("KELIBOARD_LIVE_LINKS").orElse("0").get()
    inputs.property("liveLinks", liveLinks)
    environment("KELIBOARD_LIVE_LINKS", liveLinks)
    if (liveLinks == "1") outputs.upToDateWhen { false }
}
