import org.gradle.api.tasks.testing.Test

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Release signing material is never stored in this repository. CI decodes the keystore
// from protected GitHub Actions secrets and passes these environment variables; local
// builds without them produce an unsigned release APK.
val signingStorePath: String? = System.getenv("DUCKMAIL_KEYSTORE_PATH")?.takeIf { it.isNotBlank() }
val signingStorePassword: String? = System.getenv("DUCKMAIL_KEYSTORE_PASSWORD")
val signingKeyAlias: String? = System.getenv("DUCKMAIL_KEY_ALIAS")?.takeIf { it.isNotBlank() }
val signingKeyPassword: String? = System.getenv("DUCKMAIL_KEY_PASSWORD")
val signingFile = signingStorePath?.let { file(it) }?.takeIf { it.exists() }
val hasReleaseSigning = signingFile != null && signingStorePassword != null &&
    signingKeyAlias != null && signingKeyPassword != null

android {
    namespace = "com.monkey453qw.duckmail"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.monkey453qw.duckmail"
        minSdk = 31
        targetSdk = 34
        versionCode = 4
        versionName = "1.2.0"
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = signingFile
                storePassword = signingStorePassword
                keyAlias = signingKeyAlias
                keyPassword = signingKeyPassword
                storeType = "pkcs12"
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            isShrinkResources = false
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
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
        checkReleaseBuilds = true
        abortOnError = true
        warningsAsErrors = false
        // The app targets SDK 34 on purpose; newer-SDK advisories are not build blockers.
        disable += setOf("OldTargetApi", "GradleDependency", "AndroidGradlePluginVersion")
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

// A signed release is required for anything that will be published.
tasks.matching { it.name == "assembleRelease" || it.name == "bundleRelease" }.configureEach {
    doFirst {
        if (!hasReleaseSigning) {
            throw GradleException(
                "Release signing is not configured. Set DUCKMAIL_KEYSTORE_PATH, " +
                    "DUCKMAIL_KEYSTORE_PASSWORD, DUCKMAIL_KEY_ALIAS and DUCKMAIL_KEY_PASSWORD.",
            )
        }
    }
}

dependencies {
    // The app itself uses framework APIs only (plus the Kotlin standard library).
    // Robolectric is test-only and is not packaged into the APK.
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.12.2")
}
