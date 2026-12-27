import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

// API keys live in local.properties (never commit that file):
//   MAPS_API_KEY=AIza...
//   ADMOB_APP_ID=ca-app-pub-...~...
//   ADMOB_BANNER_UNIT_ID=ca-app-pub-.../...
//   GIVEAWAY_REDEEM_URL=https://script.google.com/macros/s/.../exec
// Ads: see USE_TEST_ADS below. With it off, ADMOB_APP_ID and ADMOB_BANNER_UNIT_ID default to KL Travel's live
// AdMob IDs and can be overridden in local.properties.
val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
val mapsKey: String = localProps.getProperty("MAPS_API_KEY", "")
// 4.1.1: AdMob approved the account (Nov 6, 2026), so real ads are back on. Set USE_TEST_ADS = true to go back to
// Google's test ads (then the test IDs are always used, whatever local.properties says).
val USE_TEST_ADS = false
val ADMOB_LIVE_APP_ID = "ca-app-pub-6145060231218214~1651310743"          // KL Travel (AdMob)
val ADMOB_LIVE_BANNER_UNIT_ID = "ca-app-pub-6145060231218214/8274830359"  // "KL Travel Banner"
val ADMOB_TEST_APP_ID = "ca-app-pub-3940256099942544~3347511713"          // Google's sample app ID
val ADMOB_TEST_BANNER_UNIT_ID = "ca-app-pub-3940256099942544/9214589741"  // Google's adaptive-banner test unit
val admobAppId: String = if (USE_TEST_ADS) ADMOB_TEST_APP_ID else localProps.getProperty("ADMOB_APP_ID", ADMOB_LIVE_APP_ID)
val admobBannerUnitId: String = if (USE_TEST_ADS) ADMOB_TEST_BANNER_UNIT_ID else localProps.getProperty("ADMOB_BANNER_UNIT_ID", ADMOB_LIVE_BANNER_UNIT_ID)
val giveawayRedeemUrl: String = localProps.getProperty("GIVEAWAY_REDEEM_URL", "")

// Play Store upload signing -- the real KL Travel upload key, required for "release" (the .aab Play
// accepts) and "small" (the hand-out APK). Since 3.4.1 Play only accepts the 2026 upload key
// (SHA-1 05:96:2B:...:7F:2F, see play-signing/USE-NEW-UPLOAD-KEY.txt); the old kltravel-upload.jks is retired.
// Lives in keystore.properties (never commit that file, or the .jks itself):
//   storeFile=signing/kltravel-upload-2026.jks
//   storePassword=...
//   keyAlias=kltravel-upload
//   keyPassword=...
// Both are backed up outside the repo -- ask for the backup if they're ever missing locally. There is
// deliberately no fallback to the debug key: a "release" build signed with the wrong key is useless
// (Play rejects it), so a missing keystore.properties fails the build loudly instead of shipping a
// bundle nobody can upload.
val keystorePropsFile = rootProject.file("keystore.properties")
val playUploadSigning: Properties? = if (keystorePropsFile.exists()) {
    Properties().apply { keystorePropsFile.inputStream().use { load(it) } }
} else null

