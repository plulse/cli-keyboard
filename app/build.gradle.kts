import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// VERSION holds the name (0.1.0). BUILD holds the number Android compares: it only ever goes up.
val name = rootProject.file("VERSION").readText().trim()
val code = rootProject.file("BUILD").readText().trim().toInt()
val signing = Properties().apply {
    val f = rootProject.file("signing.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "local.clikeyboard"
    compileSdk = 36
    buildToolsVersion = "36.0.0"
    defaultConfig {
        applicationId = "local.clikeyboard"
        minSdk = 33
        targetSdk = 36
        versionCode = code
        versionName = name
        // Phones are arm64. Add -Pabi=x86_64 for a virtual phone on a PC.
        ndk { abiFilters += (findProperty("abi") as String?) ?: "arm64-v8a" }
    }
    // The engine for a virtual phone is only used in tests, and is never in a release.
    if (findProperty("abi") == "x86_64") sourceSets["main"].jniLibs.srcDir("../phone/lib")
    signingConfigs {
        if (signing.isNotEmpty()) create("release") {
            storeFile = rootProject.file(signing.getProperty("file"))
            storePassword = signing.getProperty("password")
            keyAlias = signing.getProperty("alias")
            keyPassword = signing.getProperty("password")
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions { unitTests { isIncludeAndroidResources = true } }
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

dependencies {
    implementation("androidx.autofill:autofill:1.3.0") // the look of password manager suggestions
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.18.1")
}

tasks.withType<Test> {
    maxHeapSize = "3g"
    testLogging { showStandardStreams = true; exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
    (findProperty("robolectricRepo") as String?)?.let { systemProperty("robolectric.dependency.repo.url", it) }
}
