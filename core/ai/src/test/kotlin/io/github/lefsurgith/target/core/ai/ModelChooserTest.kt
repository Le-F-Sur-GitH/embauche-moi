package io.github.lefsurgith.target.core.ai

import com.google.common.truth.Truth.assertThat
import io.github.lefsurgith.target.core.model.ai.AiProviderId
import io.github.lefsurgith.target.core.model.ai.LlmTask
import org.junit.Test

class ModelChooserTest {

    /** What a Gemini key listed in December 2026. */
    private val listed = listOf(
        "gemini-2.5-flash", "gemini-2.5-flash-image", "gemini-2.5-flash-lite", "gemini-2.5-flash-preview-tts",
        "gemini-3-flash-preview", "gemini-3-pro-image", "gemini-3.1-flash-lite", "gemini-3.1-pro-preview",
        "gemini-3.5-flash", "gemini-3.5-flash-lite", "gemini-3.5-transcribe", "gemini-3.6-flash", "gemini-3.7-flash",
        "gemini-3.8-flash", "gemini-3.8-flash-tts", "gemma-4-31b-it",
    )

    @Test
    fun `newest stable flash writes, another model checks, the light one sorts replies`() {
        val chosen = ModelChooser.choose(AiProviderId.GEMINI, listed)
        assertThat(chosen[LlmTask.SCORING]).isEqualTo("gemini-3.8-flash")
        assertThat(chosen[LlmTask.LETTER_WRITE]).isEqualTo("gemini-3.8-flash")
        assertThat(chosen[LlmTask.SCORING_REVIEW]).isEqualTo("gemini-3.7-flash")
        assertThat(chosen[LlmTask.LETTER_CHECK]).isEqualTo("gemini-3.7-flash")
        assertThat(chosen[LlmTask.REPLY_CLASSIFY]).isEqualTo("gemini-3.5-flash-lite")
        assertThat(chosen.values.none { "tts" in it || "image" in it || "transcribe" in it }).isTrue()
    }

    @Test
    fun `a retired model gets the newest replacement`() {
        assertThat(ModelChooser.replacement(AiProviderId.GEMINI, listed - "gemini-3.8-flash", LlmTask.SCORING))
            .isEqualTo("gemini-3.7-flash")
    }
}
