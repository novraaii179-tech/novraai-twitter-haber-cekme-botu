<div align="center">

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="assets/novra-logo-dark.png">
  <source media="(prefers-color-scheme: light)" srcset="assets/novra-logo-light.png">
  <img alt="Novra AI Logo" src="assets/novra-logo-dark.png" width="120">
</picture>

# Novra AI — Otonom X (Twitter) Haber & Medya Çekme Sistemi

**Pure Black OLED Glass UI • Android Tablet Otonom Uygulaması (15 Dk) & Python Motoru**

![Sürüm](https://img.shields.io/badge/S%C3%BCr%C3%BCm-2.0_Android_%2B_Python-4F46E5?style=for-the-badge)
![Android](https://img.shields.io/badge/Android-Jetpack_Compose-34D399?style=for-the-badge&logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-2.1-7C3AED?style=for-the-badge&logo=kotlin&logoColor=white)
![Firebase](https://img.shields.io/badge/Firebase-Firestore_REST_v1-FBBF24?style=for-the-badge&logo=firebase&logoColor=black)
![Python](https://img.shields.io/badge/Python-3.11_%2B_Playwright-93CCFF?style=for-the-badge&logo=python&logoColor=black)

---

**Kurucu & Proje Sahibi:** [Kerem Kurşunoğlu](https://github.com/keremkursunoglu14-blip)  
**Yazılım Geliştiricileri:** [Muhammed Yasin Korkut](https://github.com/Yasin0234) & [Beyza Karakaş](https://github.com/jibeymin)

</div>

---

## 📱 Yeni Sistem: Novra AI Android Tablet Uygulaması (`android-app/`)

Bulut veri merkezi IP'lerinin (GitHub Actions / Azure) X tarafından `HTTP 403` ile engellenmesini sıfır sunucu ve sıfır token maliyetiyle aşmak için geliştirilen **yerel ev/ofis Wi-Fi tabanlı otonom Android uygulaması**.

### 🎨 Novra AI Glass UI Tasarım Sistemi
| Tema | Zemin | Cam Katmanları | Vurgu Paleti |
| :--- | :--- | :--- | :--- |
| **Pure Black Glass (Varsayılan)** | `#000000` Saf OLED Siyah + İndigo/Mor Ortam Işığı | `#0E0E12` (58%) · `#121216` (74%) · `#1A1A20` (86%) | Pastel İndigo `#C3C0FF` · AI Sky `#93CCFF` · Neural Violet `#D2BBFF` |
| **Ice Mist Light Glass** | `#F8F9FF` Serin Alabaster | Yarı saydam beyaz füme cam + `1px` speküler kenarlık | İndigo `#3525CD` · Sky `#006398` · Violet `#5C00CA` |

### 📲 Uygulama Ekranları (Yüzen Pill Glass Bar)
- **Genel Bakış:** Canlı durum rozeti (`Hazır` / `Çalışıyor` / `Aktif` / `Hata`), tek dokunuşla **Şimdi Çek**, **15 dk Otomatik Çekim** anahtarı, 2×2 metrik kartları (*Son Yeni*, *Güncellenen*, *Toplam Yeni*, *Son Tweet*) ve bağlantı sağlık özeti (*X Çerezleri*, *Firebase*, *Liste ID*).
- **Loglar:** Zaman damgalı canlı işlem akışı (`INFO`, `SUCCESS`, `WARN`, `ERROR`).
- **Ayarlar:** `cookies.json` ve `firebase-key.json` dosya seçici (SAF) / yapıştırma alanı, Liste URL/ID, çekim aralığı (`15` / `30` / `60` dk), Firestore kayıt modu (`both` / `single` / `categorized`) ve HyperOS/MIUI pil kısıtlama kısayolu.

---

## 🏗️ Sistem Mimarisi & Veri Akışı

```mermaid
flowchart TD
    A["⏰ Otomatik Döngü (Her 15 Dk)<br/>BotForegroundService + WorkManager + BootReceiver"] --> B["🌐 Görünmez WebView (Ev Wi-Fi IP)<br/>Document-Start JSON.parse / Response.json Kancası"]
    B --> C["📋 X Liste GraphQL Yanıtı<br/>(list_by_rest_id_v2 • TimelineAddEntries)"]
    C --> D["🧠 NewsExtractor.kt<br/>(Aralık 2026 X Şeması + 81 İl/İlçe NLP)"]

    subgraph MedyaVeTarih ["📸 Eksiksiz Medya & Paylaşım Tarihi"]
        D --> M1["🖼️ Tüm Fotoğraflar (images, :orig, :large)"]
        D --> M2["🎥 En Yüksek Bitrate MP4 Videolar (videos, thumbnailUrl)"]
        D --> M3["💬 Alıntı Tweet Medyaları & Haber Kartları"]
        D --> M4["🕒 Gerçek Paylaşım Tarihi (created_at_ms → TR/ISO/Timestamp)"]
    end

    subgraph Firestore ["🔥 Cloud Firestore REST v1 (RS256 OAuth2)"]
        M1 & M2 & M3 & M4 --> F1["⚡ Toplu Yazma (batchGet + commit)"]
        F1 --> F2["📁 haberler/{tweet_id}"]
        F1 --> F3["📁 haberler_{kategori}/{tweet_id}"]
        F1 --> F4["📁 kategoriler/{slug}"]
    end

    subgraph Temizlik ["🧹 2 Günlük Otomatik Temizlik (48 Saat TTL)"]
        T1["⏳ expires_timestamp <= şimdi"] --> T2["🗑️ Batch Delete (Eski & Boş Kayıtları Sil)"]
    end

    F2 -.-> T1
    F3 -.-> T1
```

---

## ✨ Temel Özellikler

- **0 Token & 0 Proxy Maliyeti:** Tamamen yerel Android/Kotlin kodudur; yapay zeka token'ı harcamaz, kendi Wi-Fi IP'nizi kullandığı için Cloudflare 403 engeline takılmaz.
- **Çoklu Görsel & 1080p MP4 Video:** `media_entities2`, `legacy` ve `quoted_tweet_results` içindeki **tüm** fotoğrafları (`images`, `image_count`) ve en yüksek bitrate'li MP4 videoları (`videos`, `video_count`, `videoUrl`, `thumbnailUrl`, `rich_media`) eksiksiz kaydeder.
- **Gerçek Paylaşım Tarihi:** X'in milisaniye bazlı `details.created_at_ms` alanından `published_date_tr` (`dd.MM.yyyy HH:mm:ss`), `published_at` (ISO-8601), `created_at` ve Firestore native `publishedAt` / `createdAt` alanlarını doldurur.
- **48 Saat (2 Gün) Otomatik Temizlik:** Her haberin paylaşım tarihinden tam 2 gün sonrasına `expires_at`, `expires_timestamp` ve `expiresAt` atanır. Her 15 dakikalık döngüde süresi dolan haberler Firestore'dan otomatik silinir.
- **81 İl & İlçe Konum Tespiti:** Tweet metni, hashtag ve kanal adından otomatik `city` / `district` (`il` / `ilce`) çıkarır.
- **Durum Koruması:** Mevcut haber güncellenirken `is_auto_montaged` bayrağı korunur (`batchGet` + `commit`).

---

## 📁 Depo Yapısı

```text
novraai-twitter-haber-cekme-botu/
├── android-app/                        # Android Tablet / Telefon Uygulaması (Kotlin + Compose)
│   └── app/src/main/java/com/novraai/newsbot/
│       ├── MainActivity.kt             # Novra AI Glass UI (Genel Bakış, Loglar, Ayarlar)
│       ├── ui/NovraTheme.kt            # Pure Black Dark Glass & Ice Mist Light Glass teması
│       ├── XTimelineFetcher.kt         # Document-Start JS kancalı görünmez WebView yakalayıcı
│       ├── NewsExtractor.kt            # X v2 (media_entities2, created_at_ms) + 81 İl/İlçe NLP
│       ├── FirestoreRestClient.kt      # RS256 Service Account OAuth2 + batchGet/commit + TTL silme
│       ├── SyncEngine.kt               # Uçtan uca senkronizasyon orkestratörü
│       ├── BotForegroundService.kt     # HyperOS/MIUI uyumlu 15 dk otonom ön plan servisi
│       ├── NewsSyncWorker.kt           # WorkManager periyodik yedek zamanlayıcı
│       ├── BootReceiver.kt             # Cihaz açılışında otomatik başlatma
│       └── ConfigStore.kt              # Yerel ayar, istatistik ve log yönetimi
├── assets/                             # Novra AI marka logoları (Dark & Light)
├── bot.py                              # Python + Playwright masaüstü/yerel çalıştırıcı
├── extractor.py                        # Python haber & medya ayrıştırıcı
├── database.py                         # Python Firebase Admin SDK yöneticisi
├── config.py                           # Python yapılandırma
└── .github/workflows/otomasyon.yml     # GitHub Actions iş akışı (proxy/self-hosted için)
```

---

## 🚀 Android Kurulumu (Redmi Pad / Android 8.0+)

1. `android-app/` klasörünü Android Studio ile açın veya Gradle ile APK derleyin:
   ```bash
   cd android-app
   ./gradlew assembleDebug
   ```
   Oluşan APK: `android-app/app/build/outputs/apk/debug/app-debug.apk`
2. APK'yı tablete/telefona kurun ve **Ayarlar** sekmesinden:
   - **X Çerezleri (`cookies.json`)** ve **Firebase Anahtarı (`firebase-key.json`)** dosyalarını seçin veya yapıştırın.
   - **Liste URL**, çekim aralığı (`15 dk`) ve kayıt modunu seçip **Ayarları Kaydet**'e basın.
3. HyperOS / MIUI cihazlarda **Ayarlar → Uygulama Ayarlarını Aç** üzerinden **Pil tasarrufu → Kısıtlama yok** ve **Otomatik başlatma → Açık** yapın.
4. **Genel Bakış**'tan **Şimdi Çek** ile test edin ve **Otomatik çekim (15 dk)** anahtarını açın.

---

## 🐍 Python İle Yerel Çalıştırma (Alternatif)

```bash
pip install -r requirements.txt
playwright install chromium
# Kök dizine cookies.json ve firebase-key.json koyun
python bot.py
```

---

## 📄 Lisans
Bu proje [MIT Lisansı](LICENSE) ile lisanslanmıştır.
