package com.jarvisai.assistant.voice

import java.text.Normalizer

/**
 * Bengali-aware text preparation applied right before speech synthesis.
 *
 * It only rewrites what a human reader would naturally speak: numbers, dates,
 * times and currency become words, punctuation is normalized, and English
 * technical terms are preserved exactly. It never translates content.
 */
object BengaliSpeechPreprocessor {

    private val bengaliDigitValues = mapOf(
        '০' to '0', '১' to '1', '২' to '2', '৩' to '3', '৪' to '4',
        '৫' to '5', '৬' to '6', '৭' to '7', '৮' to '8', '৯' to '9'
    )

    private val bengaliMonths = listOf(
        "জানুয়ারি", "ফেব্রুয়ারি", "মার্চ", "এপ্রিল", "মে", "জুন",
        "জুলাই", "আগস্ট", "সেপ্টেম্বর", "অক্টোবর", "নভেম্বর", "ডিসেম্বর"
    )

    private val englishMonths = listOf(
        "January", "February", "March", "April", "May", "June",
        "July", "August", "September", "October", "November", "December"
    )

    private val bengaliSmallNumbers = listOf(
        "শূন্য", "এক", "দুই", "তিন", "চার", "পাঁচ", "ছয়", "সাত", "আট", "নয়",
        "দশ", "এগারো", "বারো", "তেরো", "চৌদ্দ", "পনেরো", "ষোলো", "সতেরো", "আঠারো", "উনিশ",
        "কুড়ি", "একুশ", "বাইশ", "তেইশ", "চব্বিশ", "পঁচিশ", "ছাব্বিশ", "সাতাশ", "আঠাশ", "ঊনত্রিশ",
        "ত্রিশ", "একত্রিশ", "বত্রিশ", "তেত্রিশ", "চৌত্রিশ", "পঁয়ত্রিশ", "ছত্রিশ", "সাঁইত্রিশ", "আটত্রিশ", "ঊনচল্লিশ",
        "চল্লিশ", "একচল্লিশ", "বিয়াল্লিশ", "তেতাল্লিশ", "চুয়াল্লিশ", "পঁয়তাল্লিশ", "ছেচল্লিশ", "সাতচল্লিশ", "আটচল্লিশ", "ঊনপঞ্চাশ",
        "পঞ্চাশ", "একান্ন", "বায়ান্ন", "তিপ্পান্ন", "চুয়ান্ন", "পঞ্চান্ন", "ছাপ্পান্ন", "সাতান্ন", "আটান্ন", "ঊনষাট",
        "ষাট", "একষট্টি", "বাষট্টি", "তেষট্টি", "চৌষট্টি", "পঁয়ষট্টি", "ছেষট্টি", "সাতষট্টি", "আটষট্টি", "ঊনসত্তর",
        "সত্তর", "একাত্তর", "বাহাত্তর", "তিয়াত্তর", "চুয়াত্তর", "পঁচাত্তর", "ছিয়াত্তর", "সাতাত্তর", "আটাত্তর", "ঊনআশি",
        "আশি", "একাশি", "বিরাশি", "তিরাশি", "চুরাশি", "পঁচাশি", "ছিয়াশি", "সাতাশি", "আটাশি", "ঊননব্বই",
        "নব্বই", "একানব্বই", "বিরানব্বই", "তিরানব্বই", "চুরানব্বই", "পঁচানব্বই", "ছিয়ানব্বই", "সাতানব্বই", "আটানব্বই", "নিরানব্বই"
    )

    private val englishSmallNumbers = listOf(
        "zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine",
        "ten", "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen"
    )
    private val englishTens = listOf(
        "", "", "twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety"
    )

