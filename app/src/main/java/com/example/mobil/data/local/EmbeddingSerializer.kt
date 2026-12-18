package com.example.mobil.data.local

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * FloatArray gömme (embedding) vektörlerini Room BLOB sütununda
 * düşük bellek izi ve yüksek okuma hızıyla saklamak için Little-Endian serileştirici.
 */
object EmbeddingSerializer {

    fun toByteArray(vector: FloatArray): ByteArray {
        val buffer = ByteBuffer
            .allocate(vector.size * Float.SIZE_BYTES)
            .order(ByteOrder.LITTLE_ENDIAN)
        for (value in vector) {
            buffer.putFloat(value)
        }
        return buffer.array()
    }

    fun toFloatArray(bytes: ByteArray): FloatArray {
        if (bytes.isEmpty()) return FloatArray(0)
        val floatCount = bytes.size / Float.SIZE_BYTES
        val result = FloatArray(floatCount)
        ByteBuffer
            .wrap(bytes)
            .order(ByteOrder.LITTLE_ENDIAN)
            .asFloatBuffer()
            .get(result)
        return result
    }
}
