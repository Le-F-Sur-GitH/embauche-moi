package io.github.lefsurgith.target.core.model.contact

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ContactExtractionTest {

    private val url = "https://exemple-logiciel.fr/contact"

    @Test
    fun `classifies HR and generic addresses and skips technical ones`() {
        val text = "Écrivez-nous : contact@exemple-logiciel.fr. Recrutement : rh@exemple-logiciel.fr. " +
            "Données personnelles : dpo@exemple-logiciel.fr, ne pas répondre : noreply@exemple-logiciel.fr"
        val found = ContactExtraction.emails(text, url, "exemple-logiciel.fr")
        assertThat(found.map { it.email to it.kind }).containsExactly(
            "contact@exemple-logiciel.fr" to ContactKind.GENERIC_EMAIL,
            "rh@exemple-logiciel.fr" to ContactKind.HR_EMAIL,
        )
        assertThat(found.all { it.sameDomain }).isTrue()
    }

    @Test
    fun `a generic address right after a recruitment mention is the recruitment address`() {
        val found = ContactExtraction.emails("Pour postuler, envoyez votre CV à bonjour@exemple.fr", url, "exemple.fr")
        assertThat(found.single().kind).isEqualTo(ContactKind.HR_EMAIL)
    }

    @Test
    fun `reads obfuscated addresses and flags another domain (trap 11_1)`() {
        val found = ContactExtraction.emails(
            "Candidatures : jobs [at] exemple-groupe [dot] com",
            url,
            "exemple-logiciel.fr",
        )
        assertThat(found.single().email).isEqualTo("jobs@exemple-groupe.com")
        assertThat(found.single().sameDomain).isFalse()
    }

    @Test
    fun `named recruiters only with an HR role, gender only from the role grammar`() {
        val text = "Notre équipe : Camille Martin, Chargée de recrutement. Dominique Petit, Responsable RH. " +
            "Paul Durand, Directeur commercial."
        val people = ContactExtraction.people(text, url)
        assertThat(people.map { it.name }).containsExactly("Camille Martin", "Dominique Petit")
        assertThat(people.first { it.name == "Camille Martin" }.gender).isEqualTo(Gender.FEMALE)
        assertThat(people.first { it.name == "Dominique Petit" }.gender).isNull()
    }

    @Test
    fun `salutation is generic unless the name and gender are certain`() {
        fun contact(name: String?, gender: Gender?) =
            Contact("552100554", "rh@x.fr", name, "RH", gender, url, ContactLevel.A, ContactKind.HR_EMAIL)
        assertThat(contact("Camille Martin", Gender.FEMALE).salutation).isEqualTo("Madame Martin,")
        assertThat(contact("Dominique Petit", null).salutation).isEqualTo("Madame, Monsieur,")
        assertThat(contact(null, Gender.MALE).salutation).isEqualTo("Madame, Monsieur,")
    }
}
