package io.github.lefsurgith.target.feature.swipe.sort

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.lefsurgith.target.core.data.repository.CampaignRepository
import io.github.lefsurgith.target.core.data.repository.SwipeCard
import io.github.lefsurgith.target.core.data.repository.SwipeRepository
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class SortFilter(val label: String) {
    ALL("Toutes"),
    TOP("80 et +"),
    GOOD("60 et +"),
    NEAR("À moins de 10 km"),
}

data class SortRow(val campaignId: Long, val card: SwipeCard, val checked: Boolean) {
    val key: String get() = "$campaignId-${card.company.siren}"
}

data class SortUiState(
    val loading: Boolean = true,
    val rows: List<SortRow> = emptyList(),
    val total: Int = 0,
    val filter: SortFilter = SortFilter.ALL,
    /** Checked companies across every filter: what "Postuler" sends to the letter writer. */
    val selected: Int = 0,
    /** Just applied: count shown in the confirmation. */
    val applied: Int? = null,
    /** Campaign of the single-card mode, when there is one. */
    val deckCampaignId: Long? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class SortViewModel @Inject constructor(campaigns: CampaignRepository, private val swipe: SwipeRepository) :
    ViewModel() {

    /** Companies the user unchecked; everything else proposed is checked. */
    private val unchecked = MutableStateFlow<Set<String>>(emptySet())
    private val filter = MutableStateFlow(SortFilter.ALL)
    private val applied = MutableStateFlow<Int?>(null)

    private val cards = campaigns.campaigns.flatMapLatest { list ->
        if (list.isEmpty()) {
            flowOf(emptyList())
        } else {
            combine(list.map { c -> swipe.cards(c.id).map { cards -> cards.map { c.id to it } } }) { parts ->
                parts.toList().flatten().sortedByDescending { it.second.score.score }
            }
        }
    }

    val state: StateFlow<SortUiState> = combine(cards, unchecked, filter, applied) { all, off, f, done ->
        val rows = all.map { (id, card) -> SortRow(id, card, "$id-${card.company.siren}" !in off) }
        val shown = rows.filter { f.accepts(it.card) }
        SortUiState(
            loading = false,
            rows = shown,
            total = rows.size,
            filter = f,
            selected = rows.count { it.checked },
            applied = done,
            deckCampaignId = all.firstOrNull()?.first,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SortUiState())

    fun toggle(row: SortRow) = unchecked.update { if (row.key in it) it - row.key else it + row.key }

    /** Checks or unchecks every company of the current filter. */
    fun toggleAll() {
        val shown = state.value.rows
        val allOn = shown.all { it.checked }
        unchecked.update { current ->
            if (allOn) {
                current + shown.map { it.key }
            } else {
                current -
                    shown.map { it.key }.toSet()
            }
        }
    }

    fun setFilter(value: SortFilter) = filter.update { value }

    /** One tap for all: the checked companies get their letter written in the background. */
    fun apply() {
        val chosen = state.value.let { s ->
            cardsSnapshot(s).filter { it.checked }
        }
        if (chosen.isEmpty()) return
        viewModelScope.launch {
            val declined = cardsSnapshot(state.value).filterNot { it.checked }
            swipe.applyAll(
                chosen.groupBy({ it.campaignId }, { it.card.company.siren }),
                declined.groupBy({ it.campaignId }, { it.card.company.siren }),
            )
            applied.value = chosen.size
            unchecked.value = emptySet()
        }
    }

    fun consumeApplied() = applied.update { null }

    /** Every row, not only the filtered ones. */
    private fun cardsSnapshot(s: SortUiState): List<SortRow> {
        val off = unchecked.value
        return lastAll.map { (id, card) -> SortRow(id, card, "$id-${card.company.siren}" !in off) }
            .ifEmpty { s.rows }
    }

    private var lastAll: List<Pair<Long, SwipeCard>> = emptyList()

    init {
        viewModelScope.launch { cards.collect { lastAll = it } }
    }
}

private fun SortFilter.accepts(card: SwipeCard): Boolean = when (this) {
    SortFilter.ALL -> true
    SortFilter.TOP -> card.score.score >= 80
    SortFilter.GOOD -> card.score.score >= 60
    SortFilter.NEAR -> (card.distanceKm ?: Double.MAX_VALUE) <= 10.0
}
