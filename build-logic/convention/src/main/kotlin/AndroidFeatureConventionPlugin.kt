import io.github.lefsurgith.target.buildlogic.lib
import io.github.lefsurgith.target.buildlogic.libs
import org.gradle.api.Plugin
import org.gradle.api.Project

/**
 * A feature module: Android library + Compose + Hilt + typed navigation.
 * Features depend on core modules only, never on each other.
 */
class AndroidFeatureConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            pluginManager.apply("target.android.library")
            pluginManager.apply("target.android.compose")
            pluginManager.apply("target.hilt")
            pluginManager.apply("org.jetbrains.kotlin.plugin.serialization")

            dependencies.apply {
                add("implementation", project(":core:model"))
                add("implementation", project(":core:designsystem"))
                add("implementation", libs.lib("androidx-navigation-compose"))
                add("implementation", libs.lib("androidx-hilt-navigation-compose"))
                add("implementation", libs.lib("androidx-lifecycle-runtime-compose"))
                add("implementation", libs.lib("androidx-lifecycle-viewmodel-compose"))
                add("implementation", libs.lib("kotlinx-serialization-json"))
            }
        }
    }
}
