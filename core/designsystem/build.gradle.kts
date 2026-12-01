plugins {
    alias(libs.plugins.target.android.library)
    alias(libs.plugins.target.android.compose)
}

dependencies {
    api(libs.androidx.compose.material.icons.core)
    implementation(projects.core.model)
}
