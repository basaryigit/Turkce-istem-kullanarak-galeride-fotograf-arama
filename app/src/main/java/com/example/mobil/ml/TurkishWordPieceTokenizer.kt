package com.example.mobil.ml

import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.util.Locale

class TokenizedInput(
    val inputIds: LongArray,
    val attentionMask: LongArray,
    val tokenTypeIds: LongArray
)

/**
 * BERTurk / DistilBERTurk / Multilingual-CLIP tabanlı Türkçe dil modelleri için
 * cihaz içi (offline) WordPiece Tokenizer.
 * Türkçe büyük/küçük harf dönüşüm kurallarını (İ -> i, I -> ı) korur.
 */
class TurkishWordPieceTokenizer(
    private val vocab: Map<String, Int>,
    private val maxSequenceLength: Int = 64,
    private val doLowerCase: Boolean = true
) {
    private val padTokenId: Int = vocab[PAD_TOKEN] ?: 0
    private val unkTokenId: Int = vocab[UNK_TOKEN] ?: 100
    private val clsTokenId: Int = vocab[CLS_TOKEN] ?: 101
    private val sepTokenId: Int = vocab[SEP_TOKEN] ?: 102

    fun tokenize(text: String): TokenizedInput {
        val cleaned = normalizeTurkishText(text, doLowerCase)
        val basicTokens = splitBasicTokens(cleaned)

        val wordPieceIds = ArrayList<Int>(maxSequenceLength)
        wordPieceIds.add(clsTokenId)

        val maxContentTokens = maxSequenceLength - 2
        outer@ for (word in basicTokens) {
            if (wordPieceIds.size - 1 >= maxContentTokens) break
            val subTokens = encodeWordToIds(word)
            for (id in subTokens) {
                if (wordPieceIds.size - 1 >= maxContentTokens) break@outer
                wordPieceIds.add(id)
            }
        }
        wordPieceIds.add(sepTokenId)

        val inputIds = LongArray(maxSequenceLength) { padTokenId.toLong() }
        val attentionMask = LongArray(maxSequenceLength) { 0L }
        val tokenTypeIds = LongArray(maxSequenceLength) { 0L }

        for (i in wordPieceIds.indices) {
            inputIds[i] = wordPieceIds[i].toLong()
            attentionMask[i] = 1L
        }

        return TokenizedInput(
            inputIds = inputIds,
            attentionMask = attentionMask,
            tokenTypeIds = tokenTypeIds
        )
    }

    private fun encodeWordToIds(word: String): List<Int> {
        if (word.length > MAX_INPUT_CHARS_PER_WORD) {
            return listOf(unkTokenId)
        }
        vocab[word]?.let { return listOf(it) }

        val subIds = mutableListOf<Int>()
        var start = 0
        while (start < word.length) {
            var end = word.length
            var matchedId: Int? = null
            while (start < end) {
                val substr = if (start > 0) {
                    "##" + word.substring(start, end)
                } else {
                    word.substring(start, end)
                }
                val candidateId = vocab[substr]
                if (candidateId != null) {
                    matchedId = candidateId
                    break
                }
                end -= 1
            }
            if (matchedId == null) {
                return listOf(unkTokenId)
            }
            subIds.add(matchedId)
            start = end
        }
        return subIds
    }

    companion object {
        private const val PAD_TOKEN = "[PAD]"
        private const val UNK_TOKEN = "[UNK]"
        private const val CLS_TOKEN = "[CLS]"
        private const val SEP_TOKEN = "[SEP]"
        private const val MAX_INPUT_CHARS_PER_WORD = 100

        private val TURKISH_LOCALE: Locale = Locale.forLanguageTag("tr-TR")

        fun normalizeTurkishText(text: String, lowercase: Boolean = true): String {
            val trimmed = text.trim().replace(Regex("\\s+"), " ")
            return if (lowercase) {
                trimmed.lowercase(TURKISH_LOCALE)
            } else {
                trimmed
            }
        }

        fun splitBasicTokens(text: String): List<String> {
            if (text.isBlank()) return emptyList()
            val tokens = mutableListOf<String>()
            val current = StringBuilder()

            for (ch in text) {
                when {
                    ch.isWhitespace() -> {
                        if (current.isNotEmpty()) {
                            tokens.add(current.toString())
                            current.clear()
                        }
                    }
                    isPunctuation(ch) -> {
                        if (current.isNotEmpty()) {
                            tokens.add(current.toString())
                            current.clear()
                        }
                        tokens.add(ch.toString())
                    }
                    else -> current.append(ch)
                }
            }
            if (current.isNotEmpty()) {
                tokens.add(current.toString())
            }
            return tokens
        }

        private fun isPunctuation(ch: Char): Boolean {
            val type = Character.getType(ch)
            return type == Character.CONNECTOR_PUNCTUATION.toInt() ||
                type == Character.DASH_PUNCTUATION.toInt() ||
                type == Character.END_PUNCTUATION.toInt() ||
                type == Character.FINAL_QUOTE_PUNCTUATION.toInt() ||
                type == Character.INITIAL_QUOTE_PUNCTUATION.toInt() ||
                type == Character.OTHER_PUNCTUATION.toInt() ||
                type == Character.START_PUNCTUATION.toInt()
        }

        fun fromInputStream(
            inputStream: InputStream,
            maxSequenceLength: Int = 64,
            doLowerCase: Boolean = true
        ): TurkishWordPieceTokenizer {
            val vocabMap = HashMap<String, Int>(32_768)
            BufferedReader(InputStreamReader(inputStream, Charsets.UTF_8)).useLines { lines ->
                lines.forEachIndexed { index, rawLine ->
                    val token = rawLine.trimEnd('\r', '\n')
                    if (token.isNotEmpty() && !vocabMap.containsKey(token)) {
                        vocabMap[token] = index
                    }
                }
            }
            return TurkishWordPieceTokenizer(
                vocab = vocabMap,
                maxSequenceLength = maxSequenceLength,
                doLowerCase = doLowerCase
            )
        }
    }
}
