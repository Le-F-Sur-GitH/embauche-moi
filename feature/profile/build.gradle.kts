plugins {
    alias(libs.plugins.target.android.feature)
}

dependencies {
    implementation(projects.core.data)
    implementation(libs.androidx.activity.compose)
}