    /** Full preparation pipeline; idempotent enough to run once per utterance. */
    fun prepare(text: String, languageCode: String): String {
        if (text.isBlank()) return text
        var working = Normalizer.normalize(text, Normalizer.Form.NFC)
        // Bengali digits are expanded by the same number pipeline as ASCII digits.
        working = toAsciiDigits(working)
        // Abbreviations are expanded before punctuation normalization, otherwise
        // "e.g." would be split into "e. g." first.
        working = expandAbbreviations(working)
        working = normalizePunctuation(working)
        working = expandTimes(working, languageCode)
        working = expandDates(working, languageCode)
        working = expandCurrency(working, languageCode)
        working = expandNumbers(working, languageCode)
        return working.replace(Regex("\\s+"), " ").trim()
    }

    private fun toAsciiDigits(text: String): String = buildString {
        text.forEach { ch -> append(bengaliDigitValues[ch] ?: ch) }
    }

    /** Bengali or English number words: Bengali only for Bengali-script turns. */
    internal fun numberToWords(value: Long, useBengali: Boolean): String =
        if (useBengali) bengaliNumber(value) else englishNumber(value)

    fun normalizePunctuation(text: String): String = text
        .replace(Regex("([!?।])\\1{1,}")) { match -> match.groupValues[1] }
        .replace("..", "…")
        .replace(Regex("\\s+"), " ")
        .trim()

    private fun expandAbbreviations(text: String): String = text
        .replace(Regex("(?i)\\be\\.g\\.\\s*"), "for example, ")
        .replace(Regex("(?i)\\bi\\.e\\.\\s*"), "that is, ")
        .replace(Regex("(?i)\\betc\\.(?=\\s|$)"), "et cetera")
        .replace(Regex("(?i)\\bvs\\.\\s*"), "versus ")
        .replace(Regex("\\bMr\\.\\s*"), "Mister ")
        .replace(Regex("\\bDr\\.\\s*"), "Doctor ")

    private fun expandTimes(text: String, languageCode: String): String {
        val pattern = Regex("\\b(\\d{1,2}):(\\d{2})\\b")
        return pattern.replace(text) { match ->
            val hour = match.groupValues[1].toIntOrNull() ?: return@replace match.value
            val minute = match.groupValues[2].toIntOrNull() ?: return@replace match.value
            if (hour > 23 || minute > 59) return@replace match.value
            val useBengali = prefersBengali(text, languageCode)
            if (useBengali) {
                val hourWords = bengaliNumber(hour.toLong())
                val minuteWords = if (minute == 0) "" else " ${bengaliNumber(minute.toLong())} মিনিট"
                "${hourWords}টা$minuteWords"
            } else {
                val hourWords = englishNumber(hour.toLong())
                val minuteWords = if (minute == 0) " o'clock" else " ${englishNumber(minute.toLong())}"
                "$hourWords$minuteWords"
            }
        }
    }

    private fun expandDates(text: String, languageCode: String): String {
        val pattern = Regex("\\b(\\d{1,2})/(\\d{1,2})/(\\d{4})\\b")
        return pattern.replace(text) { match ->
            val day = match.groupValues[1].toIntOrNull() ?: return@replace match.value
            val month = match.groupValues[2].toIntOrNull() ?: return@replace match.value
            val year = match.groupValues[3].toLongOrNull() ?: return@replace match.value
            if (day !in 1..31 || month !in 1..12) return@replace match.value
            val useBengali = prefersBengali(text, languageCode)
            if (useBengali) {
                "${bengaliNumber(day.toLong())} ${bengaliMonths[month - 1]} ${bengaliNumber(year)}"
            } else {
                "${englishNumber(day.toLong())} ${englishMonths[month - 1]} ${englishNumber(year)}"
            }
        }
    }

    private fun expandCurrency(text: String, languageCode: String): String {
        val useBengali = prefersBengali(text, languageCode)
        var working = text
        val currencies = listOf(
            "৳" to (if (useBengali) "টাকা" else "taka"),
            "\$" to (if (useBengali) "ডলার" else "dollars"),
            "₹" to (if (useBengali) "রুপি" else "rupees"),
            "€" to (if (useBengali) "ইউরো" else "euros"),
            "£" to (if (useBengali) "পাউন্ড" else "pounds")
        )
        currencies.forEach { (symbol, unit) ->
            working = Regex("${Regex.escape(symbol)}\\s*(\\d+)").replace(working) { match ->
                val amount = match.groupValues[1].toLongOrNull() ?: return@replace match.value
                val amountWords = if (useBengali) bengaliNumber(amount) else englishNumber(amount)
                if (useBengali) "$amountWords $unit" else "$amountWords $unit"
            }
        }
        return working
    }

