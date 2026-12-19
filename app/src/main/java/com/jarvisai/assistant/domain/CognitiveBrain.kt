package com.jarvisai.assistant.domain

import com.jarvisai.assistant.domain.brain.*
import com.jarvisai.assistant.domain.vision.SceneFrame
import com.jarvisai.assistant.domain.vision.SceneUnderstandingEngine

/** Pure routing plan. Android effects and all execution remain in their existing modules. */
sealed interface CognitivePlan {
    data class LocalActions(val actions: List<AssistantIntent>) : CognitivePlan
    data class Research(val query: String) : CognitivePlan
    data class ProviderRequest(val agent: AssistantAgent) : CognitivePlan
    data class OfflineReply(val message: String) : CognitivePlan
}

data class VisionObservation(val faceCount: Int, val smilingCue: Boolean, val eyesClosedCue: Boolean)

class CognitiveBrain {
    // Self-owned cognitive brain engines (Phase 2 integration).
    val reasoningEngine: ReasoningEngine = ReasoningEngine
    val decisionEngine: DecisionEngine = DecisionEngine
    val contextEngine: ContextAwarenessEngine = ContextAwarenessEngine
    val workingMemory: WorkingMemory = WorkingMemory()
    val longTermMemory: LongTermMemory = InMemoryLongTermMemory()
    val memoryRetrieval: MemoryRetrieval = MemoryRetrieval
    val memoryRetention: MemoryRetention = MemoryRetention
    val memoryExport: MemoryExport = MemoryExport
    val memoryInferenceEngine: MemoryInferenceEngine = MemoryInferenceEngine
    val episodicMemory: EpisodicMemory = InMemoryEpisodicMemory()
    val knowledgeGraph: KnowledgeGraph = KnowledgeGraph()
    val planningEngine: PlanningEngine = PlanningEngine()
    val personalityEngine: PersonalityEngine = PersonalityEngine
    val emotionalContextEngine: EmotionalContextEngine = EmotionalContextEngine
    val selfReflectionEngine: SelfReflectionEngine = SelfReflectionEngine
    val controlledSelfCorrection: ControlledSelfCorrection = ControlledSelfCorrection
    val toolExecutionEngine: ToolExecutionEngine = ToolExecutionEngine()
    val actionVerificationEngine: ActionVerificationEngine = ActionVerificationEngine()

    fun respondToVision(observation: VisionObservation, languageCode: String, variation: Int = 0): String? =
        VisionContextEngine.faceSummary(
            faceCount = observation.faceCount,
            smiling = observation.smilingCue,
            eyesClosed = observation.eyesClosedCue,
            bengali = languageCode.startsWith("bn", ignoreCase = true),
            variation = variation
        )

    /**
     * Compatibility overload for callers that only have face cues and OCR text. It routes
     * through the same scene engine with an empty object list so no object names are invented.
     */
    fun answerVisionQuestion(
        question: String,
        observation: VisionObservation,
        visibleText: String,
        languageCode: String
    ): String {
        val frame = SceneFrame(
            observedAtMillis = 1L,
            sequence = 1L,
            cameraActive = true,
            objects = emptyList(),
            faceCount = observation.faceCount,
            smilingCue = observation.smilingCue,
            eyesClosedCue = observation.eyesClosedCue,
            ocrText = visibleText,
            ocrObservedAtMillis = if (visibleText.isBlank()) 0L else 1L
        )
        return SceneUnderstandingEngine.answer(
            question = question,
            frame = frame,
            nowMillis = 1L,
            languageCode = languageCode
        ).text
    }

    /** Current-frame question answering grounded in on-device object/face/OCR observations. */
    fun answerVisionQuestion(
        question: String,
        frame: SceneFrame?,
        nowMillis: Long,
        languageCode: String
    ): String = SceneUnderstandingEngine.answer(
        question = question,
        frame = frame,
        nowMillis = nowMillis,
        languageCode = languageCode
    ).text

    fun plan(
        input: String,
        agent: AssistantAgent,
        internetAvailable: Boolean,
        languageCode: String
    ): CognitivePlan {
        val text = input.trim()
        val actions = IntentParser.parseSequence(text)
        if (actions.any { it != AssistantIntent.None }) {
            return CognitivePlan.LocalActions(actions)
        }

        val lower = text.lowercase()
        val explicitResearch = lower.startsWith("research ") || lower.startsWith("search web ")
        if (agent == AssistantAgent.RESEARCH || explicitResearch) {
            if (!internetAvailable) return CognitivePlan.OfflineReply(offlineMessage(languageCode))
            val query = when {
                lower.startsWith("research ") -> text.substringAfter(" ").trim()
                lower.startsWith("search web ") -> text.substringAfter(" ").substringAfter(" ").trim()
                else -> text
            }
            return CognitivePlan.Research(query)
        }

        return if (internetAvailable) {
            CognitivePlan.ProviderRequest(agent)
        } else {
            CognitivePlan.OfflineReply(offlineMessage(languageCode))
        }
    }

    /**
     * S9.1: the Brain can request Skill discovery for a user request. It never
     * executes anything by itself; the adapter and DeviceActionPolicy remain
     * the authorities.
     */
    fun discoverSkills(
        input: String,
        installed: List<com.jarvisai.assistant.domain.skills.InstalledSkill>
    ): com.jarvisai.assistant.domain.cognitive.SkillDiscoveryResult =
        com.jarvisai.assistant.domain.cognitive.SkillDiscovery.discover(input, installed)

    private fun offlineMessage(languageCode: String): String = when {
        languageCode.startsWith("bn", ignoreCase = true) -> "ইন্টারনেট সংযোগ নেই। ফোনের সমর্থিত লোকাল কমান্ড ও সংরক্ষিত নোট ব্যবহার করতে পারি; AI উত্তর বা ওয়েব গবেষণার জন্য সংযোগ ফিরলে আবার চেষ্টা করুন।"
        languageCode.startsWith("hi", ignoreCase = true) -> "इंटरनेट उपलब्ध नहीं है। मैं समर्थित स्थानीय फ़ोन कमांड और सहेजे गए नोट इस्तेमाल कर सकता हूँ; AI उत्तर या वेब शोध के लिए कनेक्शन लौटने पर फिर कोशिश करें।"
        else -> "You're offline. I can still handle supported local phone commands and saved notes; reconnect to use AI responses or web research."
    }
}
