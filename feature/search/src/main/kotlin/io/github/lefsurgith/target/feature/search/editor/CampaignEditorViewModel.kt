package io.github.lefsurgith.target.feature.search.editor

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.lefsurgith.target.core.ai.AiOutcome
import io.github.lefsurgith.target.core.ai.naf.NafMappingService
import io.github.lefsurgith.target.core.ai.naf.NafProposal
import io.github.lefsurgith.target.core.ai.userMessage
import io.github.lefsurgith.target.core.data.referential.Departement
import io.github.lefsurgith.target.core.data.referential.GeoArea
import io.github.lefsurgith.target.core.data.referential.ReferentialRepository
import io.github.lefsurgith.target.core.data.referential.RomeHit
import io.github.lefsurgith.target.core.data.repository.CampaignRepository
import io.github.lefsurgith.target.core.data.repository.CvRepository
import io.github.lefsurgith.target.core.data.repository.PlaceRepository
import io.github.lefsurgith.target.core.data.repository.ReadyResult
import io.github.lefsurgith.target.core.model.ExclusionType
import io.github.lefsurgith.target.core.model.Siren
import io.github.lefsurgith.target.core.model.campaign.Campaign
import io.github.lefsurgith.target.core.model.campaign.CampaignCriteria
import io.github.lefsurgith.target.core.model.campaign.CampaignExclusion
import io.github.lefsurgith.target.core.model.campaign.NafLevel
import io.github.lefsurgith.target.core.model.campaign.NafRef
import io.github.lefsurgith.target.core.model.campaign.Zone
import io.github.lefsurgith.target.core.model.cv.CvDocument
import io.github.lefsurgith.target.core.network.geo.Commune
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

sealed interface MappingState {
    data object Idle : MappingState

    data object Loading : MappingState

    data class Proposals(val items: List<NafProposal>, val checked: Set<String>) : MappingState

    data class Error(val message: String) : MappingState
}

data class EditorUiState(
    val loading: Boolean = true,
    val notFound: Boolean = false,
    val draft: Campaign? = null,
    val saved: Campaign? = null,
    /** Shown after "Marquer prête" when something is missing. */
    val problems: List<String> = emptyList(),
    val romeQuery: String = "",
    val romeResults: List<RomeHit> = emptyList(),
    val freeJob: String = "",
    val nafQuery: String = "",
    val nafResults: List<NafRef> = emptyList(),
    val mapping: MappingState = MappingState.Idle,
    val cityQuery: String = "",
    val cityResults: List<Commune> = emptyList(),
    val cityError: String? = null,
    val pendingCity: Commune? = null,
    val radiusKm: Int = DEFAULT_RADIUS_KM,
    val regions: List<GeoArea> = emptyList(),
    val departements: List<Departement> = emptyList(),
    val cvs: List<CvDocument> = emptyList(),
    val exclusionType: ExclusionType = ExclusionType.COMPANY,
    val exclusionInput: String = "",
    val exclusionError: String? = null,
    val message: String? = null,
    val closed: Boolean = false,
) {
    val dirty: Boolean get() = draft != null && draft != saved

    companion object {
        const val DEFAULT_RADIUS_KM = 20
    }
}

/** Everything the editor screen can ask for: the screen depends on this, not on the ViewModel. */
interface CampaignEditorActions {
    fun edit(change: (Campaign) -> Campaign)
    fun editCriteria(change: (CampaignCriteria) -> CampaignCriteria)
    fun searchRome(query: String)
    fun addRome(hit: RomeHit)
    fun changeFreeJob(value: String)
    fun addFreeJob()
    fun searchNaf(query: String)
    fun addNaf(ref: NafRef)
    fun proposeNafFromText()
    fun toggleProposal(code: String)
    fun acceptProposals()
    fun dismissProposals()
    fun searchCity(query: String)
    fun pickCity(commune: Commune)
    fun changeRadius(km: Int)
    fun addPendingCity()
    fun cancelPendingCity()
    fun addZone(zone: Zone)
    fun removeZone(zone: Zone)
    fun changeExclusionType(type: ExclusionType)
    fun changeExclusionInput(value: String)
    fun addExclusion()
    fun save()
    fun markReady()
    fun delete()
    fun consumeMessage()
}

