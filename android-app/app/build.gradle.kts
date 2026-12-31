import org.gradle.api.tasks.testing.Test

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.slesdrafts.slengine"
    compileSdk = 35

    defaultConfig {
        applicationId = "io.github.articuno227.draftcue"
        minSdk = 26
        targetSdk = 35
        // Every CI run gets a higher version code, so a new APK installs cleanly over the old one.
        versionCode = (System.getenv("SLES_VERSION") ?: System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()
        // 32-bit Intel phones do not exist any more; x86_64 stays for Chromebooks and the emulator test.
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64") }
        // Frost releases have a deliberate 1.x name; CI's integer versionCode still increases independently.
        versionName = rootProject.file("version-name.txt").readText().trim().also {
            require(Regex("""\d+\.\d+""").matches(it)) { "Expected a major.minor Frost version" }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            // Assemble unsigned; the owner-preview job signs only with the private Frost key.
        }
        debug {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
    }

    testOptions {
        // JVM unit tests: android.jar stubs return defaults instead of throwing.
        unitTests.isReturnDefaultValues = true
        // Screenshot tests (Robolectric) need the real resources and fonts.
        unitTests.isIncludeAndroidResources = true
    }
    packaging {
        // Direct download instead of the Play Store: compressed libraries halve the APK.
        jniLibs.useLegacyPackaging = true
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

// The full JVM lane balances exact whole classes and individual methods.
// Unlisted classes and methods still run in debug-rest; an explicitly assigned
// class owns all its tests, including future methods. Release is never filtered.
providers.gradleProperty("frostJvmShard").orNull?.let { shard ->
    val shardedGroups = setOf("debug-hud-a", "debug-hud-b", "debug-hud-c", "debug-hud-d")
    require(shard == "debug-rest" || shard in shardedGroups) { "Unknown JVM shard: $shard" }
    val qualified = Regex("[A-Za-z_][A-Za-z0-9_]*(\\.[A-Za-z_][A-Za-z0-9_]*)+")
    val plan = rootProject.file("ci/jvm-shards.txt").readLines()
        .map { it.substringBefore('#').trim() }.filter { it.isNotEmpty() }
        .map { line ->
            val columns = line.split(Regex("\\s+"))
            require(columns.size == 3 && columns[0] in shardedGroups &&
                columns[1] in setOf("class", "method") && qualified.matches(columns[2]) &&
                (columns[1] != "method" || columns[2].count { it == '.' } >= 2)) {
                "Invalid JVM shard entry: $line"
            }
            Triple(columns[0], columns[1], columns[2])
        }
    require(plan.map { it.third }.distinct().size == plan.size)
    val assignedClasses = plan.filter { it.second == "class" }.map { it.third }.toSet()
    require(plan.none { it.second == "method" && it.third.substringBeforeLast('.') in assignedClasses })
    require(shardedGroups.all { group -> plan.any { it.first == group } })
    tasks.withType<Test>().configureEach {
        if (name == "testDebugUnitTest") {
            filter {
                if (shard == "debug-rest") plan.forEach { excludeTestsMatching(it.third) }
                else plan.filter { it.first == shard }.forEach { includeTestsMatching(it.third) }
                setFailOnNoMatchingTests(true)
            }
        }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.activity:activity-compose:1.9.3")

    implementation(platform("androidx.compose:compose-bom:2024.10.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.material3:material3")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("com.google.mlkit:text-recognition:16.0.1")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation(platform("androidx.compose:compose-bom:2024.10.01"))
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
