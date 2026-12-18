package com.example.mobil

import com.example.mobil.data.local.EmbeddingSerializer
import com.example.mobil.ml.EmbeddingMath
import com.example.mobil.ml.TurkishWordPieceTokenizer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.sqrt

class TurkishPhotoSearchArchitectureTest {

    @Test
    fun embeddingSerializer_preservesFloatArrayPrecision() {
        val original = floatArrayOf(-0.5123f, 0.0f, 0.8754f, 0.1234567f)
        val bytes = EmbeddingSerializer.toByteArray(original)
        val restored = EmbeddingSerializer.toFloatArray(bytes)

        assertEquals(original.size * Float.SIZE_BYTES, bytes.size)
        assertArrayEquals(original, restored, 1e-6f)
    }

    @Test
    fun embeddingMath_normalizesAndComputesCosineSimilarity() {
        val v1 = EmbeddingMath.l2Normalize(floatArrayOf(3f, 4f, 0f))
        val v2 = EmbeddingMath.l2Normalize(floatArrayOf(0f, 0f, 5f))
        val v3 = EmbeddingMath.l2Normalize(floatArrayOf(-3f, -4f, 0f))

        val normV1 = sqrt(v1.fold(0f) { acc, x -> acc + x * x })
        assertEquals(1.0f, normV1, 1e-5f)
        assertEquals(1.0f, EmbeddingMath.cosineSimilarityNormalized(v1, v1), 1e-5f)
        assertEquals(0.0f, EmbeddingMath.cosineSimilarityNormalized(v1, v2), 1e-5f)
        assertEquals(-1.0f, EmbeddingMath.cosineSimilarityNormalized(v1, v3), 1e-5f)
    }

    @Test
    fun turkishTokenizer_handlesTurkishDottedAndDotlessICorrectly() {
        val normalized = TurkishWordPieceTokenizer.normalizeTurkishText("İSTANBUL IŞIK DENİZİ")
        assertEquals("istanbul ışık denizi", normalized)

        val vocab = mapOf(
            "[PAD]" to 0,
            "[UNK]" to 1,
            "[CLS]" to 2,
            "[SEP]" to 3,
            "deniz" to 10,
            "##ler" to 11,
            "##de" to 12,
            "ışık" to 13
        )
        val tokenizer = TurkishWordPieceTokenizer(vocab = vocab, maxSequenceLength = 8)
        val encoded = tokenizer.tokenize("Denizlerde IŞIK")

        // [CLS]=2, deniz=10, ##ler=11, ##de=12, ışık=13, [SEP]=3, [PAD]=0, [PAD]=0
        assertArrayEquals(
            longArrayOf(2L, 10L, 11L, 12L, 13L, 3L, 0L, 0L),
            encoded.inputIds
        )
        assertArrayEquals(
            longArrayOf(1L, 1L, 1L, 1L, 1L, 1L, 0L, 0L),
            encoded.attentionMask
        )
    }
}
