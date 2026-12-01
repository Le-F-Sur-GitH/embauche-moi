package io.github.lefsurgith.target.core.model.cv

import kotlinx.serialization.Serializable

/**
 * Structured CV (spec 2.2). Produced by AI, reviewed and edited by the user. Letters only use the
 * validated version of this object, never the raw PDF text.
 */
@Serializable
data class CvParsed(
    val skills: List<String> = emptyList(),
    val experiences: List<Experience> = emptyList(),
    val education: List<Education> = emptyList(),
    val certifications: List<String> = emptyList(),
    val tools: List<String> = emptyList(),
    val softSkills: List<String> = emptyList(),
    val languages: List<String> = emptyList(),
) {
    val isEmpty: Boolean
        get() = skills.isEmpty() && experiences.isEmpty() && education.isEmpty() &&
            certifications.isEmpty() && tools.isEmpty() && softSkills.isEmpty() && languages.isEmpty()

    /** Trims every field and drops blank entries and exact duplicates. */
    fun normalized(): CvParsed = CvParsed(
        skills = skills.cleaned(),
        experiences = experiences.map(Experience::normalized).filterNot(Experience::isBlank).distinct(),
        education = education.map(Education::normalized).filterNot(Education::isBlank).distinct(),
        certifications = certifications.cleaned(),
        tools = tools.cleaned(),
        softSkills = softSkills.cleaned(),
        languages = languages.cleaned(),
    )
}

@Serializable
data class Experience(
    val title: String = "",
    val company: String = "",
    val location: String = "",
    /** Free form as written on the CV ("2023", "sept. 2022"): never reinterpreted. */
    val start: String = "",
    val end: String = "",
    val description: String = "",
) {
    internal fun normalized() = copy(
        title = title.trim(),
        company = company.trim(),
        location = location.trim(),
        start = start.trim(),
        end = end.trim(),
        description = description.trim(),
    )

    internal val isBlank: Boolean get() = title.isBlank() && company.isBlank() && description.isBlank()
}

@Serializable
data class Education(val degree: String = "", val school: String = "", val year: String = "") {
    internal fun normalized() = copy(degree = degree.trim(), school = school.trim(), year = year.trim())

    internal val isBlank: Boolean get() = degree.isBlank() && school.isBlank()
}

private fun List<String>.cleaned(): List<String> = map(String::trim).filter(String::isNotEmpty).distinct()
