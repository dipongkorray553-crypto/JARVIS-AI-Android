package com.jarvisai.assistant.domain.vision

import kotlin.math.roundToInt

/**
 * Pure-Kotlin real-time scene models and engine. Android/ML Kit adapters map detector output
 * into these structures so summaries, routing and freshness rules can be verified on the JVM.
 */

/** Raw detector output before normalization (mirrors ML Kit bounding box/labels). */
data class RawDetectedObject(
    val label: String?,
    val confidence: Float?,
    val trackingId: Int?,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int
)

/** One detected object with a normalized [0..1] bounding box in the upright frame. */
data class SceneObject(
    val trackingId: Int?,
    val label: String?,
    val confidence: Float?,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val isUnknown: Boolean
        get() = label.isNullOrBlank() || label.equals(UNKNOWN_LABEL, ignoreCase = true)

    val displayLabel: String
        get() = if (isUnknown) "Unclassified object" else label.orEmpty()

    companion object {
        const val UNKNOWN_LABEL = "unknown"
    }
}

object ObjectDetectionMapper {
    fun map(raw: RawDetectedObject, imageWidth: Int, imageHeight: Int): SceneObject? {
        if (imageWidth <= 0 || imageHeight <= 0) return null
        val w = imageWidth.toFloat()
        val h = imageHeight.toFloat()
        val left = (raw.left / w).coerceIn(0f, 1f)
        val top = (raw.top / h).coerceIn(0f, 1f)
        val right = (raw.right / w).coerceIn(0f, 1f)
        val bottom = (raw.bottom / h).coerceIn(0f, 1f)
        if (right <= left || bottom <= top) return null

        val normalizedLabel = raw.label
            ?.trim()
            ?.replace('_', ' ')
            ?.takeIf { it.isNotEmpty() && !it.equals(SceneObject.UNKNOWN_LABEL, ignoreCase = true) }
        val confidence = raw.confidence
            ?.takeIf { it.isFinite() }
            ?.coerceIn(0f, 1f)

        return SceneObject(
            trackingId = raw.trackingId,
            label = normalizedLabel,
            confidence = confidence,
            left = left,
            top = top,
            right = right,
            bottom = bottom
        )
    }

    fun mapAll(rawObjects: List<RawDetectedObject>, imageWidth: Int, imageHeight: Int): List<SceneObject> =
        rawObjects.mapNotNull { map(it, imageWidth, imageHeight) }
}

/**
 * Latest observation for the camera frame. Timestamps let the engine reject stale data instead
 * of presenting an old result as a current-frame fact.
 */
data class SceneFrame(
    val observedAtMillis: Long = 0L,
    val sequence: Long = 0L,
    val cameraActive: Boolean = false,
    val objects: List<SceneObject> = emptyList(),
    val faceCount: Int = 0,
    val smilingCue: Boolean = false,
    val eyesClosedCue: Boolean = false,
    val ocrText: String = "",
    val ocrObservedAtMillis: Long = 0L,
    val frameWidth: Int = 0,
    val frameHeight: Int = 0
)

/** Thread-safe holder for the latest scene frame; OCR is attached only to the matching frame. */
class CurrentFrameStore {
    private val lock = Any()
    private var current: SceneFrame? = null

    fun update(frame: SceneFrame) {
        synchronized(lock) { current = frame }
    }

    fun attachOcr(text: String, observedAtMillis: Long, sequence: Long? = null): Boolean {
        synchronized(lock) {
            val existing = current ?: return false
            if (sequence != null && existing.sequence != sequence) return false
            current = existing.copy(ocrText = text, ocrObservedAtMillis = observedAtMillis)
            return true
        }
    }

    fun snapshot(): SceneFrame? = synchronized(lock) { current }

    fun clear() {
        synchronized(lock) { current = null }
    }
}

enum class SceneQuestionRoute {
    TEXT_OCR,
    FACE_PRESENCE,
    OBJECT_SCENE,
    GENERAL_SCENE,
    STALE_OBSERVATION
}

