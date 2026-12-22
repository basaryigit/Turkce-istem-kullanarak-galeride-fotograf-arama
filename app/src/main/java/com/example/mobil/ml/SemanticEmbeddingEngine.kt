package com.example.mobil.ml

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.util.Log
import com.example.mobil.domain.model.ModelMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.FloatBuffer
import java.nio.LongBuffer
import kotlin.math.abs

/**
 * Görüntüleri ve Türkçe doğal dil istemlerini ortak bir birim vektör uzayına (embedding space)
 * kodlayan çift-kodlayıcı (Dual-Encoder) çıkarım arayüzü.
 *
 * Şartname Kriteri 2.1:
 * - encodeImage(): Yalnızca ön indeksleme aşamasında çağrılır.
 * - encodeTurkishText(): Arama aşamasında yalnızca istem vektörü üretir (ML Kit kullanılmaz).
 */
interface SemanticEmbeddingEngine : AutoCloseable {
    val modelMode: ModelMode
    val embeddingDimension: Int
    val imageInputSizePx: Int

    suspend fun encodeImage(bitmap: Bitmap): FloatArray
    suspend fun encodeTurkishText(prompt: String): FloatArray
}

object SemanticEmbeddingEngineFactory {
    const val MODELS_ASSET_DIR = "models"
    const val IMAGE_MODEL_FILE = "image_encoder.onnx"
    const val TEXT_MODEL_FILE = "text_encoder_tr.onnx"
    const val VOCAB_FILE = "vocab_tr.txt"

    fun create(context: Context): SemanticEmbeddingEngine {
        val assetManager = context.assets
        val availableFiles = runCatching {
            assetManager.list(MODELS_ASSET_DIR)?.toSet().orEmpty()
        }.getOrDefault(emptySet())

        val hasAllOnnxAssets = IMAGE_MODEL_FILE in availableFiles &&
            TEXT_MODEL_FILE in availableFiles &&
            VOCAB_FILE in availableFiles

        if (hasAllOnnxAssets) {
            try {
                return OnnxTurkishDualEncoderEngine.fromAssets(context)
            } catch (t: Throwable) {
                Log.e("SemanticEngine", "ONNX modelleri yüklenemedi, prototip motora dönülüyor", t)
            }
        } else {
            Log.w("SemanticEngine", "assets/models altında eksik dosya var: $availableFiles")
        }
        return PrototypeVisualSemanticEngine()
    }
}

/**
 * Eğitilmiş Görüntü Kodlayıcı (CLIP / MobileCLIP ViT) ve Türkçe Metin Kodlayıcı
 * (DistilBERTurk / M-CLIP TR) ONNX modellerini cihaz içinde çalıştıran motor.
 */
