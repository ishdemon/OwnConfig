import org.gradle.api.publish.maven.MavenPublication

plugins {
    alias(libs.plugins.android.library)
    `maven-publish`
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
    publishing {
        singleVariant("release") {
            withSourcesJar()
        }
    }
}

group = "com.ishdemon.ownconfig"
version = providers.gradleProperty("ownConfigVersion").orElse("0.1.0-SNAPSHOT").get()

publishing {
    publications {
        register<MavenPublication>("release") {
            groupId = "com.ishdemon.ownconfig"
            artifactId = "own-config"
            version = providers.gradleProperty("ownConfigVersion").orElse("0.1.0-SNAPSHOT").get()
            afterEvaluate {
                from(components["release"])
            }
        }
    }
    repositories {
        maven {
            name = "GitHubPackages"
            val githubRepository = providers.environmentVariable("GITHUB_REPOSITORY")
                .orElse(providers.gradleProperty("githubRepository"))
                .orElse("OWNER/REPOSITORY")
            url = uri("https://maven.pkg.github.com/${githubRepository.get()}")
            credentials {
                username = providers.environmentVariable("GITHUB_ACTOR").orNull ?: ""
                password = providers.environmentVariable("GITHUB_TOKEN").orNull ?: ""
            }
        }
    }
}

dependencies {
    implementation(libs.androidx.annotation)
}
