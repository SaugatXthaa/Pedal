import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("org.jetbrains.kotlin.multiplatform")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")   // .rigpack / preset JSON
    id("org.jetbrains.compose")
    id("com.android.application")
}

/* Guitar-heads artwork (HeadData.kt) is committed with the exact same base64
 * image data the web app used, so no code generation is needed at build time. */


kotlin {
    androidTarget {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }

    listOf(
        iosX64(),
        iosArm64(),
        iosSimulatorArm64(),
    ).forEach { iosTarget ->
        iosTarget.binaries.framework {
            baseName = "ComposeApp"
            // DYNAMIC framework (default) — the main app binary stays a tiny Swift
            // shell (~1 MB) and all Kotlin/Compose code lives in the embedded
            // Frameworks/ComposeApp.framework, the standard shape every iOS signing
            // tool handles (same layout as Flutter's App.framework / RN pods).
            // The previous isStatic=true produced a 36 MB monolithic executable —
            // a shape free-cert re-signing tools corrupt (silent SIGKILL at first
            // page-in of a bad code page, seconds after the UI appears).
            isStatic = false
        }
        // Framework-free single-binary IPA variant (MetroPulse-<version>-kt.ipa):
        // links the whole app (Kotlin + Compose + Skia) into ONE Mach-O executable
        // driven by the pure-Kotlin UIApplicationMain entry in KotlinMain.kt —
        // no Swift compiler, no Xcode, and crucially NO embedded framework for
        // on-device re-signing tools to corrupt (the v1.9.x diagnostic reports
        // show the kill happens when a corrupted framework code page first
        // executes; a single-binary .app removes that failure path entirely).
        iosTarget.binaries.executable {
            entryPoint = "com.scriptura.metropulse.main"
        }
    }

    /* Full Rig native bridge: C ABI over librigdsp (see native-dsp/ios/). */
    listOf(iosArm64(), iosSimulatorArm64(), iosX64()).forEach { tgt ->
        tgt.compilations.getByName("main") {
            cinterops.create("RigEngineCABI") {
                defFile = project.file("../native-dsp/ios/RigEngineCABI.def")
                // the indexer writes a temp .c in a scratch dir, so header
                // paths must come in ABSOLUTE via -I (def-file-relative
                // include paths do not resolve there)
                compilerOpts("-I" + project.file("../native-dsp/include").absolutePath)
            }
        }
    }

    sourceSets {
        commonMain.dependencies {
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.material3)
            implementation(compose.ui)
            // Tetrad touch UI: IBM Plex Sans fonts bundled as compose resources
            implementation(compose.components.resources)
            implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.9.0")
            // Full Rig: .rigpack / preset / catalog JSON (offline, no keys)
            implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
        }

        androidMain.dependencies {
            implementation("androidx.activity:activity-compose:1.9.2")
            implementation("androidx.core:core-ktx:1.13.1")
            implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.6")
        }

        commonTest.dependencies {
            implementation(kotlin("test"))
        }
    }
}

android {
    namespace = "com.scriptura.metropulse"
    compileSdk = 35
    ndkVersion = "27.2.12479018"


    defaultConfig {
        applicationId = "com.scriptura.metropulse"
        minSdk = 24
        targetSdk = 35
        // CI passes -PappVersionCode=<run number> so every OTA build outranks the last.
        versionCode = (project.findProperty("appVersionCode") as String?)?.toIntOrNull() ?: 1
        // single source of truth: BuildInfo.VERSION_NAME (read from the source file)
        versionName = Regex("VERSION_NAME = \"([0-9.]+)\"")
            .find(file("src/commonMain/kotlin/com/scriptura/metropulse/update/BuildInfo.kt").readText())
            ?.groupValues?.get(1) ?: "1.2.1"
    }

    signingConfigs {
        create("release") {
            /* Stable self-generated key committed to the repo — required so that
             * OTA-installed updates have the same signature as the installed app
             * (a fresh debug key per CI machine would break updating over the top). */
            storeFile = rootProject.file("metropulse-release.keystore")
            storePassword = "metropulse2026"
            keyAlias = "metropulse"
            keyPassword = "metropulse2026"
            // Explicitly enable every scheme: v1 (JAR) signatures keep older
            // Play Protect / package verifiers happy, v2/v3 are required for
            // modern devices and OTA installs over the same key.
            enableV1Signing = true
            enableV2Signing = true
            enableV3Signing = true
        }
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // ── Full Rig native DSP core (C++17, RT-safe) ────────────────────
    externalNativeBuild {
        cmake {
            path = file("../native-dsp/CMakeLists.txt")
            version = "3.22.1"
        }
    }
    defaultConfig {
        externalNativeBuild { cmake { arguments += listOf("-DANDROID_STL=c++_shared") } }
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64") }
    }
}
