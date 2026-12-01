plugins {
    alias(libs.plugins.target.android.library)
    alias(libs.plugins.target.hilt)
    alias(libs.plugins.kotlin.serialization)
}

dependencies {
    api(projects.core.model)
    api(projects.core.ai)
    api(projects.core.datastore)
    implementation(projects.core.database)
    api(projects.core.network)
    implementation(projects.core.documents)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.timber)

    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.room.runtime)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.ext.junit)
}