data class SceneSummary(
    val fresh: Boolean,
    val spokenText: String,
    val objectCount: Int = 0,
    val recognizedLabels: List<String> = emptyList(),
    val unknownCount: Int = 0,
    val uncertainCount: Int = 0,
    val faceCount: Int = 0
)

data class SceneAnswer(
    val text: String,
    val route: SceneQuestionRoute,
    val usedFreshFrame: Boolean
)

/**
 * Builds careful, grounded answers from the latest on-device observation. It never invents
 * object names, identity or emotions, and only treats fresh frames as current facts.
 */
object SceneUnderstandingEngine {
    const val DEFAULT_MAX_AGE_MS = 2_000L
    const val DEFAULT_OCR_MAX_AGE_MS = 3_000L
    const val CONFIDENCE_THRESHOLD = 0.5f
    private const val MAX_LABELS = 6

    private val readKeywords = listOf(
        "read", "text", "written", "writing", "scan the page",
        "লেখা", "লিখা", "পড়", "পড়ো", "পড়ুন",
        "पढ़", "पढ़ो", "पढ़ें", "टेक्स्ट", "लिखा"
    )
    private val faceKeywords = listOf(
        "anyone", "anybody", "someone", "somebody", "person", "people", "face", "faces",
        "কেউ", "মুখ", "মানুষ",
        "कोई", "चेहरा", "चेहरे", "व्यक्ति", "इंसान"
    )
    private val sceneKeywords = listOf(
        "what can you see", "what do you see", "what is this", "what is that", "what's this",
        "describe", "object", "objects", "see", "visible", "look",
        "দেখ", "কী", "কি", "বস্তু", "জিনিস",
        "देख", "क्या", "वस्तु", "चीज़", "चीज"
    )

    private fun isFresh(frame: SceneFrame?, nowMillis: Long, maxAgeMillis: Long): Boolean {
        if (frame == null || !frame.cameraActive || frame.observedAtMillis <= 0L) return false
        val age = nowMillis - frame.observedAtMillis
        return age in 0..maxAgeMillis
    }

    private fun isOcrFresh(frame: SceneFrame, nowMillis: Long, ocrMaxAgeMillis: Long): Boolean {
        if (frame.ocrText.isBlank() || frame.ocrObservedAtMillis <= 0L) return false
        val age = nowMillis - frame.ocrObservedAtMillis
        return age in 0..ocrMaxAgeMillis
    }

    fun routeQuestion(question: String): SceneQuestionRoute {
        val q = question.lowercase()
        return when {
            readKeywords.any { q.contains(it) } -> SceneQuestionRoute.TEXT_OCR
            faceKeywords.any { q.contains(it) } -> SceneQuestionRoute.FACE_PRESENCE
            sceneKeywords.any { q.contains(it) } -> SceneQuestionRoute.OBJECT_SCENE
            else -> SceneQuestionRoute.GENERAL_SCENE
        }
    }

