
plugins {
    id("com.android.library")
    id("stealth.android-build-conventions")
    id("stealth.jacoco-conventions")
    kotlin("plugin.serialization")
}

val darkfidBundleAssetsDir =
    objects.directoryProperty().apply {
        set(layout.buildDirectory.dir("generated-darkfid-bundle-assets"))
    }

val syncDarkfidArtifacts =
    tasks.register<Sync>("syncDarkfidArtifacts") {
        group = "build"
        description =
            "Bundles darkfid_exec from root artifacts/darkfid into APK assets."
        into(darkfidBundleAssetsDir)
        into("darkfid") {
            from(rootProject.layout.projectDirectory.dir("artifacts/darkfid"))
            include("**/darkfid_exec")
        }
    }

val mobileFfiJniLibsDir =
    objects.directoryProperty().apply {
        set(layout.buildDirectory.dir("generated-mobile-ffi-jniLibs"))
    }

val embeddedDaemonJniLibsDir =
    objects.directoryProperty().apply {
        set(layout.buildDirectory.dir("generated-embedded-daemon-jniLibs"))
    }

/**
 * Copies an optional `darkfid_exec` into jniLibs as `.so` so Android 10+ can exec it from
 * [android.content.pm.ApplicationInfo.nativeLibraryDir] (see [EmbeddedPackagedExecutable]).
 */
val syncEmbeddedDaemonJniLibs =
    tasks.register<Sync>("syncEmbeddedDaemonJniLibs") {
        group = "build"
        description =
            "Bundles darkfid_exec into jniLibs as libdarkfid_embedded.so."
        into(embeddedDaemonJniLibsDir)
        from(rootProject.layout.projectDirectory.dir("artifacts/darkfid")) {
            include("**/darkfid_exec")
            rename("darkfid_exec", "libdarkfid_embedded.so")
        }
    }

/**
 * Copies `libblackhawk.so` from [artifacts/mobile-ffi] when present
 * (see [scripts/build-darkfi-mobile-ffi-android.sh]).
 */
val syncMobileFfiArtifacts =
    tasks.register<Sync>("syncMobileFfiArtifacts") {
        group = "build"
        description =
            "Bundles libblackhawk.so and libblackhawk_rtc.so from root artifacts/mobile-ffi into merged jniLibs."
        into(mobileFfiJniLibsDir)
        from(rootProject.layout.projectDirectory.dir("artifacts/mobile-ffi/arm64-v8a")) {
            include("libblackhawk.so", "libblackhawk_rtc.so")
            into("arm64-v8a")
        }
        from(rootProject.layout.projectDirectory.dir("artifacts/mobile-ffi/x86_64")) {
            include("libblackhawk.so", "libblackhawk_rtc.so")
            into("x86_64")
        }
    }

androidComponents {
    onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(
            syncDarkfidArtifacts,
        ) { darkfidBundleAssetsDir }
        variant.sources.jniLibs?.addGeneratedSourceDirectory(
            syncMobileFfiArtifacts,
        ) { mobileFfiJniLibsDir }
        variant.sources.jniLibs?.addGeneratedSourceDirectory(
            syncEmbeddedDaemonJniLibs,
        ) { embeddedDaemonJniLibsDir }
    }
}

tasks.configureEach {
    if (name.endsWith("JniLibFolders") && name.startsWith("merge")) {
        dependsOn(syncMobileFfiArtifacts, syncEmbeddedDaemonJniLibs)
    }
}

android {
    namespace = "com.nighthawkapps.lib.android.sdk"

    lint {
        lintConfig = file("lint.xml")
    }

    testOptions {
        unitTests {
            isReturnDefaultValues = true
            isIncludeAndroidResources = true
        }
    }

    defaultConfig {
        consumerProguardFiles("proguard-consumer.txt")
    }

    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
    }

    androidResources {
        noCompress += "darkfid_exec"
    }

    buildFeatures {
        buildConfig = false
    }

    sourceSets {
        getByName("main") {
            jniLibs.directories.add("src/main/jniLibs")
        }
    }
}

dependencies {
    // UniFFI-generated Kotlin bindings (0.31+) use JNA to load `libblackhawk`.
    // `@aar` bundles per-ABI `libjnidispatch.so` (required on Android; plain `jna` jar does not).
    implementation("net.java.dev.jna:jna:${project.property("JNA_VERSION")}@aar")
    implementation(libs.androidx.annotation)
    implementation(libs.androidx.core)
    implementation("androidx.lifecycle:lifecycle-process:${project.property("ANDROIDX_LIFECYCLE_VERSION")}")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:${project.property("ANDROIDX_LIFECYCLE_VERSION")}")
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.google.tink)
    implementation(libs.kotlin.stdlib)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.core)

    implementation(libs.kotlinx.immutable)

    implementation(projects.spackleAndroidLib)
    implementation(libs.androidx.workmanager)
    val serializationJsonVersion = project.property("KOTLINX_SERIALIZABLE_JSON_VERSION")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:$serializationJsonVersion")

    testImplementation("org.json:json:20260522")
    testImplementation(libs.kotlin.test)
    testImplementation(kotlin("test-junit"))
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.16.1")
    val mockitoVersion = project.property("MOCKITO_VERSION")
    testImplementation("org.mockito:mockito-core:$mockitoVersion")
    testImplementation(libs.androidx.test.core)

    androidTestImplementation(libs.bundles.androidx.test)
    androidTestImplementation(libs.kotlin.test)
    androidTestImplementation(libs.kotlinx.coroutines.android)
    androidTestImplementation(kotlin("test-junit"))
}
