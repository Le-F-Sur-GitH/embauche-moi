package io.github.lefsurgith.target.core.model.ai

import kotlinx.serialization.Serializable

/** Supported AI providers (spec 9.2). Keys belong to the user and are stored encrypted. */
@Serializable
enum class AiProviderId(
    val displayName: String,
    val requiresApiKey: Boolean,
    /** `null` when the base URL is user-provided (Ollama on the LAN). */
    val defaultBaseUrl: String?,
) {
    ANTHROPIC("Anthropic", true, "https://api.anthropic.com"),
    OPENAI("OpenAI", true, "https://api.openai.com/v1"),
    GEMINI("Google Gemini", true, "https://generativelanguage.googleapis.com/v1beta"),
    MISTRAL("Mistral", true, "https://api.mistral.ai/v1"),
    GROQ("Groq", true, "https://api.groq.com/openai/v1"),
    OPENROUTER("OpenRouter", true, "https://openrouter.ai/api/v1"),
    OLLAMA("Ollama (réseau local)", false, null),
}
