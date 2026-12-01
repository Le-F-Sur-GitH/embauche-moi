package io.github.lefsurgith.target.feature.search.results

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.lefsurgith.target.core.data.repository.CampaignRepository
import io.github.lefsurgith.target.core.data.repository.KeptCompany
import io.github.lefsurgith.target.core.data.repository.SearchRepository
import io.github.lefsurgith.target.core.data.repository.SearchRunInfo
import io.github.lefsurgith.target.core.data.repository.SwipeRepository
import io.github.lefsurgith.target.core.data.search.ScoringEstimate
import io.github.lefsurgith.target.core.model.campaign.Campaign
import io.github.lefsurgith.target.core.model.campaign.CampaignStatus
import io.github.lefsurgith.target.core.model.company.RejectionReason
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ResultsUiState(
    val loading: Boolean = true,
    val campaign: Campaign? = null,
    val run: SearchRunInfo? = null,
    val kept: List<KeptCompany> = emptyList(),
    val rejections: Map<RejectionReason, Int> = emptyMap(),
    val message: String? = null,
    val estimate: ScoringEstimate? = null,
    /** Scored companies that did not reach the sorting deck, best score first. */
    val scored: List<io.github.lefsurgith.target.core.data.repository.SwipeCard> = emptyList(),
    /** Companies waiting in the sorting deck. */
    val proposed: Int = 0,
) {
    val canSearch: Boolean get() = campaign?.status == CampaignStatus.READY
}

@HiltViewModel
class CampaignResultsViewModel @Inject constructor(
    campaigns: CampaignRepository,
    private val search: SearchRepository,
    private val swipe: SwipeRepository,
    savedState: SavedStateHandle,
) : ViewModel() {

    private val campaignId: Long = checkNotNull(savedState.get<Long>("campaignId")) { "campaignId argument missing" }
    private val message = MutableStateFlow<String?>(null)
    private val estimate = MutableStateFlow<ScoringEstimate?>(null)

    val state: StateFlow<ResultsUiState> = combine(
        campaigns.campaign(campaignId),
        search.run(campaignId),
        search.kept(campaignId),
        search.rejectionCounts(campaignId),
        combine(message, estimate, swipe.scoredNotProposed(campaignId), swipe.proposedCount(campaignId)) { m, e, s, p ->
            Extra(m, e, s, p)
        },
    ) { campaign, run, kept, rejections, extra ->
        ResultsUiState(
            false, campaign, run, kept, rejections, extra.message, extra.estimate, extra.scored, extra.proposed,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ResultsUiState())

    fun start() {
        viewModelScope.launch {
            runCatching { search.start(campaignId) }
                .onSuccess { message.value = "Recherche lancée. Vous pouvez quitter l'application." }
                .onFailure { message.value = "La campagne doit être prête pour lancer une recherche." }
        }
    }

    fun cancel() {
        viewModelScope.launch {
            search.cancel(campaignId)
            message.value = "Recherche arrêtée."
        }
    }

    /** Cost forecast shown before scoring. */
    fun loadEstimate() {
        viewModelScope.launch { estimate.value = runCatching { swipe.estimate(campaignId) }.getOrNull() }
    }

    fun startScoring() {
        swipe.startScoring(campaignId)
        message.value = "Notation lancée. Une notification annoncera les entreprises prêtes à trier."
    }

    /** The user's decision: this scored company goes to the sorting deck anyway. */
    fun proposeAnyway(siren: String) {
        viewModelScope.launch {
            swipe.proposeAnyway(campaignId, siren)
            message.value = "Ajoutée au tri."
        }
    }

    fun consumeMessage() = message.update { null }

    private data class Extra(
        val message: String?,
        val estimate: ScoringEstimate?,
        val scored: List<io.github.lefsurgith.target.core.data.repository.SwipeCard>,
        val proposed: Int,
    )
}
