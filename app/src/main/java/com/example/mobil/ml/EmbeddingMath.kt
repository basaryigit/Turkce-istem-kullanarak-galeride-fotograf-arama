package com.example.mobil.ml

import kotlin.math.sqrt

/**
 * Görüntü ve Türkçe istem gömme (embedding) vektörleri üzerinde
 * L2 normalizasyonu ve Kosinüs Benzerliği (Cosine Similarity) hesaplamaları.
 */
object EmbeddingMath {

    fun l2Normalize(vector: FloatArray): FloatArray {
        if (vector.isEmpty()) return vector
        var sumSquares = 0.0
        for (value in vector) {
            sumSquares += value.toDouble() * value.toDouble()
        }
        val norm = sqrt(sumSquares)
        if (norm < 1e-12) {
            return FloatArray(vector.size)
        }
        val invNorm = (1.0 / norm).toFloat()
        return FloatArray(vector.size) { index ->
            vector[index] * invNorm
        }
    }

    /**
     * İki L2-normalize edilmiş vektör arasındaki kosinüs benzerliğini (iç çarpım) döndürür.
     * Sonuç [-1.0f, 1.0f] aralığındadır.
     */
    fun cosineSimilarityNormalized(a: FloatArray, b: FloatArray): Float {
        if (a.isEmpty() || a.size != b.size) return 0f
        var dot = 0f
        for (i in a.indices) {
            dot += a[i] * b[i]
        }
        return dot.coerceIn(-1f, 1f)
    }
}
