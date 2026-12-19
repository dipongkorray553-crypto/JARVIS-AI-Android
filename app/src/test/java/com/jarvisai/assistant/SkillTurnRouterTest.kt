package com.jarvisai.assistant

import com.jarvisai.assistant.domain.cognitive.SkillDiscovery
import com.jarvisai.assistant.domain.cognitive.SkillPromptContext
import com.jarvisai.assistant.domain.cognitive.SkillTurnDecision
import com.jarvisai.assistant.domain.cognitive.SkillTurnRouter
import com.jarvisai.assistant.domain.skills.InstalledSkill
import com.jarvisai.assistant.domain.skills.SkillManifest
import com.jarvisai.assistant.domain.skills.SkillTool
import com.jarvisai.assistant.domain.skills.SkillVersion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SkillTurnRouterTest {

    private fun skill(
        id: String,
        name: String = id,
        description: String = "A helpful skill",
        enabled: Boolean = true,
        tools: List<SkillTool> = emptyList()
    ): InstalledSkill = InstalledSkill(
        id = id,
        manifest = SkillManifest(
            name = name,
            description = description,
            version = SkillVersion(1, 2, 0),
            author = "Author",
            license = "Apache-2.0",
            source = "https://github.com/example/demo",
            permissions = tools.map { it.permission }.distinct(),
            tools = tools,
            instructions = "Follow the skill instructions."
        ),
        sourceCommit = "abc123",
        installPath = "/tmp/$id",
        manifestSha256 = "hash",
        enabled = enabled,
        installedAt = 1L,
        updatedAt = 2L
    )

    private val reelsSkill = skill(
        id = "reels-helper",
        name = "reels helper",
        description = "browse reels",
        tools = listOf(SkillTool.OPEN_INSTAGRAM_REELS)
    )

    @Test
    fun existingParserAlwaysWins() {
        assertEquals(
            SkillTurnDecision.None,
            SkillTurnRouter.decide("show me some reels", listOf(reelsSkill), parserHandlesRequest = true)
        )
    }

    @Test
    fun noMatchLeavesConversationUntouched() {
        assertEquals(
            SkillTurnDecision.None,
            SkillTurnRouter.decide("what is the weather", listOf(reelsSkill), parserHandlesRequest = false)
        )
    }

    @Test
    fun conflictInjectsNothing() {
        val twin = reelsSkill.copy(id = "reels-twin")
        assertEquals(
            SkillTurnDecision.None,
            SkillTurnRouter.decide("show me some reels", listOf(reelsSkill, twin), parserHandlesRequest = false)
        )
    }

    @Test
    fun disabledSkillIsNotUsed() {
        assertEquals(
            SkillTurnDecision.None,
            SkillTurnRouter.decide(
                "show me some reels",
                listOf(reelsSkill.copy(enabled = false)),
                parserHandlesRequest = false
            )
        )
    }

    @Test
    fun singleToolMatchRequestsDeclarativeExecution() {
        val decision = SkillTurnRouter.decide("show me some reels", listOf(reelsSkill), parserHandlesRequest = false)
        assertTrue(decision is SkillTurnDecision.Execute)
        val execute = decision as SkillTurnDecision.Execute
        assertEquals("reels-helper", execute.skillId)
        assertEquals(SkillTool.OPEN_INSTAGRAM_REELS, execute.tool)
        assertEquals("1.2.0", execute.version)
    }

    @Test
    fun multiToolMatchProvidesContextOnly() {
        val multi = reelsSkill.copy(
            manifest = reelsSkill.manifest.copy(
                tools = listOf(SkillTool.OPEN_INSTAGRAM, SkillTool.OPEN_INSTAGRAM_REELS)
            )
        )
        val decision = SkillTurnRouter.decide("show me some reels", listOf(multi), parserHandlesRequest = false)
        assertTrue(decision is SkillTurnDecision.UseContext)
        val context = (decision as SkillTurnDecision.UseContext).context
        assertTrue(context.startsWith(SkillPromptContext.START))
        assertTrue(context.endsWith(SkillPromptContext.END))
        assertTrue(context.length <= SkillPromptContext.MAX_CHARS)
    }

    @Test
    fun discoveryIsDeterministic() {
        val first = SkillDiscovery.discover("show me some reels", listOf(reelsSkill))
        val second = SkillDiscovery.discover("show me some reels", listOf(reelsSkill))
        assertEquals(first, second)
    }
}
