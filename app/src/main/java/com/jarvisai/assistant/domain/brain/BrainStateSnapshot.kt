package com.jarvisai.assistant.domain.brain

/**
 * Persistable snapshot of JARVIS's own cognitive state. It lives in app
 * preferences, not in any LLM provider, so switching or removing a model can
 * never erase the assistant's context.
 */
data class BrainStateSnapshot(
    val goal: String? = null,
    val facts: Map<String, String> = emptyMap(),
    val turnCount: Int = 0,
    val updatedAt: Long = 0L
) {
    fun encode(): String {
        val out = StringBuilder()
        out.append(FORMAT_VERSION).append('\n')
        out.append("turns:").append(turnCount.coerceAtLeast(0)).append('\n')
        out.append("updated:").append(updatedAt.coerceAtLeast(0L)).append('\n')
        out.append("goal:").append(escape(goal.orEmpty())).append('\n')
        facts.toSortedMap().forEach { (key, value) ->
            out.append("fact:").append(escape(key)).append('=').append(escape(value)).append('\n')
        }
        return out.toString()
    }

    companion object {
        const val FORMAT_VERSION = "jarvis-brain-v1"
        private const val MAX_FACTS = 40
        private const val MAX_VALUE_LENGTH = 400

        /** Returns null for empty or malformed input instead of inventing state. */
        fun decode(raw: String?): BrainStateSnapshot? {
            if (raw.isNullOrBlank()) return null
            val lines = raw.split('\n')
            if (lines.firstOrNull()?.trim() != FORMAT_VERSION) return null
            var goal: String? = null
            var turns = 0
            var updated = 0L
            val facts = LinkedHashMap<String, String>()
            lines.drop(1).forEach { line ->
                when {
                    line.startsWith("turns:") -> turns = line.removePrefix("turns:").toIntOrNull() ?: 0
                    line.startsWith("updated:") -> updated = line.removePrefix("updated:").toLongOrNull() ?: 0L
                    line.startsWith("goal:") -> goal = unescape(line.removePrefix("goal:")).ifBlank { null }
                    line.startsWith("fact:") -> {
                        val body = line.removePrefix("fact:")
                        val separator = body.indexOf('=')
                        if (separator > 0 && facts.size < MAX_FACTS) {
                            val key = unescape(body.substring(0, separator))
                            val value = unescape(body.substring(separator + 1))
                            if (key.isNotBlank() && value.isNotBlank()) facts[key] = value
                        }
                    }
                }
            }
            return BrainStateSnapshot(goal = goal, facts = facts, turnCount = turns, updatedAt = updated)
        }

        private fun escape(value: String): String = buildString {
            value.take(MAX_VALUE_LENGTH).forEach { ch ->
                when (ch) {
                    '\\' -> append("\\\\")
                    '\n' -> append("\\n")
                    '\r' -> append("\\r")
                    '=' -> append("\\e")
                    else -> append(ch)
                }
            }
        }

        private fun unescape(value: String): String = buildString {
            var index = 0
            while (index < value.length) {
                val ch = value[index]
                if (ch == '\\' && index + 1 < value.length) {
                    when (value[index + 1]) {
                        'n' -> append('\n')
                        'r' -> append('\r')
                        'e' -> append('=')
                        '\\' -> append('\\')
                        else -> append(value[index + 1])
                    }
                    index += 2
                } else {
                    append(ch)
                    index++
                }
            }
        }
    }
}
