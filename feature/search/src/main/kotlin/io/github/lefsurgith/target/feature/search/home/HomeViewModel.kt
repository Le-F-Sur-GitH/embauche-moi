package io.github.lefsurgith.target.feature.search.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.lefsurgith.target.core.data.mail.AppStatus
import io.github.lefsurgith.target.core.data.mail.OutboxRepository
import io.github.lefsurgith.target.core.data.repository.CampaignRepository
import io.github.lefsurgith.target.core.data.repository.PipelineProgress
import io.github.lefsurgith.target.core.data.repository.SearchRepository
import io.github.lefsurgith.target.core.data.repository.SwipeRepository
import io.github.lefsurgith.target.core.data.tracking.TrackingRepository
import io.github.lefsurgith.target.core.model.campaign.Campaign
import io.github.lefsurgith.target.core.model.campaign.CampaignStatus
import io.github.lefsurgith.target.feature.search.SetupChecklist
import io.github.lefsurgith.target.feature.search.SetupStep
import io.github.lefsurgith.target.feature.search.SetupTarget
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

data class HomeCounts(val toSort: Int = 0, val toSend: Int = 0, val sent: Int = 0, val replies: Int = 0)

data class HomeUiState(
    val loading: Boolean = true,
    /** The search the big button launches: the most recent one. */
    val campaign: Campaign? = null,
    val pipeline: PipelineProgress? = null,
    val counts: HomeCounts = HomeCounts(),
    /** Setup steps still to do. */
    val missing: List<SetupStep> = emptyList(),
    val message: String? = null,
) {
    /** Nothing can run yet: the first-launch screens take over. */
    val needsSetup: Boolean
        get() = !loading && (campaign == null || missing.any { it.target != SetupTarget.OUTBOX })

    val canLaunch: Boolean get() = campaign?.status == CampaignStatus.READY && pipeline?.running != true
}

/** One-shot navigation requested by the home screen. */
sealed interface HomeNavigation {
    data class Progress(val campaignId: Long) : HomeNavigation

    data class Editor(val campaignId: Long) : HomeNavigation
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val campaigns: CampaignRepository,
    private val search: SearchRepository,
    swipe: SwipeRepository,
    outbox: OutboxRepository,
    tracking: TrackingRepository,
    checklist: SetupChecklist,
) : ViewModel() {

    private val message = MutableStateFlow<String?>(null)
    private val navigation = MutableStateFlow<HomeNavigation?>(null)
    val navigate: StateFlow<HomeNavigation?> = navigation

    private val current = campaigns.campaigns.map { list -> list.maxByOrNull { it.updatedAtEpochMillis } }

    private val pipeline = current.flatMapLatest { c -> c?.let { search.pipeline(it.id) } ?: flowOf(null) }

    private val counts = combine(swipe.proposedCounts, outbox.deck, outbox.items, tracking.applications) {
            proposed,
            deck,
            items,
            apps,
        ->
        HomeCounts(
            toSort = proposed.values.sum(),
            toSend = deck.size,
            sent = items.count { it.status == AppStatus.SENT },
            replies = apps.count { it.replies.isNotEmpty() },
        )
    }

    val state: StateFlow<HomeUiState> =
        combine(current, pipeline, counts, checklist.steps, message) { campaign, progress, c, steps, msg ->
            HomeUiState(
                loading = false,
                campaign = campaign,
                pipeline = progress,
                counts = c,
                missing = steps.filterNot { it.done },
                message = msg,
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    /** The one button: searches, reads the sites, scores everything. */
    fun launch() {
        val campaign = state.value.campaign ?: return
        viewModelScope.launch {
            runCatching { search.start(campaign.id) }
                .onSuccess { navigation.value = HomeNavigation.Progress(campaign.id) }
                .onFailure { message.value = "Termine de régler ta recherche avant de lancer." }
        }
    }

    /** Scores the next 100 best-ranked companies, without searching again. */
    fun more() {
        val campaign = state.value.campaign ?: return
        search.more(campaign.id)
        navigation.value = HomeNavigation.Progress(campaign.id)
    }

    fun openProgress() {
        state.value.campaign?.let { navigation.value = HomeNavigation.Progress(it.id) }
    }

    /** Opens the current search, or creates the first one. */
    fun editSearch() {
        viewModelScope.launch {
            val id = state.value.campaign?.id ?: campaigns.create("Ma recherche")
            navigation.value = HomeNavigation.Editor(id)
        }
    }

    fun consumeNavigation() = navigation.update { null }

    fun consumeMessage() = message.update { null }
}
