package com.jarvisai.assistant

import com.jarvisai.assistant.domain.cognitive.ConversationEngine
import com.jarvisai.assistant.domain.cognitive.ConversationGoal
import com.jarvisai.assistant.domain.cognitive.CognitiveOrchestrator
import com.jarvisai.assistant.domain.cognitive.InitiativeLevel
import com.jarvisai.assistant.domain.cognitive.IntelligenceMode
import com.jarvisai.assistant.domain.cognitive.KnowledgeRetrievalEngine
import com.jarvisai.assistant.domain.cognitive.LocalKnowledgeItem
import com.jarvisai.assistant.domain.cognitive.LocalModelAvailability
import com.jarvisai.assistant.domain.cognitive.ProactiveAction
import com.jarvisai.assistant.domain.cognitive.ProactiveEngine
import com.jarvisai.assistant.domain.cognitive.ProactiveSignals
import com.jarvisai.assistant.domain.cognitive.ProviderSelectionPolicy
import com.jarvisai.assistant.domain.cognitive.UnavailableLocalModelProvider
import com.jarvisai.assistant.ui.components.AvatarExpression
import com.jarvisai.assistant.ui.components.OrbVisualState
import com.jarvisai.assistant.ui.components.expressionFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CognitiveCompanionTest {

    // ---------- Conversation: multi-turn follow-ups depend on real answers ----------

    @Test
    fun followUpQuestionsAdvanceOnlyAsSlotsAreFilled() {
        val engine = ConversationEngine()
        engine.observeUserTurn("I want to create an Android application")
        assertEquals(ConversationGoal.CREATE_APP, engine.currentGoal())
        assertEquals("Android", engine.fact("platform"))

        val focusQuestion = engine.nextFollowUp("en-US")
        assertNotNull(focusQuestion)
        assertTrue(focusQuestion!!.contains("design or functionality"))

        engine.observeUserTurn("The functionality")
        assertEquals("functionality", engine.fact("focus"))
        val problemQuestion = engine.nextFollowUp("en-US")
        assertNotNull(problemQuestion)
        assertTrue(problemQuestion!!.contains("biggest problem"))

        engine.observeUserTurn("Login crashes every time")
        assertNotNull(engine.fact("problem"))
        val timelineQuestion = engine.nextFollowUp("en-US")
        assertNotNull(timelineQuestion)
        assertTrue(timelineQuestion!!.contains("first version"))

        engine.observeUserTurn("tomorrow")
        assertNull(engine.nextFollowUp("en-US"))
    }

    @Test
    fun bengaliTurnsDriveBengaliFollowUps() {
        val engine = ConversationEngine()
        engine.observeUserTurn("আমি একটা অ্যান্ড্রয়েড অ্যাপ বানাতে চাই")
        assertEquals(ConversationGoal.CREATE_APP, engine.currentGoal())
        val question = engine.nextFollowUp("bn-BD")
        assertNotNull(question)
        assertTrue(question!!.contains("ডিজাইন"))
    }

    @Test
    fun referencesResolveToTheTrackedGoalTitle() {
        val engine = ConversationEngine()
        engine.observeUserTurn("I want to create an Android application")
        assertEquals("Android app", engine.resolveReference("Tell me more about that project"))
        assertEquals("Android app", engine.resolveReference("What about the previous one?"))
        assertNull(engine.resolveReference("What is the weather today?"))
    }

    @Test
    fun vagueTurnsAskForClarificationOnlyWithoutContext() {
        val engine = ConversationEngine()
        engine.observeUserTurn("yes")
        val clarification = engine.clarificationQuestion("en-US")
        assertNotNull(clarification)
        assertTrue(clarification!!.contains("more about"))

        engine.observeUserTurn("I want to create an Android application")
        assertNull(engine.clarificationQuestion("en-US"))
    }

    @Test
    fun unknownTopicsProduceNoFollowUp() {
        val engine = ConversationEngine()
        engine.observeUserTurn("hello there")
        assertNull(engine.nextFollowUp("en-US"))
    }

    // ---------- Proactive initiative: scoring, quiet hours, interruption policy ----------

    private fun signals(
        now: Long = 100_000_000L,
        minute: Int = 600,
        score: Double = 0.8,
        last: Long? = null,
        recent: List<String> = emptyList(),
        call: Boolean = false,
        media: Boolean = false,
        micBusy: Boolean = false,
        generating: Boolean = false,
        dueSoon: Boolean = false
    ) = ProactiveSignals(
        nowMillis = now,
        minuteOfDay = minute,
        quietStartMinute = 22 * 60,
        quietEndMinute = 7 * 60,
        lastSuggestionAtMillis = last,
        recentSuggestionKeys = recent,
        callActive = call,
        mediaActive = media,
        microphoneBusy = micBusy,
        generating = generating,
        relevanceScore = score,
        taskDueSoon = dueSoon
    )

    @Test
    fun proactiveEngineStaysSilentWhenDisabledOrInQuietHours() {
        assertEquals(
            ProactiveAction.STAY_SILENT,
            ProactiveEngine.decide(InitiativeLevel.OFF, signals(), "task").action
        )
        // 23:30 and 03:00 are inside a 22:00-07:00 window that crosses midnight.
        assertTrue(ProactiveEngine.inQuietHours(23 * 60 + 30, 22 * 60, 7 * 60))
        assertTrue(ProactiveEngine.inQuietHours(3 * 60, 22 * 60, 7 * 60))
        assertTrue(!ProactiveEngine.inQuietHours(12 * 60, 22 * 60, 7 * 60))
        assertEquals(
            ProactiveAction.STAY_SILENT,
            ProactiveEngine.decide(InitiativeLevel.PROACTIVE, signals(minute = 23 * 60), "task").action
        )
    }

    @Test
    fun proactiveEngineNeverInterruptsCallsMediaOrActiveConversation() {
        assertEquals(
            ProactiveAction.STAY_SILENT,
            ProactiveEngine.decide(InitiativeLevel.PROACTIVE, signals(call = true), "task").action
        )
        assertEquals(
            ProactiveAction.STAY_SILENT,
            ProactiveEngine.decide(InitiativeLevel.PROACTIVE, signals(media = true), "task").action
        )
        assertEquals(
            ProactiveAction.STAY_SILENT,
            ProactiveEngine.decide(InitiativeLevel.PROACTIVE, signals(micBusy = true), "task").action
        )
        assertEquals(
            ProactiveAction.STAY_SILENT,
            ProactiveEngine.decide(InitiativeLevel.PROACTIVE, signals(generating = true), "task").action
        )
    }

    @Test
    fun proactiveEngineBlocksDuplicatesAndRespectsCooldown() {
        assertEquals(
            ProactiveAction.STAY_SILENT,
            ProactiveEngine.decide(
                InitiativeLevel.BALANCED,
                signals(recent = listOf("task")),
                "task"
            ).action
        )
        val now = 100_000_000L
        assertEquals(
            ProactiveAction.STAY_SILENT,
            ProactiveEngine.decide(
                InitiativeLevel.BALANCED,
                signals(now = now, last = now - 60_000L),
                "other"
            ).action
        )
    }

    @Test
    fun proactiveEngineAppliesRelevanceThresholdsByLevel() {
        assertEquals(
            ProactiveAction.STAY_SILENT,
            ProactiveEngine.decide(InitiativeLevel.LOW, signals(score = 0.8), "task").action
        )
        assertEquals(
            ProactiveAction.SHOW_SUGGESTION,
            ProactiveEngine.decide(InitiativeLevel.BALANCED, signals(score = 0.8), "task").action
        )
        assertEquals(
            ProactiveAction.SPEAK_NOW,
            ProactiveEngine.decide(InitiativeLevel.PROACTIVE, signals(score = 0.9), "task").action
        )
        assertEquals(
            ProactiveAction.CREATE_REMINDER,
            ProactiveEngine.decide(InitiativeLevel.BALANCED, signals(score = 0.8, dueSoon = true), "task").action
        )
    }

    // ---------- Knowledge retrieval: ranking, freshness, attribution inputs ----------

    private fun item(id: String, title: String, content: String, updated: Long) =
        LocalKnowledgeItem(id, title, content, "Saved note", updated)

    @Test
    fun knowledgeSearchRanksTitleHitsFirstAndReportsMatchedTerms() {
        val now = 10_000_000_000L
        val items = listOf(
            item("n1", "Shopping list", "Buy milk and eggs", now - 86_400_000L),
            item("n2", "Android login bug", "Login crashes on app start", now - 3_600_000L)
        )
        val hits = KnowledgeRetrievalEngine.search("android login crashes", items, now)
        assertEquals(1, hits.size)
        assertEquals("n2", hits[0].item.id)
        assertTrue(hits[0].matchedTerms.containsAll(listOf("android", "login", "crashes")))
    }

    @Test
    fun knowledgeSearchUsesFreshnessAsTiebreakAndRejectsEmptyQueries() {
        val now = 10_000_000_000L
        val older = item("old", "Release plan", "ship v2", now - 30L * 86_400_000L)
        val newer = item("new", "Release plan", "ship v2", now - 3_600_000L)
        val hits = KnowledgeRetrievalEngine.search("release plan", listOf(older, newer), now)
        assertEquals(listOf("new", "old"), hits.map { it.item.id })
        assertTrue(KnowledgeRetrievalEngine.search("  ", listOf(older), now).isEmpty())
        assertTrue(KnowledgeRetrievalEngine.search("zzzqqq", listOf(older), now).isEmpty())
    }

    @Test
    fun knowledgeSearchMatchesBengaliTerms() {
        val now = 10_000_000_000L
        val items = listOf(item("bn", "সমস্যা", "লগইন সমস্যা ঠিক করা", now))
        val hits = KnowledgeRetrievalEngine.search("লগইন সমস্যা", items, now)
        assertEquals(1, hits.size)
        assertEquals("bn", hits[0].item.id)
    }

    // ---------- Provider independence: local unavailable is honest ----------

    @Test
    fun bundledLocalProviderHonestlyReportsUnavailable() {
        val availability = UnavailableLocalModelProvider.availability()
        assertTrue(!availability.available)
        assertTrue(availability.reason.contains("never downloaded without explicit user consent"))
    }

    @Test
    fun providerSelectionPrefersAvailableLocalThenCloudThenOfflineRules() {
        val localReady = LocalModelAvailability(true, "ready", "MEDIUM")
        val localOff = UnavailableLocalModelProvider.availability()
        assertEquals(
            IntelligenceMode.LOCAL_MODEL,
            ProviderSelectionPolicy.select(localReady, cloudConfigured = true, hasInternet = true)
        )
        assertEquals(
            IntelligenceMode.CLOUD_PROVIDER,
            ProviderSelectionPolicy.select(localOff, cloudConfigured = true, hasInternet = true)
        )
        assertEquals(
            IntelligenceMode.OFFLINE_RULES,
            ProviderSelectionPolicy.select(localOff, cloudConfigured = true, hasInternet = false)
        )
        assertEquals(
            IntelligenceMode.OFFLINE_RULES,
            ProviderSelectionPolicy.select(localOff, cloudConfigured = false, hasInternet = true)
        )
    }

    @Test
    fun deviceTiersAreCapabilityRecommendationsOnly() {
        assertTrue(ProviderSelectionPolicy.recommendedTier(0, 0).startsWith("NONE"))
        assertTrue(ProviderSelectionPolicy.recommendedTier(4096, 4).startsWith("MEDIUM"))
        assertTrue(ProviderSelectionPolicy.recommendedTier(8192, 8).startsWith("HIGH"))
    }

    // ---------- Orchestrator: offline enrichment uses real saved items + follow-up ----------

    @Test
    fun offlineEnrichmentAddsRealSavedItemsAndContextualFollowUp() {
        val orchestrator = CognitiveOrchestrator()
        orchestrator.observeUserTurn("I want to create an Android application")
        val now = 10_000_000_000L
        val items = listOf(item("n1", "Android login fix", "Crash when login token expires", now))
        val enriched = orchestrator.enrichOfflineReply(
            baseMessage = "You are offline.",
            userText = "I want to create an Android application",
            languageCode = "en-US",
            knowledgeItems = items,
            nowMillis = now
        )
        assertTrue(enriched.startsWith("You are offline."))
        assertTrue(enriched.contains("Android login fix"))
        assertTrue(enriched.contains("Saved note"))
        assertTrue(enriched.contains("design or functionality"))
    }

    @Test
    fun offlineEnrichmentLeavesReplyUnchangedWithoutHitsOrGoal() {
        val orchestrator = CognitiveOrchestrator()
        orchestrator.observeUserTurn("hello")
        val enriched = orchestrator.enrichOfflineReply(
            baseMessage = "You are offline.",
            userText = "hello",
            languageCode = "en-US",
            knowledgeItems = emptyList(),
            nowMillis = 1_000L
        )
        assertEquals("You are offline.", enriched)
    }

    @Test
    fun healthSnapshotReportsModeAndCountsWithoutContent() {
        val snapshot = CognitiveOrchestrator().healthSnapshot(
            mode = IntelligenceMode.OFFLINE_RULES,
            localAvailable = false,
            memoryItemCount = 3,
            noteItemCount = 5,
            lastTurnAtMillis = 42L
        )
        assertEquals(IntelligenceMode.OFFLINE_RULES, snapshot.mode)
        assertTrue(!snapshot.localModelAvailable)
        assertEquals(3, snapshot.memoryItemCount)
        assertEquals(5, snapshot.noteItemCount)
        assertEquals(42L, snapshot.lastTurnAtMillis)
    }

    // ---------- Avatar expressions derive from real orb state ----------

    @Test
    fun expressionsFollowRealOrbStates() {
        assertEquals(AvatarExpression.ERROR, expressionFor(OrbVisualState.ERROR))
        assertEquals(AvatarExpression.WARNING, expressionFor(OrbVisualState.OFFLINE))
        assertEquals(AvatarExpression.LISTENING, expressionFor(OrbVisualState.LISTENING))
        assertEquals(AvatarExpression.CURIOUS, expressionFor(OrbVisualState.LISTENING, followUpActive = true))
        assertEquals(AvatarExpression.CURIOUS, expressionFor(OrbVisualState.WAKE_WORD))
        assertEquals(AvatarExpression.THINKING, expressionFor(OrbVisualState.REASONING))
        assertEquals(AvatarExpression.PROCESSING, expressionFor(OrbVisualState.PROCESSING))
        assertEquals(AvatarExpression.SPEAKING, expressionFor(OrbVisualState.SPEAKING))
        assertEquals(AvatarExpression.VISION_ACTIVE, expressionFor(OrbVisualState.VISION))
        assertEquals(AvatarExpression.IDLE, expressionFor(OrbVisualState.IDLE))
    }
}
