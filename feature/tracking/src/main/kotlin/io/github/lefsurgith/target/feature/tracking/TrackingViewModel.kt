package io.github.lefsurgith.target.feature.tracking

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.lefsurgith.target.core.data.tracking.CallBack
import io.github.lefsurgith.target.core.data.tracking.InterviewSheet
import io.github.lefsurgith.target.core.data.tracking.TrackedApplication
import io.github.lefsurgith.target.core.data.tracking.TrackingPrefs
import io.github.lefsurgith.target.core.data.tracking.TrackingRepository
import io.github.lefsurgith.target.feature.tracking.navigation.InterviewRoute
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class TrackingUiState(
    val loading: Boolean = true,
    val items: List<TrackedApplication> = emptyList(),
    val callBacks: List<CallBack> = emptyList(),
    val prefs: TrackingPrefs = TrackingPrefs(),
    val dashboard: io.github.lefsurgith.target.core.model.report.Dashboard? = null,
    val message: String? = null,
)

@HiltViewModel
class TrackingViewModel @Inject constructor(
    private val repository: TrackingRepository,
    private val reports: io.github.lefsurgith.target.core.data.report.ReportRepository,
) : ViewModel() {
    private val message = MutableStateFlow<String?>(null)

    val state: StateFlow<TrackingUiState> = combine(
        repository.applications,
        repository.settings.prefs,
        message,
        reports.dashboard,
    ) { items, prefs, msg, dashboard ->
        TrackingUiState(false, items, repository.callBacks(items), prefs, dashboard, msg)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TrackingUiState())

    fun refresh() {
        repository.pollNow()
        message.value = "Relève des réponses lancée."
    }

    fun markReply(applicationId: Long, classification: io.github.lefsurgith.target.core.model.mail.ReplyClass) =
        viewModelScope.launch { repository.markReply(applicationId, classification) }

    fun setHandled(replyId: Long) = viewModelScope.launch { repository.setHandled(replyId, true) }

    fun setFollowUp(enabled: Boolean, days: Int) = viewModelScope.launch { repository.setFollowUp(enabled, days) }

    fun setPollMinutes(minutes: Int) = viewModelScope.launch { repository.setPollMinutes(minutes) }

    fun setCallScreening(enabled: Boolean) = viewModelScope.launch { repository.setCallScreening(enabled) }

    fun export(uri: android.net.Uri, format: io.github.lefsurgith.target.core.data.report.ExportFormat) =
        viewModelScope.launch {
            message.value = reports.export(uri, format) ?: "Export enregistré."
        }

    fun consumeMessage() = message.update { null }
}

data class InterviewUiState(
    val loading: Boolean = true,
    val sheet: InterviewSheet? = null,
    val busy: Boolean = false,
    val error: String? = null,
)

@HiltViewModel
class InterviewViewModel @Inject constructor(savedState: SavedStateHandle, private val repository: TrackingRepository) :
    ViewModel() {
    private val siren = savedState.toRoute<InterviewRoute>().siren
    private val local = MutableStateFlow(InterviewUiState())
    val state: StateFlow<InterviewUiState> = local

    init {
        reload()
    }

    fun prepare() {
        if (local.value.busy) return
        local.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            val error = repository.prepareInterview(siren)
            local.update { it.copy(sheet = repository.interviewSheet(siren), busy = false, error = error) }
        }
    }

    private fun reload() = viewModelScope.launch {
        local.update { it.copy(loading = false, sheet = repository.interviewSheet(siren)) }
    }
}
