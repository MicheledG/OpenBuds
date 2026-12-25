import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.roborazzi)
}

// CI passes configuration as environment variables; a local build falls back
// to local.properties, then to defaults.
val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun conf(name: String): String = System.getenv(name) ?: localProps.getProperty(name) ?: ""

android {
    namespace = "io.github.micheledg.openbuds"
    compileSdk = 37
    defaultConfig {
        applicationId = "io.github.micheledg.openbuds"
        minSdk = 31
        targetSdk = 36
        // The release workflow derives both from the android-vX.Y.Z tag.
        versionCode = conf("OPENBUDS_VERSION_CODE").toIntOrNull() ?: 1
        versionName = conf("OPENBUDS_VERSION_NAME").ifEmpty { "0.0.0" }
    }

    // The release key never enters the repository: the release workflow restores it
    // from secrets (see adr/0005-release-builds-that-never-expire.md). Without it a
    // release build is unsigned.
    val keystore = conf("OPENBUDS_KEYSTORE")
    signingConfigs {
        if (keystore.isNotEmpty()) {
            create("release") {
                storeFile = file(keystore)
                storePassword = conf("OPENBUDS_KEYSTORE_PASSWORD")
                keyAlias = conf("OPENBUDS_KEY_ALIAS")
                keyPassword = conf("OPENBUDS_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            resValue("string", "application_id", "io.github.micheledg.openbuds.debug")
        }
        release {
            // The app icon's shortcuts name the package in XML.
            resValue("string", "application_id", "io.github.micheledg.openbuds")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (keystore.isNotEmpty()) signingConfig = signingConfigs.getByName("release")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
    // The system's per-app language list comes from the values-* folders (adr/0024).
    androidResources {
        generateLocaleConfig = true
    }
    buildFeatures {
        compose = true
        buildConfig = true
        resValues = true
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            // The packet test vectors are shared with the macOS app.
            it.systemProperty("openbuds.testVectors", rootProject.file("../protocol/test-vectors").absolutePath)
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.service)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.glance.appwidget)
    implementation(libs.androidx.glance.material3)
    implementation(libs.kotlinx.coroutines.android)

    implementation(libs.androidx.compose.ui.tooling.preview)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    testImplementation(libs.junit)
    testImplementation(libs.org.json)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(libs.androidx.compose.ui.test.junit4)
}

roborazzi {
    // Screenshots of the app screen, connect sheet and widgets, rendered on the JVM.
    outputDir.set(file("build/outputs/roborazzi"))
}
