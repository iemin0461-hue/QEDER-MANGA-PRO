# Canlı Altyazı Çevirmen v1.0

Videoya **gömülü** (sonradan kapatılamayan) İngilizce altyazıları ekrandan okur,
Türkçeye çevirir ve ekranın üstünde sürüklenebilir bir balonda gösterir.
Hanimax gibi kısa animasyon dizileri için tasarlandı ama her uygulamada / sitede çalışır.

- OCR ve çeviri **telefonun içinde** yapılır (Google ML Kit). Video izlerken internet harcamaz.
- Çeviri modeli (~30 MB) yalnızca ilk seferde bir kez iner.
- Hesap, API anahtarı, abonelik yok.

---

## APK nasıl alınır?

Bu paket kaynak koddur. APK'ya çevirmek için iki yol var:

### Yol A: GitHub ile bulutta derleme (bilgisayarda kurulum gerekmez)

1. https://github.com adresinde ücretsiz hesap aç.
2. Sağ üstteki **+** → **New repository** → ad: `CanliAltyazi` → **Create repository**.
3. Açılan sayfada **uploading an existing file** bağlantısına tıkla.
4. Zip'ten çıkan `CanliAltyazi` klasörünün **içindeki her şeyi** (app, gradle, .github, gradlew, settings.gradle…)
   sürükleyip bırak → **Commit changes**.
   - `.github` klasörü gizli olduğu için yüklenmeyebilir. O zaman: **Add file → Create new file**,
     dosya adına `.github/workflows/build.yml` yaz, bu paketteki aynı dosyanın içeriğini yapıştır, kaydet.
5. Üstteki **Actions** sekmesine gir. "APK Derle" kendiliğinden çalışır (yaklaşık 5-8 dakika).
6. Yeşil tik çıkınca depo ana sayfasının sağındaki **Releases** bölümüne gir →
   **CanliAltyazi_ARM64.apk** dosyasına dokun, doğrudan iner (eski 32-bit telefonlar için ARMv7).
   Alternatif: işe tıkla → altta **Artifacts** → **CanliAltyazi-APK** (zip içinde APK).
7. APK'yı telefona at ve kur ("Bilinmeyen kaynaklar" iznini ver).

> Kırmızı çarpı çıkarsa: işe tıkla, hata satırlarını kopyalayıp bana gönder, düzeltirim.

### Yol B: Android Studio (Windows bilgisayarda)

1. Android Studio'yu kur (ücretsiz, developer.android.com/studio).
2. **File → Open** → `CanliAltyazi` klasörünü seç. Gradle senkronizasyonunun bitmesini bekle (ilk sefer uzun sürer).
3. **Build → Build App Bundle(s) / APK(s) → Build APK(s)**.
4. APK burada: `app/build/outputs/apk/debug/app-debug.apk`

---

## Kullanım

1. **Ekran üstünde gösterme izni ver** → açılan ayarda "Canlı Altyazı" için izni aç.
2. **Türkçe çeviri modelini indir** (Wi-Fi önerilir, bir kez).
3. **Bölgeyi ekranda göster** → videoya geç → kırmızı kutu altyazı şeridini kapsıyor mu bak.
   Kapsamıyorsa "Üst kenar" ve "Yükseklik" kaydırıcılarıyla ayarla.
   (Varsayılan: ekranın %68'inden başlayıp %12'si kadar; Hanimax oynatıcısına göre ayarlı.)
4. **BAŞLAT** → sistem "ekranı paylaş" diye sorar → **Tüm ekran** seç.
5. Videoyu aç. Türkçe çeviri balonda görünür. Balonu parmağınla sürükleyebilirsin.
   - ⏸ duraklat / ▶ devam, ✕ kapat. Bildirimden de durdurulabilir.

### İpuçları
- Balonu altyazı şeridinin **üstüne koyma**. Koyarsan orijinal yazı okunamaz.
- **Cümle modu** açıkken parça parça gelen altyazılar ("HE PACKED THE CAR…" + "AND THAT'S HOW…")
  cümle bitene kadar birleştirilip bütün olarak çevrilir. Böylece daha doğal Türkçe çıkar.
- Ekran yakalaması tamamen siyah geliyorsa "Çeviri balonunu taramadan gizle" seçeneğini kapat.
- Pil için tarama aralığını 700-1000 ms civarında tut.

---

## Bilinen sınırlamalar

- Cihaz içi çeviri ücretsiz ve internetsiz ama Google Çeviri sitesi kadar akıcı değil.
- Sadece Latin alfabeli diller okunur (İngilizce, İspanyolca, Fransızca, Almanca, Portekizce, İtalyanca).
- Netflix gibi DRM korumalı uygulamalar ekran yakalamayı engeller: görüntü siyah gelir, okunamaz.
- Debug imzalı APK olduğu için Play Protect uyarı verebilir → "Yine de yükle".
- Android 14 ve üstü her başlatmada ekran paylaşım iznini yeniden sorar (sistem kuralı).

---

## Teknik yapı

| Dosya | Görev |
|---|---|
| `MainActivity.java` | Ayar ekranı, izinler, başlatma |
| `CaptureService.java` | Ön plan servisi: MediaProjection ile ekran yakalama, tarama döngüsü |
| `Pipeline.java` | ML Kit OCR + ML Kit çeviri, önbellek |
| `OverlayManager.java` | Sürüklenebilir çeviri balonu, bölge önizlemesi |
| `SubtitleAssembler.java` | Parça birleştirme (cümle modu), OCR titremesi filtresi |
| `LineJoiner.java` | Arayüz yazılarını eleme ("9.6K", "Series"), satır sıralama |
| `FrameDiff.java` | Bölge değişmediyse OCR atlama (pil tasarrufu) |
| `TextUtil.java` | Temizlik, BÜYÜK HARF düzeltme, benzerlik ölçümü |
| `Prefs.java` | Ayarlar |

- minSdk 24 (Android 7.0), targetSdk 35 (Android 15). AndroidX yok.
- Android 14+ kuralları: önce `startForeground(mediaProjection)`, sonra `getMediaProjection`;
  `registerCallback` sanal ekrandan önce; döndürmede `resize + setSurface`.
- Türkçe telefonlarda "I → ı" hatasına karşı bütün harf dönüşümleri `Locale.ROOT` ile yapılır.

## Denetim raporu (v1.0)

- Saf Java mantığı: **47/47 test geçti** (metin temizleme, büyük harf düzeltme, cümle birleştirme,
  OCR titremesi, arayüz yazısı eleme, kare değişim algılama, sıralama güvenliği). Testler Türkçe dil ayarıyla çalıştırıldı.
- Kaynaklar: tüm XML'ler geçerli, Java ve XML'deki 112 kaynak referansının hepsi tanımlı.
- Android sınıfları: API imza taslaklarıyla `javac -Xlint:all` derlemesi hatasız.
- **Yapılmadı:** gerçek Android SDK ile derleme ve gerçek telefonda deneme. Bunlar bu ortamda mümkün değildi.
  İlk derleme veya ilk denemede çıkan hatayı gönderirsen düzeltirim.
