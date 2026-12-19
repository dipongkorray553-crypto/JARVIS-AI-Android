package com.jarvisai.assistant

import com.jarvisai.assistant.domain.cognitive.SkillDiscovery
import com.jarvisai.assistant.domain.cognitive.SkillDiscoveryResult
import com.jarvisai.assistant.domain.skills.InstalledSkill
import com.jarvisai.assistant.domain.skills.SkillManifest
import com.jarvisai.assistant.domain.skills.SkillTool
import com.jarvisai.assistant.domain.skills.SkillVersion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SkillDiscoveryTest {

    private fun skill(
        id: String,
        name: String = id,
        description: String = "A helpful assistant skill",
        enabled: Boolean = true,
        instructions: String = "Do the thing.",
        tools: List<SkillTool> = emptyList()
    ): InstalledSkill = InstalledSkill(
        id = id,
        manifest = SkillManifest(
            name = name,
            description = description,
            version = SkillVersion(1, 0, 0),
            author = "Author",
            license = "Apache-2.0",
            source = "https://github.com/example/demo",
            permissions = tools.map { it.permission }.distinct(),
            tools = tools,
            instructions = instructions
        ),
        sourceCommit = "abc123",
        installPath = "/tmp/$id",
        manifestSha256 = "hash",
        enabled = enabled,
        installedAt = 1L,
        updatedAt = 2L
    )

    private val videoSkill = skill(
        id = "video-helper",
        name = "video helper",
        description = "Open YouTube and search videos",
        tools = listOf(SkillTool.OPEN_YOUTUBE)
    )

    @Test
    fun exactMatchWins() {
        val result = SkillDiscovery.discover("open youtube", listOf(videoSkill))
        assertTrue(result is SkillDiscoveryResult.Matches)
        val match = (result as SkillDiscoveryResult.Matches).matches.first()
        assertEquals("video-helper", match.skillId)
        assertTrue(match.reasons.any { it.startsWith("tool:") })
        assertTrue(match.score >= SkillDiscovery.MIN_SCORE)
    }

    @Test
    fun partialMatchStillScores() {
        val result = SkillDiscovery.discover("youtube", listOf(videoSkill))
        assertTrue(result is SkillDiscoveryResult.Matches)
    }

    @Test
    fun noMatchForUnrelatedQuery() {
        val result = SkillDiscovery.discover("weather forecast tomorrow", listOf(videoSkill))
        assertTrue(result is SkillDiscoveryResult.NoMatch)
    }

    @Test
    fun conflictingSkillsAreNotPickedArbitrarily() {
        val a = skill(id = "helper-a", name = "youtube helper", description = "Open YouTube", tools = listOf(SkillTool.OPEN_YOUTUBE))
        val b = skill(id = "helper-b", name = "youtube helper", description = "Open YouTube", tools = listOf(SkillTool.OPEN_YOUTUBE))
        val result = SkillDiscovery.discover("open youtube", listOf(a, b))
        assertTrue(result is SkillDiscoveryResult.Conflict)
        assertEquals(2, (result as SkillDiscoveryResult.Conflict).matches.size)
    }

    @Test
    fun disabledSkillIsNeverDiscovered() {
        val disabled = videoSkill.copy(enabled = false)
        val result = SkillDiscovery.discover("open youtube", listOf(disabled))
        assertTrue(result is SkillDiscoveryResult.NoMatch)
    }

    @Test
    fun malformedSkillIsSkipped() {
        val malformed = videoSkill.copy(
            manifest = videoSkill.manifest.copy(instructions = "  ")
        )
        val result = SkillDiscovery.discover("open youtube", listOf(malformed))
        assertTrue(result is SkillDiscoveryResult.NoMatch)
    }

    @Test
    fun duplicateCandidatesCollapseToOne() {
        val result = SkillDiscovery.discover("open youtube", listOf(videoSkill, videoSkill))
        val matches = (result as SkillDiscoveryResult.Matches).matches
        assertEquals(1, matches.count { it.skillId == "video-helper" })
    }

    @Test
    fun rankingIsDeterministicAndScoreOrdered() {
        val strong = skill(id = "youtube-strong", name = "youtube pro", description = "Open YouTube fast", tools = listOf(SkillTool.OPEN_YOUTUBE))
        val weak = skill(id = "youtube-weak", name = "media helper", description = "Some youtube mention")
        val first = SkillDiscovery.discover("open youtube", listOf(weak, strong))
        val second = SkillDiscovery.discover("open youtube", listOf(weak, strong))
        assertEquals(first, second)
        val matches = (first as SkillDiscoveryResult.Matches).matches
        assertTrue(matches.first().score >= matches.last().score)
        assertEquals("youtube-strong", matches.first().skillId)
    }

    @Test
    fun emptyQueryMatchesNothing() {
        assertTrue(SkillDiscovery.discover("  ", listOf(videoSkill)) is SkillDiscoveryResult.NoMatch)
    }
}
