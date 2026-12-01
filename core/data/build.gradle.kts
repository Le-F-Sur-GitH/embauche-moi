plugins {
    alias(libs.plugins.target.android.library)
    alias(libs.plugins.target.hilt)
}

dependencies {
    api(projects.core.model)
    api(projects.core.ai)
    api(projects.core.datastore)
    implementation(projects.core.database)
    implementation(projects.core.documents)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.timber)
}
