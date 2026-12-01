package io.github.lefsurgith.target.core.model.letter

import com.google.common.truth.Truth.assertThat
import io.github.lefsurgith.target.core.model.campaign.Campaign
import io.github.lefsurgith.target.core.model.campaign.CampaignCriteria
import io.github.lefsurgith.target.core.model.campaign.ContractType
import io.github.lefsurgith.target.core.model.campaign.LetterTone
import io.github.lefsurgith.target.core.model.campaign.RomeRef
import org.junit.Test

class LetterChecksTest {

    private val campaign = Campaign(
        name = "C",
        criteria = CampaignCriteria(
            contracts = setOf(ContractType.ALTERNANCE),
            startDate = "2027-09-01",
            romeJobs = listOf(RomeRef("M1805", "Développeur / Développeuse informatique")),
        ),
    )

    private val ctx = LetterChecks.Context(
        legalName = "EXEMPLE LOGICIEL",
        otherLegalNames = listOf("AUTRE SOCIETE", "EXEMPLE LOGICIEL"),
        expectedSalutation = LetterChecks.GENERIC_SALUTATION,
        excerptIds = setOf(1L, 2L),
        campaign = campaign,
        blacklist = DefaultBlacklist.PHRASES,
        candidateFullName = "Camille Martin",
    )

    private val filler = "Je souhaite mettre mes compétences en Kotlin et en tests " +
        "au service de projets concrets et utiles. "

    private val goodBody = buildString {
        append(
            "Je vous adresse ma candidature spontanée pour un contrat en alternance comme développeuse informatique ",
        )
        append(
            "chez EXEMPLE LOGICIEL à partir de septembre 2027. Vos solutions de planification pour les équipes de soins ",
        )
        append("correspondent à ce que je veux construire. ")
        repeat(14) { append(filler) }
    }

    private val goodEmail = buildString {
        append("Je vous adresse ma candidature spontanée en alternance chez EXEMPLE LOGICIEL. ")
        repeat(6) { append("Vous trouverez ma lettre et mon CV en pièces jointes pour un premier échange. ") }
    }

    private val letter = Letter(
        campaignId = 1,
        siren = "552100554",
        tone = LetterTone.PRO_SOBRE,
        subject = LetterChecks.subject("Alternance", "Développeuse informatique", "Camille Martin"),
        salutation = "Madame, Monsieur,",
        body = goodBody,
        emailBody = goodEmail,
        facts = listOf(LetterFact("Solutions de planification", 1)),
        status = LetterStatus.READY,
        blockReasons = emptyList(),
        attempts = 1,
        generatedAtEpochMillis = 0,
    )

    @Test
    fun `a correct letter passes`() {
        assertThat(LetterChecks.wordCount(goodBody)).isIn(LetterChecks.MIN_WORDS..LetterChecks.MAX_WORDS)
        assertThat(LetterChecks.check(letter, ctx)).isEmpty()
        assertThat(
            letter.subject,
        ).isEqualTo("Candidature spontanée - Alternance Développeuse informatique - Camille Martin")
    }

    @Test
    fun `another company named is blocked (trap 11_1)`() {
        val bad = letter.copy(body = goodBody + " Comme chez AUTRE SOCIETE, je veux progresser.")
        assertThat(LetterChecks.check(bad, ctx).single()).contains("AUTRE SOCIETE")
    }

    @Test
    fun `missing legal name, wrong salutation and unsourced facts are blocked`() {
        val bad = letter.copy(
            body = goodBody.replace("EXEMPLE LOGICIEL", "votre entreprise"),
            emailBody = goodEmail.replace("EXEMPLE LOGICIEL", "votre entreprise"),
            salutation = "Bonjour,",
            facts = listOf(LetterFact("Leader européen", 99)),
        )
        val problems = LetterChecks.check(bad, ctx)
        assertThat(problems).hasSize(3)
    }

    @Test
    fun `length, blacklist and em dash are blocked`() {
        val tooShort = letter.copy(
            body = "Je suis passionné par EXEMPLE LOGICIEL — alternance en septembre 2027, développeur.",
        )
        val problems = LetterChecks.check(tooShort, ctx).joinToString("\n")
        assertThat(problems).contains("Longueur de la lettre")
        assertThat(problems).contains("passionné")
        assertThat(problems).contains("tiret cadratin")
    }

    @Test
    fun `contract, start date and job must match the campaign`() {
        val wrong = letter.copy(
            body = goodBody.replace("contrat en alternance", "CDI").replace("septembre 2027", "bientôt")
                .replace("développeuse informatique", "assistante"),
            subject = "Candidature spontanée - CDI - Camille Martin",
        )
        val problems = LetterChecks.check(wrong, ctx).joinToString("\n")
        assertThat(problems).contains("contrat")
        assertThat(problems).contains("date de début")
        assertThat(problems).contains("poste visé")
        assertThat(problems).contains("L'objet ne mentionne pas le contrat")
    }
}
