package io.github.lefsurgith.target.feature.search

import io.github.lefsurgith.target.core.data.mail.MailAccountRepository
import io.github.lefsurgith.target.core.data.repository.AiConfigRepository
import io.github.lefsurgith.target.core.data.repository.CvRepository
import io.github.lefsurgith.target.core.data.repository.ProfileRepository
import io.github.lefsurgith.target.core.model.ai.LlmTask
import io.github.lefsurgith.target.core.model.cv.CvParseState
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/** What is still missing before applying: profile, CV, AI, mailbox. */
class SetupChecklist @Inject constructor(
    profiles: ProfileRepository,
    cvs: CvRepository,
    ai: AiConfigRepository,
    mail: MailAccountRepository,
) {
    val steps: Flow<List<SetupStep>> =
        combine(profiles.profile, cvs.documents, ai.assignments, mail.accounts) {
                profile,
                docs,
                assignments,
                accounts,
            ->
            val needed = listOf(LlmTask.SCORING, LlmTask.SCORING_REVIEW, LlmTask.LETTER_WRITE, LlmTask.LETTER_CHECK)
            listOf(
                SetupStep(
                    "Complète ton profil",
                    "Nom, téléphone, e-mail, ville",
                    profile.isComplete,
                    SetupTarget.PROFILE,
                ),
                SetupStep(
                    "Ajoute ton CV",
                    "La base de toutes tes lettres",
                    docs.any { it.parseState == CvParseState.VALIDATED },
                    SetupTarget.PROFILE,
                ),
                SetupStep(
                    "Choisis une IA",
                    "Une clé et un modèle par tâche",
                    needed.all { it in assignments },
                    SetupTarget.SETTINGS,
                ),
                SetupStep(
                    "Relie ta boîte mail",
                    "Pour envoyer tes candidatures",
                    accounts.any { it.verifiedAtEpochMillis != null },
                    SetupTarget.OUTBOX,
                ),
            )
        }
}