class OnnxTurkishDualEncoderEngine private constructor(
    private val ortEnv: OrtEnvironment,
    private val imageSession: OrtSession,
    private val textSession: OrtSession,
    private val tokenizer: TurkishWordPieceTokenizer,
    override val embeddingDimension: Int,
    override val imageInputSizePx: Int = 224
) : SemanticEmbeddingEngine {

    override val modelMode: ModelMode = ModelMode.ONNX_CUSTOM_TURKISH

    private val imageMutex = Mutex()
    private val textMutex = Mutex()

    override suspend fun encodeImage(bitmap: Bitmap): FloatArray = withContext(Dispatchers.Default) {
        val floatBuffer = preprocessBitmapToNchw(bitmap, imageInputSizePx)
        val inputShape = longArrayOf(1L, 3L, imageInputSizePx.toLong(), imageInputSizePx.toLong())

        imageMutex.withLock {
            val inputName = imageSession.inputNames.first()
            OnnxTensor.createTensor(ortEnv, floatBuffer, inputShape).use { inputTensor ->
                imageSession.run(mapOf(inputName to inputTensor)).use { result ->
                    val rawVector = extractEmbeddingVector(result[0].value)
                    EmbeddingMath.l2Normalize(rawVector)
                }
            }
        }
    }

    override suspend fun encodeTurkishText(prompt: String): FloatArray = withContext(Dispatchers.Default) {
        val tokenized = tokenizer.tokenize(prompt)
        val seqLen = tokenized.inputIds.size.toLong()
        val shape = longArrayOf(1L, seqLen)

        textMutex.withLock {
            val inputs = LinkedHashMap<String, OnnxTensor>()
            try {
                for (inputName in textSession.inputNames) {
                    val lower = inputName.lowercase()
                    val data = when {
                        "mask" in lower -> tokenized.attentionMask
                        "type" in lower -> tokenized.tokenTypeIds
                        else -> tokenized.inputIds
                    }
                    inputs[inputName] = OnnxTensor.createTensor(
                        ortEnv,
                        LongBuffer.wrap(data),
                        shape
                    )
                }
                textSession.run(inputs).use { result ->
                    val rawVector = extractEmbeddingVector(
                        outputValue = result[0].value,
                        attentionMask = tokenized.attentionMask
                    )
                    EmbeddingMath.l2Normalize(rawVector)
                }
            } finally {
                inputs.values.forEach { it.close() }
            }
        }
    }

    override fun close() {
        runCatching { imageSession.close() }
        runCatching { textSession.close() }
    }

    private fun preprocessBitmapToNchw(bitmap: Bitmap, size: Int): FloatBuffer {
        val pixels = IntArray(size * size)
        bitmap.getPixels(pixels, 0, size, 0, 0, size, size)

        val channelSize = size * size
        val nchw = FloatArray(3 * channelSize)

        for (i in pixels.indices) {
            val px = pixels[i]
            val r = ((px shr 16) and 0xFF) / 255.0f
            val g = ((px shr 8) and 0xFF) / 255.0f
            val b = (px and 0xFF) / 255.0f

            nchw[i] = (r - CLIP_MEAN_R) / CLIP_STD_R
            nchw[channelSize + i] = (g - CLIP_MEAN_G) / CLIP_STD_G
            nchw[2 * channelSize + i] = (b - CLIP_MEAN_B) / CLIP_STD_B
        }
        return FloatBuffer.wrap(nchw)
    }

    private fun extractEmbeddingVector(
        outputValue: Any?,
        attentionMask: LongArray? = null
    ): FloatArray {
        return when (outputValue) {
            is FloatArray -> outputValue
            is Array<*> -> {
                val first = outputValue.firstOrNull()
                when (first) {
                    // [1, D] -> Doğrudan projeksiyon çıktısı
                    is FloatArray -> first
                    // [1, seq_len, D] -> Attention mask ağırlıklı Mean Pooling
                    is Array<*> -> meanPoolSequenceOutput(first, attentionMask)
                    else -> FloatArray(embeddingDimension)
                }
            }
            else -> FloatArray(embeddingDimension)
        }
    }

    private fun meanPoolSequenceOutput(
        sequenceTokens: Array<*>,
        attentionMask: LongArray?
    ): FloatArray {
        val firstRow = sequenceTokens.firstOrNull() as? FloatArray ?: return FloatArray(embeddingDimension)
        val dim = firstRow.size
        val pooled = FloatArray(dim)
        var validTokens = 0f

        for (tokenIdx in sequenceTokens.indices) {
            val maskWeight = attentionMask?.getOrNull(tokenIdx)?.toFloat() ?: 1f
            if (maskWeight <= 0f) continue
            val row = sequenceTokens[tokenIdx] as? FloatArray ?: continue
            for (d in 0 until dim) {
                pooled[d] += row[d] * maskWeight
            }
            validTokens += maskWeight
        }

        if (validTokens > 0f) {
            for (d in 0 until dim) {
                pooled[d] /= validTokens
            }
        }
        return pooled
    }

    companion object {
        private const val CLIP_MEAN_R = 0.48145466f
        private const val CLIP_MEAN_G = 0.4578275f
        private const val CLIP_MEAN_B = 0.40821073f
        private const val CLIP_STD_R = 0.26862954f
        private const val CLIP_STD_G = 0.26130258f
        private const val CLIP_STD_B = 0.27577711f

        fun fromAssets(context: Context): OnnxTurkishDualEncoderEngine {
            val env = OrtEnvironment.getEnvironment()
            val modelsCacheDir = File(context.filesDir, "onnx_models").apply { mkdirs() }

            val imageModelFile = copyAssetIfNeeded(
                context,
                "${SemanticEmbeddingEngineFactory.MODELS_ASSET_DIR}/${SemanticEmbeddingEngineFactory.IMAGE_MODEL_FILE}",
                File(modelsCacheDir, SemanticEmbeddingEngineFactory.IMAGE_MODEL_FILE)
            )
            val textModelFile = copyAssetIfNeeded(
                context,
                "${SemanticEmbeddingEngineFactory.MODELS_ASSET_DIR}/${SemanticEmbeddingEngineFactory.TEXT_MODEL_FILE}",
                File(modelsCacheDir, SemanticEmbeddingEngineFactory.TEXT_MODEL_FILE)
            )

            val tokenizer = context.assets.open(
                "${SemanticEmbeddingEngineFactory.MODELS_ASSET_DIR}/${SemanticEmbeddingEngineFactory.VOCAB_FILE}"
            ).use { stream ->
                TurkishWordPieceTokenizer.fromInputStream(stream)
            }

            val sessionOptions = OrtSession.SessionOptions().apply {
                setIntraOpNumThreads(2)
                setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
            }

            val imageSession = env.createSession(imageModelFile.absolutePath, sessionOptions)
            val textSession = env.createSession(textModelFile.absolutePath, sessionOptions)

            // Model çıktı boyutunu (örn. 512) otomatik tespit et
            val probeTokenizerInput = tokenizer.tokenize("test")
            val seqLen = probeTokenizerInput.inputIds.size.toLong()
            val probeShape = longArrayOf(1L, seqLen)
            val probeInputs = LinkedHashMap<String, OnnxTensor>()
            val detectedDim = try {
                for (name in textSession.inputNames) {
                    val data = when {
                        "mask" in name.lowercase() -> probeTokenizerInput.attentionMask
                        "type" in name.lowercase() -> probeTokenizerInput.tokenTypeIds
                        else -> probeTokenizerInput.inputIds
                    }
                    probeInputs[name] = OnnxTensor.createTensor(env, LongBuffer.wrap(data), probeShape)
                }
                textSession.run(probeInputs).use { out ->
                    when (val v = out[0].value) {
                        is Array<*> -> when (val inner = v.firstOrNull()) {
                            is FloatArray -> inner.size
                            is Array<*> -> (inner.firstOrNull() as? FloatArray)?.size ?: 512
                            else -> 512
                        }
                        is FloatArray -> v.size
                        else -> 512
                    }
                }
            } finally {
                probeInputs.values.forEach { it.close() }
            }

            return OnnxTurkishDualEncoderEngine(
                ortEnv = env,
                imageSession = imageSession,
                textSession = textSession,
                tokenizer = tokenizer,
                embeddingDimension = detectedDim
            )
        }

        /**
         * Model dosyasını yalnızca yoksa ya da boyutu asset ile farklıysa kopyalar.
         * Kopya önce geçici dosyaya yazılır, bitince yeniden adlandırılır; yarım kalan
         * bir kopya bir sonraki açılışta bozuk model olarak kullanılmaz.
         */
        private fun copyAssetIfNeeded(
            context: Context,
            assetPath: String,
            targetFile: File
        ): File {
            val assetSize = runCatching {
                context.assets.openFd(assetPath).use { it.length }
            }.getOrDefault(-1L)
            if (targetFile.exists() && assetSize > 0 && targetFile.length() == assetSize) {
                return targetFile
            }
            val tmp = File(targetFile.parentFile, targetFile.name + ".tmp")
            context.assets.open(assetPath).use { input ->
                tmp.outputStream().use { output -> input.copyTo(output) }
            }
            if (targetFile.exists()) targetFile.delete()
            check(tmp.renameTo(targetFile)) { "Model dosyası yerine taşınamadı: ${targetFile.name}" }
            return targetFile
        }
    }
}

