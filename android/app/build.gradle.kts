import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Release signing is OPTIONAL and never stored in git:
//  * local:  keystore/keystore.properties (storeFile, storePassword, keyAlias, keyPassword) next to keystore/<file>.jks
//  * CI:     env SHOTSORT_KEYSTORE (path to .jks), SHOTSORT_STORE_PASSWORD, SHOTSORT_KEY_ALIAS, SHOTSORT_KEY_PASSWORD
// Without either, assembleRelease / bundleRelease produce UNSIGNED outputs (sign them yourself).
val keyProps = Properties().apply {
    val f = rootProject.file("keystore/keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
val envStore: String? = System.getenv("SHOTSORT_KEYSTORE")?.takeIf { it.isNotBlank() && file(it).exists() }
val hasSigning = keyProps.isNotEmpty() || envStore != null

android {
    namespace = "com.sorteragent.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.shotsort"
        minSdk = 29
        targetSdk = 36
        versionCode = 200
        versionName = "2.0.0"
    }

    signingConfigs {
        create("release") {
            if (keyProps.isNotEmpty()) {
                storeFile = rootProject.file("keystore/" + keyProps.getProperty("storeFile"))
                storePassword = keyProps.getProperty("storePassword")
                keyAlias = keyProps.getProperty("keyAlias")
                keyPassword = keyProps.getProperty("keyPassword")
            } else if (envStore != null) {
                storeFile = file(envStore)
                storePassword = System.getenv("SHOTSORT_STORE_PASSWORD")
                keyAlias = System.getenv("SHOTSORT_KEY_ALIAS")
                keyPassword = System.getenv("SHOTSORT_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (hasSigning) signingConfig = signingConfigs.getByName("release")
        }
    }
    splits {
        abi {
            isEnable = true
            reset()
            // Modern phones are 64-bit ARM; -Pabis=x86_64 builds an emulator test APK
            include(*((project.findProperty("abis") as String?)?.split(",") ?: listOf("arm64-v8a")).toTypedArray())
            isUniversalApk = false
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { buildConfig = true }
    packaging { resources { excludes += setOf("META-INF/*.kotlin_module", "META-INF/AL2.0", "META-INF/LGPL2.1") } }
    lint { checkReleaseBuilds = false; abortOnError = false }
    testOptions { unitTests.isReturnDefaultValues = true }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.work:work-runtime-ktx:2.9.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.4")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    // Bundled, fully offline models (no download): Latin text recognition + face detection (people photos stay in place)
    implementation("com.google.mlkit:text-recognition:16.0.1")
    implementation("com.google.mlkit:face-detection:16.1.7")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
