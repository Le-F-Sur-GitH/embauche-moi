package io.github.lefsurgith.target.feature.swipe.deck

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.lefsurgith.target.core.data.referential.ReferentialRepository
import io.github.lefsurgith.target.core.data.repository.GroupConflict
import io.github.lefsurgith.target.core.data.repository.SwipeCard
import io.github.lefsurgith.target.core.data.repository.SwipeRepository
import io.github.lefsurgith.target.core.data.repository.SwipeSuggestion
import io.github.lefsurgith.target.core.model.company.DismissReason
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class DeckUiState(
    val loading: Boolean = true,
    val cards: List<SwipeCard> = emptyList(),
    val nafLabels: Map<String, String> = emptyMap(),
    val suggestions: List<SwipeSuggestion> = emptyList(),
    /** Last swipe, for "Annuler". */
    val lastSwiped: String? = null,
    /** Right swipe waiting for confirmation because of another company of the same group. */
    val pendingGroup: Pair<String, GroupConflict>? = null,
    /** Left swipe waiting for its optional reason. */
    val pendingDismiss: String? = null,
)

@HiltViewModel
class SwipeDeckViewModel @Inject constructor(
    private val swipe: SwipeRepository,
    private val referential: ReferentialRepository,
    savedState: SavedStateHandle,
) : ViewModel() {

    val campaignId: Long = checkNotNull(savedState.get<Long>("campaignId"))
    private val local = MutableStateFlow(DeckUiState())

    val state: StateFlow<DeckUiState> = combine(local, swipe.cards(campaignId), swipe.suggestions(campaignId)) {
            l,
            cards,
            suggestions,
        ->
        l.copy(loading = false, cards = cards, suggestions = suggestions)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DeckUiState())

    init {
        viewModelScope.launch {
            val labels = referential.nafSubclasses()
            local.update { it.copy(nafLabels = labels) }
        }
    }

    /** Right swipe (spec 4.1). Asks for confirmation when the group already has a selected company. */
    fun keep(siren: String) {
        viewModelScope.launch {
            val conflict = swipe.groupConflict(siren)
            if (conflict != null) {
                local.update { it.copy(pendingGroup = siren to conflict) }
            } else {
                swipe.select(campaignId, siren)
                local.update { it.copy(lastSwiped = siren) }
            }
        }
    }

    fun confirmGroup() {
        val (siren, _) = local.value.pendingGroup ?: return
        viewModelScope.launch {
            swipe.select(campaignId, siren)
            local.update { it.copy(pendingGroup = null, lastSwiped = siren) }
        }
    }

    fun cancelGroup() = local.update { it.copy(pendingGroup = null) }

    fun reject(siren: String) = local.update { it.copy(pendingDismiss = siren) }

    fun confirmReject(reason: DismissReason?) {
        val siren = local.value.pendingDismiss ?: return
        viewModelScope.launch {
            swipe.dismiss(campaignId, siren, reason)
            local.update { it.copy(pendingDismiss = null, lastSwiped = siren) }
        }
    }

    fun cancelReject() = local.update { it.copy(pendingDismiss = null) }

    fun undo() {
        val siren = local.value.lastSwiped ?: return
        viewModelScope.launch {
            swipe.undo(campaignId, siren)
            local.update { it.copy(lastSwiped = null) }
        }
    }

    fun excludeForever(siren: String) {
        viewModelScope.launch {
            swipe.excludeForever(campaignId, siren)
            local.update { it.copy(lastSwiped = null) }
        }
    }

    fun applySuggestion(suggestion: SwipeSuggestion) {
        viewModelScope.launch { swipe.apply(campaignId, suggestion) }
    }
}
