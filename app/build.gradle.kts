plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "be.jitse.rustkiosk"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "be.jitse.rustkiosk"
        minSdk = 26
        targetSdk = 37
        // Op GitHub = het buildnummer (zie .github/workflows/bouw.yml); lokaal gebouwd = 1
        val build = System.getenv("RUST_BUILD")?.toIntOrNull() ?: 1
        versionCode = build
        versionName = if (System.getenv("RUST_BUILD") != null) "build $build" else "eigen build"
    }

    // Vaste sleutel voor de builds op GitHub (zelfde werkwijze als de Rust-launcher):
    // RUST_KEYSTORE wijst naar de sleutel uit het geheim DEBUG_KEYSTORE.
    // Zo heeft elke release dezelfde handtekening en installeert hij over de vorige.
    signingConfigs {
        getByName("debug") {
            val sleutel = System.getenv("RUST_KEYSTORE")?.let { file(it) }
            if (sleutel != null && sleutel.exists() && sleutel.length() > 0) {
                storeFile = sleutel
                storePassword = "android"
                keyAlias = "androiddebugkey"
                keyPassword = "android"
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    implementation(libs.okhttp)
    testImplementation(libs.junit)
}
