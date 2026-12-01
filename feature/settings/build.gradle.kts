plugins {
    alias(libs.plugins.target.android.feature)
}

dependencies {
    implementation(projects.core.data)

    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(projects.core.database)
    testImplementation(libs.androidx.room.runtime)
}
