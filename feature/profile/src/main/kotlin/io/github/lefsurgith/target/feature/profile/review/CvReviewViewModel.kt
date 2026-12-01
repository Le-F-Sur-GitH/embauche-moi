package io.github.lefsurgith.target.feature.profile.review

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.lefsurgith.target.core.data.repository.CvActionResult
import io.github.lefsurgith.target.core.data.repository.CvRepository
import io.github.lefsurgith.target.core.data.repository.CvReview
import io.github.lefsurgith.target.core.model.cv.CvParsed
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

data class CvReviewUiState(
    val loading: Boolean = true,
    val notFound: Boolean = false,
    val review: CvReview? = null,
    /** Working copy edited by the user, saved explicitly. */
    val draft: CvParsed? = null,
    val busy: Boolean = false,
    val message: String? = null,
) {
    val dirty: Boolean get() = draft != null && draft != review?.parsed
    val canValidate: Boolean get() = draft?.normalized()?.isEmpty == false && !busy
}

@HiltViewModel
class CvReviewViewModel @Inject constructor(
    private val repository: CvRepository,
    private val savedState: SavedStateHandle,
) : ViewModel() {

    /** Typed route argument of [io.github.lefsurgith.target.feature.profile.navigation.CvReviewRoute]. */
    private val cvId: Long = checkNotNull(savedState.get<Long>("cvId")) { "cvId argument missing" }
    private val json = Json { ignoreUnknownKeys = true }
    private val local = MutableStateFlow(CvReviewUiState())

    val state: StateFlow<CvReviewUiState> = combine(local, repository.review(cvId)) { l, review ->
        l.copy(loading = false, notFound = review == null, review = review, draft = l.draft ?: review?.parsed)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CvReviewUiState())

    init {
        savedState.get<String>(KEY_DRAFT)?.let { raw ->
            runCatching { json.decodeFromString(CvParsed.serializer(), raw) }.getOrNull()?.let { restored ->
                local.update { it.copy(draft = restored) }
            }
        }
    }

    fun edit(change: (CvParsed) -> CvParsed) {
        val base = local.value.draft ?: state.value.review?.parsed ?: CvParsed()
        val draft = change(base)
        savedState[KEY_DRAFT] = json.encodeToString(CvParsed.serializer(), draft)
        local.update { it.copy(draft = draft) }
    }

    fun saveDraft() = persist(validate = false)

    fun validate() = persist(validate = true)

    private fun persist(validate: Boolean) {
        val draft = local.value.draft ?: state.value.review?.parsed ?: return
        viewModelScope.launch {
            local.update { it.copy(busy = true) }
            if (validate) repository.validate(cvId, draft) else repository.saveDraft(cvId, draft)
            savedState.remove<String>(KEY_DRAFT)
            val saved = repository.review(cvId).filterNotNull().first().parsed
            local.update {
                it.copy(
                    busy = false,
                    draft = saved,
                    message = if (validate) MSG_VALIDATED else MSG_SAVED,
                )
            }
        }
    }

    /** Re-runs the AI extraction. Discards the current edits and the validation. */
    fun reanalyze() {
        viewModelScope.launch {
            local.update { it.copy(busy = true) }
            val result = repository.analyze(cvId)
            savedState.remove<String>(KEY_DRAFT)
            val fresh = repository.review(cvId).filterNotNull().first().parsed
            local.update {
                it.copy(
                    busy = false,
                    draft = fresh,
                    message = (result as? CvActionResult.Failure)?.message ?: MSG_REANALYZED,
                )
            }
        }
    }

    fun consumeMessage() = local.update { it.copy(message = null) }

    private companion object {
        const val KEY_DRAFT = "cv_review_draft"
        const val MSG_VALIDATED = "CV validé : les lettres utiliseront ces informations."
        const val MSG_SAVED = "Modifications enregistrées."
        const val MSG_REANALYZED = "Nouvelle analyse terminée : vérifiez-la."
    }
}
