package io.github.lefsurgith.target.feature.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.lefsurgith.target.core.data.mail.MailAccountRepository
import io.github.lefsurgith.target.core.data.repository.AiConfigRepository
import io.github.lefsurgith.target.core.data.repository.CampaignRepository
import io.github.lefsurgith.target.core.data.repository.CvRepository
import io.github.lefsurgith.target.core.data.repository.ProfileRepository
import io.github.lefsurgith.target.core.data.repository.SearchRepository
import io.github.lefsurgith.target.core.data.repository.SearchRunInfo
import io.github.lefsurgith.target.core.model.ai.LlmTask
import io.github.lefsurgith.target.core.model.campaign.Campaign
import io.github.lefsurgith.target.core.model.cv.CvParseState
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CampaignListUiState(
    val loading: Boolean = true,
    val campaigns: List<Campaign> = emptyList(),
    val runs: Map<Long, SearchRunInfo> = emptyMap(),
    /** First-run checklist; hidden once every step is done. */
    val setupSteps: List<SetupStep> = emptyList(),
    /** One-shot navigation to a freshly created campaign. */
    val openCampaign: Long? = null,
)

@HiltViewModel
class CampaignListViewModel @Inject constructor(
    private val repository: CampaignRepository,
    search: SearchRepository,
    profiles: ProfileRepository,
    cvs: CvRepository,
    ai: AiConfigRepository,
    mail: MailAccountRepository,
) : ViewModel() {

    private val setup =
        combine(profiles.profile, cvs.documents, ai.assignments, mail.accounts) {
                profile,
                docs,
                assignments,
                accounts,
            ->
            val needed = listOf(LlmTask.SCORING, LlmTask.SCORING_REVIEW, LlmTask.LETTER_WRITE, LlmTask.LETTER_CHECK)
            listOf(
                SetupStep(
                    "Compléter le profil",
                    "Nom, téléphone, e-mail, ville",
                    profile.isComplete,
                    SetupTarget.PROFILE,
                ),
                SetupStep(
                    "Importer et valider un CV",
                    "Base de toutes les lettres",
                    docs.any { it.parseState == CvParseState.VALIDATED },
                    SetupTarget.PROFILE,
                ),
                SetupStep(
                    "Choisir une IA",
                    "Clé d'un fournisseur et modèle par tâche",
                    needed.all {
                        it in assignments
                    },
                    SetupTarget.SETTINGS,
                ),
                SetupStep(
                    "Ajouter une boîte mail",
                    "Testée avant le premier envoi",
                    accounts.any { it.verifiedAtEpochMillis != null },
                    SetupTarget.OUTBOX,
                ),
            )
        }

    private val navigation = MutableStateFlow<Long?>(null)

    val state: StateFlow<CampaignListUiState> = combine(repository.campaigns, search.runs, navigation, setup) {
            campaigns,
            runs,
            open,
            steps,
        ->
        CampaignListUiState(
            loading = false,
            campaigns = campaigns,
            runs = runs,
            openCampaign = open,
            setupSteps = steps,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CampaignListUiState())

    fun create(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch { navigation.value = repository.create(trimmed) }
    }

    fun consumeNavigation() = navigation.update { null }
}

enum class SetupTarget { PROFILE, SETTINGS, OUTBOX }

data class SetupStep(val title: String, val hint: String, val done: Boolean, val target: SetupTarget)
