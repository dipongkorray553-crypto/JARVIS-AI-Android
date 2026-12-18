package com.jarvisai.assistant

import com.jarvisai.assistant.domain.CognitiveBrain
import com.jarvisai.assistant.domain.VisionObservation
import com.jarvisai.assistant.domain.vision.CurrentFrameStore
import com.jarvisai.assistant.domain.vision.ObjectDetectionMapper
import com.jarvisai.assistant.domain.vision.RawDetectedObject
import com.jarvisai.assistant.domain.vision.SceneFrame
import com.jarvisai.assistant.domain.vision.SceneObject
import com.jarvisai.assistant.domain.vision.SceneQuestionRoute
import com.jarvisai.assistant.domain.vision.SceneUnderstandingEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SceneUnderstandingEngineTest {

    private fun obj(
        label: String?,
        confidence: Float? = 0.9f,
        trackingId: Int? = 1,
        left: Float = 0.1f,
        top: Float = 0.1f,
        right: Float = 0.5f,
        bottom: Float = 0.5f
    ) = SceneObject(trackingId, label, confidence, left, top, right, bottom)

    private fun frame(
        objects: List<SceneObject> = emptyList(),
        faces: Int = 0,
        smile: Boolean = false,
        eyesClosed: Boolean = false,
        ocr: String = "",
        ocrAt: Long = 0L,
        observedAt: Long = 1_000L,
        active: Boolean = true,
        seq: Long = 1L
    ) = SceneFrame(
        observedAtMillis = observedAt,
        sequence = seq,
        cameraActive = active,
        objects = objects,
        faceCount = faces,
        smilingCue = smile,
        eyesClosedCue = eyesClosed,
        ocrText = ocr,
        ocrObservedAtMillis = ocrAt,
        frameWidth = 640,
        frameHeight = 480
    )

    @Test fun mapperNormalizesBoxesAndDropsInvalidRects() {
        val mapped = ObjectDetectionMapper.map(
            RawDetectedObject("coffee_mug", 1.4f, 7, left = -50, top = -10, right = 700, bottom = 600),
            imageWidth = 640,
            imageHeight = 480
        )!!
        assertEquals("coffee mug", mapped.label)
        assertEquals(1f, mapped.confidence!!, 0.0001f)
        assertEquals(7, mapped.trackingId)
        assertEquals(0f, mapped.left, 0.0001f)
        assertEquals(0f, mapped.top, 0.0001f)
        assertEquals(1f, mapped.right, 0.0001f)
        assertEquals(1f, mapped.bottom, 0.0001f)
        assertFalse(mapped.isUnknown)

        assertNull(ObjectDetectionMapper.map(RawDetectedObject("cup", 0.8f, 1, 100, 100, 100, 200), 640, 480))
        assertNull(ObjectDetectionMapper.map(RawDetectedObject("cup", 0.8f, 1, 0, 0, 10, 10), 0, 480))
    }

    @Test fun mapperKeepsUnknownObjectsWithoutInventingLabels() {
        val unknown = ObjectDetectionMapper.map(
            RawDetectedObject(null, null, trackingId = null, left = 10, top = 10, right = 100, bottom = 100),
            imageWidth = 200,
            imageHeight = 200
        )!!
        assertTrue(unknown.isUnknown)
        assertEquals("Unclassified object", unknown.displayLabel)
        assertNull(unknown.confidence)

        val unnamed = ObjectDetectionMapper.map(
            RawDetectedObject("unknown", 0.2f, 4, 10, 10, 50, 50), 200, 200
        )!!
        assertTrue(unnamed.isUnknown)

        val badConfidence = ObjectDetectionMapper.map(
            RawDetectedObject("bottle", Float.NaN, 2, 10, 10, 50, 50), 200, 200
        )!!
        assertNull(badConfidence.confidence)

        val mappedAll = ObjectDetectionMapper.mapAll(
            listOf(
                RawDetectedObject("laptop", 0.8f, 1, 0, 0, 100, 100),
                RawDetectedObject(null, null, null, 10, 10, 20, 20),
                RawDetectedObject("bad", 0.4f, 3, 50, 50, 20, 20)
            ),
            200, 200
        )
        assertEquals(2, mappedAll.size)
    }

    @Test fun summaryListsMultipleObservedObjectsWithConfidence() {
        val summary = SceneUnderstandingEngine.summarize(
            frame(
                objects = listOf(
                    obj("bottle", 0.82f, 1),
                    obj("laptop", 0.71f, 2),
                    obj("bottle", 0.66f, 3)
                )
            ),
            nowMillis = 1_200L,
            languageCode = "en"
        )
        assertTrue(summary.fresh)
        assertEquals(3, summary.objectCount)
        assertTrue(summary.spokenText.contains("bottle"))
        assertTrue(summary.spokenText.contains("82%"))
        assertTrue(summary.spokenText.contains("laptop"))
        assertTrue(summary.spokenText.contains("×2"))
        assertTrue(summary.recognizedLabels.containsAll(listOf("bottle", "laptop")))
    }

    @Test fun summarySeparatesUncertainAndUnclassifiedObjects() {
        val summary = SceneUnderstandingEngine.summarize(
            frame(
                objects = listOf(
                    obj("book", 0.9f, 1),
                    obj("cup", 0.25f, 2),
                    obj(null, null, null)
                )
            ),
            nowMillis = 1_200L
        )
        assertEquals(1, summary.uncertainCount)
        assertEquals(1, summary.unknownCount)
        assertTrue(summary.spokenText.contains("uncertain"))
        assertTrue(summary.spokenText.contains("unclassified"))
        assertFalse(summary.recognizedLabels.contains("cup"))
    }

    @Test fun emptyCurrentFrameIsHonestAboutNoRecognition() {
        val summary = SceneUnderstandingEngine.summarize(frame(), nowMillis = 1_200L)
        assertTrue(summary.fresh)
        assertTrue(summary.spokenText.contains("do not clearly recognize", ignoreCase = true))
        assertTrue(summary.spokenText.contains("current frame", ignoreCase = true))
    }

    @Test fun staleObservationIsNeverPresentedAsCurrentFact() {
        val stale = frame(objects = listOf(obj("car", 0.95f)), observedAt = 1_000L)
        val answer = SceneUnderstandingEngine.answer(
            question = "What can you see?",
            frame = stale,
            nowMillis = 1_000L + SceneUnderstandingEngine.DEFAULT_MAX_AGE_MS + 1L
        )
        assertEquals(SceneQuestionRoute.STALE_OBSERVATION, answer.route)
        assertFalse(answer.usedFreshFrame)
        assertTrue(answer.text.contains("stale", ignoreCase = true))
        assertFalse(answer.text.contains("car"))

        val inactive = SceneUnderstandingEngine.answer(
            "What can you see?", frame(objects = listOf(obj("car")), active = false), nowMillis = 1_100L
        )
        assertEquals(SceneQuestionRoute.STALE_OBSERVATION, inactive.route)
        assertTrue(SceneUnderstandingEngine.summarize(frame(), 1_100L, languageCode = "en").fresh)
        assertFalse(SceneUnderstandingEngine.summarize(frame(active = false), 1_100L).fresh)
    }

    @Test fun facePresenceQuestionReportsCountWithoutIdentityOrEmotion() {
        val yes = SceneUnderstandingEngine.answer(
            "Is anyone visible?",
            frame(faces = 2, smile = true, eyesClosed = true),
            nowMillis = 1_200L
        )
        assertEquals(SceneQuestionRoute.FACE_PRESENCE, yes.route)
        assertTrue(yes.text.contains("2"))
        assertTrue(yes.text.contains("face"))
        assertFalse(yes.text.contains("happy", ignoreCase = true))
        assertFalse(yes.text.contains("identity", ignoreCase = true))

        val no = SceneUnderstandingEngine.answer("Is someone there?", frame(faces = 0), nowMillis = 1_200L)
        assertTrue(no.text.contains("No face", ignoreCase = true))
    }

    @Test fun smileCueInSceneSummaryIsCarefullyWorded() {
        val summary = SceneUnderstandingEngine.summarize(
            frame(objects = listOf(obj("laptop")), faces = 1, smile = true, eyesClosed = true),
            nowMillis = 1_200L
        )
        assertTrue(summary.spokenText.contains("visible smile cue"))
        assertTrue(summary.spokenText.contains("not an emotion assessment"))
        assertTrue(summary.spokenText.contains("Eyes appear closed"))
    }

    @Test fun readQuestionRoutesToFreshOcrTextOnly() {
        val fresh = SceneUnderstandingEngine.answer(
            "Read this.",
            frame(ocr = "EXIT 12", ocrAt = 1_100L),
            nowMillis = 1_200L
        )
        assertEquals(SceneQuestionRoute.TEXT_OCR, fresh.route)
        assertTrue(fresh.usedFreshFrame)
        assertTrue(fresh.text.contains("EXIT 12"))

        val staleOcr = SceneUnderstandingEngine.answer(
            "Read this.",
            frame(ocr = "OLD SIGN", ocrAt = 1_000L, observedAt = 4_000L),
            nowMillis = 4_010L
        )
        assertEquals(SceneQuestionRoute.TEXT_OCR, staleOcr.route)
        assertFalse(staleOcr.text.contains("OLD SIGN"))
        assertTrue(staleOcr.text.contains("fresh text", ignoreCase = true))
    }

    @Test fun visionQuestionsAreAnsweredLocallyInBengaliAndHindi() {
        val bengali = SceneUnderstandingEngine.answer(
            "তুমি কী দেখছ?",
            frame(objects = listOf(obj("bottle", 0.9f)), faces = 1),
            nowMillis = 1_200L,
            languageCode = "bn-BD"
        )
        assertEquals(SceneQuestionRoute.OBJECT_SCENE, bengali.route)
        assertTrue(bengali.text.contains("বর্তমান ফ্রেমে"))
        assertTrue(bengali.text.contains("bottle"))

        val bengaliRead = SceneUnderstandingEngine.answer(
            "লেখাটি পড়ো",
            frame(ocr = "বাংলা লেখা", ocrAt = 1_100L),
            nowMillis = 1_200L,
            languageCode = "bn-BD"
        )
        assertEquals(SceneQuestionRoute.TEXT_OCR, bengaliRead.route)
        assertTrue(bengaliRead.text.contains("বাংলা লেখা"))

        val hindi = SceneUnderstandingEngine.answer(
            "क्या दिख रहा है?",
            frame(objects = listOf(obj("chair", 0.88f))),
            nowMillis = 1_200L,
            languageCode = "hi-IN"
        )
        assertEquals(SceneQuestionRoute.OBJECT_SCENE, hindi.route)
        assertTrue(hindi.text.contains("वर्तमान फ़्रेम"))
        assertTrue(hindi.text.contains("chair"))

        val staleBengali = SceneUnderstandingEngine.answer(
            "কেউ আছে?",
            frame(faces = 1, observedAt = 500L),
            nowMillis = 4_000L,
            languageCode = "bn-BD"
        )
        assertEquals(SceneQuestionRoute.STALE_OBSERVATION, staleBengali.route)
        assertTrue(staleBengali.text.contains("পুরোনো"))
    }

    @Test fun currentFrameStoreAttachesOcrOnlyToMatchingSequence() {
        val store = CurrentFrameStore()
        assertNull(store.snapshot())
        store.update(frame(seq = 10L, observedAt = 1_000L))
        assertFalse(store.attachOcr("WRONG FRAME", 1_100L, sequence = 9L))
        assertTrue(store.attachOcr("CURRENT", 1_100L, sequence = 10L))
        val snapshot = store.snapshot()
        assertNotNull(snapshot)
        assertEquals("CURRENT", snapshot!!.ocrText)
        assertEquals(1_100L, snapshot.ocrObservedAtMillis)
        store.clear()
        assertNull(store.snapshot())
        assertFalse(store.attachOcr("AFTER CLEAR", 1_200L))
    }

    @Test fun cognitiveBrainUsesCurrentFrameSceneForObjectQuestions() {
        val brain = CognitiveBrain()
        val scene = frame(
            objects = listOf(obj("laptop", 0.83f, 2)),
            faces = 0,
            observedAt = 5_000L
        )
        val answered = brain.answerVisionQuestion("What can you see?", scene, nowMillis = 5_200L, languageCode = "en")
        assertTrue(answered.contains("laptop"))
        assertTrue(answered.contains("83%"))

        val legacy = brain.answerVisionQuestion("Is anyone visible?", VisionObservation(1, false, false), "", "en")
        assertTrue(legacy.contains("1 face"))
    }
}
