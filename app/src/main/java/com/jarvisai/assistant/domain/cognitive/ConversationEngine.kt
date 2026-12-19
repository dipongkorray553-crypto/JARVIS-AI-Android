package com.jarvisai.assistant.domain.cognitive

/**
 * Multi-turn conversation intelligence: goal detection, slot filling from real
 * user answers, reference resolution ("that project", "the previous one") and
 * clarification questions. Follow-ups depend on what the user actually said —
 * a question is only asked for a slot that is still unfilled, and slots are
 * filled from the user's own words. No fixed scripts are played back.
 */
enum class ConversationGoal {
    CREATE_APP,
    STUDY,
    WORK_TASK,
    GENERAL
}

class ConversationEngine {

    private val facts = LinkedHashMap<String, String>()
    private var goal: ConversationGoal? = null
    private var lastUserText: String = ""
    private var lastAssistantText: String = ""
    private val recentUserTurns = mutableListOf<String>()

    fun observeUserTurn(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        lastUserText = clean
        recentUserTurns += clean
        while (recentUserTurns.size > 10) recentUserTurns.removeAt(0)
        val lower = clean.lowercase()
        detectGoal(lower)?.let { detected ->
            if (goal == null || detected != ConversationGoal.GENERAL) goal = detected
        }
        extractFacts(clean, lower)
    }

    fun observeAssistantTurn(text: String) {
        lastAssistantText = text.trim()
    }

    fun currentGoal(): ConversationGoal? = goal

    fun fact(slot: String): String? = facts[slot]

    fun snapshotFacts(): Map<String, String> = facts.toMap()

    /** Prior user turns excluding the current one, which was just observed. */
    fun contextTurns(): List<String> = recentUserTurns.dropLast(1)

    /**
     * Restores context saved in a previous process. Only slots and the goal are
     * restored; no transcripts are replayed and no replies are fabricated.
     */
    fun restore(goal: ConversationGoal?, facts: Map<String, String>) {
        this.goal = goal
        this.facts.clear()
        facts.forEach { (key, value) ->
            if (key.isNotBlank() && value.isNotBlank()) this.facts[key] = value
        }
    }

    /** Resolves references like "that project" / "the previous one" to the tracked goal title. */
    fun resolveReference(text: String): String? {
        val lower = text.lowercase()
        val markers = listOf(
            "that project", "the previous one", "previous one", "that app", "that work", "that one",
            "আগের প্রজেক্ট", "ওই প্রজেক্টটা", "আগেরটা", "ওই কাজটা",
            "पिछला project", "वह project", "पिछला वाला", "वह काम"
        )
        val references = markers.any { it in lower } ||
            lower.trim() in setOf("that", "it", "this", "that one")
        if (!references) return null
        return facts["goalTitle"] ?: goal?.let { goalTitleFor(it) }
    }

    /**
     * The next meaningful follow-up question for the first unfilled slot of the
     * detected goal, in the requested language, or null when no goal is known
     * or every slot is filled. Each answer genuinely unlocks the next question.
     */
    fun nextFollowUp(languageCode: String): String? {
        val currentGoal = goal ?: return null
        val lang = languageOf(languageCode)
        val slots = slotsFor(currentGoal)
        val slot = slots.firstOrNull { (name, _) -> name !in facts } ?: return null
        return slot.second(lang)
    }

    /**
     * Clarification for very short/affirmative turns when no goal context exists
     * yet. Returns null once a goal is tracked (follow-ups take over instead).
     */
    fun clarificationQuestion(languageCode: String): String? {
        if (lastUserText.isBlank() || goal != null) return null
        val lower = lastUserText.lowercase()
        val vague = lower.length < 3 || lower in setOf(
            "yes", "ok", "okay", "sure", "no", "yeah", "yep", "হ্যাঁ", "হুম", "আচ্ছা", "না", "हां", "हाँ", "ठीक है", "नहीं"
        )
        if (!vague) return null
        return when (languageOf(languageCode)) {
            Lang.BN -> "আরেকটু বলুন তো — আপনি ঠিক কী নিয়ে কাজ করতে চাইছেন?"
            Lang.HI -> "थोड़ा और बताइए — आप exactly किस पर काम करना चाहते हैं?"
            Lang.EN -> "Could you tell me a bit more about what you're working on?"
        }
    }

    /** Short factual summary of the tracked conversation state (no invented facts). */
    fun summarize(): String {
        val parts = mutableListOf<String>()
        goal?.let { parts += "goal=${it.name.lowercase()}" }
        facts.entries.forEach { (key, value) -> parts += "$key=$value" }
        if (lastAssistantText.isNotBlank()) parts += "lastReply=${lastAssistantText.take(80)}"
        return parts.joinToString("; ")
    }

    private enum class Lang { EN, BN, HI }

    private fun languageOf(languageCode: String): Lang = when {
        languageCode.startsWith("bn", ignoreCase = true) -> Lang.BN
        languageCode.startsWith("hi", ignoreCase = true) -> Lang.HI
        else -> Lang.EN
    }

    private fun goalTitleFor(value: ConversationGoal): String = when (value) {
        ConversationGoal.CREATE_APP -> "Android app"
        ConversationGoal.STUDY -> "study session"
        ConversationGoal.WORK_TASK -> "work task"
        ConversationGoal.GENERAL -> "current topic"
    }

