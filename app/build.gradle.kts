plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "it.radiosdr"
    compileSdk = 36
    ndkVersion = "27.2.12479018"

    defaultConfig {
        applicationId = "it.radiosdr"
        minSdk = 28
        targetSdk = 35
        versionCode = 8
        versionName = "4.4-fase4"
        ndk { abiFilters += listOf("arm64-v8a") }
        externalNativeBuild { cmake { arguments += listOf("-DANDROID_STL=c++_shared") } }
    }

    // La chiave di firma NON è nel repository: mettila in keystore/radiosdr.jks (vedi README).
    // Senza chiave l'APK viene firmato con la chiave di debug e non si installa sopra le versioni ufficiali.
    val ks = rootProject.file("keystore/radiosdr.jks")
    signingConfigs {
        if (ks.exists()) create("release") {
            storeFile = ks
            storePassword = (project.findProperty("RADIOSDR_STORE_PASSWORD") as String?) ?: "radiosdr"
            keyAlias = "radiosdr"
            keyPassword = (project.findProperty("RADIOSDR_KEY_PASSWORD") as String?) ?: "radiosdr"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = if (ks.exists()) signingConfigs.getByName("release") else signingConfigs.getByName("debug")
        }
        debug { if (ks.exists()) signingConfig = signingConfigs.getByName("release") }
    }

    externalNativeBuild { cmake { path = file("src/main/cpp/CMakeLists.txt"); version = "3.22.1" } }
    buildFeatures { compose = true; prefab = true }
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all {
                // libreria nativa finta compilata per il PC (app/src/test/native, vedi docs/screenshot.sh)
                it.systemProperty("java.library.path", file("build/demo-native").absolutePath)
                it.systemProperty("radiosdr.shots", file("build/screens").absolutePath)
                it.maxHeapSize = "3g"
                // Robolectric: immagine di Android scaricata da Gradle e usata offline
                it.systemProperty("robolectric.offline", "true")
                it.systemProperty("robolectric.dependency.dir", file("build/robolectric-deps").absolutePath)
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }
    packaging {
        jniLibs { useLegacyPackaging = true }  // rtl_433 va estratto per poter essere eseguito
        dex { useLegacyPackaging = true }      // dex compressi: APK più piccolo
    }
}

dependencies {
    val bom = platform("androidx.compose:compose-bom:2025.12.00")
    implementation(bom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.12.4")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.4")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("com.google.oboe:oboe:1.10.0")
    implementation("org.osmdroid:osmdroid-android:6.1.20")
    implementation("com.github.davidmoten:predict4java:1.3.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    // screenshot dell'interfaccia vera sul PC (Robolectric + grafica nativa), usati per video e manuale
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.test:core-ktx:1.6.1")
    testImplementation(bom)
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

