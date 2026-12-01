package io.github.lefsurgith.target.feature.search.results

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.lefsurgith.target.core.data.repository.CampaignRepository
import io.github.lefsurgith.target.core.data.repository.KeptCompany
import io.github.lefsurgith.target.core.data.repository.SearchRepository
import io.github.lefsurgith.target.core.data.repository.SearchRunInfo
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
) {
    val canSearch: Boolean get() = campaign?.status == CampaignStatus.READY
}

@HiltViewModel
class CampaignResultsViewModel @Inject constructor(
    campaigns: CampaignRepository,
    private val search: SearchRepository,
    savedState: SavedStateHandle,
) : ViewModel() {

    private val campaignId: Long = checkNotNull(savedState.get<Long>("campaignId")) { "campaignId argument missing" }
    private val message = MutableStateFlow<String?>(null)

    val state: StateFlow<ResultsUiState> = combine(
        campaigns.campaign(campaignId),
        search.run(campaignId),
        search.kept(campaignId),
        search.rejectionCounts(campaignId),
        message,
    ) { campaign, run, kept, rejections, msg ->
        ResultsUiState(false, campaign, run, kept, rejections, msg)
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

    fun consumeMessage() = message.update { null }
}
