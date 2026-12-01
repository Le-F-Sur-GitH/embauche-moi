plugins {
    alias(libs.plugins.target.android.library)
    alias(libs.plugins.target.hilt)
    alias(libs.plugins.kotlin.serialization)
}

dependencies {
    api(projects.core.model)
    api(libs.okhttp)
    api(libs.kotlinx.serialization.json)
    implementation(libs.jsoup)

    testImplementation(libs.okhttp.mockwebserver)
}
