package io.github.lefsurgith.target.core.model.campaign

import java.time.LocalDate
import java.time.format.DateTimeParseException

/**
 * What prevents a campaign from being marked ready. Empty means ready.
 * Rule of thumb: when a criterion is missing, the search would be too wide, so it is refused
 * rather than defaulted to "everything".
 */
object CampaignValidation {

    fun problems(campaign: Campaign, hasValidatedCv: Boolean, today: LocalDate = LocalDate.now()): List<String> {
        val c = campaign.criteria
        return buildList {
            if (campaign.name.isBlank()) add("Donne un nom à ta recherche.")
            if (c.contracts.isEmpty()) add("Choisis au moins un type de contrat.")
            if (c.romeJobs.isEmpty() &&
                c.freeJobTitles.none(String::isNotBlank)
            ) {
                add("Indique au moins un poste visé.")
            }
            if (!c.allSectors && c.sectors.isEmpty()) {
                add("Choisis au moins un secteur d'activité, ou « Tous les secteurs ».")
            }
            if (c.zones.isEmpty()) add("Choisis au moins une zone géographique.")
            if (c.sizes.isEmpty()) add("Choisis au moins une taille d'entreprise.")
            if (c.orgKinds.isEmpty()) add("Choisis au moins un type de structure (privé, public, associatif).")
            c.zones.filterIsInstance<Zone.Radius>().forEach { z ->
                if (z.radiusKm !in 1..Campaign.MAX_RADIUS_KM) add("Rayon invalide autour de ${z.city}.")
            }
            if (c.startDate.isNotBlank() && !c.startsImmediately) {
                val date = parseDate(c.startDate)
                when {
                    date == null -> add("Date de début invalide.")
                    date.isBefore(today) -> add("La date de début est passée.")
                }
            }
            c.durationMonths?.let { if (it !in 1..60) add("Durée invalide (1 à 60 mois).") }
            if (campaign.threshold !in Campaign.MIN_THRESHOLD..100) add("Seuil de score invalide.")
            if (campaign.weights.total == 0) add("Les pondérations ne peuvent pas toutes être à zéro.")
            if (campaign.tones.isEmpty()) add("Choisis au moins un ton de lettre.")
            if (campaign.reapplyAfterMonths !in 1..36) add("Délai avant nouvelle candidature invalide (1 à 36 mois).")
            if (!hasValidatedCv) {
                add(
                    "Valide un CV dans ton profil : les lettres n'utilisent que des informations vérifiées.",
                )
            }
        }
    }

    private fun parseDate(raw: String): LocalDate? = try {
        LocalDate.parse(raw)
    } catch (_: DateTimeParseException) {
        null
    }
}
