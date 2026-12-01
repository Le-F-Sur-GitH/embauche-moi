package io.github.lefsurgith.target.core.model.form

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Values typed into a site's contact or careers form (spec 7.4). */
data class FormValues(
    val firstName: String,
    val lastName: String,
    val email: String,
    val phone: String,
    val subject: String,
    val message: String,
)

/**
 * JavaScript that fills the visible fields of a form from [FormValues]. It never submits, never
 * clicks, never touches password, hidden or file fields: the user checks and sends it themselves.
 * Values are passed as a JSON literal, so no content can escape into code.
 */
object FormScript {
    fun build(values: FormValues): String {
        val json = JsonObject(
            mapOf(
                "first" to JsonPrimitive(values.firstName),
                "last" to JsonPrimitive(values.lastName),
                "full" to JsonPrimitive("${values.firstName} ${values.lastName}".trim()),
                "email" to JsonPrimitive(values.email),
                "phone" to JsonPrimitive(values.phone),
                "subject" to JsonPrimitive(values.subject),
                "message" to JsonPrimitive(values.message),
            ),
        ).toString()
            // A JSON string may hold "</script>" or U+2028: harmless in a JS expression, escaped anyway.
            .replace("<", "\\u003c").replace("\u2028", "\\u2028").replace("\u2029", "\\u2029")
        return SCRIPT.replace("__VALUES__", json)
    }

    private val SCRIPT = """
(function(v){
  var filled = 0;
  function key(el){
    var parts = [el.name, el.id, el.placeholder, el.getAttribute('aria-label'), el.getAttribute('autocomplete')];
    if (el.id) { var l = document.querySelector('label[for="' + CSS.escape(el.id) + '"]'); if (l) parts.push(l.textContent); }
    var p = el.closest('label'); if (p) parts.push(p.textContent);
    return parts.filter(Boolean).join(' ').toLowerCase();
  }
  function pick(el){
    var t = (el.type || '').toLowerCase(), k = key(el);
    if (el.tagName === 'TEXTAREA') return v.message;
    if (t === 'email' || /mail/.test(k)) return v.email;
    if (t === 'tel' || /t[ée]l|phone|portable|mobile/.test(k)) return v.phone;
    if (/pr[ée]nom|first|given/.test(k)) return v.first;
    if (/objet|sujet|subject/.test(k)) return v.subject;
    if (/(^|[^a-z])nom([^a-z]|$)|last|surname|family/.test(k)) return v.last;
    if (/name|identit/.test(k)) return v.full;
    if (/message|commentaire|motivation/.test(k)) return v.message;
    return null;
  }
  var fields = document.querySelectorAll('input, textarea');
  for (var i = 0; i < fields.length; i++) {
    var el = fields[i], t = (el.type || 'text').toLowerCase();
    if (['hidden','password','file','submit','button','checkbox','radio','image','reset'].indexOf(t) >= 0) continue;
    if (el.disabled || el.readOnly || el.value || el.offsetParent === null) continue;
    var value = pick(el); if (!value) continue;
    var proto = el.tagName === 'TEXTAREA' ? HTMLTextAreaElement.prototype : HTMLInputElement.prototype;
    Object.getOwnPropertyDescriptor(proto, 'value').set.call(el, value);
    el.dispatchEvent(new Event('input', {bubbles: true}));
    el.dispatchEvent(new Event('change', {bubbles: true}));
    filled++;
  }
  return filled;
})(__VALUES__);
    """.trimIndent()
}
