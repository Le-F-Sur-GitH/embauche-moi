package io.github.lefsurgith.target.feature.search.company

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.lefsurgith.target.core.data.repository.CompanyDetail
import io.github.lefsurgith.target.core.data.repository.CompanyRepository
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

data class CompanyDetailUiState(val loading: Boolean = true, val detail: CompanyDetail? = null)

@HiltViewModel
class CompanyDetailViewModel @Inject constructor(repository: CompanyRepository, savedState: SavedStateHandle) :
    ViewModel() {
    private val campaignId: Long = checkNotNull(savedState.get<Long>("campaignId"))
    private val siren: String = checkNotNull(savedState.get<String>("siren"))

    val state: StateFlow<CompanyDetailUiState> = repository.detail(campaignId, siren)
        .map { CompanyDetailUiState(loading = false, detail = it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CompanyDetailUiState())
}