/**
 * Eğitilmiş ONNX modelleri assets/models/ klasörüne eklenene kadar
 * uçtan uca indeksleme ve vektör arama mimarisini doğrulayan yerel prototip motor.
 *
 * 32 boyutlu ortak bir görsel-semantik uzay kullanır:
 * - Görüntü tarafı: Bölgesel HSV renk dağılımı, parlaklık, kontrast ve kenar yoğunluğu çıkarır.
 * - Türkçe metin tarafı: Türkçe kök/kavram sözlüğünü aynı 32 boyutlu görsel özellik uzayına eşler.
 */
class PrototypeVisualSemanticEngine : SemanticEmbeddingEngine {
    override val modelMode: ModelMode = ModelMode.FALLBACK_VISUAL_PROTOTYPE
    override val embeddingDimension: Int = DIM
    override val imageInputSizePx: Int = 224

    override suspend fun encodeImage(bitmap: Bitmap): FloatArray = withContext(Dispatchers.Default) {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)

        val vec = FloatArray(DIM)
        val hsv = FloatArray(3)
        var totalSamples = 0f
        var edgeSum = 0f

        val step = maxOf(1, minOf(w, h) / 56)
        for (y in 0 until h step step) {
            val isTop = y < h / 3
            val isBottom = y >= (2 * h) / 3
            for (x in 0 until w step step) {
                val px = pixels[y * w + x]
                val r = (px shr 16) and 0xFF
                val g = (px shr 8) and 0xFF
                val b = px and 0xFF
                Color.RGBToHSV(r, g, b, hsv)

                val hue = hsv[0]        // 0..360
                val sat = hsv[1]        // 0..1
                val value = hsv[2]      // 0..1

                // Renk kanalları (0..7)
                if (sat > 0.22f && value > 0.18f) {
                    when {
                        hue < 22f || hue >= 335f -> vec[IDX_RED] += sat
                        hue < 50f -> vec[IDX_ORANGE_SUNSET] += sat
                        hue < 72f -> vec[IDX_YELLOW] += sat
                        hue < 160f -> vec[IDX_GREEN_NATURE] += sat
                        hue < 205f -> vec[IDX_CYAN_SEA] += sat
                        hue < 260f -> vec[IDX_BLUE_SKY] += sat
                        hue < 305f -> vec[IDX_PURPLE] += sat
                        else -> vec[IDX_PINK] += sat
                    }
                    // Cilt tonu / portre yaklaşımı
                    if (hue in 8f..42f && sat in 0.18f..0.62f && value > 0.35f) {
                        vec[IDX_WARM_SKIN] += 0.6f
                    }
                } else {
                    when {
                        value > 0.80f -> vec[IDX_WHITE_BRIGHT] += 1f
                        value < 0.22f -> vec[IDX_DARK_NIGHT] += 1f
                        else -> vec[IDX_NEUTRAL_GRAY] += 0.6f
                    }
                }

                // Mekansal kompozisyon (üst gökyüzü, alt yeşil/deniz)
                if (isTop && hue in 185f..255f && sat > 0.2f) {
                    vec[IDX_TOP_SKY] += sat
                }
                if (isTop && hue in 10f..50f && sat > 0.3f) {
                    vec[IDX_TOP_SUNSET] += sat
                }
                if (isBottom && hue in 75f..160f && sat > 0.2f) {
                    vec[IDX_BOTTOM_GRASS] += sat
                }
                if (isBottom && hue in 175f..250f && sat > 0.2f) {
                    vec[IDX_BOTTOM_WATER] += sat
                }

                vec[IDX_AVG_BRIGHTNESS] += value
                vec[IDX_AVG_SATURATION] += sat

                if (x + step < w) {
                    val rightPx = pixels[y * w + (x + step)]
                    val lum1 = (r + g + b) / 765f
                    val lum2 = (((rightPx shr 16) and 0xFF) + ((rightPx shr 8) and 0xFF) + (rightPx and 0xFF)) / 765f
                    edgeSum += abs(lum1 - lum2)
                }
                totalSamples += 1f
            }
        }

