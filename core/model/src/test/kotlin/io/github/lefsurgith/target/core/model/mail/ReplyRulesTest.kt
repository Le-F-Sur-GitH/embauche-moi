package io.github.lefsurgith.target.core.model.mail

import com.google.common.truth.Truth.assertThat
import java.time.LocalDateTime
import org.junit.Test

class ReplyRulesTest {

    @Test
    fun stopOnItsOwnLineIsAnOptOut() {
        assertThat(ReplyRules.isOptOut("STOP")).isTrue()
        assertThat(ReplyRules.isOptOut("Bonjour,\nMerci de ne plus nous contacter.\nCordialement")).isTrue()
        assertThat(ReplyRules.isOptOut("Nous ne pouvons pas donner suite. Stop ou encore ?")).isFalse()
        assertThat(ReplyRules.isOptOut("Bonjour, êtes-vous disponible mardi ?")).isFalse()
        // Our own footer, quoted back in a reply, is not an opt-out.
        val quoted = "Bonjour, avec plaisir pour un appel.\n\nLe 1 déc. 2026, Camille a écrit :\n" +
            "> Madame,\n>\n> STOP\n> $STOP_FOOTER"
        assertThat(ReplyRules.isOptOut(quoted)).isFalse()
        assertThat(ReplyRules.isOptOut("Merci.\n-----Original Message-----\nSTOP")).isFalse()
    }

    @Test
    fun tenWorkdaysSkipWeekends() {
        val friday = LocalDateTime.of(2026, 12, 4, 10, 0).atZone(SendSchedule.ZONE).toInstant()
        val due = ReplyRules.addWorkdays(friday, 10).atZone(SendSchedule.ZONE).toLocalDate()
        assertThat(due.toString()).isEqualTo("2026-12-18")
    }

    @Test
    fun phoneNumbersAreNormalised() {
        assertThat(PhoneNumbers.extract("Standard : 04 42 00 00 00 - Fax +33 (0)4.42.00.00.01, SIREN 552 100 554"))
            .containsExactly("0442000000", "0442000001")
        assertThat(PhoneNumbers.normalize("+33442000000")).isEqualTo("0442000000")
        assertThat(PhoneNumbers.normalize("+441234567890")).isNull()
        assertThat(PhoneNumbers.normalize(null)).isNull()
    }
}
