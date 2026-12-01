package io.github.lefsurgith.target.core.ai.cv

import com.google.common.truth.Truth.assertThat
import io.github.lefsurgith.target.core.model.cv.CvParsed
import io.github.lefsurgith.target.core.model.cv.Education
import io.github.lefsurgith.target.core.model.cv.Experience
import org.junit.Test

class CvGroundingCheckTest {

    private val cvText = """
        Camille MARTIN
        Expérience : Développeuse Android en alternance, Société Générale Énergie (2023-2025)
        Compétences : gestion de projet, Kotlin, Jetpack Compose
        Formation : BUT Informatique, IUT d'Aix-Marseille
    """.trimIndent()

    @Test
    fun `accepts items present in the text regardless of accents and case`() {
        val parsed = CvParsed(
            skills = listOf("Gestion de projet"),
            tools = listOf("kotlin", "Jetpack Compose"),
            experiences = listOf(Experience(title = "Developpeuse Android", company = "Societe Generale Energie")),
            education = listOf(Education(degree = "BUT Informatique", school = "IUT d'Aix-Marseille")),
        )
        assertThat(CvGroundingCheck.check(parsed, cvText)).isEmpty()
    }

    @Test
    fun `flags invented items`() {
        val parsed = CvParsed(
            tools = listOf("Kotlin", "Swift"),
            softSkills = listOf("Leadership"),
            experiences = listOf(Experience(title = "Développeuse Android", company = "Google")),
        )
        assertThat(CvGroundingCheck.check(parsed, cvText).map { it.value })
            .containsExactly("Swift", "Leadership", "Google")
    }
}
