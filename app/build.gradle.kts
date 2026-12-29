import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "me.ri3d.openauto"
    buildFeatures {
        aidl = true
        buildConfig = true
    }
    compileSdk = 36
    ndkVersion = "23.2.8568313" // the last NDK that still builds for API 16

    defaultConfig {
        applicationId = "me.ri3d.openauto"
        minSdk = 16
        targetSdk = 36
        versionCode = 21
        versionName = "0.19.0-smooth"
        ndk {
            abiFilters += listOf("armeabi-v7a", "arm64-v8a", "x86", "x86_64")
        }
    }

    // src/main/cpp/systls.c: JNI shim over the device's own OpenSSL (no bundled crypto code).
    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    // Release signing: keystore.properties (ignored by git) names the keystore and its passwords.
    // Without it the release build stays unsigned. CI writes the file from repository secrets.
    val keystoreProperties = rootProject.file("keystore.properties")
    signingConfigs {
        if (keystoreProperties.exists()) {
            val props = Properties().apply { keystoreProperties.inputStream().use { load(it) } }
            create("release") {
                storeFile = rootProject.file(props.getProperty("storeFile"))
                storePassword = props.getProperty("storePassword")
                keyAlias = props.getProperty("keyAlias")
                keyPassword = props.getProperty("keyPassword")
            }
        }
    }

    bundle.language.enableSplit = false // every in-app language must be available offline

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        debug {
            // Shrink (not obfuscate) the debug build too: BouncyCastle alone exceeds the single-dex
            // method limit, and minSdk 16 has no native multidex. Unused BC code is removed by R8.
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro", "proguard-debug.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    // Both receivers ship in OpenAuto. Keep the separately licensed sources together.
    sourceSets.getByName("main") {
        java.directories.add("src/carplay/java")
        kotlin.directories.add("src/carplay/java")
        res.directories.add("src/carplay/res")
    }
    sourceSets.getByName("test").java.directories.add("src/carplayTest/java")
    sourceSets.getByName("test").kotlin.directories.add("src/carplayTest/java")
    buildTypes.all { proguardFile("src/carplay/proguard-rules.pro") }
    // Messages of an unused certificate reviewer, and tables that only Kotlin reflection reads.
    packaging.resources.excludes += listOf("org/bouncycastle/**", "kotlin/**", "**/*.kotlin_builtins")
    testOptions.unitTests.isReturnDefaultValues = true
    testOptions.unitTests.isIncludeAndroidResources = true
    lint {
        abortOnError = true
        // NewApi and MissingPermission stay fatal: they guard the API 16 baseline and runtime permissions.
        disable += listOf(
            "SpUsage",               // text sizes are dp on purpose: head units have no font scaling and fixed layouts
            "RtlHardcoded",          // landscape head-unit UI, left-to-right languages only
            "UnusedResources",       // strings are added one stage ahead of the code that uses them
            "NestedWeights", "UselessParent", "RelativeOverlap",
            "DiscouragedApi",        // fixed landscape orientation is the point of a head-unit app
            "OldTargetApi", "AndroidGradlePluginVersion", "GradleDependency", "DataExtractionRules"
        )
    }
}

dependencies {
    implementation(libs.bcprov)
    implementation(libs.bctls)
    implementation(libs.kotlin.stdlib)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
}
