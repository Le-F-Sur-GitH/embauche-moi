package io.github.lefsurgith.target.core.mail

import jakarta.mail.Multipart
import jakarta.mail.Part
import jakarta.mail.internet.MimeMessage

/** Plain text of a message: text/plain preferred, else HTML without tags. */
internal object MailText {
    fun extract(message: MimeMessage, includeAll: Boolean): String =
        buildString { walk(message, includeAll, this) }.trim()

    private fun walk(part: Part, includeAll: Boolean, out: StringBuilder) {
        when {
            part.isMimeType("text/plain") -> out.appendLine(part.content.toString())

            part.isMimeType("text/html") -> if (out.isEmpty() ||
                includeAll
            ) {
                out.appendLine(stripHtml(part.content.toString()))
            }

            part.isMimeType("multipart/alternative") -> {
                val mp = part.content as Multipart
                val plain = (0 until mp.count).map { mp.getBodyPart(it) }.firstOrNull { it.isMimeType("text/plain") }
                if (plain !=
                    null
                ) {
                    walk(plain, includeAll, out)
                } else {
                    (0 until mp.count).forEach { walk(mp.getBodyPart(it), includeAll, out) }
                }
            }

            part.isMimeType("multipart/*") -> {
                val mp = part.content as Multipart
                (0 until mp.count).forEach { walk(mp.getBodyPart(it), includeAll, out) }
            }

            // Bounces quote the original headers (and our Message-ID) in these parts.
            includeAll &&
                (
                    part.isMimeType("message/rfc822") || part.isMimeType("text/rfc822-headers") ||
                        part.isMimeType("message/delivery-status")
                    ) -> {
                when (val c = part.content) {
                    is MimeMessage -> {
                        out.appendLine("Message-ID: ${c.messageID}")
                        walk(c, true, out)
                    }

                    is java.io.InputStream -> out.appendLine(c.readBytes().toString(Charsets.UTF_8))

                    else -> out.appendLine(c.toString())
                }
            }
        }
    }

    fun stripHtml(html: String): String = html
        .replace(Regex("(?is)<(script|style)[^>]*>.*?</\\1>"), " ")
        .replace(Regex("(?i)<br\\s*/?>|</p>|</div>"), "\n")
        .replace(Regex("<[^>]+>"), " ")
        .replace(
            "&nbsp;",
            " ",
        ).replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").replace("&#39;", "'").replace("&quot;", "\"")
        .replace(Regex("[ \\t]+"), " ")
        .replace(Regex("\\s*\\n\\s*"), "\n")
        .trim()
}
