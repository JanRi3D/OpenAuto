import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
}

// Keep the GPL receiver and its test dependencies out of the standard Android Auto build.
val carPlay = providers.gradleProperty("carplay").orNull == "true"
if (carPlay) layout.buildDirectory.set(layout.projectDirectory.dir("build/carplay"))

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
        versionCode = 17
        versionName = "0.15.0"
        buildConfigField("boolean", "CARPLAY", carPlay.toString())
        if (carPlay) {
            applicationIdSuffix = ".carplay"
            versionNameSuffix = "-carplay"
            externalNativeBuild.cmake.arguments += "-DOPENAUTO_CARPLAY=ON"
        }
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

    bundle.language.enableSplit = false // both in-app languages must be available offline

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
    if (carPlay) {
        sourceSets.getByName("main") {
            java.directories.add("src/carplay/java")
            kotlin.directories.add("src/carplay/java")
            res.directories.add("src/carplay/res")
        }
        sourceSets.getByName("test").java.directories.add("src/carplayTest/java")
        sourceSets.getByName("test").kotlin.directories.add("src/carplayTest/java")
        buildTypes.all {
            sourceSets.getByName(name).manifest.srcFile("src/carplay/AndroidManifest.xml")
            proguardFile("src/carplay/proguard-rules.pro")
        }
        testOptions.unitTests.isReturnDefaultValues = true
    }
    lint {
        abortOnError = true
        // NewApi and MissingPermission stay fatal: they guard the API 16 baseline and runtime permissions.
        disable += listOf(
            "SpUsage",               // text sizes are dp on purpose: head units have no font scaling and fixed layouts
            "RtlHardcoded",          // landscape head-unit UI, English/German, left-to-right only
            "UnusedResources",       // strings are added one stage ahead of the code that uses them
            "DuplicateIncludedIds",  // tile_main and shortcut children are looked up via their parent
            "NestedWeights", "UselessParent", "RelativeOverlap",
            "DiscouragedApi",        // fixed landscape orientation is the point of a head-unit app
            "OldTargetApi", "AndroidGradlePluginVersion", "GradleDependency", "DataExtractionRules"
        )
    }
}

dependencies {
    implementation(libs.bcprov)
    implementation(libs.bctls)
    testImplementation(libs.junit)
    if (carPlay) {
        implementation("org.jetbrains.kotlin:kotlin-stdlib:2.3.21")
        testImplementation("org.robolectric:robolectric:4.18.1")
    }
}
