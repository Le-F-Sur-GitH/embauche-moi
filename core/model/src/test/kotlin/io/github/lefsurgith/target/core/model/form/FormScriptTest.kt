package io.github.lefsurgith.target.core.model.form

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class FormScriptTest {

    private val values =
        FormValues("Camille", "Martin", "camille@example.org", "0600000000", "Candidature", "Madame, Monsieur,")

    @Test
    fun neverSubmitsNorTouchesSensitiveFields() {
        val js = FormScript.build(values)
        assertThat(js).doesNotContain(".submit(")
        assertThat(js).doesNotContain(".click(")
        assertThat(js).contains("'password','file'")
    }

    @Test
    fun hostileContentStaysInsideTheJsonLiteral() {
        val js = FormScript.build(values.copy(message = "\"});alert(1);//</script>\u2028"))
        val literal = js.substringAfterLast("})(").removeSuffix(");")
        assertThat(literal).startsWith("{")
        assertThat(literal).doesNotContain("</script>")
        assertThat(literal).contains("\\\"});alert(1);//\\u003c/script>\\u2028")
    }
}
