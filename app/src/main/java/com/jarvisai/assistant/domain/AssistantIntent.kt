package com.jarvisai.assistant.domain

/**
 * Strongly-typed, locally allowlisted device intents.
 * Security rule: Raw AI model completions are NEVER parsed or executed as arbitrary system commands.
 * High-risk actions (Phone Calls, SMS) always require explicit user confirmation in the UI.
 */
sealed interface AssistantIntent {
    data object IncreaseVolume : AssistantIntent
    data object DecreaseVolume : AssistantIntent
    data object MuteMedia : AssistantIntent
    data object IncreaseBrightness : AssistantIntent
    data object DecreaseBrightness : AssistantIntent
    data class Flashlight(val enabled: Boolean) : AssistantIntent
    data object BatteryStatus : AssistantIntent

    /** Reads the notifications already captured by the authorized listener. */
    data object ReadNotifications : AssistantIntent
    data object OpenWifiSettings : AssistantIntent
    data object OpenBluetoothSettings : AssistantIntent
    data object OpenYouTube : AssistantIntent
    data class SearchYouTube(val query: String) : AssistantIntent
    data object MediaPlayPause : AssistantIntent
    data object MediaNext : AssistantIntent
    data object OpenInstagram : AssistantIntent
    data object TakeScreenshot : AssistantIntent
    data object OpenPowerMenu : AssistantIntent
    data class CallContactConfirm(val target: String) : AssistantIntent
    data class SendSmsConfirm(val recipient: String, val body: String) : AssistantIntent
    data class LaunchAppByName(val appName: String) : AssistantIntent
    data class SaveNote(val content: String) : AssistantIntent
    data object OpenOcrScanner : AssistantIntent
    data object OpenQrScanner : AssistantIntent
    data object OpenInstagramReels : AssistantIntent
    data class WhatsAppVideoCallConfirm(val target: String) : AssistantIntent
    data class WhatsAppMessageConfirm(val target: String, val body: String) : AssistantIntent
    data class SetAlarm(
        val triggerAtMillis: Long,
        val label: String,
        val hasExplicitDate: Boolean
    ) : AssistantIntent
    data object EnableBackgroundMode : AssistantIntent
    data object DisableBackgroundMode : AssistantIntent
    data object None : AssistantIntent
}

object IntentParser {

