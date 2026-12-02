package io.github.lefsurgith.target.core.model.company

/** Legal unit (SIREN level), as published by the official registers. */
data class Company(
    val siren: String,
    /** Exact legal name ("raison sociale"): the name letters must use. */
    val legalName: String,
    /** Name with trade names, for display only. */
    val displayName: String,
    /** NAF rev. 2 subclass of the legal unit, e.g. "62.01Z". */
    val naf: String?,
    /** INSEE workforce band code ("12"), or null when unknown. */
    val sizeBand: String?,
    val legalForm: String?,
    val isAssociation: Boolean,
    val isPublic: Boolean,
    val active: Boolean,
    val creationDate: String?,
    val headOfficeAddress: String?,
    /** The company asked not to be used for commercial prospecting (INSEE register). */
    val commercialOptOut: Boolean,
    /** Date of the latest collective-procedure notice found in BODACC, if any. */
    val collectiveProcedureDate: String?,
    val bodaccCheckedAtEpochMillis: Long?,
    /** SIRENs of legal-person directors (holdings): companies sharing one belong to the same group. */
    val groupSirens: List<String> = emptyList(),
)

/** The establishment that made a company match a campaign. */
data class Establishment(
    val siret: String?,
    val address: String?,
    val postalCode: String?,
    val city: String?,
    val departmentCode: String?,
    val latitude: Double?,
    val longitude: Double?,
    val isHeadOffice: Boolean,
    val active: Boolean,
)

enum class CandidateStatus {
    /** Collected, filters not applied yet. */
    FOUND,

    /** Passed every hard filter: goes to scoring. */
    KEPT,

    /** Failed at least one hard filter: never proposed. */
    REJECTED,

    /** Scored, but below the threshold or refused by the reviewer: never proposed. */
    SCORED,

    /** Scored above the threshold and confirmed by the reviewer: shown in the swipe. */
    PROPOSED,

    /** Swiped right: a letter will be written. */
    SELECTED,

    /** Swiped left. */
    DISMISSED,
}

/** Why a company was eliminated. */
enum class RejectionReason(val label: String) {
    INACTIVE("Entreprise ou établissement fermé"),
    COLLECTIVE_PROCEDURE("Procédure collective publiée au BODACC"),
    NAF_NOT_ALLOWED("Activité hors des secteurs choisis"),
    NAF_EXCLUDED("Activité exclue"),
    SIZE_NOT_ALLOWED("Taille hors des tranches choisies"),
    ORG_KIND_NOT_ALLOWED("Type de structure non choisi"),
    NO_LOCATION("Établissement impossible à localiser"),
    OUT_OF_ZONE("Hors de la zone"),
    ALREADY_APPLIED("Déjà candidaté sur la période"),
    EXCLUDED_COMPANY("Entreprise exclue"),
    EXCLUDED_GROUP("Groupe exclu"),
    EXCLUDED_KEYWORD("Mot-clé exclu"),
    EXCLUDED_CITY("Ville exclue"),
    BODACC_UNCHECKED("Vérification BODACC impossible"),
    RECRUITMENT_AGENCY("Agence d'intérim ou cabinet de recrutement"),
    JOB_NOT_FEASIBLE("Poste inexistant dans ce type de structure ou à cette taille"),
}
