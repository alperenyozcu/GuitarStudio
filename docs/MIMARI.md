# GuitarStudio: teknik yapı

Bu not, programın içeride nasıl çalıştığını anlatır: ses nereden girer, hangi adımlardan geçer, kayıt ve video nasıl hizalanır, canlı yayın nasıl gönderilir. Kodu okumaya başlamadan önce genel resmi görmek isteyenler içindir.

**İçindekiler**

1. [Genel bakış](#1-genel-bakış)
2. [Paralel çalışan iş parçacıkları](#2-paralel-çalışan-iş-parçacıkları)
3. [Bir ses tamponunun yolculuğu](#3-bir-ses-tamponunun-yolculuğu)
4. [Kayıt akışı](#4-kayıt-akışı)
5. [Ses ve video nasıl senkron kalıyor?](#5-ses-ve-video-nasıl-senkron-kalıyor)
6. [Tonlar ve pluginler](#6-tonlar-ve-pluginler)
7. [Canlı yayın](#7-canlı-yayın)
8. [Dışa aktarma](#8-dışa-aktarma)
9. [Veri modeli ve proje klasörü](#9-veri-modeli-ve-proje-klasörü)
10. [Kurulum dosyası](#10-kurulum-dosyası)
11. [Tasarım kararları](#11-tasarım-kararları)

## 1. Genel bakış

Program tek bir Java 17 uygulamasıdır, arayüzü Swing ile yazılmıştır. Merkezde iki sınıf vardır:

- **`Studio`**: arayüzden gelen her komutu (çal, kaydet, ton değiştir, yayına başla) karşılar ve ilgili parçaya iletir.
- **`AudioEngine`**: ses kartıyla konuşur ve sesi gerçek zamanlı işler.

```mermaid
flowchart TB
    UI["Ekranlar (ui)<br/>Kayıt, Mikser, Efektler, Dışa aktar..."]
    ST["Studio<br/>bütün komutlar"]
    PR["Project (model)<br/>kanallar, kayıtlar, tempo"]
    AE["AudioEngine (audio)<br/>gerçek zamanlı ses"]
    PL["Plugin zinciri (plugin, tone)<br/>35 pedal, VST2"]
    VI["Kamera ve video<br/>(video, media)"]
    LI["Canlı yayın (live)"]
    DR["Ses kartı<br/>ASIO ya da WASAPI"]
    FF["FFmpeg<br/>ayrı işlem"]
    DI[("Proje klasörü")]

    UI --> ST
    ST --> AE
    ST --> VI
    ST --> LI
    ST --> PR
    AE -- "her tamponda okur" --> PR
    AE --> PL
    AE <--> DR
    AE -- "ana çıkışın kopyası" --> LI
    VI -- "kamera karesi" --> LI
    LI --> FF
    AE -- "WAV" --> DI
    VI -- "MP4" --> DI
    ST -- "project.gstudio" --> DI
```

Windows'a özgü işler için ayrı bir C++ katmanı yazılmadı. WASAPI, Media Foundation ve VST2 çağrıları doğrudan Java'dan **JNA** ile yapılır. ASIO için hazır **JAsioHost** kütüphanesi kullanılır.

| İş | Kullanılan |
| --- | --- |
| ASIO ses kartı | JAsioHost (`jasiohost64.dll`) |
| ASIO'su olmayan ses kartı | WASAPI, paylaşımlı mod |
| Kamera, H.264, AAC, MP3, dosya çözme | Windows Media Foundation |
| VST2 pluginler | JNA ile doğrudan DLL çağrısı |
| Canlı yayın | FFmpeg, ayrı işlem olarak |
| YouTube'dan altlık | yt-dlp, ayrı işlem olarak |

## 2. Paralel çalışan iş parçacıkları

Gerçek zamanlı seste temel kural şudur: **ses iş parçacığı hiçbir şeyi beklememelidir.** 48 kHz'de 128 örneklik bir tampon yaklaşık 2,7 ms sürer. Hesap bu süreye yetişmezse cızırtı duyulur. Bu yüzden disk, kamera, ağ ve arayüz işleri başka iş parçacıklarında yürür.

| İş parçacığı | Görevi |
| --- | --- |
| Sürücünün ses iş parçacığı | ASIO'da `bufferSwitch()` çağrısı, bütün ses hesabı |
| `windows-audio` | WASAPI kullanılırken aynı hesabı yapar ("Pro Audio" önceliğiyle) |
| `asio-control` | Sürücüyü açma, kapatma, panel. Sürücü çağrıları sırayla yapılır |
| `record-<kanal>` | Kaydı halka tampondan alıp diske yazar |
| `camera` | Kareleri okur, önizleme verir, kayıtta MP4'e yazar |
| `video-player` | Çalan sese ait video karesini bulur |
| `vst-ui` | VST pencerelerinin sahibi, Windows mesaj döngüsü |
| `live-stream`, `live-audio`, `live-video` | Yayını yönetir, FFmpeg'e ses ve görüntü verir |
| `tuner` | Akort için perde bulma |
| Swing (EDT) | Arayüz |

İş parçacıkları arasında üç yöntem kullanılır:

- **Halka tampon:** ses iş parçacığı yalnızca kopyalar, okuyan taraf kendi hızında alır (`RecordWriter`, `LiveTap`, akort).
- **`volatile` değerler:** düğme ve fader değerleri arayüzde yazılır, seste okunur (`Param`).
- **Değişmez veri, yeni dizi:** `Clip` nesneleri değişmez, kanaldaki liste yerinde düzenlenmez. Her düzenleme yeni bir dizi yayınlar, böylece ses tarafı yarım kalmış bir liste görmez.

## 3. Bir ses tamponunun yolculuğu

ASIO ve WASAPI aynı yöntemi çağırır: `AudioEngine.processBlock()`. Giriş ve çıkış aynı çağrıda işlendiği için program ASIO'da ek bir tampon gecikmesi eklemez.

```mermaid
flowchart TB
    IN["Ses kartı girişi"] --> MT["Giriş ölçerleri ve akort kopyası"]
    MT --> TR["Zaman çizgisi: konum, sayım, atlama"]
    TR --> LOOP

    subgraph LOOP["Her kanal için"]
        direction TB
        CL["Kayıtlardan bu ana düşen parçalar"] --> SUM["Toplam"]
        LIVE["Canlı gitar (K açıksa)"] --> SUM
        SUM --> FX["Plugin yuvaları (5 adet)<br/>ton, pedallar, VST2"]
        FX --> VOL["Ses, pan, solo, susturma"]
        WET["Efektiyle kaydedilmiş parçalar"] --> VOL
        LIVE -. "temiz kayıt" .-> R1[("RecordWriter")]
        FX -. "efektli kayıt" .-> R2[("RecordWriter")]
    end

    LOOP --> MA["Ana çıkış sesi"]
    MA -. "kopya" .-> TAP[("LiveTap<br/>canlı yayın")]
    MA --> ME["Metronom"]
    ME --> LIM["Sınırlama: -1 ile +1"]
    LIM --> OUT["Ses kartı çıkışı"]
```

Dikkat edilecek noktalar:

- **Metronom yayına gitmez.** Yayın kopyası metronom eklenmeden önce alınır.
- **Efektiyle kaydedilen parça pluginlerden tekrar geçmez.** Efekt zaten içindedir.
- **Ses ve pan değişimi yumuşatılır**, böylece fader oynatılırken tık sesi çıkmaz.
- **Hatalı plugin korunur:** hata veren plugin devre dışı bırakılır, geçersiz sayılar (NaN) hoparlöre gönderilmez.

## 4. Kayıt akışı

Kayda basınca ses, kamera ve açıksa canlı yayın kaydı birlikte başlar. Üzerinde ton olan kanalda iki dosya yazılır: temiz gitar ve efektli ses. Böylece kayıt sonradan hep duyulduğu gibi çalar, ama temiz hali de elde kalır.

```mermaid
sequenceDiagram
    actor K as Kullanıcı
    participant S as Studio
    participant A as AudioEngine
    participant R as RecordWriter
    participant C as Camera
    participant P as Project

    K->>S: Kayıt (R)
    S->>A: record()
    A->>R: her hazır kanal için dosya aç
    S->>C: startRecording(mp4)
    Note over A: Sayım açıksa önce bir ölçü sayılır

    loop Her ses tamponu
        A->>R: örnekleri halka tampona kopyala
        R-->>R: kendi iş parçacığında diske yaz
    end
    loop Her kare
        C-->>C: H.264 olarak MP4'e yaz
    end

    K->>S: Durdur
    S->>A: stop()
    A->>R: finish()
    R-->>A: kaydın tamamı
    A->>P: gecikmesi düzeltilmiş Clip ekle
    S->>C: stopRecording()
    C-->>S: ilk karenin zamanı ve süre
    S->>P: VideoTake ekle
    S->>S: projeyi kaydet
```

`RecordWriter` 10 saniyelik bir halka tampon tutar. Disk kısa süre yavaşlarsa ses kaybolmaz. Daha uzun takılırsa kaybolan örnekler sayılır ve kullanıcıya söylenir.

## 5. Ses ve video nasıl senkron kalıyor?

Programın çıkış noktası bu sorundu. Çözüm, her şeyi **tek bir zaman çizgisine** bağlamaktır. Birim saniye değil, ses örneğidir ve saat her zaman ses motorudur.

**Ses kaydı:** Altlığa eşlik ederken duyduğun ses çıkış gecikmesi kadar, çaldığın gitar da giriş gecikmesi kadar geç gelir. Kaydın başından bu toplam atlanır:

```text
atlanan = giriş gecikmesi + çıkış gecikmesi + elle düzeltme
```

**Video kaydı:** Kamera sayımla birlikte başlar, yani kayıttan önce. İlk karenin yeri şöyle bulunur:

```text
video başı = kayıt başı - sayım süresi - çıkış gecikmesi + ilk karenin gelişine kadar geçen süre
```

**Oynatma:** Video oynatıcının kendi saati yoktur. Arayüz, o an hoparlörden duyulan konumu hesaplar ve oynatıcıdan o ana ait kareyi ister:

```mermaid
flowchart LR
    POS["Motorun konumu"] --> SUB["Çıkış gecikmesini çıkar"]
    SUB --> HEARD["Şu an duyulan an"]
    HEARD --> VP["VideoPlayer<br/>o ana ait kareyi çöz"]
    VP --> SCR["Ekran"]
```

Çalma çizgisi sürüklendiğinde de aynı yol izlenir, bu yüzden görüntü ile ses birbirinden kaymaz.

> Kameranın kendi iç gecikmesi cihazdan cihaza değişir ve ölçülmez. Canlı yayında bunun için "Ses gecikmesi" ayarı vardır.

## 6. Tonlar ve pluginler

Her kanalda 5 plugin yuvası bulunur, ses yuvalardan yukarıdan aşağıya geçer. Üç tür plugin vardır:

```mermaid
classDiagram
    class Plugin {
        <<abstract>>
        prepare()
        process(sol, sağ, n)
        bypassed
    }
    class BuiltInPlugin {
        <<abstract>>
        params()
    }
    class ToneRack {
        pedal zinciri
        load(ton)
    }
    class VstPlugin {
        JNA ile DLL çağrısı
    }
    Plugin <|-- BuiltInPlugin
    Plugin <|-- VstPlugin
    BuiltInPlugin <|-- Reverb
    BuiltInPlugin <|-- Delay
    BuiltInPlugin <|-- Looper
    BuiltInPlugin <|-- ToneRack
    ToneRack o-- "0..n" BuiltInPlugin : pedallar
```

Diyagramda örnek olarak üç pedal gösterildi, toplam 35 pedal vardır.

**`ToneRack`** bir tonu, yani pedal zincirini tek plugin gibi çalar. Klavye ya da footswitch ile ton değişince:

1. Yeni zincir hazırlanır ve tek seferde yayınlanır.
2. 1024 örnek boyunca (48 kHz'de yaklaşık 21 ms) eski ve yeni zincir birlikte çalar, ses birinden diğerine geçer. Tık sesi olmaz.
3. Zincirde Looper varsa yeni tona taşınır. Ritmi bir tonla kaydedip başka tonla solo atılabilir.

**VST2** pluginlerin pencere açma ve ayar kaydetme gibi işleri tek bir iş parçacığında (`vst-ui`) yapılır, çünkü Windows bir pencerenin mesajlarını yalnızca onu açan iş parçacığına gönderir. Tarama sırasında DLL çalıştırılmaz, yalnızca dosya başlığı okunur. Bozuk bir plugin taramada programı çökertemez.

## 7. Canlı yayın

Kodlama ve gönderme ayrı bir işlem olan FFmpeg'e bırakılır. Orada bir sorun çıkarsa gitar sesi kesilmez.

```mermaid
flowchart TB
    AE["AudioEngine<br/>ana çıkış"] --> TAP[("LiveTap<br/>halka tampon")]
    CAM["Kamera<br/>yoksa logo"] --> PIC["LivePicture<br/>720p kare"]
    TAP --> LA["LiveAudio<br/>48 kHz ses akışı"]
    LA -- "TCP 127.0.0.1" --> FF["FFmpeg<br/>H.264 + AAC"]
    PIC -- "TCP 127.0.0.1" --> FF
    LA -. "saat: kaç örnek gitti?" .-> PIC
    FF -- "RTMP / RTMPS" --> PLAT["YouTube, Twitch, Kick,<br/>Instagram, TikTok"]
    TAP --> REC["LiveRecorder"]
    CAM --> REC
    REC --> MP4[("Yayın kaydı (MP4)")]
```

Burada da saat sestir: `k` numaralı kare, `k/30` saniyelik ses gönderildiğinde yollanır. Ses kartı durursa akış sessizlikle sürer, yayın düşmez. Yayın kaydı FFmpeg'den geçmediği için internet kesintisi kaydı etkilemez.

Bağlantının durumları:

```mermaid
stateDiagram-v2
    state "Başlıyor" as STARTING
    state "Yayında" as LIVE
    state "Yeniden bağlanıyor" as RECONNECTING
    state "Bitti" as STOPPED
    state "Hata" as FAILED

    [*] --> STARTING
    STARTING --> LIVE: 3 saniyelik görüntü gitti
    STARTING --> FAILED: hiç yayına çıkamadı
    LIVE --> RECONNECTING: bağlantı koptu
    RECONNECTING --> LIVE: yeniden bağlandı
    RECONNECTING --> FAILED: 20 deneme aşıldı
    STARTING --> STOPPED: kullanıcı durdurdu
    LIVE --> STOPPED: kullanıcı durdurdu
    RECONNECTING --> STOPPED: kullanıcı durdurdu
    STOPPED --> [*]
    FAILED --> [*]
```

Yayın anahtarı Windows'un şifrelemesiyle (DPAPI) saklanır. Bu bölüm henüz gerçek bir platform hesabıyla denenmedi.

## 8. Dışa aktarma

Dışa aktarma ses kartını kullanmaz. `Mixdown`, projeyi canlı motorla aynı hesapla ama gerçek zamanı beklemeden baştan sona işler.

```mermaid
flowchart LR
    PR["Proje"] --> MIX["Mixdown<br/>kanallar, pluginler, mikser"]
    MIX --> MP3["MP3"]
    MIX --> WAV["WAV"]
    PR --> STEM["Ayrı kanallar<br/>ham ya da işlenmiş"]
    CAM[("Kamera MP4'ü<br/>sessiz")] --> VE["VideoExport"]
    MIX --> VE
    VE --> OUT["Sesli video<br/>H.264 + AAC"]
```

VST pluginler aynı anda iki yerde çalıştırılamaz. Bu yüzden dışa aktarma sürerken canlı ses VST'leri atlar.

## 9. Veri modeli ve proje klasörü

```mermaid
classDiagram
    class Project {
        name
        bpm
        sampleRate
        masterVolume
    }
    class Track {
        input
        armed, solo, muted
        volume, pan
    }
    class Clip {
        start, offset
        volume, fade in/out
    }
    class AudioData {
        channels
        file
    }
    class ClipEffect {
        id
        settings
    }
    class VideoTake {
        file
        start, length
    }
    Project *-- "0..n" Track
    Project *-- "0..n" VideoTake
    Track *-- "0..n" Clip
    Track *-- "0..5" Plugin
    Clip --> AudioData : temiz ses
    Clip --> "0..1" AudioData : efektli ses
    Clip *-- "0..n" ClipEffect
```

Düzenleme hiçbir zaman ses dosyasını değiştirmez. Kesme ve taşıma yalnızca `Clip` içindeki konumları değiştirir, fade ve ses seviyesi çalarken uygulanır. Kayda özel efektler (delay, reverb gibi) ayrıca bellekte hesaplanır. Aynı kayıttan bölünen parçalar aynı `AudioData` nesnesini paylaşır.

```text
project-01/
  project.gstudio   ayarlar, düz metin
  audio/            kayıtlar, 32 bit float WAV
  video/            kamera ve yayın kayıtları, MP4
  plugins/          VST ayarları
  export/           dışa aktarılan dosyalar
```

## 10. Kurulum dosyası

`build-setup.bat` tek bir `.exe` üretir. İçinde program, küçültülmüş bir Java ve kurulum sihirbazı bulunur.

```mermaid
flowchart LR
    SRC["Java kodu"] -- "javac, jar" --> JAR["GuitarStudio.jar"]
    JDK["JDK 17"] -- "jlink" --> RT["Küçük Java"]
    JAR --> ZIP["payload.zip"]
    RT --> ZIP
    LIB["Kütüphaneler<br/>ve yazı tipleri"] --> ZIP
    CS["C# / WPF<br/>sihirbaz"] -- "csc" --> EXE["Setup.exe"]
    ZIP --> EXE
```

Kurulum yönetici izni istemez, yalnızca o kullanıcının klasörüne kurulur. Kurulan dosyaların listesi tutulur. Güncelleme ve kaldırma yalnızca o dosyalara dokunur, projeler ve tonlar kalır.

## 11. Tasarım kararları

| Karar | Neden | Bedeli |
| --- | --- | --- |
| Java ile gerçek zamanlı ses | Tek dil, C++ derlemesi yok | Çöp toplayıcı duraklaması riski. Kısa duraklamalı ZGC kullanılarak azaltılır |
| Kayıtlar bellekte tutulur | Durdurunca anında çalınır, düzenleme hızlıdır | Uzun projelerde bellek kullanımı artar |
| Temiz ve efektli sesi birlikte kaydetme | Kayıt duyulduğu gibi kalır, temiz hali kaybolmaz | Daha çok disk alanı |
| Media Foundation | Windows'ta hazır, donanım kodlayıcıyı kullanır | Yalnızca Windows |
| FFmpeg'i ayrı işlem olarak çalıştırma | Yayın sorunu ses motorunu etkilemez | İlk kullanımda indirme gerekir |
| VST2 | JNA ile doğrudan çağrılabilir | VST3 desteği yok |

Koda başlamak için iyi üç dosya: [`AudioEngine.java`](../src/guitarstudio/audio/AudioEngine.java), [`Studio.java`](../src/guitarstudio/ui/Studio.java) ve [`ToneRack.java`](../src/guitarstudio/plugin/builtin/ToneRack.java).