        if (totalSamples > 0f) {
            for (i in 0..17) {
                vec[i] /= totalSamples
            }
            val edgeDensity = edgeSum / totalSamples
            vec[IDX_HIGH_DETAIL_TEXT] = edgeDensity * 2.5f
            // Belge / ekran görüntüsü sinyali: yüksek beyazlık + yüksek kenar kontrastı + düşük doygunluk
            if (vec[IDX_WHITE_BRIGHT] > 0.45f && edgeDensity > 0.06f) {
                vec[IDX_DOCUMENT_SCREENSHOT] = (vec[IDX_WHITE_BRIGHT] + edgeDensity * 3f)
            }
        }

        EmbeddingMath.l2Normalize(vec)
    }

    override suspend fun encodeTurkishText(prompt: String): FloatArray = withContext(Dispatchers.Default) {
        val normalized = TurkishWordPieceTokenizer.normalizeTurkishText(prompt, lowercase = true)
        val tokens = TurkishWordPieceTokenizer.splitBasicTokens(normalized)
        val vec = FloatArray(DIM)
        var matchedConcept = false

        for (token in tokens) {
            for ((prefixes, weights) in TURKISH_CONCEPT_RULES) {
                if (prefixes.any { token.startsWith(it) }) {
                    matchedConcept = true
                    for ((idx, weight) in weights) {
                        vec[idx] += weight
                    }
                }
            }
        }

        // Bilinmeyen kelimeler için deterministik karakter n-gram izi (sıfır vektör önleme)
        if (!matchedConcept && normalized.isNotEmpty()) {
            for (i in normalized.indices) {
                val slot = 20 + (normalized[i].code % 12)
                vec[slot] += 0.25f
            }
        }

        EmbeddingMath.l2Normalize(vec)
    }

    override fun close() = Unit

    companion object {
        private const val DIM = 32

        private const val IDX_RED = 0
        private const val IDX_ORANGE_SUNSET = 1
        private const val IDX_YELLOW = 2
        private const val IDX_GREEN_NATURE = 3
        private const val IDX_CYAN_SEA = 4
        private const val IDX_BLUE_SKY = 5
        private const val IDX_PURPLE = 6
        private const val IDX_PINK = 7
        private const val IDX_WHITE_BRIGHT = 8
        private const val IDX_DARK_NIGHT = 9
        private const val IDX_NEUTRAL_GRAY = 10
        private const val IDX_WARM_SKIN = 11
        private const val IDX_TOP_SKY = 12
        private const val IDX_TOP_SUNSET = 13
        private const val IDX_BOTTOM_GRASS = 14
        private const val IDX_BOTTOM_WATER = 15
        private const val IDX_AVG_BRIGHTNESS = 16
        private const val IDX_AVG_SATURATION = 17
        private const val IDX_HIGH_DETAIL_TEXT = 18
        private const val IDX_DOCUMENT_SCREENSHOT = 19

        private val TURKISH_CONCEPT_RULES: List<Pair<List<String>, List<Pair<Int, Float>>>> = listOf(
            listOf("deniz", "sahil", "plaj", "su", "göl", "okyanus", "havuz") to listOf(
                IDX_CYAN_SEA to 1.4f,
                IDX_BLUE_SKY to 1.0f,
                IDX_BOTTOM_WATER to 1.5f
            ),
            listOf("gökyüz", "bulut", "hava", "mavi") to listOf(
                IDX_BLUE_SKY to 1.6f,
                IDX_TOP_SKY to 1.4f,
                IDX_CYAN_SEA to 0.5f
            ),
            listOf("günbatım", "batım", "güneş", "akşamüst", "ufuk", "turuncu") to listOf(
                IDX_ORANGE_SUNSET to 1.7f,
                IDX_TOP_SUNSET to 1.5f,
                IDX_RED to 0.8f,
                IDX_YELLOW to 0.7f
            ),
            listOf("doğa", "orman", "ağaç", "yeşil", "çimen", "park", "bahçe", "yaprak", "dağ") to listOf(
                IDX_GREEN_NATURE to 1.8f,
                IDX_BOTTOM_GRASS to 1.4f,
                IDX_TOP_SKY to 0.5f
            ),
            listOf("gece", "karanlık", "siyah", "akşam", "loş") to listOf(
                IDX_DARK_NIGHT to 1.9f
            ),
            listOf("belge", "kağıt", "yazı", "not", "kitap", "defter", "makbuz", "fatura", "ekran", "ss") to listOf(
                IDX_DOCUMENT_SCREENSHOT to 1.9f,
                IDX_WHITE_BRIGHT to 1.3f,
                IDX_HIGH_DETAIL_TEXT to 1.4f
            ),
            listOf("beyaz", "kar", "kış", "aydınlık") to listOf(
                IDX_WHITE_BRIGHT to 1.8f,
                IDX_AVG_BRIGHTNESS to 1.0f
            ),
            listOf("kırmızı", "al", "gül") to listOf(
                IDX_RED to 1.8f
            ),
            listOf("sarı", "altın", "çiçek") to listOf(
                IDX_YELLOW to 1.7f,
                IDX_AVG_SATURATION to 0.6f
            ),
            listOf("mor", "eflatun", "lavanta") to listOf(
                IDX_PURPLE to 1.8f
            ),
            listOf("pembe") to listOf(
                IDX_PINK to 1.8f
            ),
            listOf("insan", "kişi", "portre", "yüz", "selfie", "özçekim", "arkadaş", "aile") to listOf(
                IDX_WARM_SKIN to 1.8f,
                IDX_ORANGE_SUNSET to 0.4f
            ),
            listOf("gri", "bina", "şehir", "yol", "asfalt", "beton") to listOf(
                IDX_NEUTRAL_GRAY to 1.6f,
                IDX_HIGH_DETAIL_TEXT to 0.6f
            )
        )
    }
}
