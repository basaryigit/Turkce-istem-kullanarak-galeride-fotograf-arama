# Türkçe İstem Kullanarak Galeride Fotoğraf Arama (Android / Kotlin)

KTÜ Bilgisayar Mühendisliği Bölümü **Mobil Programlama Dersi Dönem Projesi** kapsamında geliştirilen, cihaz galerisindeki fotoğrafları **önceden indeksleyerek** (pre-indexing) **Türkçe doğal dil istemleriyle** tamamen cihaz içinde (offline) aramayı sağlayan Android uygulaması.

---

## Temel Özgünlük ve Tasarım Kriterleri

1. **Ön Analiz ve Kalıcı Vektör İndeksi (Room / SQLite):**
   - Cihaz galerisindeki fotoğraflar (`MediaStore`), `WorkManager` ve artımlı (incremental) senkronizasyon katmanı ile önceden taranır.
   - Her fotoğraftan yalnızca bir kez görüntü gömme vektörü (*image embedding*) çıkarılır ve `Little-Endian Float32 BLOB` formatında yerel `Room` veritabanına kaydedilir.
2. **ML Kit'siz Anlık Türkçe Vektör Arama:**
   - Arama sırasında fotoğraflar tekrar işlenmez ve **ML Kit gibi dinamik görüntü analizi araçlarına ihtiyaç duyulmaz**.
   - Kullanıcının yazdığı Türkçe istem (ör. *"deniz ve mavi gökyüzü"*, *"yeşil doğa ve ağaçlar"*), cihaz içi Türkçe metin kodlayıcısından geçirilerek tek bir birim vektöre dönüştürülür ve önceden oluşturulmuş fotoğraf vektörleriyle **Kosinüs Benzerliği (Cosine Similarity)** hesaplanarak milisaniyeler içinde sıralanır.

---

## Yazılım Mimarisi (Kotlin + MVVM + Jetpack Compose)

```text
app/src/main/java/com/example/mobil/
├── PhotoSearchApp.kt                  # Application & AppContainer bağımlılık yönetimi
├── MainActivity.kt                    # Edge-to-Edge Compose giriş noktası ve izin yönetimi
├── domain/model/
│   └── GalleryModels.kt               # GalleryPhoto, PhotoSearchResult, IndexProgress, ModelMode
├── data/
│   ├── gallery/
│   │   └── GalleryMediaDataSource.kt  # MediaStore sorguları ve güvenli ARGB_8888 Bitmap ölçekleme
│   ├── local/
│   │   ├── EmbeddingSerializer.kt     # FloatArray <-> ByteArray (Little-Endian ByteBuffer)
│   │   ├── PhotoEmbeddingEntity.kt    # Room vektör indeks tablosu
│   │   ├── PhotoEmbeddingDao.kt       # Artımlı indeksleme ve vektör sorgu DAO katmanı
│   │   └── PhotoIndexDatabase.kt      # Room veritabanı yapılandırması
│   └── repository/
│       └── PhotoSearchRepository.kt   # Artımlı ön indeksleme + bellek önbellekli kosinüs araması
├── ml/
│   ├── EmbeddingMath.kt               # L2 normalizasyonu ve kosinüs benzerliği
│   ├── TurkishWordPieceTokenizer.kt   # Türkçe duyarlı (İ->i, I->ı) WordPiece Tokenizer
│   └── SemanticEmbeddingEngine.kt     # ONNX Runtime çift-kodlayıcı motoru + Prototip yedek motor
├── worker/
│   └── GalleryIndexWorker.kt          # WorkManager arka plan ön indeksleme işçisi
└── ui/
    ├── permissions/
    │   └── GalleryPermissionHelper.kt # Android 7..15 (Seçili Fotoğraflar dahil) izin yönetimi
    └── search/
        ├── SearchViewModel.kt         # Debounce destekli Türkçe arama ve indeksleme durumu
        └── SearchScreen.kt            # Material 3 arama ekranı, ilerleme kartı ve fotoğraf ızgarası
```

---

## Eğitilmiş ONNX Modellerinin Entegrasyonu

Eğitilen görüntü ve Türkçe metin modelleri aşağıdaki dizine eklendiğinde uygulama otomatik olarak **`ONNX_CUSTOM_TURKISH`** moduna geçer ve indekslemeyi eğitilmiş sinir ağı ile yürütür:

- `app/src/main/assets/models/image_encoder.onnx` (`[1, 3, 224, 224]` -> `[1, D]`)
- `app/src/main/assets/models/text_encoder_tr.onnx` (`input_ids`, `attention_mask` `[1, 64]` -> `[1, D]`)
- `app/src/main/assets/models/vocab_tr.txt` (Türkçe WordPiece kelime dağarcığı)
