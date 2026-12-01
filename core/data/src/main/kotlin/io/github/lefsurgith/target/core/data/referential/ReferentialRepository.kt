package io.github.lefsurgith.target.core.data.referential

import io.github.lefsurgith.target.core.model.campaign.NafLevel
import io.github.lefsurgith.target.core.model.campaign.NafRef
import io.github.lefsurgith.target.core.model.campaign.RomeRef
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

data class GeoArea(val code: String, val name: String)

data class Departement(val code: String, val name: String, val regionCode: String)

/** A ROME search hit: the job title the user saw, and the sheet it belongs to. */
data class RomeHit(val ref: RomeRef, val sheetLabel: String)

/**
 * Official reference lists bundled in `assets/referential`: NAF rev. 2 (INSEE), ROME
 * (France Travail, October 2026), regions and departments (COG via geo.api.gouv.fr). Loaded once,
 * off the main thread, searched locally without network.
 */
class ReferentialRepository(private val readAsset: (String) -> String, private val ioDispatcher: CoroutineDispatcher) {
    private val json = Json { ignoreUnknownKeys = true }
    private val lock = Mutex()
    private var naf: NafIndex? = null
    private var rome: RomeIndex? = null
    private var geo: GeoFile? = null
    private var communes: List<CommuneCentre>? = null

    suspend fun searchNaf(query: String, limit: Int = 40): List<NafRef> {
        val index = naf()
        val q = normalizeForSearch(query)
        if (q.isEmpty()) return index.sections.map { it.ref }
        val tokens = q.split(' ')
        return index.all
            .mapNotNull { entry -> entry.score(q, tokens)?.let { entry to it } }
            .sortedWith(compareBy({ it.second }, { it.first.ref.level.ordinal }, { it.first.ref.code }))
            .take(limit)
            .map { it.first.ref }
    }

    /** Subclass codes covered by a division ("62" -> 62.01Z, 62.02A, ...). */
    suspend fun subclassesOfDivision(division: String): List<String> =
        naf().subclasses.filter { it.division == division }.map { it.ref.code }

    /** Region code of a department code, for region zones. */
    suspend fun regionOfDepartment(): Map<String, String> = geo().departements.associate { it.code to it.region }

    suspend fun nafByCode(code: String): NafRef? = naf().byCode[code.trim().uppercase()]?.ref

    /** Every subclass, code to label: the closed list the AI must choose from. */
    suspend fun nafSubclasses(): Map<String, String> = naf().subclasses.associate { it.ref.code to it.ref.label }

    /**
     * Hard filter: does [subclassCode] (e.g. "62.01Z") fall under one of [selection]?
     * A section or division covers all its subclasses. Unknown codes never match.
     */
    suspend fun nafMatches(selection: List<NafRef>, subclassCode: String): Boolean {
        val index = naf()
        val sub = index.byCode[subclassCode.trim().uppercase()] ?: return false
        if (sub.ref.level != NafLevel.SUBCLASS) return false
        return selection.any { sel ->
            when (sel.level) {
                NafLevel.SUBCLASS -> sel.code == sub.ref.code
                NafLevel.DIVISION -> sel.code == sub.division
                NafLevel.SECTION -> sel.code == sub.section
            }
        }
    }

    suspend fun searchRome(query: String, limit: Int = 40): List<RomeHit> {
        val index = rome()
        val q = normalizeForSearch(query)
        if (q.length < 2) return emptyList()
        val tokens = q.split(' ')
        val codeQuery = query.trim().uppercase()
        return index.titles
            .mapNotNull { title ->
                val score = when {
                    title.code == codeQuery -> 0
                    title.normalized.startsWith(q) -> if (title.isSheet) 1 else 2
                    tokens.all { it in title.normalized } -> if (title.isSheet) 3 else 4
                    else -> null
                }
                score?.let { title to it }
            }
            .sortedWith(compareBy({ it.second }, { it.first.label.length }))
            .distinctBy { it.first.code to it.first.label }
            .take(limit)
            .map { (t, _) -> RomeHit(RomeRef(t.code, t.label), index.sheetLabels.getValue(t.code)) }
    }

