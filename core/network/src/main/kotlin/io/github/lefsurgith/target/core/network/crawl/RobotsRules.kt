package io.github.lefsurgith.target.core.network.crawl

/**
 * Minimal robots.txt reader (spec 10: crawl respects robots.txt). Applies the group for our agent
 * if there is one, else the `*` group; longest matching rule wins, Allow wins ties; `*` and `$`
 * wildcards supported.
 */
class RobotsRules private constructor(private val rules: List<Rule>) {

    private data class Rule(val allow: Boolean, val pattern: Regex, val length: Int)

    fun isAllowed(path: String): Boolean {
        val target = path.ifEmpty { "/" }
        val match = rules.filter { it.pattern.containsMatchIn(target) }
            .maxWithOrNull(compareBy<Rule> { it.length }.thenBy { if (it.allow) 1 else 0 })
        return match?.allow ?: true
    }

    companion object {
        val ALLOW_ALL = RobotsRules(emptyList())

        /** Everything forbidden: used when robots.txt cannot be read for a server-side reason. */
        val DENY_ALL = RobotsRules(listOf(Rule(allow = false, pattern = Regex("^/"), length = 1)))

        fun parse(content: String, agent: String): RobotsRules {
            val groups = mutableListOf<Pair<MutableList<String>, MutableList<Pair<Boolean, String>>>>()
            var current: Pair<MutableList<String>, MutableList<Pair<Boolean, String>>>? = null
            var lastWasAgent = false
            content.lineSequence().map { it.substringBefore('#').trim() }.filter { it.isNotEmpty() }.forEach { line ->
                val key = line.substringBefore(':').trim().lowercase()
                val value = line.substringAfter(':', "").trim()
                when (key) {
                    "user-agent" -> {
                        if (current == null || !lastWasAgent) {
                            current = mutableListOf<String>() to mutableListOf()
                            groups += current!!
                        }
                        current!!.first += value.lowercase()
                        lastWasAgent = true
                    }

                    "allow", "disallow" -> {
                        current?.second?.add((key == "allow") to value)
                        lastWasAgent = false
                    }

                    else -> lastWasAgent = false
                }
            }
            val token = agent.substringBefore('/').lowercase()
            val group = groups.firstOrNull { g -> g.first.any { it != "*" && token.contains(it) } }
                ?: groups.firstOrNull { "*" in it.first }
                ?: return ALLOW_ALL
            return RobotsRules(
                group.second.filter { it.second.isNotEmpty() }.map { (allow, path) ->
                    Rule(allow, toRegex(path), path.length)
                },
            )
        }

        private fun toRegex(path: String): Regex {
            val anchoredEnd = path.endsWith("$")
            val body = path.removeSuffix("$").split("*").joinToString(".*") { Regex.escape(it) }
            return Regex("^" + body + if (anchoredEnd) "$" else "")
        }
    }
}
