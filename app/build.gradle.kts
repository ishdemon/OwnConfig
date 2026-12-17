plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "com.ishdemon.ownconfig"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.ishdemon.ownconfig"
        minSdk = 24
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        val fetchEndpoint = providers.gradleProperty("ownConfigFetchEndpoint")
        val encryptionKey = providers.gradleProperty("ownConfigEncryptionKey")
        buildConfigField("String", "OWN_CONFIG_FETCH_ENDPOINT", "\"${fetchEndpoint.get()}\"")
        buildConfigField("String", "OWN_CONFIG_ENCRYPTION_KEY", "\"${encryptionKey.get()}\"")
    }
    buildFeatures { buildConfig = true }

    buildTypes {
        release {
            optimization {
                enable = false
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.core.ktx)
    implementation(libs.material)
    implementation(project(":own-config"))
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
}
