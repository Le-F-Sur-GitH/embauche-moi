package io.github.lefsurgith.target.feature.profile

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.lefsurgith.target.core.data.repository.CvActionResult
import io.github.lefsurgith.target.core.data.repository.CvRepository
import io.github.lefsurgith.target.core.data.repository.ProfileRepository
import io.github.lefsurgith.target.core.model.cv.CvDocument
import io.github.lefsurgith.target.core.model.profile.Profile
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

data class ProfileUiState(
    val loading: Boolean = true,
    val draft: Profile = Profile(),
    val saved: Profile = Profile(),
    val cvs: List<CvDocument> = emptyList(),
    /** CV currently being imported / analyzed (shows a progress indicator). */
    val busy: Busy? = null,
    val message: String? = null,
    /** One-shot navigation to the review screen after a successful analysis. */
    val openReviewFor: Long? = null,
) {
    val dirty: Boolean get() = draft != saved

    sealed interface Busy {
        data object Importing : Busy

        data class Analyzing(val cvId: Long) : Busy
    }
}

@HiltViewModel
class ProfileViewModel @Inject constructor(
    private val profiles: ProfileRepository,
    private val cvRepository: CvRepository,
    private val savedState: SavedStateHandle,
) : ViewModel() {

    private val json = Json { ignoreUnknownKeys = true }
    private val transient = MutableStateFlow(ProfileUiState())

    val state: StateFlow<ProfileUiState> = combine(transient, profiles.profile, cvRepository.documents) {
            t,
            saved,
            cvs,
        ->
        t.copy(loading = false, saved = saved, cvs = cvs)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ProfileUiState())

    init {
        viewModelScope.launch {
            // Restores an unsaved draft after process death (spec 9.4), else starts from the stored profile.
            val restored = savedState.get<String>(KEY_DRAFT)?.let {
                runCatching { json.decodeFromString(Profile.serializer(), it) }.getOrNull()
            }
            val draft = restored ?: profiles.profile.first()
            transient.update { it.copy(draft = draft) }
        }
    }

    fun edit(change: (Profile) -> Profile) {
        transient.update { state ->
            val draft = change(state.draft)
            savedState[KEY_DRAFT] = json.encodeToString(Profile.serializer(), draft)
            state.copy(draft = draft)
        }
    }

    fun save() {
        viewModelScope.launch {
            profiles.save(transient.value.draft)
            savedState.remove<String>(KEY_DRAFT)
            transient.update { it.copy(draft = profiles.profile.first(), message = "Profil enregistré.") }
        }
    }

    /** Imports, extracts the text, then runs the AI structuring right away. */
    fun importCv(uri: Uri) {
        if (transient.value.busy != null) return
        viewModelScope.launch {
            transient.update { it.copy(busy = ProfileUiState.Busy.Importing) }
            when (val imported = cvRepository.import(uri)) {
                is CvActionResult.Failure -> transient.update { it.copy(busy = null, message = imported.message) }
                is CvActionResult.Success -> runAnalysis(imported.cvId)
            }
        }
    }

    fun analyze(cvId: Long) {
        if (transient.value.busy != null) return
        viewModelScope.launch { runAnalysis(cvId) }
    }

    private suspend fun runAnalysis(cvId: Long) {
        transient.update { it.copy(busy = ProfileUiState.Busy.Analyzing(cvId)) }
        when (val result = cvRepository.analyze(cvId)) {
            is CvActionResult.Success -> transient.update { it.copy(busy = null, openReviewFor = cvId) }
            is CvActionResult.Failure -> transient.update { it.copy(busy = null, message = result.message) }
        }
    }

    fun setDefault(cvId: Long) {
        viewModelScope.launch { cvRepository.setDefault(cvId) }
    }

    fun delete(cvId: Long) {
        viewModelScope.launch {
            cvRepository.delete(cvId)
            transient.update { it.copy(message = "CV supprimé.") }
        }
    }

    fun consumeMessage() = transient.update { it.copy(message = null) }

    fun consumeReviewNavigation() = transient.update { it.copy(openReviewFor = null) }

    private companion object {
        const val KEY_DRAFT = "profile_draft"
    }
}