    private fun detectGoal(lower: String): ConversationGoal? {
        val mentionsApp = listOf("app", "application", "android", "অ্যাপ", "অ্যাপ্লিকেশন", "ऐप", "एप्लिकेशन", "ऐप्स")
            .any { it in lower }
        if (mentionsApp) return ConversationGoal.CREATE_APP
        val mentionsStudy = listOf("study", "exam", "learn", "revision", "পড়াশোনা", "পরীক্ষা", "শিখতে", "पढ़ाई", "परीक्षा", "सीखना")
            .any { it in lower }
        if (mentionsStudy) return ConversationGoal.STUDY
        val mentionsWork = listOf("project", "report", "assignment", "প্রজেক্ট", "কাজ", "রিপোর্ট", "project", "काम", "रिपोर्ट")
            .any { it in lower }
        if (mentionsWork) return ConversationGoal.WORK_TASK
        return null
    }

    private fun extractFacts(original: String, lower: String) {
        val currentGoal = goal ?: return
        if ("goalTitle" !in facts) facts["goalTitle"] = goalTitleFor(currentGoal)

        if (currentGoal == ConversationGoal.CREATE_APP) {
            if (listOf("android", "অ্যান্ড্রয়েড", "অ্যান্ড্রয়েড").any { it in lower }) {
                facts["platform"] = "Android"
            }
            if (listOf("design", "ui", "interface", "ডিজাইন", "ইন্টারফেস", "डिज़ाइन").any { it in lower }) {
                facts["focus"] = "design"
            } else if (listOf("functionality", "function", "feature", "logic", "backend", "ফিচার", "কার্যকারিতা", "লজিক", "फीचर", "कार्यक्षमता").any { it in lower }) {
                facts["focus"] = "functionality"
            }
            val problems = listOf(
                "crash", "bug", "login", "payment", "slow", "error", "database", "api",
                "ক্র্যাশ", "ত্রুটি", "লগইন", "ক্র্যাশ", "त्रुटि", "लॉगिन"
            )
            problems.firstOrNull { it in lower }?.let { facts["problem"] = it }
        }

        if (currentGoal == ConversationGoal.STUDY) {
            val subjects = listOf(
                "math", "physics", "chemistry", "biology", "english", "history",
                "গণিত", "পদার্থ", "রসায়ন", "জীববিজ্ঞান", "ইংরেজি", "ইতিহাস",
                "गणित", "भौतिकी", "रसायन", "जीवविज्ञान", "अंग्रेज़ी", "इतिहास"
            )
            subjects.firstOrNull { it in lower }?.let { facts["subject"] = it }
        }

        val timelineWords = listOf(
            "today", "tomorrow", "this week", "next week", "this month",
            "আজ", "আগামীকাল", "এই সপ্তাহে", "আগামী সপ্তাহে",
            "आज", "कल", "इस सप्ताह", "अगले सप्ताह"
        )
        timelineWords.firstOrNull { it in lower }?.let { facts["timeline"] = it }
        if (Regex("\\d+\\s*(hour|minute|day|week|hour|মিনিট|ঘণ্টা)").containsMatchIn(lower)) {
            facts["timeline"] = original.take(40)
        }
    }

    private fun slotsFor(value: ConversationGoal): List<Pair<String, (Lang) -> String>> = when (value) {
        ConversationGoal.CREATE_APP -> listOf(
            "platform" to { lang: Lang ->
                when (lang) {
                    Lang.BN -> "আপনি কোন প্ল্যাটফর্মের জন্য অ্যাপটি বানাতে চান — Android, ওয়েব, নাকি ডেস্কটপ?"
                    Lang.HI -> "आप ऐप किस प्लेटफ़ॉर्म के लिए बनाना चाहते हैं — Android, वेब, या डेस्कटॉप?"
                    Lang.EN -> "Which platform should the app target — Android, web, or desktop?"
                }
            },
            "focus" to { lang: Lang ->
                when (lang) {
                    Lang.BN -> "সবচেয়ে বড় চ্যালেঞ্জ ডিজাইন নাকি কার্যকারিতা (functionality)?"
                    Lang.HI -> "सबसे बड़ी चुनौती डिज़ाइन है या functionality?"
                    Lang.EN -> facts["platform"]?.let { platform ->
                        "Understood — an $platform app. Is the biggest challenge design or functionality?"
                    } ?: "Is the biggest challenge design or functionality?"
                }
            },
            "problem" to { lang: Lang ->
                when (lang) {
                    Lang.BN -> "বর্তমানে কোন ফিচারটা সবচেয়ে বেশি সমস্যা করছে?"
                    Lang.HI -> "अभी कौन-सी feature सबसे बड़ी समस्या दे रही है?"
                    Lang.EN -> "Which feature is currently causing the biggest problem?"
                }
            },
            "timeline" to { lang: Lang ->
                when (lang) {
                    Lang.BN -> "প্রথম সংস্করণটা কবে তৈরি করতে চান?"
                    Lang.HI -> "पहला version आप कब तक तैयार करना चाहते हैं?"
                    Lang.EN -> "When do you want the first version ready?"
                }
            }
        )
        ConversationGoal.STUDY -> listOf(
            "subject" to { lang: Lang ->
                when (lang) {
                    Lang.BN -> "আপনি কোন বিষয় নিয়ে পড়াশোনা করছেন?"
                    Lang.HI -> "आप किस विषय की पढ़ाई कर रहे हैं?"
                    Lang.EN -> "What subject are you studying?"
                }
            },
            "timeline" to { lang: Lang ->
                when (lang) {
                    Lang.BN -> "আজ আপনার কাছে কতটা সময় আছে?"
                    Lang.HI -> "आज आपके पास कितना समय है?"
                    Lang.EN -> "How much time do you have today?"
                }
            }
        )
        ConversationGoal.WORK_TASK -> listOf(
            "timeline" to { lang: Lang ->
                when (lang) {
                    Lang.BN -> "এই কাজটা কবে শেষ করতে হবে?"
                    Lang.HI -> "यह काम कब तक पूरा करना है?"
                    Lang.EN -> "When does this need to be finished?"
                }
            }
        )
        ConversationGoal.GENERAL -> emptyList()
    }
}
