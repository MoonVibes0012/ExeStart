import java.util.Base64

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val betaKeystoreB64: String? = System.getenv("EXESTART_KEYSTORE_BASE64")

android {
    namespace = "com.onisonge.exestart"
    compileSdk = 35

    // BH-92: AGP 8 menonaktifkan pembuatan BuildConfig secara default; MainActivity
    // (BH-76) membaca BuildConfig.VERSION_NAME / VERSION_CODE, jadi fitur ini wajib
    // diaktifkan agar `:app:compileDebugKotlin` tidak gagal "Unresolved reference".
    buildFeatures {
        buildConfig = true
    }

    signingConfigs {
        create("beta") {
            if (!betaKeystoreB64.isNullOrBlank()) {
                val keystoreFile = File(layout.buildDirectory.asFile.get(), "exestart-beta.jks")
                keystoreFile.writeBytes(Base64.getDecoder().decode(betaKeystoreB64))
                storeFile = keystoreFile
                storePassword = System.getenv().getOrDefault("EXESTART_KEYSTORE_PASSWORD", "android")
                keyAlias = System.getenv().getOrDefault("EXESTART_KEY_ALIAS", "exestart")
                keyPassword = System.getenv().getOrDefault("EXESTART_KEY_PASSWORD", "android")
            }
        }
    }

    defaultConfig {
        applicationId = "com.onisonge.exestart"
        minSdk = 26
        targetSdk = 35
        // BH-62: 4 -> 5 agar guard storage/private workdir aktif dan marker
        // ekstraksi aset tidak memakai layout lama dari instalasi sebelumnya.
        // BH-72: 5 -> 6 karena BH-68 mengubah staging (prune aset basi +
        // salin idempoten); marker .synced (BH-34) harus memicu ekstraksi ulang.
        // BH-114..117: 7 -> 8 dengan profile hardware universal, compat Linux,
        // anti-loop lapis 1, dan runtime scanner; marker .synced tetap sama.
        versionCode = 8
        versionName = "0.2.4-beta.1"
        ndk { abiFilters += listOf("arm64-v8a") }
    }

    // native lib (libexestart_jni.so) dibangun Rust: native/rust (cargo build,
    // target aarch64-linux-android) → app/src/main/jniLibs/arm64-v8a/ — lihat CI
    // step "Build native (Rust)". CMake legacy dipindah ke native/legacy/ (rev A).

    buildTypes {
        debug {
            // Beta trial tetap debuggable agar log Wine/PE dapat dilihat; artifact
            // rilis bertanda -beta di GitHub Pre-release, bukan produksi Play Store.
        }
        release {
            // Tanpa rahasia CI, jatuh ke debug signing supaya APK beta bisa di-sideload.
            // Dengan EXESTART_KEYSTORE_* di GitHub Secrets, rilis memakai kunci konsisten
            // yang mengurangi peringatan "unknown developer" Play Protect dibanding debug key.
            signingConfig = if (betaKeystoreB64.isNullOrBlank())
                signingConfigs.getByName("debug")
            else
                signingConfigs.getByName("beta")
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
