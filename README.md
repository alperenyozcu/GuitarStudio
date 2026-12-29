<p align="center">
  <img src="docs/images/banner.png" alt="GuitarStudio" width="820">
</p>

<p align="center">
  Windows için gitar kayıt stüdyosu: gitarını ve kameranı aynı anda kaydet, kendi pedallarınla çal, senkron video olarak dışa aktar.
</p>

<p align="center">
  <a href="https://github.com/alperenyozcu/GuitarStudio/releases/latest"><b>Son sürümü indir</b></a>
  &nbsp;·&nbsp; <a href="#özellikler">Özellikler</a>
  &nbsp;·&nbsp; <a href="#kurulum">Kurulum</a>
  &nbsp;·&nbsp; <a href="#kaynak-koddan-çalıştırma">Kaynak koddan çalıştırma</a>
  &nbsp;·&nbsp; <a href="docs/MIMARI.md">Teknik yapı</a>
</p>

![Kayıt ekranı](docs/images/kayit.png)

## Neden yaptım?

Gitar videosu çekerken sesi bir programla, görüntüyü başka bir programla kaydedip ikisini üçüncü bir programda elle senkronlamam gerekiyordu. Bu işi tek başına yapan programlar da genellikle ücretli. GuitarStudio hepsini tek yerde yapar: kayda basarsın, ses ve görüntü otomatik hizalanır.

## Özellikler

- **Çok kanallı kayıt:** ASIO (ASIO4ALL, ses kartının kendi sürücüsü) ya da Windows ses sistemi (WASAPI). Kayıttaki gecikme otomatik düzeltilir.
- **35 pedal, 86 hazır ton:** hepsi programın içinde, ek program gerekmez.
- **Tek tuşla ton değiştirme:** klavyeden ya da tuş gönderen bir USB footswitch ile.
- **Kamera kaydı:** sesle aynı zaman çizgisinde, MP4 olarak dışa aktarılır.
- **Altlık ekleme:** WAV, MP3, M4A, FLAC gibi dosyalar ya da YouTube linki.
- **Düzenleme:** taşıma, bölme, kırpma, fade in/out ve her kayda ayrı efekt. Orijinal ses dosyası değişmez.
- **Mikser:** ses, pan, solo, susturma ve kanal başına 5 plugin yuvası.
- **Plugin desteği:** 64-bit VST2 (Guitar Rig 5, BIAS FX 2 gibi).
- **Canlı yayın:** YouTube, Twitch, Kick, Instagram ve TikTok için RTMP/RTMPS.
- **Akort cihazı ve metronom:** Standart, Drop D, DADGAD, Open G ve diğer düzenler.
- **Dışa aktarma:** MP3, WAV, ayrı kanallar veya sesli video.
- **Türkçe ve İngilizce** arayüz, programın içinde adım adım kullanım kılavuzu.

## Pedallar

![Tüm pedallar](docs/images/pedallar.jpg)

| Tür | Pedallar |
| --- | --- |
| Dinamik | Gürültü kapısı, Kompresör, Swell, Volume |
| Perde ve filtre | Octave, Pitch Shifter, Wah |
| Kazanç ve drive | Boost, Treble Booster, Overdrive, Şeffaf Drive, Distortion, Metal, Fuzz |
| Amfi ve EQ | Amfi, Kabin (4x12), Akustik, EQ, Grafik EQ |
| Modülasyon | Phaser, Vibe, Chorus, Doubler, Vibrato, Flanger, Rotary, Tremolo, Auto Pan |
| Zaman | Delay, Tape Echo, Reverse Delay, Reverb |
| Diğer | Lo-Fi, Ring Mod, Looper |

Pedalları sıraya diz, düğmelerini ayarla, kendi tonun olarak kaydet. Hazır tonlar Temiz, Blues, Rock, Metal, Solo, Funk, Caz, Country, Pop/Indie, Ambient ve Deneysel bankalarındadır.

## Ekran görüntüleri

| Efektler | Mikser |
| --- | --- |
| ![Efektler](docs/images/efektler.png) | ![Mikser](docs/images/mikser.png) |
| **Ton geçişleri ve kısayollar** | **Dışa aktarma** |
| ![Ton geçişleri](docs/images/ton-gecisleri.png) | ![Dışa aktarma](docs/images/disa-aktar.png) |
| **Akort** | **Kayda özel efektler** |
| ![Akort](docs/images/akort.png) | ![Kayıt efektleri](docs/images/kayit-efektleri.png) |

## Kurulum

**Gerekenler:** Windows 10 (1803) veya üzeri, 64-bit. Gitarı bağlamak için bir ses kartı önerilir.

