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
    /** Onboarding steps still to do (spec 9.4); empty when the app is ready. */
    val setupSteps: List<String> = emptyList(),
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
            buildList {
                if (!profile.isComplete) add("Compléter le profil (nom, téléphone, e-mail, ville)")
                if (docs.none { it.parseState == CvParseState.VALIDATED }) add("Importer et valider un CV")
                val needed = listOf(LlmTask.SCORING, LlmTask.SCORING_REVIEW, LlmTask.LETTER_WRITE, LlmTask.LETTER_CHECK)
                if (needed.any { it !in assignments }) add("Ajouter une clé IA et choisir les modèles (Paramètres)")
                if (accounts.none {
                        it.verifiedAtEpochMillis != null
                    }
                ) {
                    add("Ajouter une boîte mail testée (onglet Envoi)")
                }
            }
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
