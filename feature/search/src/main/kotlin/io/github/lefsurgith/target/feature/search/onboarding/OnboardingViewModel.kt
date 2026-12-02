package io.github.lefsurgith.target.feature.search.onboarding

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.lefsurgith.target.core.data.referential.ReferentialRepository
import io.github.lefsurgith.target.core.data.repository.AiConfigRepository
import io.github.lefsurgith.target.core.data.repository.CampaignRepository
import io.github.lefsurgith.target.core.data.repository.CvActionResult
import io.github.lefsurgith.target.core.data.repository.CvRepository
import io.github.lefsurgith.target.core.data.repository.PlaceRepository
import io.github.lefsurgith.target.core.data.repository.ProfileRepository
import io.github.lefsurgith.target.core.data.repository.ReadyResult
import io.github.lefsurgith.target.core.model.ai.AiProviderId
import io.github.lefsurgith.target.core.model.campaign.ContractType
import io.github.lefsurgith.target.core.model.campaign.IMMEDIATE_START
import io.github.lefsurgith.target.core.model.campaign.RomeRef
import io.github.lefsurgith.target.core.model.campaign.Zone
import io.github.lefsurgith.target.core.model.cv.CvParseState
import io.github.lefsurgith.target.core.model.profile.Profile
import io.github.lefsurgith.target.core.network.geo.Commune
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class OnboardingInput(
    val step: Int = 0,
    val key: String = "",
    val busy: String? = null,
    val error: String? = null,
    val profile: Profile = Profile(),
    val profileLoaded: Boolean = false,
    val jobQuery: String = "",
    val jobSuggestions: List<RomeRef> = emptyList(),
    val job: RomeRef? = null,
    val contract: ContractType = ContractType.ALTERNANCE,
    val cityQuery: String = "",
    val citySuggestions: List<Commune> = emptyList(),
    val city: Commune? = null,
    val radiusKm: Int = 20,
    val immediate: Boolean = true,
    val finished: Boolean = false,
)

data class OnboardingUiState(
    val input: OnboardingInput = OnboardingInput(),
    val aiReady: Boolean = false,
    val cvReady: Boolean = false,
) {
    val profileReady: Boolean get() = input.profile.isComplete
    val searchReady: Boolean get() = input.job != null && input.city != null
}

/**
 * First launch in three screens: the AI key (models chosen automatically), the CV and who you
 * are, then the job and the area. Ends on a ready search and the home screen.
 */
