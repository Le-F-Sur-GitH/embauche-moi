plugins {
    alias(libs.plugins.target.android.library)
    alias(libs.plugins.target.hilt)
}

dependencies {
    api(libs.okhttp)
    api(libs.kotlinx.serialization.json)
}
