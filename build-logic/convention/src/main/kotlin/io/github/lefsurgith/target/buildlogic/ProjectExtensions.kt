package io.github.lefsurgith.target.buildlogic

import org.gradle.api.Project
import org.gradle.api.artifacts.MinimalExternalModuleDependency
import org.gradle.api.artifacts.VersionCatalog
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.api.provider.Provider
import org.gradle.kotlin.dsl.getByType

internal val Project.libs: VersionCatalog
    get() = extensions.getByType<VersionCatalogsExtension>().named("libs")

internal fun VersionCatalog.lib(alias: String): Provider<MinimalExternalModuleDependency> =
    findLibrary(alias).orElseThrow { IllegalStateException("Missing library '$alias' in libs.versions.toml") }

internal fun VersionCatalog.version(alias: String): String =
    findVersion(alias).orElseThrow { IllegalStateException("Missing version '$alias' in libs.versions.toml") }
        .requiredVersion

internal fun VersionCatalog.int(alias: String): Int = version(alias).toInt()

/** Base namespace shared by every module; module path segments are appended to it. */
internal const val BASE_NAMESPACE = "io.github.lefsurgith.target"

/** `:core:database` -> `io.github.lefsurgith.target.core.database`. */
internal fun Project.defaultNamespace(): String = BASE_NAMESPACE + path.replace(':', '.').replace('-', '_')