    fun parse(
        input: String,
        nowMillis: Long = System.currentTimeMillis()
    ): AssistantIntent {
        val raw = input.trim()
        // Politeness and address prefixes ("please", "দয়া করে", "कृपया", "Hey Jarvis")
        // are stripped before matching so polite requests behave like imperatives.
        // Only the leading tokens are removed; the raw text is kept for extraction.
        val lower = stripPoliteness(raw.lowercase())
        val parsedAlarm = AlarmTimeParser.parse(raw, nowMillis)
        val parsedWhatsAppMessage = parseWhatsAppMessage(raw)

        return when {
            // Volume (English / Bengali / Hindi phrases)
            containsAny(lower, "increase volume", "volume up", "louder", "raise volume", "turn up the volume", "turn the volume up", "sound up", "ভলিউম বাড়াও", "আওয়াজ বাড়াও", "সাউন্ড বাড়াও", "জোরে করো", "आवाज़ बढ़ाओ", "आवाज़ तेज करो", "वॉल्यूम बढ़ाओ") ->
                AssistantIntent.IncreaseVolume
            containsAny(lower, "decrease volume", "volume down", "quieter", "lower volume", "turn down the volume", "turn the volume down", "sound down", "ভলিউম কমাও", "আওয়াজ কমাও", "সাউন্ড কমাও", "আস্তে করো", "आवाज़ कम करो", "आवाज़ धीमी करो", "वॉल्यूम कम करो", "धीरे करो") ->
                AssistantIntent.DecreaseVolume
            containsAny(lower, "mute volume", "mute media", "silence media", "mute sound", "মিউট করো", "साउंड बंद करो") ->
                AssistantIntent.MuteMedia

            // Brightness
            containsAny(lower, "increase brightness", "brightness up", "brighter", "raise brightness", "screen brighter", "ব্রাইটনেস বাড়াও", "আলো বাড়াও", "स्क्रीन तेज करो") ->
                AssistantIntent.IncreaseBrightness
            containsAny(lower, "decrease brightness", "brightness down", "dim screen", "lower brightness", "screen dimmer", "ব্রাইটনেস কমাও", "আলো কমাও", "स्क्रीन धीमी करो") ->
                AssistantIntent.DecreaseBrightness

            // Flashlight
            containsAny(lower, "turn on flashlight", "flashlight on", "torch on", "switch on the flashlight", "turn the flashlight on", "switch on flashlight", "turn the torch on", "টর্চ অন", "টর্চ চালু", "ফ্ল্যাশলাইট অন", "ফ্ল্যাশলাইট চালু", "फ्लैशलाइट चालू", "फ्लैशलाइट ऑन") ->
                AssistantIntent.Flashlight(true)
            containsAny(lower, "turn off flashlight", "flashlight off", "torch off", "switch off the flashlight", "turn the flashlight off", "টর্চ অফ", "টর্চ বন্ধ", "ফ্ল্যাশলাইট অফ", "ফ্ল্যাশলাইট বন্ধ", "फ्लैशलाइट बंद", "फ्लैशलाइट ऑफ") ->
                AssistantIntent.Flashlight(false)

            // Battery
            containsAny(lower, "battery status", "battery level", "check battery", "how much battery", "battery percentage", "ব্যাটারি কত", "ব্যাটারি কত আছে", "बैटरी कितनी", "बैटरी चार्ज") ->
                AssistantIntent.BatteryStatus

            // Notification reading (existing authorized listener only; never requests new access)
            containsAny(
                lower,
                "read my notifications", "read notifications", "check notifications",
                "any notifications", "what notifications",
                "নোটিফিকেশন পড়ো", "নোটিফিকেশন দেখাও", "নোটিফিকেশন বলো",
                "नोटिफिकेशन पढ़ो", "नोटिफिकेशन दिखाओ", "नोटिफिकेशन बताओ"
            ) -> AssistantIntent.ReadNotifications

            // Settings Panels (Android 10+ compliant)
            containsAny(lower, "wifi settings", "open wifi", "wi-fi settings", "wifi open", "ওয়াইফাই সেটিংস", "ওয়াইফাই খোলো", "वाईफाई सेटिंग्स") ->
                AssistantIntent.OpenWifiSettings
            containsAny(lower, "bluetooth settings", "open bluetooth", "ব্লুটুথ সেটিংস", "ব্লুটুথ খোলো", "ब्लूटूथ सेटिंग्स") ->
                AssistantIntent.OpenBluetoothSettings

            // Background command mode
            containsAny(lower, "ব্যাকগ্রাউন্ড মোড অন", "ব্যাকগ্রাউন্ডে চলো", "পেছনে থেকে শুনো", "background mode on", "keep listening in background", "always listen", "শুনতে থাকো", "सुनते रहो") ->
                AssistantIntent.EnableBackgroundMode
            containsAny(lower, "ব্যাকগ্রাউন্ড মোড অফ", "ব্যাকগ্রাউন্ড বন্ধ", "background mode off", "stop listening in background", "শোনা বন্ধ করো", "सुनना बंद करो") ->
                AssistantIntent.DisableBackgroundMode

            // YouTube Voice Search & App
            lower.startsWith("search youtube for ") ->
                AssistantIntent.SearchYouTube(raw.substringAfter("for ", "").trim())
            lower.startsWith("play ") && " on youtube" in lower ->
                AssistantIntent.SearchYouTube(raw.substringAfter(" ", "").substringBeforeLast(" on youtube", "").trim())
            containsAny(lower, "open youtube", "youtube open", "ইউটিউব খোলো", "ইউটিউব চালু করো", "यूट्यूब खोलो", "यूट्यूब चलाओ") ->
                AssistantIntent.OpenYouTube

            // Media controls
            containsAny(lower, "pause video", "pause music", "play music", "resume playback", "play audio", "resume music", "গান চালাও", "गाना चलाओ") ->
                AssistantIntent.MediaPlayPause
            containsAny(lower, "next video", "next track", "skip track", "next song", "পরের গান", "अगला गाना") ->
                AssistantIntent.MediaNext

            // Instagram
            containsAny(lower, "open reels", "instagram reels", "রেলসে যাও", "রেলস খোলো", "রিলস খোলো", "ইনস্টাগ্রাম রেলস", "रील्स") ->
                AssistantIntent.OpenInstagramReels
            containsAny(lower, "open instagram", "ইনস্টাগ্রাম খোলো", "इंस्टाग्राम खोलो") ->
                AssistantIntent.OpenInstagram

            // Accessibility actions (only active when user explicitly enables Accessibility Service)
            containsAny(lower, "take screenshot", "capture screen", "স্ক্রিনশট নাও") ->
                AssistantIntent.TakeScreenshot
            containsAny(lower, "power menu", "open power dialog") ->
                AssistantIntent.OpenPowerMenu

            // Scanners & Notes
            containsAny(lower, "scan text", "open ocr", "read text from camera") ->
                AssistantIntent.OpenOcrScanner
            containsAny(lower, "scan qr", "qr scanner", "qr code") ->
                AssistantIntent.OpenQrScanner
            lower.startsWith("take a note:") || lower.startsWith("save note:") || lower.startsWith("take note:") ->
                AssistantIntent.SaveNote(raw.substringAfter(":").trim())

            parsedWhatsAppMessage != null -> parsedWhatsAppMessage

            // Date/time alarm or reminder — parsed locally before any AI request.
            parsedAlarm != null -> AssistantIntent.SetAlarm(
                triggerAtMillis = parsedAlarm.triggerAtMillis,
                label = parsedAlarm.label,
                hasExplicitDate = parsedAlarm.hasExplicitDate
            )

            // WhatsApp video call always needs explicit confirmation.
            containsAny(
                lower,
                "whatsapp video call", "whatsapp call", "hvvdh",
                "ভিডিও কল", "ওয়াটসঅ্যাপে কল", "ওয়াটসঅ্যাপ ভিডিও কল",
                "वीडियो कॉल"
            ) -> AssistantIntent.WhatsAppVideoCallConfirm(CallTargetParser.extract(raw))

            // Confirmed Calls & SMS
            lower.startsWith("call ") && raw.length > 5 ->
                AssistantIntent.CallContactConfirm(raw.substringAfter("call ").trim())
            lower.startsWith("dial ") && raw.length > 5 ->
                AssistantIntent.CallContactConfirm(raw.substringAfter("dial ").trim())
            lower.startsWith("send sms to ") && ":" in raw -> {
                val target = raw.substringAfter("to ").substringBefore(":").trim()
                val body = raw.substringAfter(":").trim()
                AssistantIntent.SendSmsConfirm(target, body)
            }

            // Generic app launching
            lower.startsWith("open app ") && raw.length > 9 ->
                AssistantIntent.LaunchAppByName(raw.substringAfter("open app ").trim())
            lower.startsWith("launch app ") && raw.length > 11 ->
                AssistantIntent.LaunchAppByName(raw.substringAfter("launch app ").trim())

            else -> AssistantIntent.None
        }
    }

