import com.android.build.api.dsl.ApplicationExtension
import io.github.lefsurgith.target.buildlogic.JAVA_VERSION
import io.github.lefsurgith.target.buildlogic.addUnitTestDependencies
import io.github.lefsurgith.target.buildlogic.configureKotlinCompiler
import io.github.lefsurgith.target.buildlogic.int
import io.github.lefsurgith.target.buildlogic.libs
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure

class AndroidApplicationConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            pluginManager.apply("com.android.application")

            extensions.configure<ApplicationExtension> {
                compileSdk = libs.int("compileSdk")
                compileSdkMinor = libs.int("compileSdkMinor")
                defaultConfig {
                    minSdk = libs.int("minSdk")
                    targetSdk = libs.int("targetSdk")
                    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
                }
                compileOptions {
                    sourceCompatibility = JAVA_VERSION
                    targetCompatibility = JAVA_VERSION
                }
                testOptions {
                    unitTests.isIncludeAndroidResources = true
                }
                packaging {
                    resources.excludes += setOf(
                        "/META-INF/{AL2.0,LGPL2.1}",
                        "/META-INF/LICENSE*",
                        "/META-INF/NOTICE*",
                        // GraalVM native-image configs and BouncyCastle post-quantum tables: unused on Android.
                        "/META-INF/native-image/**",
                        "/org/bouncycastle/pqc/**",
                    )
                }
                lint {
                    abortOnError = true
                    checkDependencies = true
                    lintConfig = rootProject.file("config/lint/lint.xml")
                }
            }
            configureKotlinCompiler()
            addUnitTestDependencies()
        }
    }
}
