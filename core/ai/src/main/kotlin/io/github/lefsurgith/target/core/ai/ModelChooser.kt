package io.github.lefsurgith.target.core.ai

import io.github.lefsurgith.target.core.model.ai.AiProviderId
import io.github.lefsurgith.target.core.model.ai.LlmTask

/**
 * Picks a model per task from what the provider lists, so nobody has to know model names and a
 * retired model is replaced on its own. Newest stable generation first; the checks (score review,
 * letter check) get a different model than the writer, for an independent second look; reply
 * sorting gets the light model.
 */
object ModelChooser {

    /** Models that are not general text models: images, speech, embeddings, live audio... */
    private val SPECIAL = listOf(
        "image", "tts", "transcribe", "embedding", "embed", "live", "audio", "customtools", "aqa", "learnlm",
        "vision", "nano", "robotics", "computer-use", "veo", "imagen",
    )

    fun choose(provider: AiProviderId, models: List<String>): Map<LlmTask, String> {
        val usable = models.map(String::trim).filter { m -> m.isNotEmpty() && SPECIAL.none { it in m.lowercase() } }
        if (usable.isEmpty()) return emptyMap()
        return when (provider) {
            AiProviderId.GEMINI -> gemini(usable)
            else -> LlmTask.entries.associateWith { usable.first() }
        }
    }

    /** Best replacement for one task, when its model disappeared. */
    fun replacement(provider: AiProviderId, models: List<String>, task: LlmTask): String? =
        choose(provider, models)[task]

    private fun gemini(models: List<String>): Map<LlmTask, String> {
        val gemini = models.filter { it.startsWith("gemini-") }.ifEmpty { models }
        val ranked = gemini.sortedWith(compareByDescending<String> { version(it) }.thenBy { unstable(it) })
        val flash = ranked.filter { "flash" in it && "lite" !in it }.sortedBy { unstable(it) }
        val lite = ranked.filter { "flash-lite" in it }.sortedBy { unstable(it) }
        val main = flash.firstOrNull() ?: ranked.first()
        // A different model checks the first one's work.
        val second = flash.firstOrNull { it != main && family(it) != family(main) }
            ?: lite.firstOrNull()
            ?: ranked.firstOrNull { it != main }
            ?: main
        val light = lite.firstOrNull() ?: second
        return LlmTask.entries.associateWith { task ->
            when (task) {
                LlmTask.SCORING_REVIEW, LlmTask.LETTER_CHECK -> second
                LlmTask.REPLY_CLASSIFY -> light
                else -> main
            }
        }
    }

    /** "gemini-3.8-flash" -> 3.8. */
    private fun version(model: String): Double =
        Regex("gemini-(\\d+(?:\\.\\d+)?)").find(model)?.groupValues?.get(1)?.toDoubleOrNull() ?: 0.0

    private fun family(model: String): Double = version(model)

    /** Preview and experimental models come after the stable ones of the same generation. */
    private fun unstable(model: String): Int = if (listOf("preview", "exp", "-0").any { it in model }) 1 else 0
}
