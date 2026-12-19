package com.jarvisai.assistant.domain.skills

/** Semantic version of a Skill (2 or 3 numeric parts accepted). */
data class SkillVersion(val major: Int, val minor: Int, val patch: Int = 0) : Comparable<SkillVersion> {

    override fun compareTo(other: SkillVersion): Int =
        compareValuesBy(this, other, { it.major }, { it.minor }, { it.patch })

    override fun toString(): String = "$major.$minor.$patch"

    companion object {
        fun parse(raw: String?): SkillVersion? {
            val parts = raw?.trim()?.split('.') ?: return null
            if (parts.size !in 2..3) return null
            val numbers = parts.map { it.toIntOrNull() ?: return null }
            if (numbers.any { it < 0 }) return null
            return SkillVersion(numbers[0], numbers[1], numbers.getOrElse(2) { 0 })
        }
    }
}
