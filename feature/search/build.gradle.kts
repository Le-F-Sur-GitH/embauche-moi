plugins {
    alias(libs.plugins.target.android.feature)
}

dependencies {
    implementation(projects.core.data)
    implementation(libs.androidx.activity.compose)

    testImplementation(projects.core.database)
    testImplementation(projects.core.documents)
    testImplementation(libs.androidx.room.runtime)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.ext.junit)
}
