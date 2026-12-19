package com.jarvisai.assistant

import com.jarvisai.assistant.domain.CameraBrainState
import com.jarvisai.assistant.domain.CognitiveBrain
import com.jarvisai.assistant.domain.VisionObservation
import com.jarvisai.assistant.domain.VisionContextEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VisionContextEngineTest {
    @Test fun cameraTransitionsFollowCaptureAndAnalysis() {
        assertEquals(CameraBrainState.IDLE, VisionContextEngine.cameraState(active = false, analyzing = false))
        assertEquals(CameraBrainState.VISION, VisionContextEngine.cameraState(active = true, analyzing = false))
        assertEquals(CameraBrainState.ANALYZING, VisionContextEngine.cameraState(active = true, analyzing = true))
    }

    @Test fun noFaceDoesNotGenerateSpokenGreeting() {
        assertNull(VisionContextEngine.faceSummary(faceCount = 0, smiling = false, eyesClosed = false, bengali = true))
    }

    @Test fun visibleSmileIsDescribedAsACueRatherThanAnEmotion() {
        val result = VisionContextEngine.faceSummary(faceCount = 1, smiling = true, eyesClosed = false, bengali = true).orEmpty()
        assertTrue(result.contains("দৃশ্যমান ইঙ্গিত"))
        assertTrue(result.contains("অনুভূতি নিশ্চিত করে না"))
    }

    @Test fun greetingsVaryWithoutChangingTheObservedClaim() {
        val first = VisionContextEngine.faceSummary(1, false, false, true, variation = 0)
        val second = VisionContextEngine.faceSummary(1, false, false, true, variation = 1)
        assertFalse(first == second)
    }

    @Test fun cognitiveBrainRoutesObservedFaceCuesToBengaliResponse() {
        val response = CognitiveBrain().respondToVision(
            VisionObservation(faceCount = 1, smilingCue = true, eyesClosedCue = false), "bn-BD"
        )
        assertTrue(response.orEmpty().contains("দৃশ্যমান ইঙ্গিত"))
    }

    @Test fun cognitiveBrainAnswersQuestionsWithoutInventingUnobservedObjects() {
        val answer = CognitiveBrain().answerVisionQuestion("What is this object?", VisionObservation(1, false, false), "", "en")
        assertFalse(answer.contains("not integrated yet", ignoreCase = true))
        assertTrue(answer.contains("face"))
        assertFalse(answer.contains("bottle", ignoreCase = true))
        assertFalse(answer.contains("laptop", ignoreCase = true))
    }

    @Test fun cognitiveBrainAnswersTextQuestionFromOcrResult() {
        val answer = CognitiveBrain().answerVisionQuestion("Read the visible text", VisionObservation(0, false, false), "HELLO", "en")
        assertTrue(answer.contains("HELLO"))
    }
}
