import org.gradle.api.tasks.testing.Test

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.monkey453qw.duckmail"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.monkey453qw.duckmail"
        minSdk = 31
        targetSdk = 34
        versionCode = 2
        versionName = "1.0.1"
    }

    signingConfigs {
        create("release") {
            storeFile = rootProject.file("keystore/duckmail-release.p12")
            storePassword = "duckmail-release-2026"
            keyAlias = "duckmail"
            keyPassword = "duckmail-release-2026"
            storeType = "pkcs12"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            isShrinkResources = false
            signingConfig = signingConfigs.getByName("release")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
}

tasks.withType<Test>().configureEach {
    // Robolectric fetches its android-all jar at test runtime; repo1.maven.org rate-limits
    // GitHub runners (HTTP 429), so point it at Google's Maven Central mirror.
    systemProperty("robolectric.dependency.repo.id", "gcs")
    systemProperty("robolectric.dependency.repo.url", "https://maven-central.storage-download.googleapis.com/maven2/")
}

dependencies {
    // The app itself uses framework APIs only (plus the Kotlin standard library).
    // Robolectric is test-only and is not packaged into the APK.
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.12.2")
}
