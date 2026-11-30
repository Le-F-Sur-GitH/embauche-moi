import com.android.build.api.dsl.LibraryExtension
import io.github.lefsurgith.target.buildlogic.JAVA_VERSION
import io.github.lefsurgith.target.buildlogic.addUnitTestDependencies
import io.github.lefsurgith.target.buildlogic.configureKotlinCompiler
import io.github.lefsurgith.target.buildlogic.defaultNamespace
import io.github.lefsurgith.target.buildlogic.int
import io.github.lefsurgith.target.buildlogic.libs
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure

class AndroidLibraryConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            pluginManager.apply("com.android.library")

            extensions.configure<LibraryExtension> {
                namespace = defaultNamespace()
                compileSdk = libs.int("compileSdk")
                compileSdkMinor = libs.int("compileSdkMinor")
                defaultConfig {
                    minSdk = libs.int("minSdk")
                    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
                }
                compileOptions {
                    sourceCompatibility = JAVA_VERSION
                    targetCompatibility = JAVA_VERSION
                }
                testOptions {
                    unitTests.isIncludeAndroidResources = true
                }
                lint {
                    abortOnError = true
                    lintConfig = rootProject.file("config/lint/lint.xml")
                }
            }
            configureKotlinCompiler()
            addUnitTestDependencies()
        }
    }
}