1. [Son sürüm sayfasından](https://github.com/alperenyozcu/GuitarStudio/releases/latest) `GuitarStudio-Setup-1.0.0.exe` dosyasını indir ve çalıştır. Java kurman gerekmez, yönetici izni istemez.
2. Ses kartının kendi ASIO sürücüsü yoksa ücretsiz [ASIO4ALL](https://asio4all.org)'u kur.
3. Programda **Aygıtlar** ekranından sürücünü seç ve gitarı çal: hangi giriş oynuyorsa kanalın girişini o yap.
4. **Kayıt** ekranında kanalın **K** düğmesini aç, `R` ile kayda başla.

> [!NOTE]
> Kurulum dosyası imzasız olduğu için Windows SmartScreen uyarı gösterebilir. **Ek bilgi > Yine de çalıştır** ile devam edebilirsin.

**Gecikme duyuyorsan:** Aygıtlar ekranından ASIO panelini aç ve tampon boyutunu 64-128 örnek yap. Cızırtı olursa bir kademe büyüt. WASAPI'de gecikme daha yüksektir (yaklaşık 30-45 ms).

## Kısayollar

| Tuş | İş |
| --- | --- |
| `Boşluk` | Çal / durdur |
| `R` | Kayıt |
| `Home` | Başa dön |
| `B` | Oynatma çizgisinden böl |
| `Del` | Seçili kaydı ya da videoyu sil |
| `Ctrl+Z` | Son düzenlemeyi geri al |
| `Ctrl+S` | Projeyi kaydet |
| `M` | Metronom aç / kapat |
| `→` / `←` | Sonraki / önceki ton |
| `L` / `Shift+L` | Looper: kayıt ve çal / durdur |
| `Ctrl` + teker | Yakınlaştır |

`Ctrl` + teker dışındaki tuşlar **Ayarlar** ekranından değiştirilebilir.

## Bilinen sınırlar

- VST3 ve enstrüman (synth) pluginleri desteklenmez.
- Canlı yayın henüz gerçek bir platform hesabıyla denenmedi.
- Program yalnızca Windows'ta çalışır.

## Kaynak koddan çalıştırma

JDK 17 veya üzeri gerekir. Kütüphaneler `lib` klasöründe hazırdır.

```bat
git clone https://github.com/alperenyozcu/GuitarStudio.git
cd GuitarStudio
run.bat
```

`run.bat` ilk açılışta kodu kendisi derler. Kodu değiştirdikten sonra programı kapatıp `build.bat` çalıştır. Kurulum dosyasını üretmek için `build-setup.bat` kullanılır, sonuç `dist` klasörüne yazılır.

| Klasör | İçerik |
| --- | --- |
| `src/guitarstudio/audio` | Ses motoru, kayıt, içe aktarma, MP3/WAV, perde bulma |
| `src/guitarstudio/plugin` | Pedallar ve VST2 desteği |
| `src/guitarstudio/tone` | Ton kütüphanesi ve hazır tonlar |
| `src/guitarstudio/video`, `media` | Kamera, video yazma ve oynatma |
| `src/guitarstudio/live` | Canlı yayın |
| `src/guitarstudio/model`, `project` | Proje yapısı, kaydetme ve açma |
| `src/guitarstudio/ui` | Ekranlar ve bileşenler |
| `src/guitarstudio/i18n`, `help` | Çeviriler ve kullanım kılavuzu |
| `installer` | Kurulum sihirbazı |

Programın içeride nasıl çalıştığı, akış ve sıra diyagramlarıyla **[teknik yapı notunda](docs/MIMARI.md)** anlatılıyor.

## Kullanılan teknolojiler

- **Java 17, Swing:** program ve arayüz
- **[JAsioHost](https://github.com/mhroth/jasiohost)** (LGPL): ASIO bağlantısı
- **[JNA](https://github.com/java-native-access/jna)** (Apache 2.0): WASAPI, Media Foundation ve VST2 erişimi
- **Windows Media Foundation:** kamera, H.264 video, MP3
- **[FFmpeg](https://ffmpeg.org)** ve **[yt-dlp](https://github.com/yt-dlp/yt-dlp)**: canlı yayın ve YouTube sesi. Depoda yer almaz, ilk kullanımda sorularak indirilir.
- **C#, WPF:** kurulum sihirbazı
- **Yazı tipleri:** Space Grotesk, Geist, Space Mono (SIL OFL) ve Material Icons (Apache 2.0)

YouTube'dan yalnızca kullanma hakkın olan içerikleri ekle.

---

Tasarım ve geliştirme: **[Alperen Yozcu](https://github.com/alperenyozcu)**
