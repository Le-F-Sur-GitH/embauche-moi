import java.util.Properties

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
        versionCode = 11
        versionName = "1.7.0"
    }

    // Release signing from an untracked keystore.properties (see README); unsigned without it.
    val keystoreFile = rootProject.file("keystore.properties")
    val signing = if (keystoreFile.exists()) {
        val props = Properties().apply { keystoreFile.inputStream().use { load(it) } }
        signingConfigs.create("release") {
            storeFile = file(props.getProperty("storeFile"))
            storePassword = props.getProperty("storePassword")
            keyAlias = props.getProperty("keyAlias")
            keyPassword = props.getProperty("keyPassword")
        }
    } else {
        null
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
            signing?.let { signingConfig = it }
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
    implementation(libs.androidx.core.splashscreen)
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