    /** Parses short, explicit command chains while keeping message bodies intact. */
    fun parseSequence(input: String, nowMillis: Long = System.currentTimeMillis()): List<AssistantIntent> {
        val raw = input.trim()
        if (raw.isEmpty()) return emptyList()
        val single = parse(raw, nowMillis)
        if (single is AssistantIntent.WhatsAppMessageConfirm ||
            single is AssistantIntent.SendSmsConfirm ||
            single is AssistantIntent.WhatsAppVideoCallConfirm ||
            single is AssistantIntent.SaveNote ||
            single is AssistantIntent.SearchYouTube ||
            single is AssistantIntent.SetAlarm
        ) return listOf(single)

        val segments = sequenceSegments(raw)
        if (segments.size <= 1) return listOf(single)
        if (segments.size > MAX_SEQUENCE_STEPS) return listOf(AssistantIntent.None)
        val intents = segments.map { parse(it.text, nowMillis) }
        val merged = mergeAppNameFragments(raw, segments, intents, nowMillis)
        return if (merged.any { it == AssistantIntent.None }) listOf(AssistantIntent.None) else merged
    }

    /** One piece of a command sequence with its exact offsets in the input. */
    internal data class SequenceSegment(val text: String, val start: Int, val end: Int)

    /**
     * Splits the input while remembering exact source offsets, so a fragment can
     * later be merged back without guessing where it was in the text.
     */
    private fun sequenceSegments(raw: String): List<SequenceSegment> {
        val segments = mutableListOf<SequenceSegment>()
        var cursor = 0
        var separators = 0
        for (match in SEQUENCE_SEPARATOR.findAll(raw)) {
            if (separators >= MAX_SEQUENCE_STEPS) break
            addSegment(segments, raw, cursor, match.range.first)
            cursor = match.range.last + 1
            separators++
        }
        addSegment(segments, raw, cursor, raw.length)
        return segments
    }

    private fun addSegment(out: MutableList<SequenceSegment>, raw: String, from: Int, to: Int) {
        if (to <= from) return
        val piece = raw.substring(from, to)
        val text = piece.trim()
        if (text.isEmpty()) return
        val leading = piece.length - piece.trimStart().length
        val start = from + leading
        out += SequenceSegment(text, start, start + text.length)
    }

