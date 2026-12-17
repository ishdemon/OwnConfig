plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.ishdemon.ownconfig.library"
    compileSdk { version = release(37) }

    defaultConfig {
        minSdk = 24
    }
    buildFeatures { buildConfig = false }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}
dependencies {
    implementation(libs.androidx.annotation)
}
