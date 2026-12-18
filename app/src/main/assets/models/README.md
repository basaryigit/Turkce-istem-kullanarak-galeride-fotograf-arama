# Cihaz İçi Türkçe Görsel-Metin ONNX Model Dizini

Eğitim aşamasında üretilen kuantize ONNX modellerini ve Türkçe kelime dağarcığı dosyasını bu klasöre yerleştirin:

1. `image_encoder.onnx`
   - Giriş: `[1, 3, 224, 224]` `float32` (CLIP RGB normalize edilmiş NCHW tensör)
   - Çıkış: `[1, D]` `float32` görüntü gömme vektörü (örn. `D = 512`)
2. `text_encoder_tr.onnx`
   - Giriş: `input_ids` `[1, 64]` `int64` ve `attention_mask` `[1, 64]` `int64`
   - Çıkış: `[1, D]` `float32` Türkçe metin gömme vektörü (veya `[1, 64, D]` token dizisi)
3. `vocab_tr.txt`
   - Eğitilen Türkçe metin kodlayıcısına (örn. BERTurk / DistilBERTurk) ait WordPiece `vocab.txt` dosyası.

Bu üç dosya mevcut olduğunda `SemanticEmbeddingEngineFactory` otomatik olarak `ONNX_CUSTOM_TURKISH` moduna geçer.
