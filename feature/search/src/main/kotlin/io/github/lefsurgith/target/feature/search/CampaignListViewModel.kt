package io.github.lefsurgith.target.feature.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.lefsurgith.target.core.data.repository.CampaignRepository
import io.github.lefsurgith.target.core.data.repository.SearchRepository
import io.github.lefsurgith.target.core.data.repository.SearchRunInfo
import io.github.lefsurgith.target.core.model.campaign.Campaign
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
    /** One-shot navigation to a freshly created campaign. */
    val openCampaign: Long? = null,
)

@HiltViewModel
class CampaignListViewModel @Inject constructor(private val repository: CampaignRepository, search: SearchRepository) :
    ViewModel() {

    private val navigation = MutableStateFlow<Long?>(null)

    val state: StateFlow<CampaignListUiState> = combine(repository.campaigns, search.runs, navigation) {
            campaigns,
            runs,
            open,
        ->
        CampaignListUiState(loading = false, campaigns = campaigns, runs = runs, openCampaign = open)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CampaignListUiState())

    fun create(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch { navigation.value = repository.create(trimmed) }
    }

    fun consumeNavigation() = navigation.update { null }
}
