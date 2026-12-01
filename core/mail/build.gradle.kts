plugins {
    alias(libs.plugins.target.android.library)
    alias(libs.plugins.target.hilt)
}

android {
    defaultConfig {
        consumerProguardFiles("consumer-rules.pro")
    }
    packaging {
        resources.excludes += setOf("META-INF/LICENSE.md", "META-INF/NOTICE.md")
    }
}

dependencies {
    api(projects.core.model)
    implementation(libs.angus.mail)
    implementation(libs.angus.activation)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.greenmail)
}
