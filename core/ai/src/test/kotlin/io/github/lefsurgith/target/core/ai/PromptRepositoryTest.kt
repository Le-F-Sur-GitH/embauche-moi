package io.github.lefsurgith.target.core.ai

import com.google.common.truth.Truth.assertThat
import io.github.lefsurgith.target.core.ai.cv.CvParsingService
import io.github.lefsurgith.target.core.ai.prompt.PromptId
import io.github.lefsurgith.target.core.ai.prompt.PromptRepository
import java.io.File
import kotlinx.serialization.json.jsonArray
import org.junit.Assert.assertThrows
import org.junit.Test

class PromptRepositoryTest {

    /** Reads the real prompt files shipped in the module assets. */
    private val assets = PromptRepository(readAsset = { path ->
        File("src/main/assets/$path").takeIf(File::exists)?.readText()
    })

    @Test
    fun `renders the CV prompt with its schema`() {
        val prompt = assets.render(CvParsingService.PROMPT, mapOf("cv_text" to "Kotlin \$HOME {{not_a_var}}"), 8000)

        assertThat(prompt.user).contains("Kotlin \$HOME {{not_a_var}}")
        assertThat(prompt.system).contains("N'utilise que ce qui est écrit")
        assertThat(prompt.schema!!["required"]!!.jsonArray).hasSize(7)
    }

    @Test
    fun `prompts contain no em dash`() {
        File("src/main/assets/prompts").walkTopDown().filter(File::isFile).forEach { file ->
            assertThat(file.readText()).doesNotContain(EM_DASH)
        }
    }

    @Test
    fun `fails on a missing variable`() {
        val repo = PromptRepository(readAsset = { if (it.endsWith(".json")) null else "Bonjour {{name}}" })
        assertThrows(IllegalStateException::class.java) { repo.render(PromptId("x", 1), emptyMap(), 10) }
    }

    @Test
    fun `fails on a missing prompt file`() {
        val repo = PromptRepository(readAsset = { null })
        assertThrows(IllegalArgumentException::class.java) { repo.render(PromptId("x", 1), emptyMap(), 10) }
    }

    private companion object {
        const val EM_DASH = "\u2014"
    }
}
