import io.github.lefsurgith.target.buildlogic.JAVA_VERSION
import io.github.lefsurgith.target.buildlogic.addUnitTestDependencies
import io.github.lefsurgith.target.buildlogic.configureKotlinCompiler
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.plugins.JavaPluginExtension
import org.gradle.kotlin.dsl.configure

/** Pure Kotlin module (no Android dependency), e.g. `:core:model`. */
class JvmLibraryConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            pluginManager.apply("org.jetbrains.kotlin.jvm")
            pluginManager.apply("com.android.lint")

            extensions.configure<JavaPluginExtension> {
                sourceCompatibility = JAVA_VERSION
                targetCompatibility = JAVA_VERSION
            }
            configureKotlinCompiler()
            addUnitTestDependencies()
        }
    }
}
