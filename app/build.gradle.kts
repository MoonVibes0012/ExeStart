plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.onisonge.exestart"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.onisonge.exestart"
        minSdk = 26
        targetSdk = 35
        versionCode = 2
        versionName = "0.2.0-revB"
        ndk { abiFilters += listOf("arm64-v8a") }
    }

    // native lib (libexestart_jni.so) dibangun Rust: native/rust (cargo build,
    // target aarch64-linux-android) → app/src/main/jniLibs/arm64-v8a/ — lihat CI
    // step "Build native (Rust)". CMake legacy dipindah ke native/legacy/ (rev A).

    buildTypes {
        debug { }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    packaging { jniLibs { useLegacyPackaging = true } }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.4")
    implementation("com.google.android.material:material:1.12.0")
    testImplementation("junit:junit:4.13.2")
}
