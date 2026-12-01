package io.github.lefsurgith.target.core.ai

/** French, user-facing explanation of an AI failure. Never includes keys or prompt content. */
fun AiFailure.userMessage(): String = when (this) {
    is AiFailure.NotConfigured -> "$message Configurez-le dans Paramètres."

    is AiFailure.InvalidOutput ->
        "Le modèle ${model.model} a renvoyé deux fois une réponse inexploitable. Réessayez ou changez de modèle."

    is AiFailure.Provider -> providerMessage(model.provider.displayName, model.model, error)
}

private fun providerMessage(provider: String, model: String, error: LlmError): String = when (error) {
    LlmError.Unauthorized -> "Clé API refusée par $provider. Vérifiez-la dans Paramètres."

    is LlmError.RateLimited -> "Limite de requêtes atteinte chez $provider. Réessayez plus tard."

    LlmError.QuotaExhausted ->
        "$provider refuse : plus de crédit, ou facturation non activée sur le compte de cette clé. " +
            "Vérifiez la facturation chez $provider (pour Gemini : Google AI Studio, rubrique facturation), " +
            "puis relancez."

    is LlmError.ServerError -> "$provider est indisponible (erreur ${error.status}). Réessayez plus tard."

    is LlmError.Network -> "Pas de connexion à $provider. Vérifiez le réseau."

    is LlmError.InvalidRequest if error.status == 404 ->
        "Le modèle « $model » n'existe plus chez $provider. Choisissez-en un autre dans Paramètres, " +
            "rubrique Modèle par tâche."

    is LlmError.InvalidRequest ->
        "Requête refusée par $provider (erreur ${error.status}). Vérifiez le nom du modèle « $model »."

    LlmError.Refused -> "Le modèle a refusé de répondre."

    LlmError.Truncated -> "Réponse coupée : le document est trop long pour ce modèle."

    LlmError.EmptyResponse -> "Le modèle n'a renvoyé aucune réponse."
}