    /**
     * A connector can be part of a multi-word app name ("open app Notes and Notes").
     * Fragments after an app launch are merged back only while they are not
     * commands themselves, so real sequences ("open app YouTube and increase
     * volume") stay split. The merged span is the exact source range, which keeps
     * connector words and repeated tokens intact.
     */
    private fun mergeAppNameFragments(
        raw: String,
        segments: List<SequenceSegment>,
        intents: List<AssistantIntent>,
        nowMillis: Long
    ): List<AssistantIntent> {
        if (segments.size != intents.size) return intents
        val result = mutableListOf<AssistantIntent>()
        var index = 0
        while (index < segments.size) {
            val intent = intents[index]
            if (intent !is AssistantIntent.LaunchAppByName) {
                result += intent
                index++
                continue
            }
            var next = index + 1
            while (next < segments.size && intents[next] == AssistantIntent.None) next++
            result += if (next > index + 1) {
                parse(raw.substring(segments[index].start, segments[next - 1].end), nowMillis)
            } else {
                intent
            }
            index = next
        }
        return result
    }

    private fun parseWhatsAppMessage(raw: String): AssistantIntent.WhatsAppMessageConfirm? {
        val patterns = listOf(
            Regex("(?i)^send (?:a )?whatsapp message to\\s+(.+?)\\s*:\\s*(.+)$"),
            Regex("(?i)^send (?:a )?whatsapp message to\\s+(.+?)\\s+(?:saying|with text|message is)\\s+(.+)$"),
            Regex("^(?:হোয়াটসঅ্যাপে|হোয়াটসাপে)\\s*(.+?)\\s*(?:কে|র কাছে)\\s*(?:মেসেজ|বার্তা)\\s*পাঠাও\\s*[:：]\\s*(.+)$")
        )
        for (pattern in patterns) {
            val match = pattern.find(raw) ?: continue
            return AssistantIntent.WhatsAppMessageConfirm(
                target = match.groupValues[1].trim(),
                body = match.groupValues[2].trim()
            )
        }
        return null
    }

    /** Removes the wake phrase from a recognized utterance so the rest can be executed directly. */
    fun stripWakePhrase(transcript: String, wakePhrase: String): String {
        val phrase = wakePhrase.trim()
        if (phrase.isEmpty()) return transcript.trim()
        val cleaned = transcript.trim()
        if (cleaned.startsWith(phrase, ignoreCase = true)) {
            return cleaned.substring(phrase.length).trimStart(' ', ',', '.', '।', '-')
        }
        val index = cleaned.lowercase().indexOf(phrase.lowercase())
        return if (index >= 0) {
            (cleaned.substring(0, index) + " " + cleaned.substring(index + phrase.length)).trim()
        } else {
            cleaned
        }
    }

    private fun containsAny(text: String, vararg phrases: String): Boolean =
        phrases.any { it in text }

    /**
     * Removes leading politeness/address tokens only. It never changes the rest
     * of the sentence, so an ordinary chat message still falls through to the AI.
     */
    private fun stripPoliteness(text: String): String {
        var result = text.trim()
        val prefixes = listOf(
            "hey jarvis", "okay jarvis", "ok jarvis", "jarvis",
            "please", "can you", "could you", "would you", "will you",
            "kindly", "hey",
            "দয়া করে", "প্লিজ", "একটু", "জার্ভিস",
            "कृपया", "प्लीज़", "ज़रा", "जार्विस"
        )
        var changed = true
        while (changed) {
            changed = false
            for (prefix in prefixes) {
                if (result.startsWith("$prefix ")) {
                    result = result.removePrefix("$prefix ").trimStart()
                    changed = true
                }
            }
        }
        return result
    }

    private const val MAX_SEQUENCE_STEPS = 5

    /**
     * Command boundaries for EN / BN / HI sequences. Longer connectors are listed
     * before shorter ones so "और फिर" wins over "और", and "and then" over "and".
     */
    private val SEQUENCE_SEPARATOR = Regex(
        "(?i)\\s*(?:,?\\s+and then\\s+|,?\\s+then\\s+|,?\\s+and\\s+|[,;]\\s*" +
            "|\\s+তারপর\\s+|\\s+এরপর\\s+|\\s+এবং\\s+" +
            "|\\s+और\\s+फिर\\s+|\\s+फिर\\s+|\\s+और\\s+)\\s*"
    )
}
