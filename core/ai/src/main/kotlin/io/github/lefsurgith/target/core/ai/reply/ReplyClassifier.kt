package io.github.lefsurgith.target.core.ai.reply

import io.github.lefsurgith.target.core.ai.AiOutcome
import io.github.lefsurgith.target.core.ai.AiTaskRunner
import io.github.lefsurgith.target.core.ai.Effort
import io.github.lefsurgith.target.core.ai.InvalidAiOutput
import io.github.lefsurgith.target.core.ai.prompt.PromptId
import io.github.lefsurgith.target.core.ai.prompt.PromptRepository
import io.github.lefsurgith.target.core.model.ai.LlmTask
import io.github.lefsurgith.target.core.model.mail.InterviewSlot
import io.github.lefsurgith.target.core.model.mail.ReplyClass
import java.time.LocalDate
import java.time.LocalTime
import javax.inject.Inject
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

data class ReplyAnalysis(
    val classification: ReplyClass,
    val summary: String,
    val interview: InterviewSlot?,
    val draftReply: String,
)

data class ReplyInput(
    val company: String,
    val sentSubject: String,
    val receivedIso: String,
    val from: String,
    val subject: String,
    val text: String,
    val candidate: String,
)

/** Classification, one-line summary, interview extraction and draft reply (spec 7.5, 7.10). */
class ReplyClassifier @Inject constructor(private val runner: AiTaskRunner, private val prompts: PromptRepository) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun analyse(input: ReplyInput, campaignId: Long?): AiOutcome<ReplyAnalysis> {
        val prompt = prompts.render(
            id = PROMPT,
            variables = mapOf(
                "company" to input.company,
                "subject" to input.sentSubject,
                "received" to input.receivedIso,
                "from" to input.from,
                "reply_subject" to input.subject,
                "text" to input.text.take(6_000),
                "candidate" to input.candidate,
            ),
            maxOutputTokens = 1_200,
            effort = Effort.LOW,
            deterministic = true,
        )
        return runner.run(LlmTask.REPLY_CLASSIFY, prompt, campaignId) { answer -> parse(answer, input.text) }
    }

    internal fun parse(answer: String, replyText: String): ReplyAnalysis {
        val dto = try {
            json.decodeFromString(Dto.serializer(), answer)
        } catch (e: SerializationException) {
            throw InvalidAiOutput("JSON invalide (${e.message?.take(120)})")
        } catch (e: IllegalArgumentException) {
            throw InvalidAiOutput("JSON invalide (${e.message?.take(120)})")
        }
        val cls = runCatching { ReplyClass.valueOf(dto.classification) }.getOrNull()
            ?: throw InvalidAiOutput("classe inconnue : ${dto.classification.take(30)}")
        if (dto.summary.isBlank()) throw InvalidAiOutput("résumé vide")
        val slot = dto.interview?.takeIf { cls == ReplyClass.INTERVIEW }?.let { i ->
            InterviewSlot(
                date = i.date?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
                time = i.time?.let { runCatching { LocalTime.parse(it) }.getOrNull() },
                place = i.place?.trim()?.takeIf(String::isNotEmpty),
                // A link is kept only if it is written in the reply.
                videoLink = i.videoLink?.trim()?.takeIf { it.isNotEmpty() && replyText.contains(it) },
                contactName = i.contactName?.trim()?.takeIf(String::isNotEmpty),
            )
        }
        return ReplyAnalysis(
            classification = cls,
            summary = dto.summary.trim().replace("—", "-").take(200),
            interview = slot,
            draftReply = if (cls.notifies) dto.draftReply.trim().replace("—", "-") else "",
        )
    }

    @Serializable
    private data class Dto(
        val classification: String,
        val summary: String,
        val interview: Interview? = null,
        @SerialName("draft_reply") val draftReply: String = "",
    )

    @Serializable
    private data class Interview(
        val date: String? = null,
        val time: String? = null,
        val place: String? = null,
        @SerialName("video_link") val videoLink: String? = null,
        @SerialName("contact_name") val contactName: String? = null,
    )

    companion object {
        val PROMPT = PromptId("reply_classify", 1)
    }
}