@HiltViewModel
class OnboardingViewModel @Inject constructor(
    private val ai: AiConfigRepository,
    private val cvs: CvRepository,
    private val profiles: ProfileRepository,
    private val campaigns: CampaignRepository,
    private val referential: ReferentialRepository,
    private val places: PlaceRepository,
) : ViewModel() {
    private val input = MutableStateFlow(OnboardingInput())

    val state: StateFlow<OnboardingUiState> = combine(input, ai.providerStatuses, ai.assignments, cvs.documents) {
            i,
            statuses,
            assignments,
            docs,
        ->
        OnboardingUiState(
            input = i,
            aiReady = statuses.any { it.configured } && assignments.isNotEmpty(),
            cvReady = docs.any { it.parseState == CvParseState.VALIDATED },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), OnboardingUiState())

    init {
        viewModelScope.launch {
            val p = profiles.profile.first()
            input.update { it.copy(profile = p, profileLoaded = true) }
        }
    }

    fun goTo(step: Int) = input.update { it.copy(step = step.coerceIn(0, 2), error = null) }

    fun setKey(value: String) = input.update { it.copy(key = value, error = null) }

    /** Tests the Gemini key, saves it and picks every model on its own. */
    fun saveKey() {
        val key = input.value.key.trim()
        if (key.isEmpty()) return
        input.update { it.copy(busy = "Je vérifie ta clé…", error = null) }
        viewModelScope.launch {
            ai.test(AiProviderId.GEMINI, key, null)
                .onSuccess {
                    ai.saveKey(AiProviderId.GEMINI, key)
                    ai.autoAssign(AiProviderId.GEMINI, replaceAll = true)
                    input.update { s -> s.copy(busy = null, key = "", step = 1) }
                }
                .onFailure {
                    input.update { s -> s.copy(busy = null, error = "Clé refusée par Google. Recopie-la en entier.") }
                }
        }
    }

    /** Imports the PDF, reads it with the AI and keeps what it found. */
    fun importCv(uri: Uri) {
        input.update { it.copy(busy = "Je lis ton CV…", error = null) }
        viewModelScope.launch {
            val fail = { message: String -> input.update { it.copy(busy = null, error = message) } }
            val id = when (val r = cvs.import(uri)) {
                is CvActionResult.Success -> r.cvId
                is CvActionResult.Failure -> return@launch fail(r.message)
            }
            (cvs.extractText(id) as? CvActionResult.Failure)?.let { return@launch fail(it.message) }
            input.update { it.copy(busy = "L'IA analyse ton parcours…") }
            (cvs.analyze(id) as? CvActionResult.Failure)?.let { return@launch fail(it.message) }
            val parsed = cvs.review(id).first()?.parsed ?: return@launch fail("Analyse impossible, réessaie.")
            cvs.validate(id, parsed)
            cvs.setDefault(id)
            input.update { it.copy(busy = null) }
        }
    }

    fun editProfile(change: (Profile) -> Profile) = input.update { it.copy(profile = change(it.profile)) }

    fun saveProfileAndContinue() {
        viewModelScope.launch {
            profiles.save(input.value.profile)
            input.update { it.copy(step = 2) }
        }
    }

    private var jobSearch: Job? = null
    private var citySearch: Job? = null

    fun setJobQuery(q: String) {
        input.update { it.copy(jobQuery = q, job = null) }
        jobSearch?.cancel()
        jobSearch = viewModelScope.launch {
            delay(250)
            val hits = if (q.trim().length < 2) emptyList() else referential.searchRome(q, limit = 6).map { it.ref }
            input.update { it.copy(jobSuggestions = hits) }
        }
    }

    fun pickJob(job: RomeRef) = input.update { it.copy(job = job, jobQuery = job.label, jobSuggestions = emptyList()) }

    fun setContract(c: ContractType) = input.update { it.copy(contract = c) }

    fun setCityQuery(q: String) {
        input.update { it.copy(cityQuery = q, city = null) }
        citySearch?.cancel()
        citySearch = viewModelScope.launch {
            delay(300)
            val hits = if (q.trim().length <
                2
            ) {
                emptyList()
            } else {
                places.searchCities(q).getOrDefault(emptyList()).take(5)
            }
            input.update { it.copy(citySuggestions = hits) }
        }
    }

    fun pickCity(c: Commune) = input.update { it.copy(city = c, cityQuery = c.name, citySuggestions = emptyList()) }

    fun setRadius(km: Int) = input.update { it.copy(radiusKm = km) }

    fun setImmediate(value: Boolean) = input.update { it.copy(immediate = value) }

    /** Creates "Ma recherche" with smart defaults (every sector, the job's profile does the rest). */
    fun finish() {
        val i = input.value
        val job = i.job ?: return
        val city = i.city ?: return
        input.update { it.copy(busy = "Je prépare ta recherche…", error = null) }
        viewModelScope.launch {
            val id = campaigns.create("Ma recherche")
            val c = requireNotNull(campaigns.get(id))
            campaigns.save(
                c.copy(
                    criteria = c.criteria.copy(
                        contracts = setOf(i.contract),
                        romeJobs = listOf(job),
                        allSectors = true,
                        zones = listOf(
                            Zone.Radius(
                                city = city.name,
                                inseeCode = city.inseeCode,
                                postalCode = city.postalCodes.firstOrNull().orEmpty(),
                                latitude = city.latitude,
                                longitude = city.longitude,
                                radiusKm = i.radiusKm,
                            ),
                        ),
                        startDate = if (i.immediate) IMMEDIATE_START else "",
                    ),
                ),
            )
            when (val r = campaigns.markReady(id)) {
                ReadyResult.Ready -> input.update { it.copy(busy = null, finished = true) }

                is ReadyResult.Incomplete -> input.update {
                    it.copy(busy = null, error = r.problems.joinToString("\n"))
                }
            }
        }
    }
}
