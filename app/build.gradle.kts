plugins {
    alias(libs.plugins.target.android.application)
    alias(libs.plugins.target.android.compose)
    alias(libs.plugins.target.hilt)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "io.github.lefsurgith.target"

    defaultConfig {
        applicationId = "io.github.lefsurgith.target"
        versionCode = 1
        versionName = "0.1.0"
    }

    buildFeatures {
        buildConfig = true
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            // No signing config is committed: release signing is configured locally (see README).
        }
    }
}

dependencies {
    implementation(projects.core.model)
    implementation(projects.core.designsystem)
    implementation(projects.core.database)
    implementation(projects.core.data)

    implementation(projects.feature.profile)
    implementation(projects.feature.search)
    implementation(projects.feature.swipe)
    implementation(projects.feature.letters)
    implementation(projects.feature.outbox)
    implementation(projects.feature.tracking)
    implementation(projects.feature.settings)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.hilt.navigation.compose)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.timber)
    implementation(libs.androidx.hilt.work)
    implementation(libs.androidx.work.runtime.ktx)

    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.ext.junit)
}
