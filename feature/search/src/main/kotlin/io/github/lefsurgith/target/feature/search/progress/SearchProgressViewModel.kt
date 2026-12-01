package io.github.lefsurgith.target.feature.search.progress

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.lefsurgith.target.core.data.repository.PipelineProgress
import io.github.lefsurgith.target.core.data.repository.SearchRepository
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class SearchProgressViewModel @Inject constructor(private val search: SearchRepository, savedState: SavedStateHandle) :
    ViewModel() {
    private val campaignId: Long = checkNotNull(savedState.get<Long>("campaignId")) { "campaignId argument missing" }

    val progress: StateFlow<PipelineProgress?> =
        search.pipeline(campaignId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun retry() {
        viewModelScope.launch { runCatching { search.start(campaignId) } }
    }

    fun stop() {
        viewModelScope.launch { search.cancel(campaignId) }
    }
}