    fun answer(
        question: String,
        frame: SceneFrame?,
        nowMillis: Long,
        maxAgeMillis: Long = DEFAULT_MAX_AGE_MS,
        ocrMaxAgeMillis: Long = DEFAULT_OCR_MAX_AGE_MS,
        languageCode: String = "en"
    ): SceneAnswer {
        val route = routeQuestion(question)
        val lang = languageOf(languageCode)
        if (!isFresh(frame, nowMillis, maxAgeMillis)) {
            return SceneAnswer(staleMessage(lang), SceneQuestionRoute.STALE_OBSERVATION, usedFreshFrame = false)
        }
        val freshFrame = frame!!
        return when (route) {
            SceneQuestionRoute.TEXT_OCR -> {
                if (!isOcrFresh(freshFrame, nowMillis, ocrMaxAgeMillis)) {
                    SceneAnswer(noOcrMessage(lang), SceneQuestionRoute.TEXT_OCR, usedFreshFrame = true)
                } else {
                    SceneAnswer(
                        ocrPrefix(lang) + freshFrame.ocrText.trim().take(600),
                        SceneQuestionRoute.TEXT_OCR,
                        usedFreshFrame = true
                    )
                }
            }
            SceneQuestionRoute.FACE_PRESENCE -> {
                val text = if (freshFrame.faceCount > 0) {
                    when (lang) {
                        "bn" -> "হ্যাঁ, বর্তমান ফ্রেমে ${freshFrame.faceCount}টি মুখ দেখা যাচ্ছে।"
                        "hi" -> "हाँ, वर्तमान फ़्रेम में ${freshFrame.faceCount} चेहरा/चेहरे दिख रहे हैं।"
                        else -> "Yes, ${freshFrame.faceCount} ${if (freshFrame.faceCount == 1) "face is" else "faces are"} visible in the current frame."
                    }
                } else {
                    when (lang) {
                        "bn" -> "না, বর্তমান ফ্রেমে কোনো মুখ দেখা যাচ্ছে না।"
                        "hi" -> "नहीं, वर्तमान फ़्रेम में कोई चेहरा नहीं दिख रहा है।"
                        else -> "No face is visible in the current frame."
                    }
                }
                SceneAnswer(text, SceneQuestionRoute.FACE_PRESENCE, usedFreshFrame = true)
            }
            SceneQuestionRoute.OBJECT_SCENE, SceneQuestionRoute.GENERAL_SCENE -> {
                SceneAnswer(summarize(freshFrame, nowMillis, maxAgeMillis, lang).spokenText, route, usedFreshFrame = true)
            }
            SceneQuestionRoute.STALE_OBSERVATION -> SceneAnswer(staleMessage(lang), route, usedFreshFrame = false)
        }
    }

    fun summarize(
        frame: SceneFrame,
        nowMillis: Long,
        maxAgeMillis: Long = DEFAULT_MAX_AGE_MS,
        languageCode: String = "en"
    ): SceneSummary {
        val lang = languageOf(languageCode)
        if (!isFresh(frame, nowMillis, maxAgeMillis)) {
            return SceneSummary(fresh = false, spokenText = staleMessage(lang))
        }
        val objects = frame.objects
        val confident = objects.filter { !it.isUnknown && (it.confidence == null || it.confidence >= CONFIDENCE_THRESHOLD) }
        val uncertain = objects.filter { !it.isUnknown && it.confidence != null && it.confidence < CONFIDENCE_THRESHOLD }
        val unknown = objects.filter { it.isUnknown }

        val recognizedLabels = confident
            .map { it.displayLabel }
            .distinct()
            .take(MAX_LABELS)
        val labelPhrases = confident
            .groupBy { it.displayLabel }
            .entries
            .take(MAX_LABELS)
            .map { (label, group) ->
                val bestConfidence = group.mapNotNull { it.confidence }.maxOrNull()
                val qualifier = bestConfidence?.let { " (${(it * 100).roundToInt()}%)" }.orEmpty()
                val count = group.size
                "$label$qualifier${if (count > 1) " ×$count" else ""}"
            }

        val segments = mutableListOf<String>()
        if (labelPhrases.isNotEmpty()) {
            segments += when (lang) {
                "bn" -> "বর্তমান ফ্রেমে আমি দেখতে পাচ্ছি: ${labelPhrases.joinToString(", ")}।"
                "hi" -> "वर्तमान फ़्रेम में मुझे दिख रहा है: ${labelPhrases.joinToString(", ")}।"
                else -> "In the current frame I can recognize ${labelPhrases.joinToString(", ")}."
            }
        }
        if (uncertain.isNotEmpty()) {
            segments += when (lang) {
                "bn" -> "এছাড়া ${uncertain.size}টি বস্তুর ব্যাপারে মডেল নিশ্চিত নয়।"
                "hi" -> "साथ ही ${uncertain.size} वस्तु(एँ) अनिश्चित हैं।"
                else -> "The model is uncertain about ${uncertain.size} additional object${if (uncertain.size == 1) "" else "s"}."
            }
        }
        if (unknown.isNotEmpty()) {
            segments += when (lang) {
                "bn" -> "${unknown.size}টি বস্তু শ্রেণিবদ্ধ করা যায়নি।"
                "hi" -> "${unknown.size} वस्तु(एँ) वर्गीकृत नहीं हैं।"
                else -> "${unknown.size} object${if (unknown.size == 1) " is" else "s are"} unclassified by the on-device model."
            }
        }
        if (frame.faceCount > 0) {
            segments += when (lang) {
                "bn" -> "এছাড়া ${frame.faceCount}টি মুখ দেখা যাচ্ছে।"
                "hi" -> "साथ ही ${frame.faceCount} चेहरा/चेहरे दिख रहे हैं।"
                else -> "I can also see ${frame.faceCount} ${if (frame.faceCount == 1) "face" else "faces"}."
            }
            if (frame.smilingCue) {
                segments += when (lang) {
                    "bn" -> "হাসির একটি দৃশ্যমান ইঙ্গিত আছে; এটি অনুভূতির মূল্যায়ন নয়।"
                    "hi" -> "मुस्कान का दृश्य संकेत है; यह भावना का आकलन नहीं है।"
                    else -> "There is a visible smile cue; that is not an emotion assessment."
                }
            }
            if (frame.eyesClosedCue) {
                segments += when (lang) {
                    "bn" -> "চোখ বন্ধ দেখা যাচ্ছে।"
                    "hi" -> "आँखें बंद दिख रही हैं।"
                    else -> "Eyes appear closed in this frame."
                }
            }
        }
        val text = if (segments.isEmpty()) {
            when (lang) {
                "bn" -> "বর্তমান ফ্রেমে আমি স্পষ্টভাবে কোনো বস্তু বা মুখ শনাক্ত করতে পারছি না।"
                "hi" -> "वर्तमान फ़्रेम में मुझे कोई स्पष्ट वस्तु या चेहरा नहीं दिख रहा है।"
                else -> "I do not clearly recognize any objects or faces in the current frame."
            }
        } else {
            segments.joinToString(" ")
        }
        return SceneSummary(
            fresh = true,
            spokenText = text,
            objectCount = objects.size,
            recognizedLabels = recognizedLabels,
            unknownCount = unknown.size,
            uncertainCount = uncertain.size,
            faceCount = frame.faceCount
        )
    }

