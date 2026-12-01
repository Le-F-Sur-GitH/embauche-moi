package io.github.lefsurgith.target.core.mail

/** A message read from the inbox, reduced to what reply tracking needs (spec 7.5). */
data class IncomingMail(
    val messageId: String?,
    val inReplyTo: String?,
    val references: List<String>,
    val from: String,
    val subject: String,
    val receivedAtEpochMillis: Long,
    val text: String,
    /** Delivery status notification (multipart/report or a mailer daemon). */
    val isDeliveryReport: Boolean,
    /** `Auto-Submitted` or vacation headers. */
    val isAutoReply: Boolean,
) {
    /** Message-IDs this mail refers to, including those quoted in a bounce body. */
    fun referencedIds(): Set<String> = buildSet {
        inReplyTo?.let { addAll(MESSAGE_ID.findAll(it).map { m -> m.value }) }
        references.forEach { addAll(MESSAGE_ID.findAll(it).map { m -> m.value }) }
        if (isDeliveryReport) addAll(MESSAGE_ID.findAll(text).map { it.value })
    }

    companion object {
        private val MESSAGE_ID = Regex("<[^<>\\s@]+@[^<>\\s]+>")
    }
}
