package com.jarvisai.assistant.voice

/**
 * Turns assistant Markdown into speakable text.
 *
 * It preserves the answer's meaning exactly: it removes formatting symbols,
 * skips code blocks (nobody wants 40 lines of code read aloud), keeps list
 * items as separate sentences, and never adds content of its own.
 */
object SpeechOutputFormatter {

    private val fencedCode = Regex("```[\\s\\S]*?```", RegexOption.MULTILINE)
    private val inlineCode = Regex("`([^`]+)`")
    private val markdownLink = Regex("\\[([^\\]]+)]\\((?:[^)]+)\\)")
    private val bareUrl = Regex("https?://([^\\s/]+)([^\\s]*)")
    private val heading = Regex("(?m)^#{1,6}\\s*")
    private val bullet = Regex("(?m)^\\s*[-*+]\\s+")
    private val numbered = Regex("(?m)^\\s*(\\d+)[.)]\\s+")
    private val blockQuote = Regex("(?m)^\\s*>\\s?")
    private val boldItalic = Regex("(\\*\\*|__|\\*|_)(\\S(?:.*?\\S)?)\\1")
    private val tableSeparator = Regex("(?m)^\\s*\\|?[\\s:-]*-[\\s:|-]*$")
    private val horizontalRule = Regex("(?m)^\\s*([-*_]\\s*){3,}$")

    /** The full Markdown → speech conversion. Idempotent for plain text. */
    fun format(markdown: String): String {
        if (markdown.isBlank()) return ""
        var text = markdown.replace("\r\n", "\n")

        // Code blocks are announced briefly instead of being read line by line.
        text = fencedCode.replace(text) { " Code omitted. " }
        text = inlineCode.replace(text) { match -> match.groupValues[1] }

        // Links keep their visible label; bare URLs are spoken as host path words.
        text = markdownLink.replace(text) { match -> match.groupValues[1] }
        text = bareUrl.replace(text) { match ->
            val host = match.groupValues[1].replace(".", " dot ")
            val path = match.groupValues[2].replace("/", " slash ").trim()
            " link $host ${path} ".trim() + " "
        }

        // Structural Markdown.
        text = horizontalRule.replace(text, " ")
        text = tableSeparator.replace(text, " ")
        text = heading.replace(text, "")
        text = blockQuote.replace(text, "")
        text = bullet.replace(text, " ")
        text = numbered.replace(text) { match -> " ${match.groupValues[1]}. " }
        text = text.replace("|", " ")

        // Emphasis markers (paired only, so identifiers like snake_case survive).
        text = boldItalic.replace(text) { match -> match.groupValues[2] }

        // Tidy whitespace but keep sentence boundaries.
        return text
            .replace(Regex("[ \\t]+"), " ")
            .replace(Regex(" ?\\n ?"), "\n")
            .replace(Regex("\\n{2,}"), ". ")
            .replace(Regex("\\.\\s*\\."), ".")
            .trim()
    }

    /**
     * Splits a formatted answer into speech-safe chunks without cutting words.
     * Chunk boundaries prefer sentence ends, then commas, then spaces.
     */
    fun chunk(text: String, maxChars: Int = 220): List<String> {
        if (maxChars <= 0) return listOf(text)
        val sentences = BengaliSpeechPreprocessor.sentences(text)
        val chunks = mutableListOf<String>()
        val current = StringBuilder()
        fun flush() {
            if (current.isNotBlank()) {
                chunks += current.toString().trim()
                current.clear()
            }
        }
        sentences.forEach { sentence ->
            if (sentence.length > maxChars) {
                flush()
                sentence.split(Regex("(?<=[,;:…])\\s+|\\s+")).fold(StringBuilder()) { buffer, piece ->
                    if (buffer.isNotEmpty() && buffer.length + piece.length + 1 > maxChars) {
                        chunks += buffer.toString().trim()
                        buffer.clear()
                    }
                    if (buffer.isNotEmpty()) buffer.append(' ')
                    buffer.append(piece)
                    buffer
                }.let { remainder -> if (remainder.isNotBlank()) chunks += remainder.toString().trim() }
            } else if (current.length + sentence.length + 1 > maxChars) {
                flush()
                current.append(sentence)
            } else {
                if (current.isNotEmpty()) current.append(' ')
                current.append(sentence)
            }
        }
        flush()
        return chunks
    }
}