    private fun languageOf(languageCode: String): String = when {
        languageCode.startsWith("bn", ignoreCase = true) -> "bn"
        languageCode.startsWith("hi", ignoreCase = true) -> "hi"
        else -> "en"
    }

    private fun staleMessage(lang: String): String = when (lang) {
        "bn" -> "বর্তমান ফ্রেমের পর্যবেক্ষণটি পুরোনো বা অনুপলব্ধ, তাই আমি এটিকে বর্তমান দৃশ্যের নিশ্চিত তথ্য হিসেবে ব্যবহার করছি না।"
        "hi" -> "वर्तमान फ़्रेम का अवलोकन पुराना या अनुपलब्ध है, इसलिए मैं इसे मौजूदा दृश्य की निश्चित जानकारी नहीं मान रहा।"
        else -> "The camera observation is stale or unavailable, so I will not treat it as a fact about the current frame."
    }

    private fun noOcrMessage(lang: String): String = when (lang) {
        "bn" -> "বর্তমান ফ্রেম থেকে পড়ার মতো কোনো লেখা এখনো পাওয়া যায়নি। ক্যামেরার লেখা পড়ার বোতাম চাপুন।"
        "hi" -> "वर्तमान फ़्रेम से पढ़ने योग्य कोई टेक्स्ट अभी उपलब्ध नहीं है। कैमरा टेक्स्ट पढ़ें बटन दबाएँ।"
        else -> "No fresh text has been read from the current frame yet. Tap the read-text button on the camera screen first."
    }

    private fun ocrPrefix(lang: String): String = when (lang) {
        "bn" -> "ক্যামেরায় দেখা লেখা: "
        "hi" -> "कैमरे में दिख रहा टेक्स्ट: "
        else -> "Text visible in the current camera frame: "
    }
}
