import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "app.subtext"
    val play = providers.gradleProperty("playStore").orNull == "true"
    compileSdk = if (play) 36 else 35
    buildFeatures { buildConfig = true }
    if (play) sourceSets.getByName("release").manifest.srcFile("src/play/AndroidManifest.xml")
    defaultConfig {
        applicationId = "app.subtext"
        minSdk = 26
        targetSdk = if (play) 36 else 34
        buildConfigField("boolean", "PLAY_STORE", play.toString())
        versionCode = System.getenv("VERSION_CODE")?.toInt() ?: 36   // CI passes 1000 + its run number
        versionName = "5.5"
    }
    // The release key stays off GitHub. keystore.properties holds storeFile, storePassword, keyAlias and keyPassword.
    // Without it, release builds are signed with your local debug key.
    val keyFile = rootProject.file("keystore.properties")
    val keys = Properties().apply { if (keyFile.exists()) keyFile.inputStream().use { load(it) } }
    signingConfigs {
        if (keyFile.exists()) create("release") {
            storeFile = rootProject.file(keys.getProperty("storeFile"))
            storePassword = keys.getProperty("storePassword")
            keyAlias = keys.getProperty("keyAlias")
            keyPassword = keys.getProperty("keyPassword")
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName(if (keyFile.exists()) "release" else "debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    lint { abortOnError = false }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        // Every simulated Android version loads its own copy of the dictionary.
        unitTests.all { it.maxHeapSize = "2g"; it.systemProperty("robolectric.dependency.repo.url", "https://maven-central.storage-download.googleapis.com/maven2") }
    }
}
dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.16")
    testImplementation("org.json:json:20240303")
}
