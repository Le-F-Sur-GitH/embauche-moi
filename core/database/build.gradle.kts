plugins {
    alias(libs.plugins.target.android.library)
    alias(libs.plugins.target.hilt)
    alias(libs.plugins.target.room)
}

android {
    defaultConfig {
        consumerProguardFiles("consumer-rules.pro")
    }
}

dependencies {
    api(projects.core.model)
    implementation(libs.sqlcipher.android)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.timber)

    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.ext.junit)
}