@HiltViewModel
class CampaignEditorViewModel @Inject constructor(
    private val campaigns: CampaignRepository,
    private val referential: ReferentialRepository,
    private val places: PlaceRepository,
    private val nafMapping: NafMappingService,
    cvRepository: CvRepository,
    private val savedState: SavedStateHandle,
) : ViewModel(),
    CampaignEditorActions {

    private val campaignId: Long = checkNotNull(savedState.get<Long>("campaignId")) { "campaignId argument missing" }
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val local = MutableStateFlow(EditorUiState())
    private var romeJob: Job? = null
    private var nafJob: Job? = null
    private var cityJob: Job? = null

    val state: StateFlow<EditorUiState> =
        combine(local, campaigns.campaign(campaignId), cvRepository.documents) { l, saved, cvs ->
            l.copy(
                loading = false,
                notFound = saved == null && !l.closed,
                saved = saved,
                draft = l.draft ?: saved,
                cvs = cvs,
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), EditorUiState())

    init {
        savedState.get<String>(KEY_DRAFT)?.let { raw ->
            runCatching { json.decodeFromString(Campaign.serializer(), raw) }.getOrNull()
                ?.let { restored -> local.update { it.copy(draft = restored) } }
        }
        viewModelScope.launch {
            val regions = referential.regions()
            val deps = referential.departements()
            local.update { it.copy(regions = regions, departements = deps) }
        }
    }

    override fun edit(change: (Campaign) -> Campaign) {
        val base = local.value.draft ?: state.value.saved ?: return
        val draft = change(base)
        savedState[KEY_DRAFT] = json.encodeToString(Campaign.serializer(), draft)
        local.update { it.copy(draft = draft, problems = emptyList()) }
    }

    override fun editCriteria(change: (CampaignCriteria) -> CampaignCriteria) = edit {
        it.copy(criteria = change(it.criteria))
    }

    // --- Jobs (ROME) ---

    override fun searchRome(query: String) {
        local.update { it.copy(romeQuery = query) }
        romeJob?.cancel()
        romeJob = viewModelScope.launch {
            delay(SEARCH_DEBOUNCE_MS)
            val hits = referential.searchRome(query, limit = 8)
            local.update { it.copy(romeResults = hits) }
        }
    }

    override fun addRome(hit: RomeHit) {
        editCriteria { c -> if (c.romeJobs.contains(hit.ref)) c else c.copy(romeJobs = c.romeJobs + hit.ref) }
        local.update { it.copy(romeQuery = "", romeResults = emptyList()) }
    }

    override fun changeFreeJob(value: String) = local.update { it.copy(freeJob = value) }

    override fun addFreeJob() {
        val title = local.value.freeJob.trim()
        if (title.isEmpty()) return
        editCriteria { c -> if (title in c.freeJobTitles) c else c.copy(freeJobTitles = c.freeJobTitles + title) }
        local.update { it.copy(freeJob = "") }
    }

    // --- Sectors (NAF) ---

    override fun searchNaf(query: String) {
        local.update { it.copy(nafQuery = query) }
        nafJob?.cancel()
        nafJob = viewModelScope.launch {
            delay(SEARCH_DEBOUNCE_MS)
            val hits = if (query.isBlank()) emptyList() else referential.searchNaf(query, limit = 10)
            local.update { it.copy(nafResults = hits) }
        }
    }

    override fun addNaf(ref: NafRef) {
        editCriteria { c -> if (c.sectors.any { it.code == ref.code }) c else c.copy(sectors = c.sectors + ref) }
        local.update { it.copy(nafQuery = "", nafResults = emptyList()) }
    }

    /** Asks the AI to turn the free sector description into NAF codes, for the user to accept or not. */
    override fun proposeNafFromText() {
        // The local draft is the source of truth: the combined state may still lag behind the last edit.
        val text = (local.value.draft ?: state.value.draft)?.criteria?.freeSectorText?.trim().orEmpty()
        if (text.isEmpty() || local.value.mapping == MappingState.Loading) return
        local.update { it.copy(mapping = MappingState.Loading) }
        viewModelScope.launch {
            val mapping = when (val outcome = nafMapping.map(text, referential.nafSubclasses())) {
                is AiOutcome.Success -> if (outcome.value.isEmpty()) {
                    MappingState.Error("Description trop vague : précisez le secteur ou cherchez-le dans la liste.")
                } else {
                    MappingState.Proposals(outcome.value, checked = emptySet())
                }

                is AiOutcome.Failure -> MappingState.Error(outcome.reason.userMessage())
            }
            local.update { it.copy(mapping = mapping) }
        }
    }

    override fun toggleProposal(code: String) = local.update { s ->
        val m = s.mapping as? MappingState.Proposals ?: return@update s
        s.copy(mapping = m.copy(checked = if (code in m.checked) m.checked - code else m.checked + code))
    }

    /** Only the codes the user ticked are added (spec 2.3, "validée par l'utilisateur"). */
    override fun acceptProposals() {
        val m = local.value.mapping as? MappingState.Proposals ?: return
        val accepted = m.items.filter { it.code in m.checked }
            .map { NafRef(it.code, it.label, NafLevel.SUBCLASS, fromAi = true) }
        editCriteria { c ->
            c.copy(sectors = c.sectors + accepted.filter { a -> c.sectors.none { it.code == a.code } })
        }
        local.update { it.copy(mapping = MappingState.Idle) }
    }

    override fun dismissProposals() = local.update { it.copy(mapping = MappingState.Idle) }

    // --- Zones ---

    override fun searchCity(query: String) {
        local.update { it.copy(cityQuery = query, cityError = null) }
        cityJob?.cancel()
        if (query.trim().length < 2) {
            local.update { it.copy(cityResults = emptyList()) }
            return
        }
        cityJob = viewModelScope.launch {
            delay(SEARCH_DEBOUNCE_MS)
            places.searchCities(query)
                .onSuccess { found -> local.update { it.copy(cityResults = found) } }
                .onFailure {
                    local.update { s ->
                        s.copy(
                            cityResults = emptyList(),
                            cityError = "Recherche de ville impossible : vérifiez la connexion.",
                        )
                    }
                }
        }
    }

    override fun pickCity(commune: Commune) = local.update {
        it.copy(pendingCity = commune, cityResults = emptyList(), cityQuery = "")
    }

    override fun changeRadius(km: Int) = local.update { it.copy(radiusKm = km.coerceIn(1, Campaign.MAX_RADIUS_KM)) }

    override fun addPendingCity() {
        val s = local.value
        val city = s.pendingCity ?: return
        addZone(
            Zone.Radius(
                city = city.name,
                inseeCode = city.inseeCode,
                postalCode = city.postalCodes.firstOrNull().orEmpty(),
                latitude = city.latitude,
                longitude = city.longitude,
                radiusKm = s.radiusKm,
            ),
        )
        local.update { it.copy(pendingCity = null, radiusKm = EditorUiState.DEFAULT_RADIUS_KM) }
    }

    override fun cancelPendingCity() = local.update { it.copy(pendingCity = null) }

    override fun addZone(zone: Zone) = editCriteria { c ->
        when {
            zone == Zone.France -> c.copy(zones = listOf(Zone.France))
            c.zones.contains(zone) -> c
            else -> c.copy(zones = c.zones.filterNot { it == Zone.France } + zone)
        }
    }

    override fun removeZone(zone: Zone) = editCriteria { c -> c.copy(zones = c.zones - zone) }

    // --- Exclusions ---

    override fun changeExclusionType(type: ExclusionType) = local.update {
        it.copy(exclusionType = type, exclusionError = null)
    }

    override fun changeExclusionInput(value: String) = local.update {
        it.copy(exclusionInput = value, exclusionError = null)
    }

    override fun addExclusion() {
        val s = local.value
        val raw = s.exclusionInput.trim()
        if (raw.isEmpty()) return
        val value = when (s.exclusionType) {
            ExclusionType.COMPANY, ExclusionType.GROUP -> Siren.parse(raw)?.value
                ?: return local.update { it.copy(exclusionError = "SIREN invalide (9 chiffres).") }

            ExclusionType.NAF -> raw.uppercase()

            ExclusionType.KEYWORD, ExclusionType.CITY -> raw.lowercase()
        }
        editCriteria { c ->
            val excl = CampaignExclusion(s.exclusionType, value)
            if (excl in c.exclusions) c else c.copy(exclusions = c.exclusions + excl)
        }
        local.update { it.copy(exclusionInput = "") }
    }

    // --- Save / ready / delete ---

    override fun save() {
        val draft = local.value.draft ?: return
        viewModelScope.launch {
            campaigns.save(draft)
            savedState.remove<String>(KEY_DRAFT)
            local.update { it.copy(draft = null, message = "Campagne enregistrée.") }
        }
    }

    override fun markReady() {
        viewModelScope.launch {
            local.value.draft?.let { campaigns.save(it) }
            savedState.remove<String>(KEY_DRAFT)
            when (val result = campaigns.markReady(campaignId)) {
                ReadyResult.Ready -> local.update {
                    it.copy(draft = null, problems = emptyList(), message = "Campagne prête pour la recherche.")
                }

                is ReadyResult.Incomplete -> local.update { it.copy(draft = null, problems = result.problems) }
            }
        }
    }

    override fun delete() {
        viewModelScope.launch {
            local.update { it.copy(closed = true) }
            campaigns.delete(campaignId)
            savedState.remove<String>(KEY_DRAFT)
        }
    }

    override fun consumeMessage() = local.update { it.copy(message = null) }

    private companion object {
        const val KEY_DRAFT = "campaign_draft"
        const val SEARCH_DEBOUNCE_MS = 250L
    }
}