    private fun expandNumbers(text: String, languageCode: String): String {
        val useBengali = prefersBengali(text, languageCode)
        val pattern = Regex("(?<![\\p{L}\\p{N}_])(\\d{1,12})(?![\\p{N}_])")
        return pattern.replace(text) { match ->
            val value = match.groupValues[1].toLongOrNull() ?: return@replace match.value
            if (useBengali) bengaliNumber(value) else englishNumber(value)
        }
    }

    /** Bengali words only make sense for Bengali-script turns; Latin stays Latin. */
    private fun prefersBengali(text: String, languageCode: String): Boolean {
        if (!languageCode.startsWith("bn", ignoreCase = true)) return false
        return text.any { it in '\u0980'..'\u09FF' } || text.none { it.isLetter() }
    }

    internal fun bengaliNumber(value: Long): String {
        if (value < 0) return "ঋণাত্মক ${bengaliNumber(-value)}"
        if (value < 100) return bengaliSmallNumbers[value.toInt()]
        val crore = value / 10_000_000
        val lakh = (value / 100_000) % 100
        val thousand = (value / 1_000) % 100
        val hundred = (value / 100) % 10
        val rest = value % 100
        val parts = mutableListOf<String>()
        if (crore > 0) parts += "${bengaliNumber(crore)} কোটি"
        if (lakh > 0) parts += "${bengaliSmallNumbers[lakh.toInt()]} লক্ষ"
        if (thousand > 0) parts += "${bengaliSmallNumbers[thousand.toInt()]} হাজার"
        if (hundred > 0) parts += "${bengaliSmallNumbers[hundred.toInt()]}শত"
        if (rest > 0) parts += bengaliSmallNumbers[rest.toInt()]
        return parts.joinToString(" ")
    }

    internal fun englishNumber(value: Long): String {
        if (value < 0) return "minus ${englishNumber(-value)}"
        if (value < 20) return englishSmallNumbers[value.toInt()]
        if (value < 100) {
            val tens = englishTens[(value / 10).toInt()]
            val rest = value % 10
            return if (rest == 0L) tens else "$tens ${englishSmallNumbers[rest.toInt()]}"
        }
        val scales = listOf(
            1_000_000_000L to "billion",
            1_000_000L to "million",
            1_000L to "thousand"
        )
        for ((scale, name) in scales) {
            if (value >= scale) {
                val head = value / scale
                val tail = value % scale
                val tailWords = if (tail == 0L) "" else " ${englishNumber(tail)}"
                return "${englishNumber(head)} $name$tailWords"
            }
        }
        val hundreds = value / 100
        val rest = value % 100
        val restWords = if (rest == 0L) "" else " ${englishNumber(rest)}"
        return "${englishSmallNumbers[hundreds.toInt()]} hundred$restWords"
    }

    /** Sentence segmentation that respects abbreviations and decimals. */
    fun sentences(text: String): List<String> {
        val normalized = text.trim()
        if (normalized.isEmpty()) return emptyList()
        val abbreviations = listOf("Mr.", "Mrs.", "Dr.", "e.g.", "i.e.", "vs.", "etc.", "No.", "St.")
        val protectedText = abbreviations.fold(normalized) { acc, abbr ->
            acc.replace(abbr, abbr.replace(".", "\u0001"))
        }
        val pieces = protectedText.split(Regex("(?<=[.!?।])\\s+"))
        return pieces
            .map { it.replace('\u0001', '.').trim() }
            .filter { it.isNotEmpty() }
    }
}
