package io.github.lefsurgith.target.feature.swipe

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.lefsurgith.target.core.data.repository.CampaignRepository
import io.github.lefsurgith.target.core.data.repository.SwipeRepository
import io.github.lefsurgith.target.core.model.campaign.Campaign
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

data class SwipeHomeUiState(val loading: Boolean = true, val campaigns: List<Pair<Campaign, Int>> = emptyList())

@HiltViewModel
class SwipeHomeViewModel @Inject constructor(campaigns: CampaignRepository, swipe: SwipeRepository) : ViewModel() {
    val state: StateFlow<SwipeHomeUiState> = combine(campaigns.campaigns, swipe.proposedCounts) { list, counts ->
        SwipeHomeUiState(false, list.mapNotNull { c -> counts[c.id]?.takeIf { it > 0 }?.let { c to it } })
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SwipeHomeUiState())
}