android {
    // 5.3.1: the lifecycle library that came with Compose 2025.10 ships a LiveData lint check that crashes on AGP 8.7's
    // lint (IncompatibleClassChangeError). KL Travel has no LiveData, so the check has nothing to look at anyway.
    lint { disable += "NullSafeMutableLiveData" }
    namespace = "com.kl.travel"
    compileSdk = 36
    // Used only to extract native debug symbols for the Play bundle (no C/C++ code of our own).
    ndkVersion = "27.0.12077973"

    defaultConfig {
        applicationId = "com.kl.travel"
        minSdk = 26
        targetSdk = 36
        // One number to bump per change; also update CHANGELOG.md (a unit test checks they match).
        val appVersion = "5.17.3"
        versionCode = appVersion.split(".").let { it[0].toInt() * 10000 + it[1].toInt() * 100 + it[2].toInt() }
        versionName = appVersion
        // Phones only (skips x86 emulators). The receipt-reading model is big per CPU type.
        ndk { abiFilters += listOf("arm64-v8a") }   // 64-bit phones only (every phone since ~2019): keeps the APK small enough to download on mobile data
        manifestPlaceholders["MAPS_API_KEY"] = mapsKey
        buildConfigField("String", "MAPS_API_KEY", "\"$mapsKey\"")
        manifestPlaceholders["ADMOB_APP_ID"] = admobAppId
        buildConfigField("String", "ADMOB_BANNER_UNIT_ID", "\"$admobBannerUnitId\"")
        buildConfigField("String", "ADMOB_APP_ID", "\"$admobAppId\"")
        buildConfigField("boolean", "USE_TEST_ADS", "$USE_TEST_ADS")
        buildConfigField("String", "ADMOB_LIVE_APP_ID", "\"$ADMOB_LIVE_APP_ID\"")
        buildConfigField("String", "ADMOB_LIVE_BANNER_UNIT_ID", "\"$ADMOB_LIVE_BANNER_UNIT_ID\"")
        buildConfigField("String", "GIVEAWAY_REDEEM_URL", "\"$giveawayRedeemUrl\"")
        // The KL Travel sheet-template version the Planner (trip entry) half writes rows for.
        buildConfigField("String", "TEMPLATE_VERSION", "\"3.0\"")
    }

    signingConfigs {
        if (playUploadSigning != null) {
            create("playUpload") {
                storeFile = rootProject.file(playUploadSigning.getProperty("storeFile"))
                storePassword = playUploadSigning.getProperty("storePassword")
                keyAlias = playUploadSigning.getProperty("keyAlias")
                keyPassword = playUploadSigning.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        // The build we hand out: shrunk (R8) so the download is small. Since 3.4.2 it is signed with the same
        // 2026 upload key as the Play build (it used to use the debug key), so it can't install over a copy
        // signed with the old debug key: uninstall that first (make a Backup in Settings before you do).
        create("small") {
            initWith(getByName("release"))
            isMinifyEnabled = true
            isShrinkResources = true
            // 5.2.1: same R8 rules as the Play build. initWith() copies "release" before its block below sets them,
            // so this build used to shrink without the optimizing rules -- and debug-only code (Clear sheet) survived.
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (playUploadSigning != null) signingConfig = signingConfigs.getByName("playUpload")
            matchingFallbacks += listOf("release")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Native debug symbols: AGP puts them inside the .aab (BUNDLE-METADATA/com.android.tools.build.debugsymbols)
            // when a library ships them. Our only native libraries (ML Kit OCR, androidx graphics) come from Google
            // already stripped, so AGP finds nothing to extract; the nativeDebugSymbolsZip task below packs the
            // libraries' own symbol tables into native-debug-symbols.zip for upload in Play Console instead.
            // Needs the NDK named in ndkVersion.
            ndk { debugSymbolLevel = "FULL" }
            // The Play Store upload build. No fallback to the debug key: without keystore.properties
            // (and signing/kltravel-upload-2026.jks) this must fail, not silently produce a bundle signed
            // with the wrong key that Play would reject anyway.
            // Only attach the key when it exists. The check that FAILS a Play release build without it now
            // runs when a release/bundle task is actually about to execute (see the taskGraph hook below),
            // not while Gradle is merely configuring the project -- otherwise debug builds, unit tests and the
            // hand-out ("small") build all broke on any machine without the upload key.
            if (playUploadSigning != null) signingConfig = signingConfigs.getByName("playUpload")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    // Compress the native libraries inside the APK so the download is smaller.
    packaging {
        jniLibs { useLegacyPackaging = true }
        // android-mail / android-activation (Planner's email import) ship duplicate license files.
        resources {
            excludes += setOf("META-INF/LICENSE*", "META-INF/NOTICE*", "META-INF/DEPENDENCIES", "META-INF/*.md", "META-INF/INDEX.LIST")
        }
    }
    testOptions { unitTests.isIncludeAndroidResources = true; unitTests.isReturnDefaultValues = true }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

// Robolectric + Compose UI tests slow down when many test classes share one JVM (the Planner UI flows hit
// AppNotIdleException late in a full run, yet pass alone), so every test class gets a fresh JVM.
tasks.withType<Test>().configureEach {
    forkEvery = 1
    // Store screenshots (test/.../shots/StoreScreenshots.kt) run only when -Pshots=DIR is given.
    (project.findProperty("shots") as String?)?.let { systemProperty("shots", it) }
}

// Unit tests run against the debug build only. The release/small variants can't run the Compose UI tests
// (their test activity is declared only in the debug manifest), so `./gradlew test` used to report those as
// failures every time. Same code, so nothing is lost by skipping them.
tasks.matching { it.name == "testReleaseUnitTest" || it.name == "testSmallUnitTest" }.configureEach { enabled = false }

// Still no fallback to the debug key for the Play upload build: building the release variant without
// keystore.properties (and signing/kltravel-upload-2026.jks) fails loudly, at the moment that task is requested.
gradle.taskGraph.whenReady {
    val wantsPlayRelease = allTasks.any { it.project == project && it.name in setOf(
        "bundleRelease", "assembleRelease", "packageRelease", "packageReleaseBundle", "assembleSmall", "packageSmall") }
    if (wantsPlayRelease && playUploadSigning == null) throw GradleException(
        "Missing keystore.properties (and signing/kltravel-upload-2026.jks) -- release and small builds " +
        "must be signed with the 2026 KL Travel upload key, not built without one. " +
        "Restore both from the play-signing backup before running bundleRelease."
    )
}

// native-debug-symbols.zip for Play Console (App bundle explorer > Downloads > Native debug symbols).
// The prebuilt .so files keep their dynamic symbol table (exported function names), which is all the
// symbol data their makers publish. Only the ABIs shipped in the bundle (ndk.abiFilters) are included.
val nativeDebugSymbolsZip by tasks.registering(Zip::class) {
    val abis = android.defaultConfig.ndk.abiFilters
    from(layout.buildDirectory.dir("intermediates/merged_native_libs/release/mergeReleaseNativeLibs/out/lib")) {
        include(abis.map { "$it/*.so" })
    }
    destinationDirectory.set(layout.buildDirectory.dir("outputs/native-debug-symbols/release"))
    archiveFileName.set("native-debug-symbols.zip")
    dependsOn("mergeReleaseNativeLibs")
}
tasks.matching { it.name == "bundleRelease" }.configureEach { finalizedBy(nativeDebugSymbolsZip) }

dependencies {
    implementation(project(":shared"))
    val composeBom = platform("androidx.compose:compose-bom:2025.10.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")

    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")

    implementation("androidx.work:work-runtime-ktx:2.9.1")

    // On-device receipt text recognition (model is bundled, so it works with no signal).
    implementation("com.google.mlkit:text-recognition:16.0.1")
    implementation("androidx.exifinterface:exifinterface:1.3.7")

    implementation("com.google.maps.android:maps-compose:6.2.1")
    implementation("com.google.android.gms:play-services-maps:19.0.0")
    implementation("com.google.android.gms:play-services-location:21.3.0")

    // Free/Pro: AdMob banner ads for the free tier, Play Billing for the one-time $5 Pro unlock.
    implementation("com.google.android.gms:play-services-ads:24.6.0")
    // Google's consent SDK (UMP): the EU/UK/Swiss ad-consent form AdMob requires before ads are requested there.
    implementation("com.google.android.ump:user-messaging-platform:4.0.0")
    implementation("com.android.billingclient:billing-ktx:8.0.0")

    // KL Planner half (trip entry, email import, Google sign-in for the Sheets API):
    implementation("androidx.security:security-crypto:1.1.0-alpha06")      // encrypted storage for keys and mail passwords
    implementation("com.sun.mail:android-mail:1.6.7")                      // IMAP email import
    implementation("com.sun.mail:android-activation:1.6.7")
    implementation("com.google.android.gms:play-services-auth:21.6.0")     // Google sign-in (Sheets/Drive/Gmail scopes)

    debugImplementation("androidx.compose.ui:ui-tooling")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("androidx.test.ext:junit:1.2.1")
    testImplementation("androidx.test:core:1.6.1")
    testImplementation("com.icegreen:greenmail:1.6.15")                    // fake IMAP server for the email-import tests
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.8.1")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    testImplementation("org.json:json:20240303")   // real org.json for JVM tests (the Android stub is empty)
}

// Google Play forbids self-updating apps, so the Play bundle drops the install permissions.
if (gradle.startParameter.taskNames.any { it.substringAfterLast(':').startsWith("bundle", ignoreCase = true) }) {
    android.sourceSets.getByName("release").manifest.srcFile("play-manifest.xml")
}