    /**
     * INSEE codes of the communes (and Paris, Lyon, Marseille districts) whose centre lies within
     * [radiusKm] + [marginKm] of a point. The margin keeps communes whose centre is just outside but
     * whose businesses may be inside; the exact distance is checked later on each establishment.
     */
    suspend fun communesWithin(
        latitude: Double,
        longitude: Double,
        radiusKm: Double,
        marginKm: Double = 5.0,
    ): List<String> = communeCentres()
        .filter {
            io.github.lefsurgith.target.core.model.company.distanceKm(
                latitude,
                longitude,
                it.latitude,
                it.longitude,
            ) <=
                radiusKm + marginKm
        }
        .map { it.code }

    suspend fun regions(): List<GeoArea> = geo().regions.map { GeoArea(it.code, it.label) }

    suspend fun departements(): List<Departement> = geo().departements.map { Departement(it.code, it.label, it.region) }

    private suspend fun naf(): NafIndex = lock.withLock {
        naf ?: withContext(ioDispatcher) {
            NafIndex(json.decodeFromString(NafFile.serializer(), readAsset("referential/naf_rev2.json")))
        }.also { naf = it }
    }

    private suspend fun rome(): RomeIndex = lock.withLock {
        rome ?: withContext(ioDispatcher) {
            RomeIndex(json.decodeFromString(RomeFile.serializer(), readAsset("referential/rome.json")))
        }.also { rome = it }
    }

    private suspend fun communeCentres(): List<CommuneCentre> = lock.withLock {
        communes ?: withContext(ioDispatcher) {
            readAsset("referential/communes.csv").lineSequence()
                .filter { it.isNotBlank() && !it.startsWith("#") }
                .mapNotNull { line ->
                    val (code, lat, lon) = line.split(';').takeIf { it.size == 3 } ?: return@mapNotNull null
                    CommuneCentre(
                        code,
                        lat.toDoubleOrNull() ?: return@mapNotNull null,
                        lon.toDoubleOrNull() ?: return@mapNotNull null,
                    )
                }
                .toList()
        }.also { communes = it }
    }

    private class CommuneCentre(val code: String, val latitude: Double, val longitude: Double)

    private suspend fun geo(): GeoFile = lock.withLock {
        geo ?: withContext(ioDispatcher) {
            json.decodeFromString(GeoFile.serializer(), readAsset("referential/geo.json"))
        }.also { geo = it }
    }

    private class NafEntry(val ref: NafRef, val division: String?, val section: String?) {
        private val normalizedLabel = normalizeForSearch(ref.label)
        private val normalizedCode = ref.code.lowercase()

        /** Lower is better; `null` = no match. */
        fun score(q: String, tokens: List<String>): Int? = when {
            normalizedCode == q -> 0
            normalizedCode.startsWith(q) -> 1
            normalizedLabel.startsWith(q) -> 2
            tokens.all { it in normalizedLabel } -> 3
            else -> null
        }
    }

    private class NafIndex(file: NafFile) {
        val sections = file.sections.map { NafEntry(NafRef(it.code, it.label, NafLevel.SECTION), null, it.code) }
        val divisions = file.divisions.map {
            NafEntry(NafRef(it.code, it.label, NafLevel.DIVISION), it.code, it.section)
        }
        val subclasses = file.subclasses.map {
            NafEntry(NafRef(it.code, it.label, NafLevel.SUBCLASS), it.division, it.section)
        }
        val all = sections + divisions + subclasses
        val byCode = all.associateBy { it.ref.code }
    }

    private class RomeTitle(val code: String, val label: String, val isSheet: Boolean) {
        val normalized = normalizeForSearch(label)
    }

    private class RomeIndex(file: RomeFile) {
        val sheetLabels = file.fiches.associate { it.code to it.label }
        val titles = file.fiches.flatMap { f ->
            listOf(RomeTitle(f.code, f.label, isSheet = true)) +
                f.appellations.map { RomeTitle(f.code, it, isSheet = false) }
        }
    }

    @Serializable
    private data class NafFile(val sections: List<Node>, val divisions: List<Division>, val subclasses: List<Subclass>)

    @Serializable
    private data class Node(val code: String, val label: String)

    @Serializable
    private data class Division(val code: String, val label: String, val section: String)

    @Serializable
    private data class Subclass(val code: String, val label: String, val division: String, val section: String)

    @Serializable
    private data class RomeFile(val fiches: List<Fiche>)

    @Serializable
    private data class Fiche(val code: String, val label: String, val appellations: List<String> = emptyList())

    @Serializable
    private data class GeoFile(val regions: List<Node>, val departements: List<Dep>)

    @Serializable
    private data class Dep(val code: String, val label: String, val region: String)
}
