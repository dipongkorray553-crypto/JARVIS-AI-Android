package com.jarvisai.assistant.domain.cognitive

import com.jarvisai.assistant.domain.skills.InstalledSkill
import com.jarvisai.assistant.domain.skills.SkillTool

/** What the conversation turn should do with Skills. */
sealed interface SkillTurnDecision {
    /** No Skill involved: normal conversation continues untouched. */
    data object None : SkillTurnDecision

    /** Relevant Skill context is injected into the prompt; no action is taken. */
    data class UseContext(val context: String, val skillId: String) : SkillTurnDecision

    /** The Skill requests one declarative action; the adapter validates and audits it. */
    data class Execute(
        val skillId: String,
        val version: String,
        val tool: SkillTool
    ) : SkillTurnDecision
}

/**
 * Decides the Skill role for one user turn.
 *
 * Rules that prevent duplicate execution and arbitrary matches:
 *  - if the existing command parser already handles the request, Skills do nothing;
 *  - only an unambiguous top match is used (conflicts inject nothing);
 *  - an action is requested only when the matched Skill declares exactly one tool;
 *    otherwise the turn gets context only.
 */
object SkillTurnRouter {

    fun decide(
        requestText: String,
        installed: List<InstalledSkill>,
        parserHandlesRequest: Boolean
    ): SkillTurnDecision {
        if (parserHandlesRequest) return SkillTurnDecision.None
        val matches = when (val result = SkillDiscovery.discover(requestText, installed)) {
            is SkillDiscoveryResult.Matches -> result.matches
            // Ambiguous or empty matches never inject context or run actions.
            is SkillDiscoveryResult.Conflict -> return SkillTurnDecision.None
            is SkillDiscoveryResult.NoMatch -> return SkillTurnDecision.None
        }
        val top = matches.first()
        val skill = installed.firstOrNull { it.id == top.skillId } ?: return SkillTurnDecision.None
        val context = SkillPromptContext.build(matches) ?: return SkillTurnDecision.None
        val tools = skill.manifest.tools
        return if (tools.size == 1) {
            SkillTurnDecision.Execute(
                skillId = skill.id,
                version = skill.manifest.version.toString(),
                tool = tools.first()
            )
        } else {
            SkillTurnDecision.UseContext(context = context, skillId = skill.id)
        }
    }
}
