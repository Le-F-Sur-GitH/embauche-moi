package io.github.lefsurgith.target.core.model.mail

import com.google.common.truth.Truth.assertThat
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import kotlin.random.Random
import org.junit.Test

class SendScheduleTest {

    private fun paris(y: Int, m: Int, d: Int, h: Int, min: Int) =
        LocalDateTime.of(y, m, d, h, min).atZone(SendSchedule.ZONE).toInstant()

    @Test
    fun `window is weekdays 8h30 to 18h Paris time`() {
        // Tuesday 1 December 2026.
        assertThat(SendSchedule.nextOpenSlot(paris(2026, 12, 1, 7, 0))).isEqualTo(paris(2026, 12, 1, 8, 30))
        assertThat(SendSchedule.nextOpenSlot(paris(2026, 12, 1, 10, 0))).isEqualTo(paris(2026, 12, 1, 10, 0))
        assertThat(SendSchedule.nextOpenSlot(paris(2026, 12, 1, 18, 0))).isEqualTo(paris(2026, 12, 2, 8, 30))
        // Friday evening goes to Monday morning.
        assertThat(SendSchedule.nextOpenSlot(paris(2026, 12, 4, 19, 0))).isEqualTo(paris(2026, 12, 7, 8, 30))
        assertThat(SendSchedule.nextOpenSlot(paris(2026, 12, 5, 11, 0))).isEqualTo(paris(2026, 12, 7, 8, 30))
    }

    @Test
    fun `spacing is random between 3 and 9 minutes`() {
        val now = paris(2026, 12, 1, 9, 0)
        val previous = paris(2026, 12, 1, 9, 10)
        repeat(50) { seed ->
            val next = SendSchedule.after(previous, now, Random(seed))
            val gap = ChronoUnit.SECONDS.between(previous, next)
            assertThat(gap).isAtLeast(180)
            assertThat(gap).isAtMost(540)
        }
        assertThat(SendSchedule.after(null, now)).isEqualTo(now)
    }

    @Test
    fun `presets match the spec table`() {
        assertThat(MailProvider.YAHOO.smtpHost).isEqualTo("smtp.mail.yahoo.com")
        assertThat(MailProvider.YAHOO.smtpPort).isEqualTo(465)
        assertThat(MailProvider.ICLOUD.smtpSecurity).isEqualTo(Security.STARTTLS)
        assertThat(MailProvider.OUTLOOK.supported).isFalse()
        assertThat(
            MailAccount.from(MailProvider.YAHOO, " Camille@Yahoo.fr ", "Camille").email,
        ).isEqualTo("camille@yahoo.fr")
    }
}
