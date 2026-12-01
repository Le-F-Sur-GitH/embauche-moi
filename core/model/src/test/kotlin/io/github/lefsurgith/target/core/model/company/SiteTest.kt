package io.github.lefsurgith.target.core.model.company

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SiteTest {

    @Test
    fun `finds SIRENs written in every usual way`() {
        val text = "SAS au capital de 10 000 €. RCS Aix-en-Provence 552 100 554. " +
            "SIRET : 542 051 180 00012. TVA FR12552100554"
        assertThat(LegalNoticeCheck.sirensIn(text)).containsExactly("552100554", "542051180")
        assertThat(LegalNoticeCheck.sirensIn("Siren 552.100.554")).containsExactly("552100554")
        assertThat(LegalNoticeCheck.sirensIn("552 100 554")).containsExactly("552100554")
    }

    @Test
    fun `ignores numbers failing the checksum`() {
        assertThat(LegalNoticeCheck.sirensIn("Téléphone 04 42 12 34 56, code 123456789")).isEmpty()
    }

    @Test
    fun `validates by SIREN`() {
        val verdict = LegalNoticeCheck.check("Éditeur : EXEMPLE SAS, RCS 552 100 554", "552100554", "EXEMPLE")
        assertThat(verdict).isEqualTo(LegalNoticeCheck.Verdict.SirenMatch)
    }

    @Test
    fun `a legal notice showing another SIREN is another company (trap 11_1)`() {
        val verdict = LegalNoticeCheck.check("Site édité par AUTRE SAS, SIREN 542 051 180", "552100554", "EXEMPLE")
        assertThat(verdict).isEqualTo(LegalNoticeCheck.Verdict.OtherCompany(setOf("542051180")))
    }

    @Test
    fun `validates by exact legal name only without any other SIREN`() {
        assertThat(
            LegalNoticeCheck.check(
                "Ce site est édité par la société Exemple Logiciel.",
                "552100554",
                "EXEMPLE LOGICIEL",
            ),
        )
            .isEqualTo(LegalNoticeCheck.Verdict.NameMatch)
        // A longer name that merely contains it is not the same company.
        assertThat(LegalNoticeCheck.check("Édité par Exemple Logicielle SA", "552100554", "EXEMPLE LOGICIEL"))
            .isEqualTo(LegalNoticeCheck.Verdict.NoEvidence)
        assertThat(LegalNoticeCheck.check("Accueil", "552100554", "AB")).isEqualTo(LegalNoticeCheck.Verdict.NoEvidence)
    }

    @Test
    fun `domain candidates drop legal forms and accents`() {
        assertThat(DomainCandidates.fromNames("ÉLAN NUMÉRIQUE SAS"))
            .containsExactly("elannumerique.fr", "elannumerique.com", "elan-numerique.fr", "elan-numerique.com")
        assertThat(
            DomainCandidates.fromNames("SERENSIA (SERENSIA - ARADUS)"),
        ).containsExactly("serensia.fr", "serensia.com")
        assertThat(DomainCandidates.fromNames("A")).isEmpty()
    }
}
