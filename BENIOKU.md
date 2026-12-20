# Baloncuk — Manga Okuyucu (otomatik dil + balon algılama, Türkçe çeviri)

Android manga / manhwa / manhua okuyucu. Sayfadaki konuşma balonlarını bulur, dilini kendisi anlar,
yazıyı silip Türkçesini balonun içine yazar. OCR ve çeviri **telefonun içinde** yapılır (Google ML Kit).

## Özellikler

**Okuma**
- Klasör kütüphanesi (bölüm klasörleri, CBZ/ZIP, PDF) ve tek dosya / çoklu resim açma
- Dosya yöneticisinden "Birlikte aç" ile CBZ/ZIP/PDF
- Sağdan sola (manga), soldan sağa, dikey webtoon modu + **otomatik mod**
- Uzun webtoon şeritleri panel aralarından otomatik dilimlenir (balon ortadan bölünmez)
- Çift dokun / iki parmakla yakınlaştır, kaydırarak sayfa çevir, ses tuşlarıyla sayfa çevir
- Kaldığın yerden devam, bölüm sonunda "Sonraki bölüm ▶"
- Gece filtresi, ekranı açık tutma, çift sayfa bölme

**Algılama ve çeviri**
- **Otomatik dil algılama:** Latin (İngilizce, İspanyolca, Fransızca, Portekizce, Almanca, İtalyanca, Endonezce…),
  Japonca, Korece, Çince. Dört OCR modeli APK içinde, internetsiz çalışır.
- **Balon algılama:** kapalı balon / patlama balonu / birbirine değen balonlar / siyah anlatım kutusu / balonsuz yazı ayrımı;
  kenarı kopuk balonlar ve ekran tonu üstündeki yazılar da doğru işlenir. Balon kenarı korunarak yazı silinir.
- Büyük harfli scanlation metni cümle düzenine çevrilir (çeviri kalitesi artar)
- **Ses efekti sözlüğü:** ドキドキ → güm güm, 쾅 → GÜM!, *SIGH* → (iç çeker)
- **Filigran atlama:** Discord/site/ekip künyesi çevrilmez
- **İsim hafızası / sözlük:** "Senpai = Senpai" gibi kurallar, isimler bozulmaz
- **Çeviri motorları (v1.1):** Otomatik (varsayılan: cihaz içi model hazırsa internetsiz, model inerken internet
  çevirisi MyMemory ile anında çevirir), yalnız cihaz içi, yalnız internet, Gemini (kendi anahtarınla, en doğal)
- **Derin tarama (v1.1):** OCR'ın kaçırdığı balonları resimden bulup büyüterek yeniden okur (beyaz, açık renkli ve siyah kutular)
- **Balon algılama v1.2:** büyük balonda küçük yazı, kenara taşan OCR kutusu, yan yana balonlarda birleşen satırlar,
  beyaz zeminde kenarsız yazıya geniş yerleşim; 🗺 Harita OCR satırlarını da gösterir
- **v1.3:** balonda okunmamış kelime kalırsa balonu büyütüp yeniden okur; manga İngilizcesi temizliği
  (W-what, Noooo, gonna, goin'); internet çevirisinde tekrar deneme, çevrilmeden dönen metni diğer motora devretme,
  eksik kalan çevirileri sonra tamamlama; balon kartında "🔄 Yeniden oku"
- **v1.4 — dikey Çince/Japonca:** dikey sütunlardaki karakterler tek tek kesilip yatay satıra dizilir ve öyle okunur
  (telefon OCR'ı dikey yazıyı okuyamıyordu). Çince/Japonca ayrımı (hiragana ve Çinceye özgü karakterler),
  yüz/çizim gibi yazı olmayan bölgeleri OCR'dan önce eleme, beyaz hâreli balonsuz yazıda temiz silme,
  yan yana sütunları tek cümle yapma; dil kararsızsa Latin çöpünü çevirmeme
- **v1.5:** Çince sayfanın Korece sanılması düzeltildi (dikey sütun varsa Korece dışlanır, Çinceye özgü karakterler
  önce bakılır); dil rozetine dokunup bölümün dilini tek dokunuşla seçme; dikey satırda noktalama ve ilk karakter düzeltmeleri;
  Çince çeviriler sağdan sola okunur
- **🩺 Tanı (v1.1):** ⋮ menüsünde veya durum yazısına dokununca; dil, model durumu, motor, OCR/balon sayıları ve hata sebebi
- Arka planda önden çeviri, "tüm bölümü çevir", çeviriler kaydedilir (tekrar açınca anında gelir)

**Okurken**
- Balona dokun → orijinal + çeviri kartı (kopyala, sesli oku, düzelt, gizle, sözlüğe ekle)
- Ekrana **basılı tut** → orijinal sayfayı gör, bırakınca çeviriye döner
- **✂ Bölge:** kaçan yazıyı parmakla çizip çevir
- **🗺 Harita:** algılanan balonları renkli kutularla göster
- Sayfayı resim olarak kaydet, çevrilmiş bölümü **CBZ** olarak dışa aktar

## APK
GitHub → bu depo → **Releases** → `Baloncuk_ARM64.apk` (eski 32-bit telefonlar için `ARMv7`).
Kaynak bu depoda `baloncuk-manga` dalındadır; her gönderimde GitHub Actions APK'yı derleyip Releases'a koyar.

## Bilinen sınırlamalar
- RAR/CBR arşivleri desteklenmez (ZIP/CBZ/PDF/resim olmalı).
- Cihaz içi çeviri İngilizce dışındaki dillerde İngilizce üzerinden yapılır; Japonca/Korece kalitesi orta seviyededir.
  Daha doğal çeviri için Ayarlar → Çeviri motoru → Gemini.
- Dikey yazı v1.4'te karakterleri yatay dizerek okunuyor; çizim/doku üstündeki bazı hâreli yazılar hâlâ kaçabilir (✂ Bölge).
- Her dil modeli ilk kullanımda bir kez (~30 MB) iner; sonrası internetsiz.
