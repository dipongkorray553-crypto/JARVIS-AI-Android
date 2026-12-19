package com.jarvisai.assistant.domain.cognitive

import com.jarvisai.assistant.domain.skills.InstalledSkill

/** One ranked Skill candidate with the evidence for its score. */
data class SkillMatch(
    val skillId: String,
    val name: String,
    val description: String,
    val score: Int,
    val reasons: List<String>,
    val instructions: String
)

sealed interface SkillDiscoveryResult {
    /** A unique best match (plus lower-ranked candidates). */
    data class Matches(val matches: List<SkillMatch>) : SkillDiscoveryResult

    /** Several Skills tie for the best score: do not pick arbitrarily. */
    data class Conflict(val matches: List<SkillMatch>) : SkillDiscoveryResult

    data class NoMatch(val query: String) : SkillDiscoveryResult
}

/**
 * Deterministic intent-to-Skill matching over installed, enabled Skills.
 *
 * It only reads manifest fields that actually exist (name, description,
 * tools). Instruction text is carried for prompt context but is never
 * interpreted as a system instruction here.
 */
object SkillDiscovery {

    const val MIN_SCORE = 3
    const val MAX_CANDIDATES = 3

    private val tokenSplit = Regex("[^\\p{L}\\p{M}\\p{N}]+")

    fun tokens(text: String): List<String> =
        text.lowercase().split(tokenSplit).filter { it.length >= 2 }.distinct()

    fun discover(
        query: String,
        installed: List<InstalledSkill>,
        limit: Int = MAX_CANDIDATES
    ): SkillDiscoveryResult {
        val queryTokens = tokens(query)
        if (queryTokens.isEmpty()) return SkillDiscoveryResult.NoMatch(query)
        val lowerQuery = query.lowercase().trim()

        val candidates = installed
            // Disabled Skills are never discovered; a Skill with blank
            // instructions is malformed and is skipped as well.
            .filter { it.enabled && it.manifest.instructions.isNotBlank() }
            .mapNotNull { skill -> score(skill, lowerQuery, queryTokens) }
            .filter { it.score >= MIN_SCORE }
            .distinctBy { it.skillId }
            .sortedWith(
                compareByDescending<SkillMatch> { it.score }
                    .thenBy { it.name }
                    .thenBy { it.skillId }
            )
            .take(limit)

        if (candidates.isEmpty()) return SkillDiscoveryResult.NoMatch(query)
        val topScore = candidates.first().score
        val tieAtTop = candidates.count { it.score == topScore } > 1
        return if (tieAtTop) {
            SkillDiscoveryResult.Conflict(candidates)
        } else {
            SkillDiscoveryResult.Matches(candidates)
        }
    }

    private fun score(skill: InstalledSkill, lowerQuery: String, queryTokens: List<String>): SkillMatch? {
        val manifest = skill.manifest
        val nameTokens = manifest.name.lowercase().split(tokenSplit)
        val descriptionTokens = manifest.description.lowercase().split(tokenSplit)
        val toolTokens = manifest.tools.flatMap { it.id.lowercase().split(tokenSplit) }

        var score = 0
        val reasons = mutableListOf<String>()
        if (lowerQuery.contains(manifest.name.lowercase())) {
            score += 6
            reasons += "name in query"
        }
        queryTokens.forEach { token ->
            if (nameTokens.contains(token)) {
                score += 3
                reasons += "name:$token"
            }
            if (toolTokens.contains(token)) {
                score += 2
                reasons += "tool:$token"
            }
            if (descriptionTokens.contains(token)) {
                score += 1
                reasons += "description:$token"
            }
        }
        if (score == 0) return null
        return SkillMatch(
            skillId = skill.id,
            name = manifest.name,
            description = manifest.description,
            score = score,
            reasons = reasons.distinct(),
            instructions = manifest.instructions
        )
    }
}
