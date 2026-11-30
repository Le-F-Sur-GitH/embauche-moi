package io.github.lefsurgith.target.buildlogic

import org.gradle.api.JavaVersion
import org.gradle.api.Project
import org.gradle.api.tasks.testing.Test
import org.gradle.kotlin.dsl.withType
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

internal val JAVA_VERSION = JavaVersion.VERSION_17

/** Shared Kotlin compiler settings for Android and JVM modules. */
internal fun Project.configureKotlinCompiler() {
    tasks.withType<KotlinCompile>().configureEach {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }
}

/** Unit test stack shared by every module. */
internal fun Project.addUnitTestDependencies() {
    dependencies.add("testImplementation", libs.lib("junit4"))
    dependencies.add("testImplementation", libs.lib("truth"))
    dependencies.add("testImplementation", libs.lib("kotlinx-coroutines-test"))
    dependencies.add("testImplementation", libs.lib("turbine"))
    // Placeholder feature modules have no tests yet; an empty test task is not an error.
    tasks.withType<Test>().configureEach { failOnNoDiscoveredTests.set(false) }
}
