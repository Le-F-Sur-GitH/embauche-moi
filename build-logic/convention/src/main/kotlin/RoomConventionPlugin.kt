import androidx.room.gradle.RoomExtension
import com.android.build.api.dsl.LibraryExtension
import io.github.lefsurgith.target.buildlogic.lib
import io.github.lefsurgith.target.buildlogic.libs
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure

class RoomConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            pluginManager.apply("androidx.room")
            pluginManager.apply("com.google.devtools.ksp")

            extensions.configure<RoomExtension> {
                // Exported schemas are committed: they back migration tests (spec 11.1).
                schemaDirectory("$projectDir/schemas")
            }
            // MigrationTestHelper reads exported schemas from assets, also under Robolectric.
            extensions.configure<LibraryExtension> {
                sourceSets.getByName("test").assets.srcDir("$projectDir/schemas")
            }

            dependencies.apply {
                add("implementation", libs.lib("androidx-room-runtime"))
                add("implementation", libs.lib("androidx-room-ktx"))
                add("ksp", libs.lib("androidx-room-compiler"))
                add("testImplementation", libs.lib("androidx-room-testing"))
            }
        }
    }
}
