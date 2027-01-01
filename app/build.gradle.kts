plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "io.github.otnansirk.nontoon"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "io.github.otnansirk.nontoon"
        minSdk = 26
        targetSdk = 36
        // Bump both together for each release; tag = v<versionName>
        versionCode = 7
        versionName = "0.4.1"
        // GitHub repo used by the in-app update check (phase 5)
        buildConfigField("String", "UPDATE_REPO", "\"otnansirk/nontoon\"")
    }

    // Release signing comes from CI secrets (never committed). Without them the release APK stays unsigned.
    val keystorePath = System.getenv("NONTOON_KEYSTORE")
    signingConfigs {
        if (keystorePath != null) create("release") {
            storeFile = file(keystorePath)
            storePassword = System.getenv("NONTOON_KEYSTORE_PASSWORD")
            keyAlias = System.getenv("NONTOON_KEY_ALIAS")
            keyPassword = System.getenv("NONTOON_KEY_PASSWORD")
        }
    }

    buildTypes {
        release {
            signingConfigs.findByName("release")?.let { signingConfig = it }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        debug {
            applicationIdSuffix = ".debug"
            // CI test build of an extractor bump (rolling "test-build" pre-release): signed with the release key so
            // each week's test APK installs over the last one. Local debug builds keep the debug key.
            if (System.getenv("NONTOON_SIGN_DEBUG") == "1") signingConfigs.findByName("release")?.let { signingConfig = it }
        }
    }

    compileOptions {
        // The extractor is built for Java 25; desugaring covers the java.time / stream APIs on old HUs
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests.isReturnDefaultValues = true // android.util.Log etc. are no-ops in JVM tests
    }

    packaging {
        resources.excludes += setOf("/META-INF/{AL2.0,LGPL2.1}", "META-INF/versions/9/OSGI-INF/MANIFEST.MF")
    }
}

dependencies {
    coreLibraryDesugaring(libs.desugar.jdk.libs)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)

    implementation(libs.media3.exoplayer)
    implementation(libs.media3.session)
    implementation(libs.media3.ui)
    implementation(libs.media3.hls)
    implementation(libs.media3.dash) // SABR: segments fed through a generated DASH manifest
    implementation(libs.media3.okhttp)

    implementation(libs.pipepipe.extractor)
    implementation(libs.okhttp)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)

    testImplementation(libs.junit)
    testImplementation(libs.org.json)
}

// Live extractor checks only when asked: ./gradlew :app:testDebugUnitTest -Pnetwork=true
tasks.withType<Test>().configureEach {
    systemProperty("nontoon.network", providers.gradleProperty("network").getOrElse("false"))
    testLogging { showStandardStreams = true }
}
